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

// 深海驱逐舰骨架：主炮/扇面鱼雷/声呐反潜深弹/防空弹幕统一由当前具体型号 SpecId 的 weapons 与 doctrine 驱动（Α 雷驱 / Γ 反潜护卫 / Τ 精锐重雷防空）。
public final class AbyssalDestroyerEntity extends AbstractAbyssalGunshipEntity {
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
    protected int initialTorpedoCooldown() {
        return 90;
    }
}
