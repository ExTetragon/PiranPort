package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// 深水炸弹抛射体：中近程抛物线，陆地触碰以较低伤害即爆；入水后减速下沉，支持 1.8 格水下近炸、锁定目标定深起爆与默认水下 6 格/触底高额反潜起爆。
public final class DepthChargeEntity extends Projectile {
    private static final EntityDataAccessor<Boolean> DATA_SUBMERGED =
            SynchedEntityData.defineId(DepthChargeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int MAX_AIR_LIFETIME_TICKS = 100;
    private static final int MAX_UNDERWATER_SINK_TICKS = 64;
    private static final float DEFAULT_GRAVITY = 0.050F;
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
    private boolean detonated;
    private boolean weaponsFree;

    public void setWeaponsFree(boolean weaponsFree) {
        this.weaponsFree = weaponsFree;
    }

    public DepthChargeEntity(EntityType<? extends DepthChargeEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static DepthChargeEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                           WeaponCombatSpec spec) {
        return create(level, shooter, muzzlePos, launchDir, spec, Double.NaN);
    }

    public static DepthChargeEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                           WeaponCombatSpec spec, double targetFuseY) {
        DepthChargeEntity charge = new DepthChargeEntity(ModEntityTypes.DEPTH_CHARGE.get(), level);
        charge.setOwner(shooter);
        charge.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        charge.setDeltaMovement(launchDir.normalize().scale(spec.muzzleSpeed()));
        charge.landDamage = spec.baseDamage();
        charge.underwaterDamage = spec.underwaterDamage();
        charge.landRadius = spec.heSplashRadius();
        charge.underwaterRadius = spec.underwaterSplashRadius();
        charge.gravity = spec.gravity();
        charge.targetFuseY = Double.isFinite(targetFuseY) ? targetFuseY : Double.NaN;
        charge.weaponsFree = shooter instanceof net.minecraft.world.entity.player.Player p
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.isWeaponsFreeMode(p);
        charge.updateRotation();
        return charge;
    }

    public boolean isSubmergedSinking() {
        return submerged;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SUBMERGED, false);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target)
                && !NavalCombatDamage.isFriendlyOrImmune(target, getOwner())
                && !NavalFactionPolicy.isExemptFromProjectileOrProximity(target, getOwner(), false, weaponsFree);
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
        if (detonated || !(level() instanceof ServerLevel serverLevel)) {
            discard();
            return;
        }
        if (!submerged) {
            tickAirPhase(serverLevel);
        } else {
            tickUnderwaterSink(serverLevel);
        }
    }

    private void tickAirPhase(ServerLevel serverLevel) {
        if (tickCount > MAX_AIR_LIFETIME_TICKS) {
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
        if (NavalCombatDamage.isWaterAt(serverLevel, start)) {
            enterWater(serverLevel, start, vel);
            return;
        }

        HitResult hit = NavalCombatDamage.traceImpact(this, this::canHitEntity);
        var water = serverLevel.clip(new ClipContext(start, next,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        if (water.getType() == HitResult.Type.BLOCK
                && serverLevel.getFluidState(water.getBlockPos()).is(FluidTags.WATER)
                && (hit.getType() == HitResult.Type.MISS
                || start.distanceToSqr(water.getLocation()) <= start.distanceToSqr(hit.getLocation()))) {
            enterWater(serverLevel, water.getLocation(), vel);
            return;
        }
        if (hit.getType() != HitResult.Type.MISS
                && !net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
            detonate(hit.getLocation(), NavalCombatDamage.isWaterAt(serverLevel, hit.getLocation()));
            return;
        }
        setPos(next.x, next.y, next.z);
        setDeltaMovement(vel.x, vel.y - gravity, vel.z);
        updateRotation();
    }

    private void enterWater(ServerLevel serverLevel, Vec3 entryPoint, Vec3 incomingVel) {
        submerged = true;
        entityData.set(DATA_SUBMERGED, true);
        entrySurfaceY = entryPoint.y;
        Vec3 submergedPos = entryPoint;
        Vec3 nudged = new Vec3(entryPoint.x, entryPoint.y - 0.12, entryPoint.z);
        if (serverLevel.getChunkSource().getChunkNow(Mth.floor(nudged.x) >> 4, Mth.floor(nudged.z) >> 4) != null
                && NavalCombatDamage.isWaterAt(serverLevel, nudged)
                && serverLevel.getBlockState(BlockPos.containing(nudged)).getCollisionShape(serverLevel, BlockPos.containing(nudged)).isEmpty()) {
            submergedPos = nudged;
        }
        setPos(submergedPos.x, submergedPos.y, submergedPos.z);
        setDeltaMovement(incomingVel.x * 0.25, -UNDERWATER_SINK_SPEED, incomingVel.z * 0.25);
        updateRotation();

        serverLevel.sendParticles(ParticleTypes.SPLASH, entryPoint.x, entryPoint.y + 0.15, entryPoint.z,
                16, 0.35, 0.35, 0.35, 0.18);
        serverLevel.playSound(null, entryPoint.x, entryPoint.y, entryPoint.z,
                SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.9F, 0.85F);

        if (hasUnderwaterProximityTarget(serverLevel, submergedPos, submergedPos)) {
            detonate(submergedPos, true);
        }
    }

    private void tickUnderwaterSink(ServerLevel serverLevel) {
        submergedTicks++;
        Vec3 start = position();
        Vec3 vel = new Vec3(getDeltaMovement().x * 0.65, -UNDERWATER_SINK_SPEED, getDeltaMovement().z * 0.65);
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(serverLevel, start, next, 0.25)) {
            discard();
            return;
        }

        // 1) 撞击海底或水下障碍物立即起爆。
        HitResult solidHit = serverLevel.clip(new ClipContext(start, next,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (solidHit.getType() != HitResult.Type.MISS) {
            detonate(solidHit.getLocation(), true);
            return;
        }

        // 2) 直击或 1.8 格水下近炸（带穿水不穿实心墙 LOS 校验）。
        if (hasUnderwaterProximityTarget(serverLevel, start, next)) {
            detonate(start.lerp(next, 0.5), true);
            return;
        }

        // 3) 锁定目标定深起爆，或无锁默认水下 6 格 / 最大沉降时长兜底起爆。
        if (Double.isFinite(targetFuseY) && next.y <= targetFuseY) {
            detonate(new Vec3(next.x, Math.max(next.y, targetFuseY), next.z), true);
            return;
        }
        if (!Double.isFinite(targetFuseY) && Double.isFinite(entrySurfaceY)
                && entrySurfaceY - next.y >= DEFAULT_FUSE_DEPTH) {
            detonate(next, true);
            return;
        }
        if (submergedTicks >= MAX_UNDERWATER_SINK_TICKS) {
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
            double distSqr = closest.distanceToSqr(center);
            if (distSqr > maxDistSqr && !cand.getBoundingBox().contains(closest)) continue;
            if (!NavalCombatDamage.areSegmentMarginChunksLoaded(level, closest, center, 0.25)) continue;
            HitResult wall = level.clip(new ClipContext(closest, center,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (wall.getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    private static Vec3 closestPointOnSegment(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a);
        double lenSq = ab.lengthSqr();
        if (lenSq < 1.0E-8) return a;
        double t = Mth.clamp(p.subtract(a).dot(ab) / lenSq, 0.0, 1.0);
        return a.add(ab.scale(t));
    }

    private void detonate(Vec3 center, boolean underwater) {
        if (detonated) return;
        detonated = true;
        float radius = underwater ? underwaterRadius : landRadius;
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), center, radius, landDamage,
                ModDamageTypes.DEPTH_CHARGE, false, 1.0F, underwater, underwaterDamage, e -> true, null, false, weaponsFree);
        NavalCombatDamage.triggerOptionalTerrainExplosion(level(), this, getOwner(), center, radius, underwater);
        if (level() instanceof ServerLevel sl) {
            if (underwater) {
                sl.sendParticles(ParticleTypes.SPLASH, center.x, center.y + 0.5, center.z, 36, 0.8, 1.6, 0.8, 0.35);
                sl.sendParticles(ParticleTypes.BUBBLE_POP, center.x, center.y, center.z, 24, 1.2, 0.8, 1.2, 0.08);
                sl.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.4, center.z, 2, 0.3, 0.3, 0.3, 0.0);
                sl.playSound(null, center.x, center.y, center.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 1.4F, 0.7F);
                sl.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.65F);
            } else {
                sl.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y, center.z, 8, 0.3, 0.3, 0.3, 0.04);
                sl.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.15F);
            }
        }
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("LandDamage", landDamage);
        tag.putFloat("UnderwaterDamage", underwaterDamage);
        tag.putFloat("LandRadius", landRadius);
        tag.putFloat("UnderwaterRadius", underwaterRadius);
        tag.putFloat("Gravity", gravity);
        tag.putBoolean("Submerged", submerged);
        tag.putInt("SubmergedTicks", submergedTicks);
        if (Double.isFinite(entrySurfaceY)) tag.putDouble("EntrySurfaceY", entrySurfaceY);
        if (Double.isFinite(targetFuseY)) tag.putDouble("TargetFuseY", targetFuseY);
        tag.putBoolean("Detonated", detonated);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("LandDamage")) landDamage = Math.max(0.0F, tag.getFloat("LandDamage"));
        if (tag.contains("UnderwaterDamage")) underwaterDamage = Math.max(0.0F, tag.getFloat("UnderwaterDamage"));
        if (tag.contains("LandRadius")) landRadius = Math.max(0.5F, tag.getFloat("LandRadius"));
        if (tag.contains("UnderwaterRadius")) underwaterRadius = Math.max(0.5F, tag.getFloat("UnderwaterRadius"));
        if (tag.contains("Gravity")) gravity = Math.max(0.005F, tag.getFloat("Gravity"));
        submerged = tag.getBoolean("Submerged");
        entityData.set(DATA_SUBMERGED, submerged);
        submergedTicks = Math.max(0, tag.getInt("SubmergedTicks"));
        entrySurfaceY = tag.contains("EntrySurfaceY") ? tag.getDouble("EntrySurfaceY") : Double.NaN;
        targetFuseY = tag.contains("TargetFuseY") ? tag.getDouble("TargetFuseY") : Double.NaN;
        detonated = tag.getBoolean("Detonated");
    }
}
