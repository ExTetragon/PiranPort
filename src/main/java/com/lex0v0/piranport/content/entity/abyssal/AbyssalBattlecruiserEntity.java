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

// 0.3.2 深海战列巡洋舰：高速中远距重炮主力舰，15 tick 前兆后三连发永不破块红光重炮，配据点巡逻锚点。
public final class AbyssalBattlecruiserEntity extends AbstractAbyssalGunshipEntity {
    public AbyssalBattlecruiserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_BATTLECRUISER_ID, AbyssalShipSpec.ABYSSAL_BATTLECRUISER, 35);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_BATTLECRUISER, 0.70);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalBattlecruiserEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }
}
