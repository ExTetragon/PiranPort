package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

// 舰载鱼雷实体：支持空抛入水与陆地哑弹、直航三维俯仰遇水面转 0.45 格平航、双轨声自导（5°/t + 120° 上限）与 0.9 格水下近炸。
public final class NavalTorpedoEntity extends AbstractNavalProjectile {
    private static final int LOST_LOS_GRACE_TICKS = 10;
    private static final int AUTO_SEARCH_INTERVAL_TICKS = 2;
    private static final Vec3 FALLBACK_DIR = new Vec3(0.0, 0.0, 1.0);
    private static final Vec3 AIR_DROP_FALLBACK_DIR = new Vec3(0.0, -0.35, 1.0).normalize();

    private static final EntityDataAccessor<Boolean> DATA_GUIDED =
            SynchedEntityData.defineId(NavalTorpedoEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IN_WATER_CRUISE =
            SynchedEntityData.defineId(NavalTorpedoEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> DATA_AIR_DROP =
            SynchedEntityData.defineId(NavalTorpedoEntity.class, EntityDataSerializers.BOOLEAN);

    private TorpedoType torpedoType = TorpedoType.STRAIGHT;
    private float baseDamage = 28.0F;
    private float armorIgnore = TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
    private float armorReferenceScale = 1.0F;
    private double floodingDurationMultiplier = 1.0;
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

    public NavalTorpedoEntity(EntityType<? extends NavalTorpedoEntity> type, Level level) {
        super(type, level);
    }

    public void applyAmbushBonus() {
        float dmgMult = (float) Math.clamp(CoreTacticRuntime.tacticEffect(
                CoreTacticMath.TORPEDO_AMBUSH, "damage_mult", CoreTacticMath.TORPEDO_AMBUSH_DAMAGE_MULT), 0.5, 3.0);
        double floodMult = Math.clamp(CoreTacticRuntime.tacticEffect(
                CoreTacticMath.TORPEDO_AMBUSH, "flooding_mult", CoreTacticMath.TORPEDO_AMBUSH_FLOODING_MULT), 0.5, 3.0);
        this.baseDamage *= dmgMult;
        this.floodingDurationMultiplier *= floodMult;
    }

    public float baseDamage() { return baseDamage; }
    public float armorIgnore() { return armorIgnore; }
    public float armorReferenceScale() { return armorReferenceScale; }
    public double floodingDurationMultiplier() { return floodingDurationMultiplier; }
    public boolean isGuidedVisual() { return entityData.get(DATA_GUIDED); }
    public boolean isInWaterCruiseVisual() { return entityData.get(DATA_IN_WATER_CRUISE); }
    public boolean isAirDropVisual() { return entityData.get(DATA_AIR_DROP); }

    // 舰射雷也会短暂腾空，只有从机腹释放到首次入水这一段用空投外形。
    void markAirDrop() {
        if (!enteredWater) entityData.set(DATA_AIR_DROP, true);
    }

    public boolean hasEnteredWater() { return enteredWater; }
    public double traveledDistance() { return traveledDistance; }
    public double remainingTurnBudgetDeg() { return remainingTurnBudgetDeg; }
    public boolean isHomingDisabled() { return homingDisabled; }
    public @Nullable UUID lockedTargetUuid() { return lockedTargetUuid; }

    private void initLaunchMotion(Level level, Vec3 pos, Vec3 launchDir, Vec3 fallbackDir, float minAirSpeed) {
        boolean guided = torpedoType.isGuided();
        entityData.set(DATA_GUIDED, guided);
        Vec3 norm = normalizeOrDefault(launchDir, fallbackDir);
        boolean startsInWater = launchedUnderwater || NavalCombatDamage.isWaterAt(level, pos);
        this.enteredWater = startsInWater;
        this.levelSurfaceCruise = !launchedUnderwater;
        entityData.set(DATA_IN_WATER_CRUISE, startsInWater);
        if (startsInWater) {
            if (!launchedUnderwater && !guided) {
                Vec3 flat = new Vec3(norm.x, 0.0, norm.z);
                if (flat.lengthSqr() > 1.0E-7) norm = flat.normalize();
            }
            setDeltaMovement(norm.scale(waterSpeed));
        } else {
            setDeltaMovement(norm.scale(Math.max(minAirSpeed, waterSpeed * 1.15F)));
        }
        updateRotation();
    }

    public static NavalTorpedoEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                            WeaponCombatSpec spec, TorpedoType type,
                                            @Nullable UUID explicitLockTarget,
                                            boolean launchedUnderwater, boolean allowUnlockedAcquire) {
        NavalTorpedoEntity t = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        t.setOwner(shooter);
        t.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        t.torpedoType = type == null ? TorpedoType.STRAIGHT : type;
        t.baseDamage = spec.torpedoDamage(t.torpedoType);
        t.armorIgnore = spec.apArmorIgnore() > 0.0F ? spec.apArmorIgnore() : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
        t.armorReferenceScale = 1.0F;
        t.floodingDurationMultiplier = spec.floodingDurationMultiplier();
        t.waterSpeed = spec.torpedoWaterSpeed(t.torpedoType);
        t.airGravity = Math.max(0.01F, spec.gravity());
        t.remainingWaterTicks = spec.torpedoMaxWaterTicks(t.torpedoType);
        t.launchedUnderwater = launchedUnderwater;
        t.allowUnlockedAcquire = t.torpedoType.isGuided() && allowUnlockedAcquire;
        t.authorizedDummyUuid = explicitLockTarget;
        t.lockedTargetUuid = t.torpedoType.isGuided() ? explicitLockTarget : null;
        t.initPlayerWeaponsFree(shooter, true);
        t.initLaunchMotion(level, muzzlePos, launchDir, FALLBACK_DIR, 0.90F);
        return t;
    }

    // 鱼雷机空投直航雷工厂：支持注入实际穿甲与整轮参考倍率，且标记空投不触发潜艇破隐。
    public static NavalTorpedoEntity createAirDropped(Level level, LivingEntity shooter, Vec3 dropPos, Vec3 dropDir,
                                                      WeaponCombatSpec spec, float damage,
                                                      @Nullable UUID explicitLockTarget) {
        float ignore = spec != null && spec.apArmorIgnore() > 0.0F
                ? spec.apArmorIgnore() : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
        return createAirDropped(level, shooter, dropPos, dropDir, spec, damage, ignore, 1.0F, true, explicitLockTarget);
    }

    public static NavalTorpedoEntity createAirDropped(Level level, LivingEntity shooter, Vec3 dropPos, Vec3 dropDir,
                                                      @Nullable WeaponCombatSpec spec, float damage,
                                                      float armorIgnore, float armorReferenceScale,
                                                      boolean allowTerrainDestruction,
                                                      @Nullable UUID explicitLockTarget) {
        NavalTorpedoEntity t = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        t.setOwner(shooter);
        t.setPos(dropPos.x, dropPos.y, dropPos.z);
        t.torpedoType = TorpedoType.STRAIGHT;
        t.baseDamage = Math.max(1.0F, damage);
        t.armorIgnore = Float.isFinite(armorIgnore) ? Math.clamp(armorIgnore, 0.0F, 1.0F) : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
        t.armorReferenceScale = Float.isFinite(armorReferenceScale) && armorReferenceScale > 1.0F ? armorReferenceScale : 1.0F;
        t.allowTerrainDestruction = allowTerrainDestruction;
        if (spec != null) {
            t.remainingWaterTicks = spec.torpedoMaxWaterTicks(TorpedoType.STRAIGHT);
        }
        t.authorizedDummyUuid = explicitLockTarget;
        t.initLaunchMotion(level, dropPos, dropDir, AIR_DROP_FALLBACK_DIR, 0.95F);
        t.markAirDrop();
        return t;
    }

    public static NavalTorpedoEntity createHostile(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                   float damage, float waterSpeed, boolean launchedUnderwater,
                                                   boolean guided, @Nullable UUID targetUuid) {
        return createHostile(level, shooter, muzzlePos, launchDir, damage, waterSpeed, launchedUnderwater,
                guided, targetUuid, 95, 1.0, AbyssalFriendlyFireSpec.INHERIT, true);
    }

    public static NavalTorpedoEntity createHostile(Level level, @Nullable LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                   float damage, float waterSpeed, boolean launchedUnderwater,
                                                   boolean guided, @Nullable UUID targetUuid,
                                                   int maxWaterTicks, double floodingDurationMult,
                                                   @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                   boolean allowTerrainDestruction) {
        NavalTorpedoEntity t = new NavalTorpedoEntity(ModEntityTypes.NAVAL_TORPEDO.get(), level);
        if (shooter != null) t.setOwner(shooter);
        t.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        t.setHostile(true);
        t.torpedoType = guided ? TorpedoType.GUIDED : TorpedoType.STRAIGHT;
        t.baseDamage = Math.max(1.0F, damage);
        t.waterSpeed = Math.clamp(waterSpeed, 0.45F, 1.15F);
        t.airGravity = 0.040F;
        t.remainingWaterTicks = Math.clamp(maxWaterTicks, 20, 240);
        t.floodingDurationMultiplier = Double.isFinite(floodingDurationMult) && floodingDurationMult > 0.0
                ? floodingDurationMult : 1.0;
        t.launchedUnderwater = launchedUnderwater;
        t.allowUnlockedAcquire = guided;
        t.lockedTargetUuid = guided ? targetUuid : null;
        t.allowTerrainDestruction = allowTerrainDestruction;
        t.initFriendlyFire(shooter, ffSpec);
        t.initLaunchMotion(level, muzzlePos, launchDir, FALLBACK_DIR, 0.85F);
        return t;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_GUIDED, false);
        builder.define(DATA_IN_WATER_CRUISE, false);
        builder.define(DATA_AIR_DROP, false);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && isEligibleTarget(target, true);
    }

    private boolean isEligibleTarget(Entity target, boolean directHit) {
        return NavalCombatDamage.isEligibleTorpedoTarget(this, target, getOwner(),
                authorizedDummyUuid, authorizedDummyUuid != null, isHostile(), weaponsFree, directHit);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 vel = getDeltaMovement();
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
            if (!isInWaterCruiseVisual()) {
                setDeltaMovement(vel.x, vel.y - airGravity, vel.z);
            } else {
                boolean halve = com.lex0v0.piranport.content.campaign.SeaEnvironmentModifier
                        .shouldHalveTorpedoBubbles(level());
                if (!halve || tickCount % 2 == 0) {
                    level().addParticle(ParticleTypes.BUBBLE, getX(), getY() + 0.05, getZ(), 0.0, 0.04, 0.0);
                }
                if (tickCount % (halve ? 4 : 2) == 0) {
                    level().addParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 0.1, getZ(), 0.0, 0.08, 0.0);
                }
            }
            updateRotation();
            return;
        }
        if (detonated || !(level() instanceof ServerLevel sl)) {
            discard();
            return;
        }
        if (!enteredWater) tickAirDrop(sl); else tickUnderwaterCruise(sl);
    }

    // 空抛阶段：实心面与水体按真实扫掠交点距离裁定（含水实心块优先判实心哑弹）；未入水撞实心方块直接碎裂哑弹。
    private void tickAirDrop(ServerLevel sl) {
        if (++airTicks > TorpedoBallisticsMath.MAX_AIR_FLIGHT_TICKS) {
            discard();
            return;
        }
        Vec3 start = position(), vel = getDeltaMovement(), next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            discard();
            return;
        }
        if (isPointInOpenWater(sl, start)) {
            enterWaterAt(sl, start, vel, !enteredWater);
            return;
        }

        HitResult waterHit = sl.clip(new ClipContext(start, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        HitResult solidHit = sl.clip(new ClipContext(start, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitWater = waterHit.getType() == HitResult.Type.BLOCK && waterHit instanceof BlockHitResult bhr
                && (sl.getFluidState(bhr.getBlockPos()).is(FluidTags.WATER)
                || sl.getFluidState(BlockPos.containing(waterHit.getLocation())).is(FluidTags.WATER));

        boolean waterStrictlyBeforeSolid = hitWater && (solidHit.getType() == HitResult.Type.MISS
                || start.distanceToSqr(waterHit.getLocation()) + 1.0E-6 < start.distanceToSqr(solidHit.getLocation()));
        if (waterStrictlyBeforeSolid) {
            Vec3 entryDir = vel.lengthSqr() > 1.0E-7 ? vel.normalize() : new Vec3(0.0, -1.0, 0.0);
            Vec3 nudged = waterHit.getLocation().add(entryDir.scale(Math.min(0.08, waterHit.getLocation().distanceTo(next))));
            if (isPointInOpenWater(sl, nudged)) {
                traveledDistance += start.distanceTo(waterHit.getLocation());
                enterWaterAt(sl, nudged, vel, !enteredWater);
                return;
            }
        }
        if (solidHit.getType() != HitResult.Type.MISS) {
            triggerLandDud(sl, solidHit.getLocation());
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
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return true;
        Vec3 local = point.subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB box : shape.toAabbs()) {
            if (box.contains(local)) return false;
        }
        return true;
    }

    private void enterWaterAt(ServerLevel sl, Vec3 entryPoint, Vec3 incomingVel, boolean playSplash) {
        enteredWater = true;
        entityData.set(DATA_AIR_DROP, false);
        entityData.set(DATA_IN_WATER_CRUISE, true);
        setPos(entryPoint.x, entryPoint.y, entryPoint.z);
        Vec3 dir = incomingVel.lengthSqr() > 1.0E-7 ? incomingVel.normalize() : FALLBACK_DIR;
        if (!launchedUnderwater) {
            Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
            if (flat.lengthSqr() > 1.0E-7) dir = flat.normalize();
            double surfaceY = NavalCombatDamage.findWaterSurfaceY(sl, entryPoint, true);
            if (Double.isFinite(surfaceY)) {
                Vec3 leveled = new Vec3(entryPoint.x,
                        Math.min(entryPoint.y, surfaceY - TorpedoBallisticsMath.SURFACE_CRUISE_SUBMERSION), entryPoint.z);
                if (isPointInOpenWater(sl, leveled)) setPos(leveled.x, leveled.y, leveled.z);
            }
        }
        setDeltaMovement(dir.scale(waterSpeed));
        updateRotation();
        if (playSplash) emitWaterEntrySplash(sl, entryPoint, isHostile(), 0.75F, 1.0F);
    }

    private void triggerLandDud(ServerLevel sl, Vec3 impact) {
        if (!claimDetonation()) return;
        emitLandDud(sl, impact, isHostile());
        discard();
    }

    private Vec3 clampHorizontalCruise(Vec3 vel, double vy, boolean conserveTotalSpeed) {
        double flatLen = Math.hypot(vel.x, vel.z);
        if (flatLen <= 1.0E-6) return vel;
        double horizSpeed = conserveTotalSpeed ? Math.sqrt(Math.max(0.04, waterSpeed * waterSpeed - vy * vy)) : waterSpeed;
        return new Vec3(vel.x / flatLen * horizSpeed, vy, vel.z / flatLen * horizSpeed);
    }

    private void tickUnderwaterCruise(ServerLevel sl) {
        if (remainingWaterTicks <= 0) {
            discard();
            return;
        }
        Vec3 start = position();
        if (!NavalCombatDamage.isWaterAt(sl, start)) {
            entityData.set(DATA_IN_WATER_CRUISE, false);
            tickAirDrop(sl);
            return;
        }
        entityData.set(DATA_IN_WATER_CRUISE, true);

        double surfaceY = NavalCombatDamage.findWaterSurfaceY(sl, start, true);
        double maxCruiseY = Double.isFinite(surfaceY)
                ? surfaceY - TorpedoBallisticsMath.SURFACE_CRUISE_SUBMERSION : Double.POSITIVE_INFINITY;
        if (torpedoType.isGuided() && !homingDisabled) {
            updateGuidedSteering(sl, start, maxCruiseY);
        }

        Vec3 vel = getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-7) {
            discard();
            return;
        }
        Vec3 stepMove = vel;
        if (Double.isFinite(surfaceY)) {
            if (!torpedoType.isGuided()) {
                if (levelSurfaceCruise) {
                    vel = clampHorizontalCruise(vel, Mth.clamp((maxCruiseY - start.y) * 0.45, -0.22, 0.22), true);
                    stepMove = vel;
                } else if (start.y + vel.y >= maxCruiseY && vel.y >= 0.0) {
                    levelSurfaceCruise = true;
                    vel = clampHorizontalCruise(vel, Mth.clamp(maxCruiseY - start.y, -0.2, 0.0), false);
                    stepMove = vel;
                }
            } else if (start.y + vel.y > maxCruiseY && vel.y > 0.0) {
                if (homingDisabled) {
                    vel = clampHorizontalCruise(vel, Math.min(0.0, maxCruiseY - start.y), true);
                    stepMove = vel;
                } else {
                    // 导引态不篡改速度矢量俯仰角，仅截短本 tick 向上位移使其绝不越过 maxCruiseY。
                    stepMove = new Vec3(vel.x, Math.max(0.0, maxCruiseY - start.y), vel.z);
                }
            }
        }
        setDeltaMovement(vel);

        Vec3 next = start.add(stepMove);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            discard();
            return;
        }

        HitResult hit = traceTorpedoImpact(sl, start, stepMove);
        if (hit.getType() == HitResult.Type.MISS && !NavalCombatDamage.isWaterAt(sl, next)
                && !sl.getBlockState(BlockPos.containing(next)).blocksMotion()) {
            traveledDistance += stepMove.length();
            setPos(next.x, next.y, next.z);
            entityData.set(DATA_IN_WATER_CRUISE, false);
            setDeltaMovement(vel.x, vel.y - airGravity, vel.z);
            updateRotation();
            return;
        }
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            detonateUnderwater(sl, hit.getLocation(), hit instanceof EntityHitResult ehr ? ehr.getEntity() : null);
            return;
        }

        setPos(next.x, next.y, next.z);
        traveledDistance += stepMove.length();
        remainingWaterTicks--;
        updateRotation();

        if (traveledDistance >= TorpedoBallisticsMath.ARMING_DISTANCE && NavalCombatDamage.isWaterAt(sl, next)) {
            Entity proxTarget = findProximityFuseTarget(sl, next);
            if (proxTarget != null) {
                detonateUnderwater(sl, next, proxTarget);
                return;
            }
        }
        if (tickCount % 2 == 0) {
            sl.sendParticles(ParticleTypes.BUBBLE, next.x, next.y + 0.05, next.z, 2, 0.06, 0.06, 0.06, 0.02);
        }
        if (remainingWaterTicks <= 0) discard();
    }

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
            if (segDist * segDist < nearest) {
                first = new EntityHitResult(target, point);
                nearest = segDist * segDist;
            }
        }
        return first;
    }

    private void updateGuidedSteering(ServerLevel sl, Vec3 pos, double maxCruiseY) {
        LivingEntity target;
        if (lockedTargetUuid != null) {
            target = resolveCurrentGuidedTarget(sl, pos);
            if (target == null) return;
        } else {
            if (!allowUnlockedAcquire || traveledDistance < TorpedoBallisticsMath.ARMING_DISTANCE
                    || tickCount % AUTO_SEARCH_INTERVAL_TICKS != 0) return;
            target = acquireUnlockedTarget(sl, pos);
            if (target == null) return;
            lockedTargetUuid = target.getUUID();
            lostTargetLosTicks = 0;
        }

        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double clampedTargetY = Double.isFinite(maxCruiseY) ? Math.min(targetCenter.y, maxCruiseY) : targetCenter.y;
        Vec3 desired = new Vec3(targetCenter.x - pos.x, clampedTargetY - pos.y, targetCenter.z - pos.z);
        if (Double.isFinite(maxCruiseY) && pos.y >= maxCruiseY - 0.05 && desired.y > 0.0) {
            desired = new Vec3(desired.x, 0.0, desired.z);
        }
        Vec3 cur = getDeltaMovement();
        if (desired.lengthSqr() < 1.0E-7 || cur.lengthSqr() < 1.0E-7) return;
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

    private @Nullable LivingEntity resolveCurrentGuidedTarget(ServerLevel sl, Vec3 pos) {
        if (lockedTargetUuid == null) return null;
        Entity e = sl.getEntity(lockedTargetUuid);
        if (!(e instanceof LivingEntity living) || !living.isAlive() || living.level() != sl
                || !isTargetInOrOnWater(sl, living) || !isEligibleTarget(living, true)) {
            lockedTargetUuid = null;
            homingDisabled = true;
            return null;
        }
        Vec3 center = living.getBoundingBox().getCenter();
        if (!NavalCombatDamage.hasClearBlockLine(sl, this, pos, center)) {
            if (++lostTargetLosTicks > LOST_LOS_GRACE_TICKS) {
                lockedTargetUuid = null;
                homingDisabled = true;
            }
            return null;
        }
        lostTargetLosTicks = 0;
        return living;
    }

    private @Nullable LivingEntity acquireUnlockedTarget(ServerLevel sl, Vec3 pos) {
        double range = TorpedoBallisticsMath.GUIDED_SEARCH_RANGE;
        AABB search = AABB.ofSize(pos, range * 2.0, range, range * 2.0);
        Vec3 dir = getDeltaMovement();
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, search,
                e -> NavalCombatDamage.isEligibleTorpedoTarget(this, e, getOwner(), null, false, isHostile(), false, true)
                        && isTargetInOrOnWater(sl, e));
        LivingEntity best = null;
        double bestDistSqr = range * range;
        for (LivingEntity cand : candidates) {
            Vec3 center = cand.getBoundingBox().getCenter();
            Vec3 to = center.subtract(pos);
            double d2 = to.lengthSqr();
            if (d2 > bestDistSqr || d2 < 1.0) continue;
            if (!TorpedoBallisticsMath.isWithinForwardCone(dir.x, dir.z, to.x, to.z,
                    TorpedoBallisticsMath.GUIDED_SEARCH_HALF_ANGLE_DEG)) continue;
            if (!NavalCombatDamage.hasClearBlockLine(sl, this, pos, center)) continue;
            best = cand;
            bestDistSqr = d2;
        }
        return best;
    }

    private @Nullable Entity findProximityFuseTarget(ServerLevel sl, Vec3 pos) {
        double r = TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS;
        double half = r + 1.5;
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(pos, half * 2.0, half * 2.0, half * 2.0),
                e -> isEligibleTarget(e, true) && isTargetInOrOnWater(sl, e));
        LivingEntity best = null;
        double bestDist = r;
        for (LivingEntity cand : candidates) {
            double dist = NavalCombatDamage.distanceToHitbox(cand, pos);
            if (dist <= bestDist && NavalCombatDamage.hasClearBlockLine(sl, this, pos, cand.getBoundingBox().getCenter())) {
                best = cand;
                bestDist = dist;
            }
        }
        return best;
    }

    private static boolean isTargetInOrOnWater(ServerLevel level, LivingEntity entity) {
        return entity.isInWater()
                || NavalCombatDamage.isWaterAt(level, entity.position().add(0.0, 0.25, 0.0))
                || NavalCombatDamage.isWaterAt(level, entity.position().add(0.0, -0.35, 0.0));
    }

    private void detonateUnderwater(ServerLevel sl, Vec3 center, @Nullable Entity directTarget) {
        if (!claimDetonation()) return;
        Entity owner = getOwner();
        boolean hostile = isHostile();
        if (directTarget != null) {
            NavalCombatDamage.hurtWithTorpedoDirect(sl, this, owner, directTarget, baseDamage,
                    armorIgnore, armorReferenceScale, hostile, floodingDurationMultiplier);
        }
        NavalCombatDamage.applyTorpedoSplash(sl, this, owner, center,
                TorpedoBallisticsMath.WATER_SPLASH_RADIUS, baseDamage, directTarget,
                e -> isEligibleTarget(e, false), hostile);
        if (directTarget == null && allowTerrainDestruction) {
            NavalCombatDamage.triggerOptionalUnderwaterTerrainExplosion(sl, this, owner, center,
                    TorpedoBallisticsMath.WATER_SPLASH_RADIUS);
        }
        emitUnderwaterBurst(sl, center, 0.6, 40, 0.9, 1.8, 28, 1.1, 0.10, 0.3,
                1.0F, 0.90F, 1.35F, 1.0F, ModSounds.TORPEDO_HIT.get(), hostile);
        discard();
    }
}
