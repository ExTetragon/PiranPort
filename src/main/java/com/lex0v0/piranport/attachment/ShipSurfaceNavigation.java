package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipType;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 双端共享水面航行物理与三档判定：仅修正 deltaMovement 与有限水面浮力，绝不瞬移改坐标，避免专服回弹。
public final class ShipSurfaceNavigation {
    private static final double ACTIVE_DISPLACEMENT_SQR = 0.0025;
    private static final double SURFACE_SUBMERSION_TARGET = 0.14;
    private static final double MAX_SURFACE_WATER_DEPTH = 1.25;
    private static final double HORIZONTAL_MAX_ACCEL = 0.15;
    private static final double VANILLA_WATER_ACCEL = 0.02;

    private ShipSurfaceNavigation() {}

    // 预留「旱地行舟」附魔钩子，模块 3 默认关闭。
    public static boolean canNavigateOnLand(Player player) {
        return false;
    }

    public static double targetBlocksPerSecond(double baseSpeed, CruiseGear gear) {
        return targetBlocksPerSecond(baseSpeed, gear, RiggingFitEvaluator.OverweightLevel.NONE);
    }

    public static double targetBlocksPerSecond(double baseSpeed, CruiseGear gear, RiggingFitEvaluator.OverweightLevel overweight) {
        if (!Double.isFinite(baseSpeed) || baseSpeed <= 0.0 || gear == null || gear == CruiseGear.IDLE) return 0.0;
        double overweightFactor = overweight != null ? overweight.speedMultiplier() : 1.0;
        return EquipmentSurvivalMath.cappedWaterSpeed(baseSpeed, gear.speedMultiplier(), overweightFactor);
    }

    public static boolean isSurfaceNavigable(Player player, @Nullable ShipType shipType) {
        if (player == null || shipType == null || shipType == ShipType.SUBMARINE) return false;
        if (player.isSpectator() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.isShiftKeyDown() || player.isEyeInFluid(FluidTags.WATER)) {
            return false;
        }
        if (canNavigateOnLand(player) && player.onGround()) return true;
        if (player.isInWater()) {
            return player.getFluidHeight(FluidTags.WATER) <= MAX_SURFACE_WATER_DEPTH;
        }
        return !player.onGround() && Double.isFinite(findWaterSurfaceY(player, 0.35));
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
        if (!isSurfaceNavigable(player, shipType) || !Double.isFinite(baseSpeed) || baseSpeed <= 0.0) {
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
            double targetPerTick = targetBlocksPerSecond(baseSpeed, gear, overweight) / 20.0;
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
