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

// 0.3.3 深海正规航母：420 HP / 18 护甲 / 4 韧性，同时最多放飞 2 组任务机（袭击机 + 护航机并发），兼备 18 格内自卫副炮与据点锚点巡逻。
public final class AbyssalCarrierEntity extends AbstractAbyssalCarrierEntity {
    public AbyssalCarrierEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_CARRIER_ID, AbyssalShipSpec.ABYSSAL_CARRIER, 45, 2);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createShipAttributes(AbyssalShipSpec.ABYSSAL_CARRIER, 0.90);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalCarrierEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    @Override
    protected int maxWaveCap() {
        return 2;
    }

    @Override
    protected double closeDefenseRange() {
        return 18.0;
    }

    @Override
    protected int closeDefenseCooldown() {
        return 36;
    }

    @Override
    protected double homeReturnRadius() {
        return 64.0;
    }

    @Override
    protected double targetLeashExtra() {
        return 14.0;
    }

    @Override
    protected float yawTurnStep() {
        return 5.0F;
    }
}
