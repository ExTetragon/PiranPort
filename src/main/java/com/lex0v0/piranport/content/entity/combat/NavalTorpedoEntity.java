package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.rigging.SensorContactTracker;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 舰载鱼雷实体：支持空抛入水与陆地哑弹、直航三维俯仰遇水面转 0.45 格平航、双轨声自导（5°/t + 120° 上限）与 0.9 格水下近炸。
public final class NavalTorpedoEntity extends Projectile {
    private static final int LOST_LOS_GRACE_TICKS = 10;
    private static final int AUTO_SEARCH_INTERVAL_TICKS = 2;

    private static final EntityDataAccessor<Boolean> DATA_GUIDED =
            SynchedEntityData.defineId(NavalTorpedoEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IN_WATER_CRUISE =
            SynchedEntityData.defineId(NavalTorpedoEntity.class, EntityDataSerializers.BOOLEAN);

    private TorpedoType torpedoType = TorpedoType.STRAIGHT;
    private float baseDamage = 28.0F;
    private float waterSpeed = 0.85F;
    private float airGravity = 0.045F;
    private int remainingWaterTicks = 100;
    private int airTicks;
    private boolean enteredWater;
    private boolean launchedUnderwater;
    private boolean levelSurfaceCruise;
    private boolean allowUnlockedAcquire;
    private boolean homingDisabled;
    private double traveledDistance;
    private double remainingTurnBudgetDeg = TorpedoBallisticsMath.MAX_CUMULATIVE_TURN_DEG;
    private int lostTargetLosTicks;
    private @Nullable UUID lockedTargetUuid;
    private @Nullable UUID authorizedDummyUuid;
    private boolean lockedWasExplicit;
    private boolean detonated;
    private boolean hostile;
    private boolean weaponsFree;

    public void setWeaponsFree(boolean weaponsFree) {
        this.weaponsFree = weaponsFree;
    }

    public NavalTorpedoEntity(EntityType<? extends NavalTorpedoEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static NavalTorpedoEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                            WeaponCombatSpec spec, TorpedoType type,
                                            @Nullable UUID explicitLockTarget,
                                            boolean launchedUnderwater, boolean allowUnlockedAcquire) {
        NavalTorpedoEntity torpedo = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        torpedo.setOwner(shooter);
        torpedo.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        torpedo.torpedoType = type == null ? TorpedoType.STRAIGHT : type;
        torpedo.baseDamage = spec.torpedoDamage(torpedo.torpedoType);
        torpedo.waterSpeed = spec.torpedoWaterSpeed(torpedo.torpedoType);
        torpedo.airGravity = Math.max(0.01F, spec.gravity());
        torpedo.remainingWaterTicks = spec.torpedoMaxWaterTicks();
        torpedo.launchedUnderwater = launchedUnderwater;
        torpedo.allowUnlockedAcquire = torpedo.torpedoType.isGuided() && allowUnlockedAcquire;
        // 标靶命中授权与当前导引目标分离保存：耗尽转向预算或丢失导引仅清 lockedTargetUuid，不撤销已验证的锁定标靶命中资格。
        torpedo.authorizedDummyUuid = explicitLockTarget;
        torpedo.lockedTargetUuid = torpedo.torpedoType.isGuided() ? explicitLockTarget : null;
        torpedo.lockedWasExplicit = explicitLockTarget != null;
        torpedo.weaponsFree = shooter instanceof net.minecraft.world.entity.player.Player p
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.isWeaponsFreeMode(p);
        torpedo.entityData.set(DATA_GUIDED, torpedo.torpedoType.isGuided());

        Vec3 norm = launchDir.lengthSqr() > 1.0E-9 ? launchDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        boolean startsInWater = launchedUnderwater || NavalCombatDamage.isWaterAt(level, muzzlePos);
        torpedo.enteredWater = startsInWater;
        torpedo.levelSurfaceCruise = !launchedUnderwater;
        torpedo.entityData.set(DATA_IN_WATER_CRUISE, startsInWater);
        if (startsInWater) {
            if (!launchedUnderwater && !torpedo.torpedoType.isGuided()) {
                Vec3 flat = new Vec3(norm.x, 0.0, norm.z);
                norm = flat.lengthSqr() > 1.0E-7 ? flat.normalize() : norm;
            }
            torpedo.setDeltaMovement(norm.scale(torpedo.waterSpeed));
        } else {
            // 空抛入水初速略快，受重力斜抛落水后无缝切入水下推进速度。
            torpedo.setDeltaMovement(norm.scale(Math.max(0.90F, torpedo.waterSpeed * 1.15F)));
        }
        torpedo.updateRotation();
        return torpedo;
    }

    // 鱼雷机（Tu-91）空投直航雷工厂：复用标准直航雷体与 shellTerrainDestruction 规则，且标记空投不触发潜艇破隐。
    public static NavalTorpedoEntity createAirDropped(Level level, LivingEntity shooter, Vec3 dropPos, Vec3 dropDir,
                                                      WeaponCombatSpec spec, float damage,
                                                      @Nullable UUID explicitLockTarget) {
        NavalTorpedoEntity torpedo = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        torpedo.setOwner(shooter);
        torpedo.setPos(dropPos.x, dropPos.y, dropPos.z);
        torpedo.torpedoType = TorpedoType.STRAIGHT;
        torpedo.baseDamage = Math.max(1.0F, damage);
        torpedo.waterSpeed = 0.85F;
        torpedo.airGravity = 0.045F;
        torpedo.remainingWaterTicks = 100;
        torpedo.launchedUnderwater = false;
        torpedo.allowUnlockedAcquire = false;
        torpedo.authorizedDummyUuid = explicitLockTarget;
        torpedo.lockedTargetUuid = null;
        torpedo.lockedWasExplicit = explicitLockTarget != null;
        torpedo.entityData.set(DATA_GUIDED, false);

        Vec3 norm = dropDir.lengthSqr() > 1.0E-9 ? dropDir.normalize() : new Vec3(0.0, -0.35, 1.0).normalize();
        boolean startsInWater = NavalCombatDamage.isWaterAt(level, dropPos);
        torpedo.enteredWater = startsInWater;
        torpedo.levelSurfaceCruise = true;
        torpedo.entityData.set(DATA_IN_WATER_CRUISE, startsInWater);
        if (startsInWater) {
            Vec3 flat = new Vec3(norm.x, 0.0, norm.z);
            norm = flat.lengthSqr() > 1.0E-7 ? flat.normalize() : norm;
            torpedo.setDeltaMovement(norm.scale(torpedo.waterSpeed));
        } else {
            torpedo.setDeltaMovement(norm.scale(Math.max(0.95F, torpedo.waterSpeed * 1.15F)));
        }
        torpedo.updateRotation();
        return torpedo;
    }

    // 0.3.3 深海潜艇与驱逐舰专用敌方鱼雷工厂：硬编码永不破块，隔离深海友军，命中玩家造成 50% 穿甲与进水。
    public static NavalTorpedoEntity createHostile(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                   float damage, float waterSpeed, boolean launchedUnderwater,
                                                   boolean guided, @Nullable UUID targetUuid) {
        NavalTorpedoEntity torpedo = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        torpedo.setOwner(shooter);
        torpedo.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        torpedo.hostile = true;
        torpedo.torpedoType = guided ? TorpedoType.GUIDED : TorpedoType.STRAIGHT;
        torpedo.baseDamage = Math.max(1.0F, damage);
        torpedo.waterSpeed = Math.clamp(waterSpeed, 0.45F, 1.15F);
        torpedo.airGravity = 0.040F;
        torpedo.remainingWaterTicks = 95;
        torpedo.launchedUnderwater = launchedUnderwater;
        torpedo.allowUnlockedAcquire = guided;
        torpedo.authorizedDummyUuid = null;
        torpedo.lockedTargetUuid = guided ? targetUuid : null;
        torpedo.lockedWasExplicit = false;
        torpedo.entityData.set(DATA_GUIDED, guided);

        Vec3 norm = launchDir.lengthSqr() > 1.0E-9 ? launchDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        boolean startsInWater = launchedUnderwater || NavalCombatDamage.isWaterAt(level, muzzlePos);
        torpedo.enteredWater = startsInWater;
        torpedo.levelSurfaceCruise = !launchedUnderwater;
        torpedo.entityData.set(DATA_IN_WATER_CRUISE, startsInWater);
        if (startsInWater) {
            if (!launchedUnderwater && !guided) {
                Vec3 flat = new Vec3(norm.x, 0.0, norm.z);
                norm = flat.lengthSqr() > 1.0E-7 ? flat.normalize() : norm;
            }
            torpedo.setDeltaMovement(norm.scale(torpedo.waterSpeed));
        } else {
            torpedo.setDeltaMovement(norm.scale(Math.max(0.85F, torpedo.waterSpeed * 1.15F)));
        }
        torpedo.updateRotation();
        return torpedo;
    }

    public boolean isHostile() {
        return hostile;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_GUIDED, false);
        builder.define(DATA_IN_WATER_CRUISE, false);
    }

    public boolean isGuidedVisual() { return entityData.get(DATA_GUIDED); }
    public boolean isInWaterCruiseVisual() { return entityData.get(DATA_IN_WATER_CRUISE); }
    public boolean hasEnteredWater() { return enteredWater; }
    public double traveledDistance() { return traveledDistance; }
    public double remainingTurnBudgetDeg() { return remainingTurnBudgetDeg; }
    public boolean isHomingDisabled() { return homingDisabled; }
    public @Nullable UUID lockedTargetUuid() { return lockedTargetUuid; }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target)) return false;
        return NavalCombatDamage.isEligibleTorpedoTarget(target, getOwner(), authorizedDummyUuid, authorizedDummyUuid != null, hostile, weaponsFree);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        if (detonated || !(level() instanceof ServerLevel serverLevel)) {
            discard();
            return;
        }
        if (!enteredWater) {
            tickAirDrop(serverLevel);
        } else {
            tickUnderwaterCruise(serverLevel);
        }
    }

    private void clientTick() {
        Vec3 vel = getDeltaMovement();
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        if (!isInWaterCruiseVisual()) {
            setDeltaMovement(vel.x, vel.y - airGravity, vel.z);
        } else {
            level().addParticle(ParticleTypes.BUBBLE, getX(), getY() + 0.05, getZ(), 0.0, 0.04, 0.0);
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 0.1, getZ(), 0.0, 0.08, 0.0);
            }
        }
        updateRotation();
    }

    // 空抛阶段：实心面与水体按真实扫掠交点距离裁定（含水实心块优先判实心哑弹）；未入水撞实心方块直接碎裂哑弹（零伤、零爆、零破块）。
    private void tickAirDrop(ServerLevel serverLevel) {
        airTicks++;
        if (airTicks > TorpedoBallisticsMath.MAX_AIR_FLIGHT_TICKS) {
            discard();
            return;
        }
        Vec3 start = position();
        Vec3 vel = getDeltaMovement();
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, start, next, 0.25)) {
            discard();
            return;
        }

        if (isPointInOpenWater(serverLevel, start)) {
            enterWaterAt(serverLevel, start, vel, !enteredWater);
            return;
        }

        HitResult waterHit = serverLevel.clip(new ClipContext(start, next,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        HitResult solidHit = serverLevel.clip(new ClipContext(start, next,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitWater = false;
        if (waterHit.getType() == HitResult.Type.BLOCK && waterHit instanceof net.minecraft.world.phys.BlockHitResult bhr) {
            hitWater = serverLevel.getFluidState(bhr.getBlockPos()).is(FluidTags.WATER)
                    || serverLevel.getFluidState(BlockPos.containing(waterHit.getLocation())).is(FluidTags.WATER);
        }

        // 同点碰撞（如含水楼梯/半砖实心面）必须由实心面优先裁定为哑弹；仅当水体交点严格早于实心交点且探针在已加载开阔水体内时才入水。
        boolean waterStrictlyBeforeSolid = hitWater && (solidHit.getType() == HitResult.Type.MISS
                || start.distanceToSqr(waterHit.getLocation()) + 1.0E-6 < start.distanceToSqr(solidHit.getLocation()));

        if (waterStrictlyBeforeSolid) {
            Vec3 entryDir = vel.lengthSqr() > 1.0E-7 ? vel.normalize() : new Vec3(0.0, -1.0, 0.0);
            double maxNudge = Math.min(0.08, waterHit.getLocation().distanceTo(next));
            Vec3 nudged = waterHit.getLocation().add(entryDir.scale(maxNudge));
            if (serverLevel.getChunkSource().getChunkNow(Mth.floor(nudged.x) >> 4, Mth.floor(nudged.z) >> 4) == null) {
                discard();
                return;
            }
            if (isPointInOpenWater(serverLevel, nudged)) {
                traveledDistance += start.distanceTo(waterHit.getLocation());
                enterWaterAt(serverLevel, nudged, vel, !enteredWater);
                return;
            }
        }

        if (solidHit.getType() != HitResult.Type.MISS) {
            // 未入水（或离水飞空）撞击陆地/实心方块：碎裂哑弹，零伤害、零爆炸、零破块。
            triggerLandDud(serverLevel, solidHit.getLocation());
            return;
        }

        setPos(next.x, next.y, next.z);
        traveledDistance += vel.length();
        setDeltaMovement(vel.x, vel.y - airGravity, vel.z);
        updateRotation();
    }

    private static boolean isPointInOpenWater(ServerLevel level, Vec3 point) {
        if (!NavalCombatDamage.isWaterAt(level, point)) return false;
        BlockPos pos = BlockPos.containing(point);
        var state = level.getBlockState(pos);
        if (state.getCollisionShape(level, pos).isEmpty()) return true;
        Vec3 local = point.subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB box : state.getCollisionShape(level, pos).toAabbs()) {
            if (box.contains(local)) return false;
        }
        return true;
    }

    private void enterWaterAt(ServerLevel serverLevel, Vec3 entryPoint, Vec3 incomingVel, boolean playSplash) {
        enteredWater = true;
        entityData.set(DATA_IN_WATER_CRUISE, true);
        setPos(entryPoint.x, entryPoint.y, entryPoint.z);
        Vec3 dir = incomingVel.lengthSqr() > 1.0E-7 ? incomingVel.normalize() : new Vec3(0.0, 0.0, 1.0);
        // 水面发射（无论直航、无锁制导或退化直航）入水瞬间统一拉平至浅层巡航定深，防止空抛俯角导致无锁雷直接扎向海底；有锁/捕靶后过 8 格保险再平滑俯冲。
        if (!launchedUnderwater) {
            Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
            dir = flat.lengthSqr() > 1.0E-7 ? flat.normalize() : dir;
            double surfaceY = findWaterSurfaceY(serverLevel, entryPoint);
            if (Double.isFinite(surfaceY)) {
                double leveledY = Math.min(entryPoint.y, surfaceY - TorpedoBallisticsMath.SURFACE_CRUISE_SUBMERSION);
                Vec3 leveled = new Vec3(entryPoint.x, leveledY, entryPoint.z);
                if (isPointInOpenWater(serverLevel, leveled)) {
                    setPos(leveled.x, leveled.y, leveled.z);
                }
            }
        }
        setDeltaMovement(dir.scale(waterSpeed));
        updateRotation();
        if (playSplash) {
            serverLevel.sendParticles(ParticleTypes.SPLASH, entryPoint.x, entryPoint.y + 0.15, entryPoint.z,
                    16, 0.35, 0.35, 0.35, 0.18);
            serverLevel.playSound(null, entryPoint.x, entryPoint.y, entryPoint.z,
                    SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.85F, 0.9F);
        }
    }

    private void triggerLandDud(ServerLevel serverLevel, Vec3 impact) {
        detonated = true;
        serverLevel.sendParticles(ParticleTypes.SMOKE, impact.x, impact.y + 0.1, impact.z, 8, 0.15, 0.15, 0.15, 0.02);
        serverLevel.sendParticles(ParticleTypes.CRIT, impact.x, impact.y + 0.1, impact.z, 6, 0.15, 0.15, 0.15, 0.08);
        serverLevel.playSound(null, impact.x, impact.y, impact.z,
                SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45F, 1.6F);
        discard();
    }

    // 水下推进阶段：声自导转向、直航定深/遇水面转平、防加载区块检查、实体直击（满 8 格解保）/0.9 格近炸与海底撞击爆炸；离水飞空切回空抛态禁水下引爆。
    private void tickUnderwaterCruise(ServerLevel serverLevel) {
        if (remainingWaterTicks <= 0) {
            discard();
            return;
        }

        Vec3 start = position();
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, start, start, 0.25)) {
            discard();
            return;
        }
        // 已离水飞至空中（如冲出瀑布/悬崖边缘）：不再允许直击、近炸或水下引爆，按空抛重力下坠直至再入水或撞陆地哑弹。
        if (!NavalCombatDamage.isWaterAt(serverLevel, start)) {
            entityData.set(DATA_IN_WATER_CRUISE, false);
            tickAirDrop(serverLevel);
            return;
        }
        entityData.set(DATA_IN_WATER_CRUISE, true);

        double surfaceY = findWaterSurfaceY(serverLevel, start);
        double maxCruiseY = Double.isFinite(surfaceY)
                ? surfaceY - TorpedoBallisticsMath.SURFACE_CRUISE_SUBMERSION : Double.POSITIVE_INFINITY;

        if (torpedoType.isGuided() && !homingDisabled) {
            updateGuidedSteering(serverLevel, start, maxCruiseY);
        }

        Vec3 vel = getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-7) {
            discard();
            return;
        }

        // 水面与定深约束：所有鱼雷永不冲出水面飞天；
        // 直航雷与已停导制导雷触水面转为 0.45 格平航；仍在声自导中的制导雷保持受限速度朝向（严守 <=5°/t 与 120° 预算），仅截短本步垂向位移贴顶滑行。
        Vec3 stepMove = vel;
        if (Double.isFinite(surfaceY)) {
            if (!torpedoType.isGuided()) {
                if (levelSurfaceCruise) {
                    double dy = Mth.clamp((maxCruiseY - start.y) * 0.45, -0.22, 0.22);
                    Vec3 flat = new Vec3(vel.x, 0.0, vel.z);
                    double flatLen = flat.length();
                    if (flatLen > 1.0E-6) {
                        double horizSpeed = Math.sqrt(Math.max(0.04, waterSpeed * waterSpeed - dy * dy));
                        vel = new Vec3(flat.x / flatLen * horizSpeed, dy, flat.z / flatLen * horizSpeed);
                        stepMove = vel;
                    }
                } else if (start.y + vel.y >= maxCruiseY && vel.y >= 0.0) {
                    // 潜艇水下斜向上直航触及水面：转为水面下 0.45 格水平直航，绝不飞出水面。
                    levelSurfaceCruise = true;
                    Vec3 flat = new Vec3(vel.x, 0.0, vel.z);
                    double flatLen = flat.length();
                    if (flatLen > 1.0E-6) {
                        vel = new Vec3(flat.x / flatLen * waterSpeed, Mth.clamp(maxCruiseY - start.y, -0.2, 0.0),
                                flat.z / flatLen * waterSpeed);
                        stepMove = vel;
                    }
                }
            } else if (start.y + vel.y > maxCruiseY && vel.y > 0.0) {
                double clampedVy = Math.min(0.0, maxCruiseY - start.y);
                if (homingDisabled) {
                    Vec3 flat = new Vec3(vel.x, 0.0, vel.z);
                    double flatLen = flat.length();
                    if (flatLen > 1.0E-6) {
                        double horizSpeed = Math.sqrt(Math.max(0.04, waterSpeed * waterSpeed - clampedVy * clampedVy));
                        vel = new Vec3(flat.x / flatLen * horizSpeed, clampedVy, flat.z / flatLen * horizSpeed);
                        stepMove = vel;
                    }
                } else {
                    // 导引态不篡改速度矢量俯仰角（杜绝绕过 5°/tick 与 120° 预算），仅截短本 tick 向上位移使其绝不越过 maxCruiseY。
                    stepMove = new Vec3(vel.x, Math.max(0.0, maxCruiseY - start.y), vel.z);
                }
            }
        }
        setDeltaMovement(vel);

        Vec3 next = start.add(stepMove);
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, start, next, 0.25)) {
            discard();
            return;
        }

        // 先检测本步内实体直击（统一以碰撞点累计航程 >= 8.0 格解保且目标须在水中）与海底/水下山丘实心碰撞。
        HitResult hit = traceTorpedoImpact(serverLevel, start, stepMove);
        Vec3 impactEnd = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation();
        // 同 tick 离水防线：若鱼雷在撞击点之前已脱离水体进入干空（非紧贴水侧岸壁），剩余段转入空抛/哑弹逻辑，绝不按水下弹炸陆地或干地生物。
        Vec3 waterExit = findDryAirPointBefore(serverLevel, start, impactEnd, hit.getType() == HitResult.Type.BLOCK ? 0.08 : 0.0);
        if (waterExit != null) {
            traveledDistance += start.distanceTo(waterExit);
            setPos(waterExit.x, waterExit.y, waterExit.z);
            entityData.set(DATA_IN_WATER_CRUISE, false);
            HitResult drySolid = serverLevel.clip(new ClipContext(
                    waterExit, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (drySolid.getType() != HitResult.Type.MISS) {
                triggerLandDud(serverLevel, drySolid.getLocation());
                return;
            }
            traveledDistance += waterExit.distanceTo(next);
            setPos(next.x, next.y, next.z);
            setDeltaMovement(vel.x, vel.y - airGravity, vel.z);
            updateRotation();
            return;
        }

        if (hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult ehr) {
            if (!net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
                detonateUnderwater(serverLevel, ehr.getLocation(), ehr.getEntity());
                return;
            }
        } else if (hit.getType() == HitResult.Type.BLOCK) {
            if (!net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
                detonateUnderwater(serverLevel, hit.getLocation(), null);
                return;
            }
        }

        setPos(next.x, next.y, next.z);
        traveledDistance += stepMove.length();
        remainingWaterTicks--;
        updateRotation();

        // 解除 8 格保险距离后校验 0.9 格水下近炸引信（严防隔墙与误伤友军/未锁标靶），仅在水域内生效。
        if (traveledDistance >= TorpedoBallisticsMath.ARMING_DISTANCE
                && NavalCombatDamage.isWaterAt(serverLevel, next)) {
            Entity proxTarget = findProximityFuseTarget(serverLevel, next);
            if (proxTarget != null) {
                detonateUnderwater(serverLevel, next, proxTarget);
                return;
            }
        }

        if (tickCount % 2 == 0) {
            serverLevel.sendParticles(ParticleTypes.BUBBLE, next.x, next.y + 0.05, next.z, 2, 0.06, 0.06, 0.06, 0.02);
        }
        if (remainingWaterTicks <= 0) {
            discard();
        }
    }

    // 沿单 tick 扫掠线段查找是否在到达撞击点前已离开水体进入干空（blockStopMargin 保留从水侧直接撞岸壁的水下引爆）。
    private static @Nullable Vec3 findDryAirPointBefore(ServerLevel level, Vec3 start, Vec3 end, double blockStopMargin) {
        double total = start.distanceTo(end);
        double checkDist = total - blockStopMargin;
        if (checkDist <= 0.05) return null;
        int steps = Math.max(4, Mth.ceil(checkDist / 0.12));
        for (int i = 1; i <= steps; i++) {
            double t = (checkDist * i) / (steps * total);
            Vec3 sample = start.lerp(end, t);
            if (!NavalCombatDamage.isWaterAt(level, sample)) {
                BlockPos bp = BlockPos.containing(sample);
                if (!level.getBlockState(bp).blocksMotion()) {
                    return sample;
                }
            }
        }
        return null;
    }

    // 鱼雷扫掠碰撞：实心地形随时裁定；实体直击仅在真实交点累计航程 >= 8.0 格且目标处于水中/水线接触时生效。
    private HitResult traceTorpedoImpact(ServerLevel level, Vec3 start, Vec3 motion) {
        HitResult block = level.clip(new ClipContext(
                start, start.add(motion), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = block.getLocation();
        HitResult first = block;
        double nearest = start.distanceToSqr(end);
        for (Entity target : level.getEntities(this, getBoundingBox().expandTowards(motion).inflate(1.0), this::canHitEntity)) {
            if (target instanceof LivingEntity living && !isTargetInOrOnWater(level, living)) continue;
            AABB hitbox = target.getBoundingBox();
            Vec3 point = hitbox.contains(start) ? start : hitbox.clip(start, end).orElse(null);
            if (point == null) continue;
            double segDist = start.distanceTo(point);
            if (traveledDistance + segDist < TorpedoBallisticsMath.ARMING_DISTANCE) continue;
            double distSqr = segDist * segDist;
            if (distSqr < nearest) {
                first = new EntityHitResult(target, point);
                nearest = distSqr;
            }
        }
        return first;
    }

    private void updateGuidedSteering(ServerLevel serverLevel, Vec3 pos, double maxCruiseY) {
        LivingEntity target;
        if (lockedTargetUuid != null) {
            target = resolveCurrentGuidedTarget(serverLevel, pos);
            // 有锁目标在丢靶（homingDisabled）或短暂遮挡宽限期间，本 tick 绝不得偷换到自动搜捕目标。
            if (target == null) return;
        } else {
            if (!allowUnlockedAcquire
                    || traveledDistance < TorpedoBallisticsMath.ARMING_DISTANCE
                    || tickCount % AUTO_SEARCH_INTERVAL_TICKS != 0) {
                return;
            }
            target = acquireUnlockedTarget(serverLevel, pos);
            if (target == null) return;
            lockedTargetUuid = target.getUUID();
            lockedWasExplicit = false;
            lostTargetLosTicks = 0;
        }

        // 先将期望追踪点投影至当前可航行水层（<= maxCruiseY），再由 steerTowards 严格按 <= 5°/tick 与剩余转向预算执行，绝不额外越界压仰角或误耗预算。
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double clampedTargetY = Double.isFinite(maxCruiseY) ? Math.min(targetCenter.y, maxCruiseY) : targetCenter.y;
        Vec3 desired = new Vec3(targetCenter.x - pos.x, clampedTargetY - pos.y, targetCenter.z - pos.z);
        if (Double.isFinite(maxCruiseY) && pos.y >= maxCruiseY - 0.05 && desired.y > 0.0) {
            desired = new Vec3(desired.x, 0.0, desired.z);
        }
        if (desired.lengthSqr() < 1.0E-7) return;

        Vec3 cur = getDeltaMovement();
        if (cur.lengthSqr() < 1.0E-7) return;
        Vec3 curNorm = cur.normalize();
        TorpedoBallisticsMath.TurnStep step = TorpedoBallisticsMath.steerTowards(
                curNorm.x, curNorm.y, curNorm.z, desired.x, desired.y, desired.z,
                TorpedoBallisticsMath.MAX_TURN_RATE_DEG_PER_TICK, remainingTurnBudgetDeg);

        remainingTurnBudgetDeg = Math.max(0.0, remainingTurnBudgetDeg - step.turnedDeg());
        setDeltaMovement(step.nextX() * waterSpeed, step.nextY() * waterSpeed, step.nextZ() * waterSpeed);
        if (remainingTurnBudgetDeg <= 1.0E-4) {
            remainingTurnBudgetDeg = 0.0;
            homingDisabled = true;
            lockedTargetUuid = null;
        }
    }

    private @Nullable LivingEntity resolveCurrentGuidedTarget(ServerLevel serverLevel, Vec3 pos) {
        if (lockedTargetUuid == null) return null;
        Entity e = serverLevel.getEntity(lockedTargetUuid);
        if (!(e instanceof LivingEntity living) || !living.isAlive() || living.level() != serverLevel
                || !isTargetInOrOnWater(serverLevel, living)
                || !NavalCombatDamage.isEligibleTorpedoTarget(living, getOwner(), authorizedDummyUuid, authorizedDummyUuid != null, hostile, weaponsFree)) {
            lockedTargetUuid = null;
            homingDisabled = true;
            return null;
        }
        Vec3 center = living.getBoundingBox().getCenter();
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, pos, center, 0.25)
                || !hasClearSolidLine(serverLevel, pos, center)) {
            lostTargetLosTicks++;
            if (lostTargetLosTicks > LOST_LOS_GRACE_TICKS) {
                lockedTargetUuid = null;
                homingDisabled = true;
            }
            return null;
        }
        lostTargetLosTicks = 0;
        return living;
    }

    private @Nullable LivingEntity acquireUnlockedTarget(ServerLevel serverLevel, Vec3 pos) {
        double range = TorpedoBallisticsMath.GUIDED_SEARCH_RANGE;
        AABB search = new AABB(pos.x - range, pos.y - range * 0.5, pos.z - range,
                pos.x + range, pos.y + range * 0.5, pos.z + range);
        Vec3 dir = getDeltaMovement();
        List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(LivingEntity.class, search,
                e -> isEligibleAutoHomingTarget(serverLevel, e));
        LivingEntity best = null;
        double bestDistSqr = range * range;
        for (LivingEntity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            Vec3 to = center.subtract(pos);
            double d2 = to.lengthSqr();
            if (d2 > bestDistSqr || d2 < 1.0) continue;
            if (!TorpedoBallisticsMath.isWithinForwardCone(dir.x, dir.z, to.x, to.z,
                    TorpedoBallisticsMath.GUIDED_SEARCH_HALF_ANGLE_DEG)) {
                continue;
            }
            if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, pos, center, 0.25)) continue;
            if (!hasClearSolidLine(serverLevel, pos, center)) continue;
            best = cand;
            bestDistSqr = d2;
        }
        return best;
    }

    private boolean isEligibleAutoHomingTarget(ServerLevel serverLevel, LivingEntity entity) {
        if (!NavalCombatDamage.isEligibleTorpedoTarget(entity, getOwner(), null, false, hostile, false)) return false;
        return isTargetInOrOnWater(serverLevel, entity);
    }

    private @Nullable Entity findProximityFuseTarget(ServerLevel serverLevel, Vec3 pos) {
        double r = TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS;
        AABB search = new AABB(pos.x - r - 1.5, pos.y - r - 1.5, pos.z - r - 1.5,
                pos.x + r + 1.5, pos.y + r + 1.5, pos.z + r + 1.5);
        List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(LivingEntity.class, search,
                e -> isEligibleProximityTarget(serverLevel, e));
        LivingEntity best = null;
        double bestDist = r;
        for (LivingEntity cand : candidates) {
            double dist = NavalCombatDamage.distanceToHitbox(cand, pos);
            if (dist > bestDist) continue;
            Vec3 center = cand.getBoundingBox().getCenter();
            if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, pos, center, 0.25)) continue;
            if (!hasClearSolidLine(serverLevel, pos, center)) continue;
            best = cand;
            bestDist = dist;
        }
        return best;
    }

    private boolean isEligibleProximityTarget(ServerLevel serverLevel, LivingEntity entity) {
        if (!NavalCombatDamage.isEligibleTorpedoTarget(entity, getOwner(), authorizedDummyUuid, authorizedDummyUuid != null, hostile, weaponsFree)) {
            return false;
        }
        return isTargetInOrOnWater(serverLevel, entity);
    }

    private boolean isTargetInOrOnWater(ServerLevel level, LivingEntity entity) {
        if (entity.isInWater()) return true;
        return NavalCombatDamage.isWaterAt(level, entity.position().add(0.0, 0.25, 0.0))
                || NavalCombatDamage.isWaterAt(level, entity.position().add(0.0, -0.35, 0.0));
    }

    private boolean hasClearSolidLine(ServerLevel level, Vec3 from, Vec3 to) {
        HitResult clip = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return clip.getType() == HitResult.Type.MISS;
    }

    private void detonateUnderwater(ServerLevel serverLevel, Vec3 center, @Nullable Entity directTarget) {
        if (detonated) return;
        detonated = true;
        Entity owner = getOwner();
        if (directTarget != null) {
            NavalCombatDamage.hurtWithTorpedoDirect(serverLevel, this, owner, directTarget, baseDamage, hostile);
        }
        NavalCombatDamage.applyTorpedoSplash(serverLevel, this, owner, center,
                TorpedoBallisticsMath.WATER_SPLASH_RADIUS, baseDamage, directTarget,
                e -> NavalCombatDamage.isEligibleTorpedoTarget(e, owner, authorizedDummyUuid, authorizedDummyUuid != null, hostile, weaponsFree),
                hostile);
        if (directTarget == null && !hostile) {
            // 水下撞击海底/水下山丘时按炮弹同一破块配置执行水下地形破坏（默认关闭，深海敌雷硬编码永不破块）。
            NavalCombatDamage.triggerOptionalUnderwaterTerrainExplosion(serverLevel, this, owner, center,
                    TorpedoBallisticsMath.WATER_SPLASH_RADIUS);
        }
        serverLevel.sendParticles(ParticleTypes.SPLASH, center.x, center.y + 0.6, center.z, 40, 0.9, 1.8, 0.9, 0.35);
        serverLevel.sendParticles(ParticleTypes.BUBBLE_POP, center.x, center.y, center.z, 28, 1.1, 0.8, 1.1, 0.10);
        serverLevel.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.3, center.z, 2, 0.3, 0.3, 0.3, 0.0);
        serverLevel.playSound(null, center.x, center.y, center.z,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.35F, 0.62F);
        serverLevel.playSound(null, center.x, center.y, center.z,
                SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 1.25F, 0.72F);
        discard();
    }

    // 向上扫描当前水柱水面高度（最多扫描 16 格，绝不触碰未加载区块）。
    private static double findWaterSurfaceY(ServerLevel level, Vec3 pos) {
        int bx = Mth.floor(pos.x);
        int by = Mth.floor(pos.y);
        int bz = Mth.floor(pos.z);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return Double.NaN;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 16; dy++) {
            int y = by + dy;
            cursor.set(bx, y, bz);
            FluidState fluid = level.getFluidState(cursor);
            if (!fluid.is(FluidTags.WATER)) {
                if (dy == 0) {
                    cursor.set(bx, y - 1, bz);
                    FluidState belowFluid = level.getFluidState(cursor);
                    if (belowFluid.is(FluidTags.WATER)) {
                        return (y - 1) + belowFluid.getHeight(level, cursor);
                    }
                    return Double.NaN;
                }
                cursor.set(bx, y - 1, bz);
                FluidState topFluid = level.getFluidState(cursor);
                return (y - 1) + topFluid.getHeight(level, cursor);
            }
            cursor.set(bx, y + 1, bz);
            if (!level.getFluidState(cursor).is(FluidTags.WATER)) {
                cursor.set(bx, y, bz);
                return y + fluid.getHeight(level, cursor);
            }
        }
        return Double.NaN;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("TorpedoType", (byte) torpedoType.ordinal());
        tag.putFloat("BaseDamage", baseDamage);
        tag.putFloat("WaterSpeed", waterSpeed);
        tag.putFloat("AirGravity", airGravity);
        tag.putInt("RemainingWaterTicks", remainingWaterTicks);
        tag.putInt("AirTicks", airTicks);
        tag.putBoolean("EnteredWater", enteredWater);
        tag.putBoolean("LaunchedUnderwater", launchedUnderwater);
        tag.putBoolean("LevelSurfaceCruise", levelSurfaceCruise);
        tag.putBoolean("AllowUnlockedAcquire", allowUnlockedAcquire);
        tag.putBoolean("HomingDisabled", homingDisabled);
        tag.putDouble("TraveledDistance", traveledDistance);
        tag.putDouble("RemainingTurnBudgetDeg", remainingTurnBudgetDeg);
        tag.putInt("LostTargetLosTicks", lostTargetLosTicks);
        if (lockedTargetUuid != null) {
            tag.putUUID("LockedTargetUuid", lockedTargetUuid);
        }
        if (authorizedDummyUuid != null) {
            tag.putUUID("AuthorizedDummyUuid", authorizedDummyUuid);
        }
        tag.putBoolean("LockedWasExplicit", lockedWasExplicit);
        tag.putBoolean("Detonated", detonated);
        tag.putBoolean("Hostile", hostile);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        torpedoType = TorpedoType.fromOrdinal(tag.getByte("TorpedoType"));
        if (tag.contains("BaseDamage")) baseDamage = Math.max(0.0F, tag.getFloat("BaseDamage"));
        if (tag.contains("WaterSpeed")) waterSpeed = Math.max(0.1F, tag.getFloat("WaterSpeed"));
        if (tag.contains("AirGravity")) airGravity = Math.max(0.005F, tag.getFloat("AirGravity"));
        if (tag.contains("RemainingWaterTicks")) remainingWaterTicks = Math.max(0, tag.getInt("RemainingWaterTicks"));
        airTicks = Math.max(0, tag.getInt("AirTicks"));
        enteredWater = tag.getBoolean("EnteredWater");
        launchedUnderwater = tag.getBoolean("LaunchedUnderwater");
        levelSurfaceCruise = tag.getBoolean("LevelSurfaceCruise");
        allowUnlockedAcquire = tag.getBoolean("AllowUnlockedAcquire");
        homingDisabled = tag.getBoolean("HomingDisabled");
        traveledDistance = Math.max(0.0, tag.getDouble("TraveledDistance"));
        remainingTurnBudgetDeg = tag.contains("RemainingTurnBudgetDeg")
                ? Math.clamp(tag.getDouble("RemainingTurnBudgetDeg"), 0.0, TorpedoBallisticsMath.MAX_CUMULATIVE_TURN_DEG)
                : TorpedoBallisticsMath.MAX_CUMULATIVE_TURN_DEG;
        lostTargetLosTicks = Math.max(0, tag.getInt("LostTargetLosTicks"));
        lockedTargetUuid = tag.hasUUID("LockedTargetUuid") ? tag.getUUID("LockedTargetUuid") : null;
        authorizedDummyUuid = tag.hasUUID("AuthorizedDummyUuid") ? tag.getUUID("AuthorizedDummyUuid") : null;
        lockedWasExplicit = tag.getBoolean("LockedWasExplicit");
        detonated = tag.getBoolean("Detonated");
        hostile = tag.getBoolean("Hostile");
        entityData.set(DATA_GUIDED, torpedoType.isGuided());
        entityData.set(DATA_IN_WATER_CRUISE, enteredWater);
    }
}
