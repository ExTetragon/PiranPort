package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 海空投射物公共基类：统一敌我同步标志、四级友伤发射快照、自由交战门禁、地形破坏开关、原子引爆与非落盘契约。
public abstract class AbstractNavalProjectile extends Projectile implements AbyssalProjectileContext {
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE =
            SynchedEntityData.defineId(AbstractNavalProjectile.class, EntityDataSerializers.BOOLEAN);

    protected boolean weaponsFree;
    protected boolean allowTerrainDestruction = true;
    protected boolean detonated;
    private AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;

    protected AbstractNavalProjectile(EntityType<? extends AbstractNavalProjectile> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_HOSTILE, false);
    }

    @Override public AbyssalFriendlyFireMode friendlyFireMode() { return friendlyFireMode; }
    @Override public float friendlyFireDamageMultiplier() { return friendlyFireDamageMultiplier; }
    public boolean isHostile() { return entityData.get(DATA_HOSTILE); }
    public void setHostile(boolean hostile) { entityData.set(DATA_HOSTILE, hostile); }
    public void setWeaponsFree(boolean weaponsFree) { this.weaponsFree = weaponsFree; }
    public boolean isWeaponsFree() { return weaponsFree; }
    public void setAllowTerrainDestruction(boolean allow) { this.allowTerrainDestruction = allow; }
    public boolean allowsTerrainDestruction() { return allowTerrainDestruction; }

    protected boolean claimDetonation() {
        if (detonated) return false;
        detonated = true;
        return true;
    }

    protected void initLaunch(@Nullable LivingEntity shooter, Vec3 pos, Vec3 dir, Vec3 fallbackDir,
                              float speed, boolean hostile) {
        if (shooter != null) setOwner(shooter);
        setPos(pos.x, pos.y, pos.z);
        setHostile(hostile);
        setDeltaMovement(normalizeOrDefault(dir, fallbackDir).scale(speed));
    }

    protected void initFriendlyFire(@Nullable LivingEntity shooter, @Nullable AbyssalFriendlyFireSpec ffSpec) {
        AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(shooter, ffSpec);
        this.friendlyFireMode = snapshot.mode();
        this.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
    }

    protected void initPlayerWeaponsFree(@Nullable LivingEntity shooter, boolean allowed) {
        this.weaponsFree = allowed && shooter instanceof Player p && PlayerRiggingRules.isWeaponsFreeMode(p);
    }

    protected boolean canHitStandardEntity(Entity target) {
        boolean hostile = isHostile();
        return super.canHitEntity(target)
                && !NavalCombatDamage.isFriendlyOrImmune(this, target, getOwner(), hostile, true)
                && !NavalFactionPolicy.isExemptFromProjectileOrProximity(target, getOwner(), hostile, weaponsFree);
    }

    protected static Vec3 normalizeOrDefault(Vec3 dir, Vec3 fallback) {
        return dir.lengthSqr() > 1.0E-9 ? dir.normalize() : fallback;
    }

    protected static Vec3 closestPointOnSegment(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a);
        double lenSq = ab.lengthSqr();
        if (lenSq < 1.0E-8) return a;
        double t = Mth.clamp(p.subtract(a).dot(ab) / lenSq, 0.0, 1.0);
        return a.add(ab.scale(t));
    }

    protected static void emitLandDud(ServerLevel sl, Vec3 impact, boolean hostile) {
        sl.sendParticles(ParticleTypes.SMOKE, impact.x, impact.y + 0.1, impact.z, 8, 0.15, 0.15, 0.15, 0.02);
        sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y + 0.1, impact.z, 6, 0.15, 0.15, 0.15, 0.08);
        sl.playSound(null, impact.x, impact.y, impact.z, ModSounds.LAND_DUD_CLANK.get(),
                hostile ? SoundSource.HOSTILE : SoundSource.PLAYERS, 0.65F, 1.0F);
    }

    protected static void emitWaterEntrySplash(ServerLevel sl, Vec3 pos, float volume, float pitch) {
        emitWaterEntrySplash(sl, pos, false, volume, pitch);
    }

    protected static void emitWaterEntrySplash(ServerLevel sl, Vec3 pos, boolean hostile, float volume, float pitch) {
        sl.sendParticles(ParticleTypes.SPLASH, pos.x, pos.y + 0.15, pos.z, 16, 0.35, 0.35, 0.35, 0.18);
        sl.playSound(null, pos.x, pos.y, pos.z, ModSounds.SHELL_SPLASH_WATER.get(),
                hostile ? SoundSource.HOSTILE : SoundSource.PLAYERS, volume, pitch);
    }

    protected static void emitUnderwaterBurst(ServerLevel sl, Vec3 c, double splashYOff, int splashCount,
                                              double splashSpreadX, double splashSpreadY, int bubbleCount,
                                              double bubbleSpreadX, double bubbleSpeed, double explodeYOff,
                                              float splashVol, float splashPitch, float explodeVol, float explodePitch,
                                              SoundEvent blastSound, boolean hostile) {
        SoundSource source = hostile ? SoundSource.HOSTILE : SoundSource.PLAYERS;
        sl.sendParticles(ParticleTypes.SPLASH, c.x, c.y + splashYOff, c.z, splashCount, splashSpreadX, splashSpreadY, splashSpreadX, 0.35);
        sl.sendParticles(ParticleTypes.BUBBLE_POP, c.x, c.y, c.z, bubbleCount, bubbleSpreadX, 0.8, bubbleSpreadX, bubbleSpeed);
        sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + explodeYOff, c.z, 2, 0.3, 0.3, 0.3, 0.0);
        sl.playSound(null, c.x, c.y, c.z, ModSounds.SHELL_SPLASH_WATER.get(), source, splashVol * 0.55F, splashPitch);
        sl.playSound(null, c.x, c.y, c.z, blastSound, source, explodeVol, explodePitch);
    }

    @Override public boolean shouldBeSaved() { return false; }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
}
