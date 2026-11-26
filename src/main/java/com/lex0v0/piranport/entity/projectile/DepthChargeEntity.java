package com.lex0v0.piranport.entity.projectile;

import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// 深水炸弹抛射体：中近程抛物线，首次入水起爆对水中目标高额特攻，陆地触碰以较低伤害起爆。
public final class DepthChargeEntity extends Projectile {
    private static final int MAX_LIFETIME_TICKS = 100;
    private static final float DEFAULT_GRAVITY = 0.050F;

    private float landDamage = 10.0F;
    private float underwaterDamage = 28.0F;
    private float landRadius = 2.2F;
    private float underwaterRadius = 4.0F;
    private float gravity = DEFAULT_GRAVITY;
    private boolean detonated;

    public DepthChargeEntity(EntityType<? extends DepthChargeEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static DepthChargeEntity create(Level level, LivingEntity shooter, Vec3 muzzlePos, Vec3 launchDir,
                                           WeaponCombatSpec spec) {
        DepthChargeEntity charge = new DepthChargeEntity(ModEntityTypes.DEPTH_CHARGE.get(), level);
        charge.setOwner(shooter);
        charge.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
        charge.setDeltaMovement(launchDir.normalize().scale(spec.muzzleSpeed()));
        charge.landDamage = spec.baseDamage();
        charge.underwaterDamage = spec.underwaterDamage();
        charge.landRadius = spec.heSplashRadius();
        charge.underwaterRadius = spec.underwaterSplashRadius();
        charge.gravity = spec.gravity();
        charge.updateRotation();
        return charge;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !NavalCombatDamage.isFriendlyOrImmune(target, getOwner());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (tickCount > MAX_LIFETIME_TICKS || detonated)) {
            discard();
            return;
        }
        if (level().isClientSide) {
            Vec3 vel = getDeltaMovement();
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
            setDeltaMovement(vel.x, vel.y - gravity, vel.z);
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
            }
            updateRotation();
            return;
        }

        // 同一移动段内比较入水与碰撞，避免浅水被整段跨过。
        Vec3 start = position();
        if (NavalCombatDamage.isWaterAt(level(), start)) {
            detonate(start, true);
            return;
        }

        Vec3 vel = getDeltaMovement();
        HitResult hit = NavalCombatDamage.traceImpact(this, this::canHitEntity);
        var water = level().clip(new ClipContext(start, start.add(vel),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        if (water.getType() == HitResult.Type.BLOCK
                && level().getFluidState(water.getBlockPos()).is(FluidTags.WATER)
                && start.distanceToSqr(water.getLocation()) <= start.distanceToSqr(hit.getLocation())) {
            detonate(water.getLocation(), true);
            return;
        }
        if (hit.getType() != HitResult.Type.MISS
                && !net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
            detonate(hit.getLocation(), NavalCombatDamage.isWaterAt(level(), hit.getLocation()));
            return;
        }
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        setDeltaMovement(vel.x, vel.y - gravity, vel.z);
        updateRotation();
    }

    private void detonate(Vec3 center, boolean underwater) {
        if (detonated) return;
        detonated = true;
        float radius = underwater ? underwaterRadius : landRadius;
        NavalCombatDamage.applySplashDamage(level(), this, getOwner(), center, radius, landDamage,
                ModDamageTypes.DEPTH_CHARGE, false, 1.0F, underwater, underwaterDamage, e -> true, null);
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
        detonated = tag.getBoolean("Detonated");
    }
}
