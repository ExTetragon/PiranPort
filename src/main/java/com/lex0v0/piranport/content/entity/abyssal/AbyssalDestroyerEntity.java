package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

// 0.3.1 / 0.3.3 深海驱逐舰：高速脆皮护卫，兼备速射红光炮与 28 格内偶发单发直航敌雷（永不破块）。
public final class AbyssalDestroyerEntity extends AbstractAbyssalGunshipEntity {
    private static final double TORPEDO_MAX_RANGE = 28.0;
    private static final int TORPEDO_COOLDOWN_TICKS = 180;

    private int torpedoCooldownTicks = 90;

    public AbyssalDestroyerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_DESTROYER_ID, AbyssalShipSpec.ABYSSAL_DESTROYER, 12);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_DESTROYER, 0.35);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalDestroyerEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    @Override
    protected void onCombatTick(Player target, AbyssalShipSpec spec) {
        if (torpedoCooldownTicks > 0) {
            torpedoCooldownTicks--;
            return;
        }
        if (!isSurfaceFloating() || !target.isInWater() && !NavalCombatDamage.isWaterAt(level(), target.position().add(0.0, -0.35, 0.0))) {
            return;
        }
        double distSqr = distanceToSqr(target);
        if (distSqr < 36.0 || distSqr > TORPEDO_MAX_RANGE * TORPEDO_MAX_RANGE) {
            return;
        }
        Vec3 muzzle = position().add(0.0, 0.25, 0.0);
        Vec3 dir = new Vec3(target.getX() - muzzle.x, -0.08, target.getZ() - muzzle.z);
        if (dir.lengthSqr() < 1.0E-4) return;
        NavalTorpedoEntity torpedo = NavalTorpedoEntity.createHostile(
                level(), this, muzzle, dir.normalize(), 12.0F, 0.72F, false, false, null);
        if (level().addFreshEntity(torpedo)) {
            torpedoCooldownTicks = TORPEDO_COOLDOWN_TICKS;
            level().playSound(null, muzzle.x, muzzle.y, muzzle.z,
                    SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 0.9F, 0.75F);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("TorpedoCooldown", torpedoCooldownTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("TorpedoCooldown")) {
            torpedoCooldownTicks = Math.max(0, tag.getInt("TorpedoCooldown"));
        }
    }
}
