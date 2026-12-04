package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.registry.ModMobEffects;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 双端共享水面航行与潜艇六向中性浮力潜航物理：仅修正 deltaMovement 与有限浮力，绝不瞬移改坐标，避免专服回弹。
public final class ShipSurfaceNavigation {
    public static final int SUB_INPUT_FORWARD = 1 << 0;
    public static final int SUB_INPUT_BACK = 1 << 1;
    public static final int SUB_INPUT_LEFT = 1 << 2;
    public static final int SUB_INPUT_RIGHT = 1 << 3;
    public static final int SUB_INPUT_ASCEND = 1 << 4;
    public static final int SUB_INPUT_DIVE = 1 << 5;
    public static final int SUB_INPUT_SPRINT = 1 << 6;

    private static final double ACTIVE_DISPLACEMENT_SQR = 0.0025;
    private static final double SURFACE_SUBMERSION_TARGET = 0.14;
    private static final double MAX_SURFACE_WATER_DEPTH = 1.25;
    private static final double HORIZONTAL_MAX_ACCEL = 0.15;
    private static final double VANILLA_WATER_ACCEL = 0.02;
    private static final double SUBMARINE_VERTICAL_BLOCKS_PER_SEC = 2.4;

    private ShipSurfaceNavigation() {}

    // 0.3.8 正式接通「旱地行舟」单核战术双端同源判定：已变身、核心装配 land_navigation 且 Tab 轮盘总开关开启。
    public static boolean canNavigateOnLand(Player player) {
        return CoreTacticRuntime.canNavigateOnLand(player);
    }

    // 结合工程局对应船型水面航速加成与大角度规避爆发移速计算生效基础航速（受限于 EquipmentSurvivalMath 绝对硬上限）。
    public static double effectiveWaterBaseSpeed(@Nullable Player player, @Nullable ShipSize shipSize, double baseSpeed) {
        if (!Double.isFinite(baseSpeed) || baseSpeed <= 0.0 || player == null || shipSize == null) return baseSpeed;
        double bonus = EngineeringAttributeApplier.bonusesFor(player, shipSize).effectValue("water_speed");
        double speed = baseSpeed * (1.0 + Math.max(0.0, bonus));
        if (CoreTacticRuntime.isHighAngleEvasionActive(player)) {
            speed *= Math.max(1.0, CoreTacticRuntime.tacticEffect(
                    com.lex0v0.piranport.domain.rigging.CoreTacticMath.HIGH_ANGLE_EVASION,
                    "speed_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.HIGH_ANGLE_EVASION_SPEED_MULT));
        }
        return speed;
    }

    public static double targetBlocksPerSecond(double baseSpeed, CruiseGear gear) {
        return targetBlocksPerSecond(baseSpeed, gear, RiggingFitEvaluator.OverweightLevel.NONE, false);
    }

    public static double targetBlocksPerSecond(double baseSpeed, CruiseGear gear, RiggingFitEvaluator.OverweightLevel overweight) {
        return targetBlocksPerSecond(baseSpeed, gear, overweight, false);
    }

    public static double targetBlocksPerSecond(double baseSpeed, CruiseGear gear,
                                               RiggingFitEvaluator.OverweightLevel overweight, boolean flooded) {
        if (!Double.isFinite(baseSpeed) || baseSpeed <= 0.0 || gear == null || gear == CruiseGear.IDLE) return 0.0;
        double overweightFactor = overweight != null ? overweight.speedMultiplier() : 1.0;
        double floodFactor = flooded ? UnderwaterStealthPolicy.FLOODING_SPEED_MULTIPLIER : 1.0;
        return EquipmentSurvivalMath.cappedWaterSpeed(baseSpeed, gear.speedMultiplier(), overweightFactor * floodFactor);
    }

    public static boolean isSurfaceNavigable(Player player, @Nullable ShipType shipType) {
        return isSurfaceNavigable(player, shipType, false, false);
    }

    public static boolean isSurfaceNavigable(Player player, @Nullable ShipType shipType, boolean submarineDiving) {
        return isSurfaceNavigable(player, shipType, submarineDiving, false);
    }

    // 非潜艇水面舰处于射控态时 ignoreShiftSink=true，按潜行键不再触发沉水。
    public static boolean isSurfaceNavigable(Player player, @Nullable ShipType shipType,
                                             boolean submarineDiving, boolean ignoreShiftSink) {
        if (player == null || shipType == null) return false;
        if (shipType == ShipType.SUBMARINE && submarineDiving) return false;
        boolean shiftBlocks = player.isShiftKeyDown() && !(ignoreShiftSink && shipType != ShipType.SUBMARINE);
        if (player.isSpectator() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || shiftBlocks || player.isEyeInFluid(FluidTags.WATER)) {
            return false;
        }
        if (canNavigateOnLand(player) && player.onGround()) return true;
        if (player.isInWater()) {
            return player.getFluidHeight(FluidTags.WATER) <= MAX_SURFACE_WATER_DEPTH;
        }
        return !player.onGround() && Double.isFinite(findWaterSurfaceY(player, 0.35));
    }

    // 潜艇水下六向潜航判定：眼部入水、按下下潜键，或浸水深度 > 浮航接棒阈值（消除 1.25..1.62 格上浮控制断层），不与飞行/旁观/骑乘冲突。
    public static boolean isSubmarineSubmergedNavigable(Player player, @Nullable ShipType shipType, boolean wantDive) {
        if (player == null || shipType != ShipType.SUBMARINE) return false;
        if (player.isSpectator() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()) {
            return false;
        }
        if (player.isEyeInFluid(FluidTags.WATER)) return true;
        return player.isInWater() && (wantDive || player.getFluidHeight(FluidTags.WATER) > MAX_SURFACE_WATER_DEPTH);
    }

    // 双端同源潜艇档位判定：纳入预算耗尽语义、对立按键抵消与饥饿冲刺门禁，供客户端推进与服务端耗油/磨损共用。
    public static CruiseGear determineSubmarineGear(Player player, int inputMask, int diveTicksRemaining, double horizontalDispSqr) {
        if (player == null) return CruiseGear.IDLE;
        int forward = ((inputMask & SUB_INPUT_FORWARD) != 0 ? 1 : 0) - ((inputMask & SUB_INPUT_BACK) != 0 ? 1 : 0);
        int strafe = ((inputMask & SUB_INPUT_LEFT) != 0 ? 1 : 0) - ((inputMask & SUB_INPUT_RIGHT) != 0 ? 1 : 0);
        int vertical = diveTicksRemaining > 0
                ? (((inputMask & SUB_INPUT_ASCEND) != 0 ? 1 : 0) - ((inputMask & SUB_INPUT_DIVE) != 0 ? 1 : 0))
                : 0;
        boolean hasHorizInput = forward != 0 || strafe != 0;
        if (hasHorizInput) {
            boolean canSprint = (inputMask & SUB_INPUT_SPRINT) != 0 && forward > 0
                    && (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly);
            return canSprint ? CruiseGear.SPRINT : CruiseGear.CRUISE;
        }
        if (vertical != 0 || horizontalDispSqr > ACTIVE_DISPLACEMENT_SQR) {
            return CruiseGear.CRUISE;
        }
        return CruiseGear.IDLE;
    }

    // 潜艇潜航姿态锁定：实际用 STANDING 完整碰撞箱检测当前空间无碰撞，避免脚在半格高度时把头顶撞进顶板，狭窄 1 格水道保留原版受限姿态。
    public static boolean shouldLockSubmarinePose(Player player, @Nullable ShipType shipType, int diveTicksRemaining) {
        if (player == null || shipType != ShipType.SUBMARINE || diveTicksRemaining <= 0) return false;
        if (!player.isInWater() || player.isSpectator() || player.getAbilities().flying || player.isFallFlying()) return false;
        AABB standingBox = player.getDimensions(Pose.STANDING).makeBoundingBox(player.position());
        return player.level().noCollision(player, standingBox);
    }

    // 潜艇水下六向中性浮力物理推进：水平 strictly 走 yRot（彻底解耦视线俯仰）；MovementInputUpdateEvent 已清零原版输入故按完整目标速率推进，升降线性收敛至 2.4 格/秒。
    public static CruiseGear applyLocalSubmarineUnderwaterMotion(Player player, double baseSpeed, int inputMask,
                                                                 int diveTicksRemaining,
                                                                 RiggingFitEvaluator.OverweightLevel overweight) {
        if (player == null || !Double.isFinite(baseSpeed) || baseSpeed <= 0.0) return CruiseGear.IDLE;
        boolean flooded = player.hasEffect(ModMobEffects.FLOODING);
        double forward = ((inputMask & SUB_INPUT_FORWARD) != 0 ? 1.0 : 0.0)
                - ((inputMask & SUB_INPUT_BACK) != 0 ? 1.0 : 0.0);
        double strafe = ((inputMask & SUB_INPUT_LEFT) != 0 ? 1.0 : 0.0)
                - ((inputMask & SUB_INPUT_RIGHT) != 0 ? 1.0 : 0.0);
        boolean ascend = (inputMask & SUB_INPUT_ASCEND) != 0;
        boolean dive = (inputMask & SUB_INPUT_DIVE) != 0;

        Vec3 vel = player.getDeltaMovement();
        double vx = vel.x;
        double vz = vel.z;
        double vy = vel.y;
        double inputLenSq = forward * forward + strafe * strafe;
        CruiseGear gear = determineSubmarineGear(player, inputMask, diveTicksRemaining, 0.0);

        if (inputLenSq > 1.0E-4) {
            double invLen = 1.0 / Math.sqrt(inputLenSq);
            double nf = forward * invLen;
            double ns = strafe * invLen;
            float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);
            double wishX = ns * cos - nf * sin;
            double wishZ = nf * cos + ns * sin;
            double targetPerTick = targetBlocksPerSecond(baseSpeed, gear, overweight, flooded) / 20.0;
            double dx = wishX * targetPerTick - vx;
            double dz = wishZ * targetPerTick - vz;
            double deltaLen = Math.hypot(dx, dz);
            if (deltaLen > HORIZONTAL_MAX_ACCEL) {
                double scale = HORIZONTAL_MAX_ACCEL / deltaLen;
                vx += dx * scale;
                vz += dz * scale;
            } else {
                vx = wishX * targetPerTick;
                vz = wishZ * targetPerTick;
            }
        } else {
            vx *= 0.78;
            vz *= 0.78;
        }

        double vertFactor = (overweight != null ? overweight.speedMultiplier() : 1.0)
                * (flooded ? UnderwaterStealthPolicy.FLOODING_SPEED_MULTIPLIER : 1.0);
        double vertSpeed = (SUBMARINE_VERTICAL_BLOCKS_PER_SEC / 20.0) * vertFactor;
        if (diveTicksRemaining <= 0) {
            // 潜航值耗尽：解除定深施加缓速正浮力上浮，同时完整保留上面计算的水平侧移以便顶着洞顶时横向脱困。
            vy = Mth.clamp(vel.y * 0.55 + 0.09, -0.04, 0.14);
        } else if (ascend && !dive) {
            vy = Mth.approach((float) vel.y, (float) vertSpeed, 0.06F);
        } else if (dive && !ascend) {
            vy = Mth.approach((float) vel.y, (float) -vertSpeed, 0.06F);
        } else {
            // 中性浮力定深：抵消水下重力下沉，使垂直速度收敛到 0。
            vy = Math.abs(vel.y) < 0.015 ? 0.0 : vel.y * 0.30;
        }
        // 防止潜艇在水面表层弹飞出水面；仍在潜航->浮航衔接带（fluidHeight > 1.25）且玩家按上浮键时，给予温和向上浮力直至无缝交棒给水面浮航。
        if (!player.isEyeInFluid(FluidTags.WATER) && vy > 0.0 && diveTicksRemaining > 0 && !dive) {
            boolean inTransitionBand = player.getFluidHeight(FluidTags.WATER) > MAX_SURFACE_WATER_DEPTH;
            vy = Math.min(vy, inTransitionBand && ascend ? 0.11 : 0.04);
        }
        player.setDeltaMovement(vx, vy, vz);
        player.resetFallDistance();
        return gear;
    }

    // 测量玩家眼部位于水面之下的垂直深度（格）；眼部未浸水或区块未加载返回 NaN。
    public static double measureEyeDepthBelowWaterSurface(Level level, Player player) {
        if (level == null || player == null || !player.isEyeInFluid(FluidTags.WATER)) return Double.NaN;
        double eyeY = player.getEyeY();
        int bx = Mth.floor(player.getX());
        int by = Mth.floor(eyeY);
        int bz = Mth.floor(player.getZ());
        if (!level.hasChunk(bx >> 4, bz >> 4)) return Double.NaN;
        for (int dy = 0; dy <= 16; dy++) {
            BlockPos check = new BlockPos(bx, by + dy, bz);
            FluidState fluid = level.getFluidState(check);
            if (!fluid.is(FluidTags.WATER)) {
                if (dy == 0) return Double.NaN;
                BlockPos top = check.below();
                FluidState topFluid = level.getFluidState(top);
                double surfaceY = top.getY() + topFluid.getHeight(level, top);
                return Math.max(0.0, surfaceY - eyeY);
            }
            FluidState above = level.getFluidState(check.above());
            if (!above.is(FluidTags.WATER)) {
                double surfaceY = check.getY() + fluid.getHeight(level, check);
                return Math.max(0.0, surfaceY - eyeY);
            }
        }
        // 水柱超过 16 格深，必然满足 >= 2 格潜深门槛。
        return 16.0;
    }

    public static CruiseGear determineServerGear(Player player, @Nullable ShipType shipType, double horizontalDispSqr) {
        return determineServerGear(player, shipType, horizontalDispSqr, false);
    }

    // 服务端三档判定：剔除环境水流被动漂移，综合原版疾跑态与客户端真实疾跑键同步态。
    public static CruiseGear determineServerGear(Player player, @Nullable ShipType shipType, double horizontalDispSqr, boolean surfaceSprinting) {
        if (!isSurfaceNavigable(player, shipType)) return CruiseGear.IDLE;
        return determineNavigableServerGear(player, horizontalDispSqr, surfaceSprinting);
    }

    // 已确认处于可航行水面时的内部快速判定，避免服务端单 tick 重复扫描水面。
    static CruiseGear determineNavigableServerGear(Player player, double horizontalDispSqr, boolean surfaceSprinting) {
        BlockPos feetPos = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        FluidState feetFluid = player.level().getFluidState(feetPos);
        double flowSqr = feetFluid.is(FluidTags.WATER)
                ? feetFluid.getFlow(player.level(), feetPos).scale(0.014).horizontalDistanceSqr() : 0.0;
        double threshold = Math.max(ACTIVE_DISPLACEMENT_SQR, flowSqr * 4.0);
        double motionSqr = player.getDeltaMovement().horizontalDistanceSqr();
        boolean active = horizontalDispSqr > threshold || motionSqr > threshold;
        if (!active) return CruiseGear.IDLE;
        return (player.isSprinting() || surfaceSprinting) ? CruiseGear.SPRINT : CruiseGear.CRUISE;
    }

    // 客户端本地玩家水面物理推进：绕过原版水表强制清 isSprinting 的限制，按实际疾跑键切换巡航 1.0× / 冲刺 1.3×。
    public static CruiseGear applyLocalPlayerSurfaceMotion(Player player, @Nullable ShipType shipType, double baseSpeed, boolean sprintInput) {
        return applyLocalPlayerSurfaceMotion(player, shipType, baseSpeed, sprintInput, RiggingFitEvaluator.OverweightLevel.NONE);
    }

    public static CruiseGear applyLocalPlayerSurfaceMotion(Player player, @Nullable ShipType shipType, double baseSpeed,
                                                           boolean sprintInput, RiggingFitEvaluator.OverweightLevel overweight) {
        return applyLocalPlayerSurfaceMotion(player, shipType, baseSpeed, sprintInput, overweight, false);
    }

    public static CruiseGear applyLocalPlayerSurfaceMotion(Player player, @Nullable ShipType shipType, double baseSpeed,
                                                           boolean sprintInput, RiggingFitEvaluator.OverweightLevel overweight,
                                                           boolean ignoreShiftSink) {
        if (!isSurfaceNavigable(player, shipType, false, ignoreShiftSink) || !Double.isFinite(baseSpeed) || baseSpeed <= 0.0) {
            return CruiseGear.IDLE;
        }
        Vec3 vel = player.getDeltaMovement();
        double surfaceY = findWaterSurfaceY(player, player.isInWater() ? MAX_SURFACE_WATER_DEPTH : 0.35);
        double vy = vel.y;
        if (Double.isFinite(surfaceY) && vel.y <= 0.28) {
            double targetY = surfaceY - SURFACE_SUBMERSION_TARGET;
            double dy = targetY - player.getY();
            vy = Mth.clamp(vel.y * 0.55 + dy * 0.38, -0.18, 0.26);
        }

        double forward = player.zza;
        double strafe = player.xxa;
        double inputLenSq = forward * forward + strafe * strafe;
        double vx = vel.x;
        double vz = vel.z;
        CruiseGear gear = CruiseGear.IDLE;

        if (inputLenSq > 1.0E-4) {
            boolean canSprint = sprintInput && forward > 0.0
                    && (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly);
            gear = canSprint ? CruiseGear.SPRINT : CruiseGear.CRUISE;
            double invLen = 1.0 / Math.sqrt(inputLenSq);
            double nf = forward * invLen;
            double ns = strafe * invLen;
            float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);
            double wishX = ns * cos - nf * sin;
            double wishZ = nf * cos + ns * sin;
            boolean flooded = player.hasEffect(ModMobEffects.FLOODING);
            double targetPerTick = targetBlocksPerSecond(baseSpeed, gear, overweight, flooded) / 20.0;
            // 预扣除下一 tick 原版 travel() 在 move() 前叠加的水中 moveRelative(0.02)，使实际位移稳态精准命中 1.0× / 1.3×。
            double compensatedPerTick = Math.max(0.0, targetPerTick - (player.isInWater() ? VANILLA_WATER_ACCEL : 0.0));
            double dx = wishX * compensatedPerTick - vx;
            double dz = wishZ * compensatedPerTick - vz;
            double deltaLen = Math.hypot(dx, dz);
            if (deltaLen > HORIZONTAL_MAX_ACCEL) {
                double scale = HORIZONTAL_MAX_ACCEL / deltaLen;
                vx += dx * scale;
                vz += dz * scale;
            } else {
                vx = wishX * compensatedPerTick;
                vz = wishZ * compensatedPerTick;
            }
        } else {
            vx *= 0.80;
            vz *= 0.80;
        }
        player.setDeltaMovement(vx, vy, vz);
        player.resetFallDistance();
        return gear;
    }

    // 仅扫描脚部及下方紧邻无阻挡水格，避免在空中或隔着实心方块提前接管下落。
    private static double findWaterSurfaceY(Player player, double maxDeltaY) {
        Level level = player.level();
        int bx = Mth.floor(player.getX());
        int by = Mth.floor(player.getY());
        int bz = Mth.floor(player.getZ());
        for (int dy = 0; dy >= -1; dy--) {
            BlockPos pos = new BlockPos(bx, by + dy, bz);
            if (dy == -1 && level.getBlockState(pos.above()).blocksMotion()) continue;
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER)) continue;
            FluidState above = level.getFluidState(pos.above());
            if (!above.is(FluidTags.WATER)) {
                double surface = pos.getY() + fluid.getHeight(level, pos);
                if (Math.abs(surface - player.getY()) <= maxDeltaY) {
                    return surface;
                }
            }
        }
        return Double.NaN;
    }
}
