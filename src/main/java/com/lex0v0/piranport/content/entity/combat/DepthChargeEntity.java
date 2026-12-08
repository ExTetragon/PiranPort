package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

// 深水炸弹抛射体：中近程抛物线，陆地触碰以较低伤害即爆；入水后减速下沉，支持 1.8 格水下近炸、锁定目标定深起爆与默认水下 6 格/触底高额反潜起爆。
public final class DepthChargeEntity extends AbstractNavalProjectile {
    private static final EntityDataAccessor<Boolean> DATA_SUBMERGED =
            SynchedEntityData.defineId(DepthChargeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int MAX_AIR_LIFETIME_TICKS = 100;
    private static final int MAX_UNDERWATER_SINK_TICKS = 64;
    private static final float DEFAULT_GRAVITY = 0.050F;
    private static final Vec3 HOSTILE_FALLBACK_DIR = new Vec3(0.0, 0.25, 1.0).normalize();
    public static final double UNDERWATER_SINK_SPEED = 0.28;
    public static final double UNDERWATER_PROXIMITY_RADIUS = 1.8;
    public static final double DEFAULT_FUSE_DEPTH = 6.0;

    private float landDamage = 10.0F;
    private float underwaterDamage = 28.0F;
    private float landRadius = 2.2F;
    private float underwaterRadius = 4.0F;
    private float gravity = DEFAULT_GRAVITY;
    private boolean submerged;
    private int submergedTicks;
    private double entrySurfaceY = Double.NaN;
    private double targetFuseY = Double.NaN;

    public DepthChargeEntity(EntityType<? extends DepthChargeEntity> type, Level level) {
        super(type, level);
    }

    public static DepthChargeEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                           WeaponCombatSpec spec) {
        return create(level, shooter, muzzlePos, launchDir, spec, Double.NaN);
    }

    public static DepthChargeEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                           WeaponCombatSpec spec, double targetFuseY) {
        DepthChargeEntity charge = new DepthChargeEntity(ModEntityTypes.DEPTH_CHARGE.get(), level);
        charge.initLaunch(shooter, muzzlePos, launchDir, HOSTILE_FALLBACK_DIR, spec.muzzleSpeed(), false);
        charge.landDamage = spec.baseDamage();
        charge.underwaterDamage = spec.underwaterDamage();
        charge.landRadius = spec.heSplashRadius();
        charge.underwaterRadius = spec.underwaterSplashRadius();
        charge.gravity = spec.gravity();
        charge.targetFuseY = Double.isFinite(targetFuseY) ? targetFuseY : Double.NaN;
        charge.initPlayerWeaponsFree(shooter, true);
        charge.updateRotation();
        return charge;
    }

    // 深海反潜舰专用敌方深水炸弹工厂：支持抛投初速、目标定深起爆、四级友伤策略与对称地形破坏配置。
    public static DepthChargeEntity createHostile(Level level, @Nullable LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                  float landDamage, float underwaterDamage,
                                                  float landRadius, float underwaterRadius,
                                                  double targetFuseY,
                                                  @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                  boolean allowTerrainDestruction) {
        return createHostile(level, shooter, muzzlePos, launchDir, 1.15F,
                landDamage, underwaterDamage, landRadius, underwaterRadius, targetFuseY, ffSpec, allowTerrainDestruction);
    }

    public static DepthChargeEntity createHostile(Level level, @Nullable LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                                  float launchSpeed, float landDamage, float underwaterDamage,
                                                  float landRadius, float underwaterRadius, double targetFuseY,
                                                  @Nullable AbyssalFriendlyFireSpec ffSpec, boolean allowTerrainDestruction) {
        DepthChargeEntity charge = new DepthChargeEntity(ModEntityTypes.DEPTH_CHARGE.get(), level);
        charge.initLaunch(shooter, muzzlePos, launchDir, HOSTILE_FALLBACK_DIR, Math.clamp(launchSpeed, 0.45F, 1.50F), true);
        charge.landDamage = Math.max(0.0F, landDamage);
        charge.underwaterDamage = Math.max(0.0F, underwaterDamage);
        charge.landRadius = Math.max(0.8F, landRadius);
        charge.underwaterRadius = Math.max(1.5F, underwaterRadius);
        charge.gravity = DEFAULT_GRAVITY;
        charge.targetFuseY = Double.isFinite(targetFuseY) ? targetFuseY : Double.NaN;
        charge.allowTerrainDestruction = allowTerrainDestruction;
        charge.initFriendlyFire(shooter, ffSpec);
        charge.updateRotation();
        return charge;
    }

    public boolean isSubmergedSinking() { return submerged; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SUBMERGED, false);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return canHitStandardEntity(target);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 vel = getDeltaMovement();
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
            if (entityData.get(DATA_SUBMERGED)) {
                setDeltaMovement(vel.x * 0.65, -UNDERWATER_SINK_SPEED, vel.z * 0.65);
                level().addParticle(ParticleTypes.BUBBLE, getX(), getY() + 0.08, getZ(), 0.0, 0.06, 0.0);
                if (tickCount % 2 == 0) {
                    level().addParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 0.12, getZ(), 0.0, 0.1, 0.0);
                }
            } else {
                setDeltaMovement(vel.x, vel.y - gravity, vel.z);
                if (tickCount % 2 == 0) {
                    level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
                }
            }
            updateRotation();
            return;
        }
        if (detonated || !(level() instanceof ServerLevel sl)) {
            discard();
            return;
        }
        if (!submerged) tickAirPhase(sl); else tickUnderwaterSink(sl);
    }

    private void tickAirPhase(ServerLevel sl) {
        if (tickCount > MAX_AIR_LIFETIME_TICKS) {
            discard();
            return;
        }
        Vec3 start = position(), vel = getDeltaMovement(), next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            discard();
            return;
        }
        if (NavalCombatDamage.isWaterAt(sl, start)) {
            enterWater(sl, start, vel);
            return;
        }

        HitResult hit = NavalCombatDamage.traceImpact(this, this::canHitEntity);
        var water = sl.clip(new ClipContext(start, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        if (water.getType() == HitResult.Type.BLOCK
                && sl.getFluidState(water.getBlockPos()).is(FluidTags.WATER)
                && (hit.getType() == HitResult.Type.MISS
                || start.distanceToSqr(water.getLocation()) <= start.distanceToSqr(hit.getLocation()))) {
            enterWater(sl, water.getLocation(), vel);
            return;
        }
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            if (NavalCombatDamage.isWaterAt(sl, hit.getLocation())) {
                detonate(hit.getLocation(), true);
            } else {
                triggerLandDud(sl, hit.getLocation());
            }
            return;
        }
        setPos(next.x, next.y, next.z);
        setDeltaMovement(vel.x, vel.y - gravity, vel.z);
        updateRotation();
    }

    private void enterWater(ServerLevel sl, Vec3 entryPoint, Vec3 incomingVel) {
        submerged = true;
        entityData.set(DATA_SUBMERGED, true);
        entrySurfaceY = entryPoint.y;
        Vec3 submergedPos = entryPoint;
        Vec3 nudged = new Vec3(entryPoint.x, entryPoint.y - 0.12, entryPoint.z);
        BlockPos nudgedBlock = BlockPos.containing(nudged);
        if (NavalCombatDamage.isWaterAt(sl, nudged)
                && sl.getBlockState(nudgedBlock).getCollisionShape(sl, nudgedBlock).isEmpty()) {
            submergedPos = nudged;
        }
        setPos(submergedPos.x, submergedPos.y, submergedPos.z);
        setDeltaMovement(incomingVel.x * 0.25, -UNDERWATER_SINK_SPEED, incomingVel.z * 0.25);
        updateRotation();
        emitWaterEntrySplash(sl, entryPoint, isHostile(), 0.75F, 0.95F);
        if (hasUnderwaterProximityTarget(sl, submergedPos, submergedPos)) {
            detonate(submergedPos, true);
        }
    }

    private void tickUnderwaterSink(ServerLevel sl) {
        submergedTicks++;
        Vec3 start = position();
        Vec3 vel = new Vec3(getDeltaMovement().x * 0.65, -UNDERWATER_SINK_SPEED, getDeltaMovement().z * 0.65);
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            discard();
            return;
        }
        HitResult solidHit = sl.clip(new ClipContext(start, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (solidHit.getType() != HitResult.Type.MISS) {
            detonate(solidHit.getLocation(), true);
            return;
        }
        if (hasUnderwaterProximityTarget(sl, start, next)) {
            detonate(start.lerp(next, 0.5), true);
            return;
        }
        if (Double.isFinite(targetFuseY) && next.y <= targetFuseY) {
            detonate(new Vec3(next.x, Math.max(next.y, targetFuseY), next.z), true);
            return;
        }
        if ((!Double.isFinite(targetFuseY) && Double.isFinite(entrySurfaceY)
                && entrySurfaceY - next.y >= DEFAULT_FUSE_DEPTH) || submergedTicks >= MAX_UNDERWATER_SINK_TICKS) {
            detonate(next, true);
            return;
        }
        setPos(next.x, next.y, next.z);
        setDeltaMovement(vel);
        updateRotation();
    }

    private boolean hasUnderwaterProximityTarget(ServerLevel level, Vec3 start, Vec3 end) {
        AABB search = new AABB(start, end).inflate(UNDERWATER_PROXIMITY_RADIUS + 1.0);
        double maxDistSqr = UNDERWATER_PROXIMITY_RADIUS * UNDERWATER_PROXIMITY_RADIUS;
        for (LivingEntity cand : level.getEntitiesOfClass(LivingEntity.class, search,
                e -> e.isAlive() && canHitEntity(e) && (e.isInWater() || e.isUnderWater()))) {
            Vec3 center = cand.getBoundingBox().getCenter();
            Vec3 closest = closestPointOnSegment(start, end, center);
            if (closest.distanceToSqr(center) > maxDistSqr && !cand.getBoundingBox().contains(closest)) continue;
            HitResult wall = level.clip(new ClipContext(closest, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (wall.getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    private void triggerLandDud(ServerLevel sl, Vec3 impact) {
        if (!claimDetonation()) return;
        emitLandDud(sl, impact, isHostile());
        discard();
    }

    private void detonate(Vec3 center, boolean underwater) {
        if (!underwater) {
            if (level() instanceof ServerLevel sl) {
                triggerLandDud(sl, center);
            } else {
                discard();
            }
            return;
        }
        if (!claimDetonation()) return;
        float radius = underwaterRadius;
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), center, radius, landDamage,
                ModDamageTypes.DEPTH_CHARGE, false, 1.0F, true, underwaterDamage, e -> true, null, isHostile(), weaponsFree);
        if (allowTerrainDestruction) {
            NavalCombatDamage.triggerOptionalTerrainExplosion(level(), this, getOwner(), center, radius, true);
        }
        if (level() instanceof ServerLevel sl) {
            emitUnderwaterBurst(sl, center, 0.5, 36, 0.8, 1.6, 24, 1.2, 0.08, 0.4,
                    1.0F, 0.92F, 1.25F, 1.0F, ModSounds.DEPTH_CHARGE_BLAST.get(), isHostile());
        }
        discard();
    }
}
