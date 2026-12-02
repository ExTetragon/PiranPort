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

// 0.3.1 深海驱逐舰：高速脆皮护卫，现阶段采用轻型红光速射炮（敌方鱼雷留待 0.3.3 深海潜艇阶段统一补齐）。
public final class AbyssalDestroyerEntity extends AbstractAbyssalGunshipEntity {
    public AbyssalDestroyerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_DESTROYER_ID, AbyssalShipSpec.ABYSSAL_DESTROYER, 12);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_DESTROYER, 0.35);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalDestroyerEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(level, spawnType, pos);
    }
}
