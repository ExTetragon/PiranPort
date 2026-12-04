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

// 0.3.1 深海轻巡洋舰：均衡中距双联轻炮护卫，担任补给站普通/困难难度主力护航。
public final class AbyssalLightCruiserEntity extends AbstractAbyssalGunshipEntity {
    public AbyssalLightCruiserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_LIGHT_CRUISER_ID, AbyssalShipSpec.ABYSSAL_LIGHT_CRUISER, 18);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_LIGHT_CRUISER, 0.60);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalLightCruiserEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }
}
