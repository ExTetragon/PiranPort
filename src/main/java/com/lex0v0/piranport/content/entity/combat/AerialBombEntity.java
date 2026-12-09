package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModSounds;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

// 0.5.2-C 轰炸机物理航空炸弹：按提前量抛投受重力下坠（~0.7–1.1s 窗口），配尾烟、呼啸音与落点下方克制水纹/尘烟粒子前兆（零发光红圈）。
public final class AerialBombEntity extends AbstractNavalProjectile {
    public static final float DEFAULT_GRAVITY = 0.048F;
    public static final double INITIAL_DROP_VY = -0.04;
    private static final int MAX_LIFETIME_TICKS = 90;

    private static final EntityDataAccessor<Float> DATA_PREDICT_X =
            SynchedEntityData.defineId(AerialBombEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PREDICT_Y =
            SynchedEntityData.defineId(AerialBombEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PREDICT_Z =
            SynchedEntityData.defineId(AerialBombEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_HAS_PREDICT =
            SynchedEntityData.defineId(AerialBombEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PREDICT_WATER =
            SynchedEntityData.defineId(AerialBombEntity.class, EntityDataSerializers.BOOLEAN);

    private float baseDamage = 15.0F;
    private float splashRadius = 1.8F;
    private float gravity = DEFAULT_GRAVITY;
    private float armorReferenceScale = 1.0F;
    private float aswDamageMultiplier = 1.0F;
    private @Nullable UUID authorizedDummyUuid;

    public AerialBombEntity(EntityType<? extends AerialBombEntity> type, Level level) {
        super(type, level);
    }

    public static AerialBombEntity createPlayer(Level level, @Nullable LivingEntity owner,
                                                Vec3 releasePos, Vec3 initialVelocity,
                                                float baseDamage, float splashRadius,
                                                @Nullable UUID authorizedDummyUuid,
                                                @Nullable Vec3 predictedImpact, boolean impactOverWater) {
        return createPlayer(level, owner, releasePos, initialVelocity, baseDamage, splashRadius,
                1.0F, 1.0F, true, authorizedDummyUuid, predictedImpact, impactOverWater);
    }

    public static AerialBombEntity createPlayer(Level level, @Nullable LivingEntity owner,
                                                Vec3 releasePos, Vec3 initialVelocity,
                                                float baseDamage, float splashRadius,
                                                float armorReferenceScale, float aswDamageMultiplier,
                                                boolean allowTerrainDestruction,
                                                @Nullable UUID authorizedDummyUuid,
                                                @Nullable Vec3 predictedImpact, boolean impactOverWater) {
        AerialBombEntity bomb = new AerialBombEntity(ModEntityTypes.AERIAL_BOMB.get(), level);
        if (owner != null) bomb.setOwner(owner);
        bomb.setPos(releasePos.x, releasePos.y, releasePos.z);
        bomb.setHostile(false);
        bomb.setDeltaMovement(initialVelocity);
        bomb.baseDamage = Math.max(0.0F, baseDamage);
        bomb.splashRadius = Math.max(0.8F, splashRadius);
        bomb.gravity = DEFAULT_GRAVITY;
        bomb.armorReferenceScale = Float.isFinite(armorReferenceScale) && armorReferenceScale > 1.0F ? armorReferenceScale : 1.0F;
        bomb.aswDamageMultiplier = Float.isFinite(aswDamageMultiplier) && aswDamageMultiplier > 0.0F ? aswDamageMultiplier : 1.0F;
        bomb.authorizedDummyUuid = authorizedDummyUuid;
        bomb.allowTerrainDestruction = allowTerrainDestruction;
        bomb.initPlayerWeaponsFree(owner, false);
        bomb.setPredictedImpact(predictedImpact, impactOverWater);
        bomb.updateRotation();
        return bomb;
    }

    public static AerialBombEntity createHostile(Level level, @Nullable LivingEntity owner,
                                                 Vec3 releasePos, Vec3 initialVelocity,
                                                 float baseDamage, float splashRadius,
                                                 @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                 boolean allowTerrainDestruction,
                                                 @Nullable Vec3 predictedImpact, boolean impactOverWater) {
        return createHostile(level, owner, releasePos, initialVelocity, baseDamage, splashRadius,
                1.0F, ffSpec, allowTerrainDestruction, predictedImpact, impactOverWater);
    }

    public static AerialBombEntity createHostile(Level level, @Nullable LivingEntity owner,
                                                 Vec3 releasePos, Vec3 initialVelocity,
                                                 float baseDamage, float splashRadius,
                                                 float armorReferenceScale,
                                                 @Nullable AbyssalFriendlyFireSpec ffSpec,
                                                 boolean allowTerrainDestruction,
                                                 @Nullable Vec3 predictedImpact, boolean impactOverWater) {
        AerialBombEntity bomb = new AerialBombEntity(ModEntityTypes.AERIAL_BOMB.get(), level);
        if (owner != null) bomb.setOwner(owner);
        bomb.setPos(releasePos.x, releasePos.y, releasePos.z);
        bomb.setHostile(true);
        bomb.setDeltaMovement(initialVelocity);
        bomb.baseDamage = Math.max(0.0F, baseDamage);
        bomb.splashRadius = Math.max(0.8F, splashRadius);
        bomb.gravity = DEFAULT_GRAVITY;
        bomb.armorReferenceScale = Float.isFinite(armorReferenceScale) && armorReferenceScale > 1.0F ? armorReferenceScale : 1.0F;
        bomb.aswDamageMultiplier = 1.0F;
        bomb.allowTerrainDestruction = allowTerrainDestruction;
        bomb.initFriendlyFire(owner, ffSpec);
        bomb.setPredictedImpact(predictedImpact, impactOverWater);
        bomb.updateRotation();
        return bomb;
    }

    private void setPredictedImpact(@Nullable Vec3 predictedImpact, boolean overWater) {
        if (predictedImpact != null && Double.isFinite(predictedImpact.x)
                && Double.isFinite(predictedImpact.y) && Double.isFinite(predictedImpact.z)) {
            entityData.set(DATA_PREDICT_X, (float) predictedImpact.x);
            entityData.set(DATA_PREDICT_Y, (float) predictedImpact.y);
            entityData.set(DATA_PREDICT_Z, (float) predictedImpact.z);
            entityData.set(DATA_PREDICT_WATER, overWater);
            entityData.set(DATA_HAS_PREDICT, true);
        } else {
            entityData.set(DATA_HAS_PREDICT, false);
        }
    }

    public boolean hasPredictedImpact() {
        return entityData.get(DATA_HAS_PREDICT);
    }

    public float baseDamage() {
        return baseDamage;
    }

    public float splashRadius() {
        return splashRadius;
    }

    public float armorReferenceScale() {
        return armorReferenceScale;
    }

    public float aswDamageMultiplier() {
        return aswDamageMultiplier;
    }

    public boolean allowsTerrainDestruction() {
        return allowTerrainDestruction;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PREDICT_X, 0.0F);
        builder.define(DATA_PREDICT_Y, 0.0F);
        builder.define(DATA_PREDICT_Z, 0.0F);
        builder.define(DATA_HAS_PREDICT, false);
        builder.define(DATA_PREDICT_WATER, false);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!canHitStandardEntity(target)) return false;
        if (target instanceof NavalAircraftEntity) return false;
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 vel = getDeltaMovement();
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
            setDeltaMovement(vel.x, vel.y - gravity, vel.z);
            spawnClientFallEffects();
            updateRotation();
            return;
        }
        if (detonated || tickCount > MAX_LIFETIME_TICKS || !(level() instanceof ServerLevel sl)) {
            discard();
            return;
        }
        Vec3 start = position();
        Vec3 vel = getDeltaMovement();
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            discard();
            return;
        }
        HitResult hit = NavalCombatDamage.traceImpact(this, this::canHitEntity);
        var waterHit = sl.clip(new ClipContext(start, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        boolean hitWaterFirst = waterHit.getType() == HitResult.Type.BLOCK
                && sl.getFluidState(waterHit.getBlockPos()).is(FluidTags.WATER)
                && (hit.getType() == HitResult.Type.MISS
                || start.distanceToSqr(waterHit.getLocation()) <= start.distanceToSqr(hit.getLocation()));
        if (hitWaterFirst) {
            detonate(sl, waterHit.getLocation(), true);
            return;
        }
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            Vec3 loc = hit.getLocation();
            detonate(sl, loc, NavalCombatDamage.isWaterAt(sl, loc));
            return;
        }
        setPos(next.x, next.y, next.z);
        setDeltaMovement(vel.x, vel.y - gravity, vel.z);
        updateRotation();
    }

    private void spawnClientFallEffects() {
        // 下坠尾烟
        level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.12, getZ(), 0.0, 0.01, 0.0);
        if (tickCount % 3 == 0) {
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.2, getZ(), 0.0, 0.015, 0.0);
        }
        // 克制的原版感水面涟漪 / 地面微尘前兆（严禁发光红圈）
        if (entityData.get(DATA_HAS_PREDICT) && tickCount % 3 == 0) {
            double px = entityData.get(DATA_PREDICT_X);
            double py = entityData.get(DATA_PREDICT_Y) + 0.06;
            double pz = entityData.get(DATA_PREDICT_Z);
            double ang = random.nextDouble() * Math.PI * 2.0;
            double rad = 0.25 + random.nextDouble() * 0.45;
            if (entityData.get(DATA_PREDICT_WATER)) {
                level().addParticle(ParticleTypes.SPLASH, px + Math.cos(ang) * rad, py, pz + Math.sin(ang) * rad,
                        0.0, 0.04, 0.0);
            } else {
                level().addParticle(ParticleTypes.SMOKE, px + Math.cos(ang) * rad, py, pz + Math.sin(ang) * rad,
                        0.0, 0.015, 0.0);
            }
        }
    }

    private void detonate(ServerLevel sl, Vec3 impact, boolean onWater) {
        if (!claimDetonation()) return;
        boolean hostile = isHostile();
        Entity owner = getOwner();
        NavalCombatDamage.applyAircraftBombSplash(sl, this, owner, impact,
                splashRadius, baseDamage, authorizedDummyUuid, hostile, aswDamageMultiplier);
        if (allowTerrainDestruction) {
            NavalCombatDamage.triggerOptionalTerrainExplosion(sl, this, owner, impact, splashRadius, onWater);
        }
        SoundSource source = hostile ? SoundSource.HOSTILE : SoundSource.PLAYERS;
        if (onWater) {
            sl.sendParticles(ParticleTypes.SPLASH, impact.x, impact.y + 0.25, impact.z, 26, 0.55, 1.15, 0.55, 0.25);
            sl.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y + 0.2, impact.z, 1, 0.1, 0.1, 0.1, 0.0);
            sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.SHELL_SPLASH_WATER.get(), source, 0.95F, 0.95F);
            sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.SHELL_IMPACT_ARMOR.get(), source, 0.85F, 0.92F);
        } else {
            sl.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y + 0.2, impact.z, 1, 0.15, 0.1, 0.15, 0.0);
            sl.sendParticles(ParticleTypes.FLAME, impact.x, impact.y + 0.15, impact.z, 8, 0.3, 0.2, 0.3, 0.06);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, impact.x, impact.y + 0.2, impact.z, 6, 0.35, 0.25, 0.35, 0.03);
            sl.playSound(null, impact.x, impact.y, impact.z,
                    baseDamage >= 20.0F ? ModSounds.SHELL_IMPACT_ARMOR_HEAVY.get() : ModSounds.SHELL_IMPACT_ARMOR.get(),
                    source, 1.05F, 0.96F);
        }
        discard();
    }
}
