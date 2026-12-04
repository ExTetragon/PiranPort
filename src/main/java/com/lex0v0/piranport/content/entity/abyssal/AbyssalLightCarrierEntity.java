package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

// 轻量原型深海轻母：240 HP / 14 护甲 / 2 韧性，单母舰最多 1 组任务机在空、16t 甲板前兆、消散后 220t 冷却、<16 格贴脸自卫副炮。
public final class AbyssalLightCarrierEntity extends AbstractAbyssalCarrierEntity {
    public AbyssalLightCarrierEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_LIGHT_CARRIER_ID, AbyssalShipSpec.ABYSSAL_LIGHT_CARRIER, 25, 1);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createShipAttributes(AbyssalShipSpec.ABYSSAL_LIGHT_CARRIER, 0.80);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalLightCarrierEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    @Override
    protected int maxWaveCap() {
        return 1;
    }

    @Override
    protected double closeDefenseRange() {
        return 16.0;
    }

    @Override
    protected int closeDefenseCooldown() {
        return 40;
    }

    @Override
    protected double homeReturnRadius() {
        return 56.0;
    }

    @Override
    protected double targetLeashExtra() {
        return 12.0;
    }

    @Override
    protected float yawTurnStep() {
        return 6.0F;
    }
}
