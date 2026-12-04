package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import org.jetbrains.annotations.Nullable;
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
public final class DepthChargeEntity extends Projectile implements AbyssalProjectileContext {
    private static final EntityDataAccessor<Boolean> DATA_SUBMERGED =
            SynchedEntityData.defineId(DepthChargeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE =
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
    private boolean allowTerrainDestruction = true;
    private AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;

    @Override
    public AbyssalFriendlyFireMode friendlyFireMode() {
        return friendlyFireMode;
    }

    @Override
    public float friendlyFireDamageMultiplier() {
        return friendlyFireDamageMultiplier;
    }

    public boolean isHostile() {
        return entityData.get(DATA_HOSTILE);
    }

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
                                                  float launchSpeed,
                                                  float landDamage, float underwaterDamage,
                                                  float landRadius, float underwaterRadius,
                                                  double targetFuseY,
                                                  @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                  boolean allowTerrainDestruction) {
        DepthChargeEntity charge = new DepthChargeEntity(ModEntityTypes.DEPTH_CHARGE.get(), level);
        if (shooter != null) {
            charge.setOwner(shooter);
        }
        charge.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        Vec3 norm = launchDir.lengthSqr() > 1.0E-9 ? launchDir.normalize() : new Vec3(0.0, 0.25, 1.0).normalize();
        charge.setDeltaMovement(norm.scale(Math.clamp(launchSpeed, 0.45F, 1.50F)));
        charge.landDamage = Math.max(0.0F, landDamage);
        charge.underwaterDamage = Math.max(0.0F, underwaterDamage);
        charge.landRadius = Math.max(0.8F, landRadius);
        charge.underwaterRadius = Math.max(1.5F, underwaterRadius);
        charge.gravity = DEFAULT_GRAVITY;
        charge.targetFuseY = Double.isFinite(targetFuseY) ? targetFuseY : Double.NaN;
        charge.entityData.set(DATA_HOSTILE, true);
        charge.allowTerrainDestruction = allowTerrainDestruction;
        AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(shooter, ffSpec);
        charge.friendlyFireMode = snapshot.mode();
        charge.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
        charge.updateRotation();
        return charge;
    }

    public boolean isSubmergedSinking() {
        return submerged;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SUBMERGED, false);
        builder.define(DATA_HOSTILE, false);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        boolean hostile = isHostile();
        return super.canHitEntity(target)
                && !NavalCombatDamage.isFriendlyOrImmune(this, target, getOwner(), hostile, true)
                && !NavalFactionPolicy.isExemptFromProjectileOrProximity(target, getOwner(), hostile, weaponsFree);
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
        if (!NavalCombatDamage.isSegmentLoaded(serverLevel, start, next)) {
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
        BlockPos nudgedBlock = BlockPos.containing(nudged);
        if (NavalCombatDamage.isWaterAt(serverLevel, nudged)
                && serverLevel.getBlockState(nudgedBlock).getCollisionShape(serverLevel, nudgedBlock).isEmpty()) {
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
        if (!NavalCombatDamage.isSegmentLoaded(serverLevel, start, next)) {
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
        boolean hostile = isHostile();
        float radius = underwater ? underwaterRadius : landRadius;
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), center, radius, landDamage,
                ModDamageTypes.DEPTH_CHARGE, false, 1.0F, underwater, underwaterDamage, e -> true, null, hostile, weaponsFree);
        if (allowTerrainDestruction) {
            NavalCombatDamage.triggerOptionalTerrainExplosion(level(), this, getOwner(), center, radius, underwater);
        }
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
    public boolean shouldBeSaved() { return false; }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}
}
