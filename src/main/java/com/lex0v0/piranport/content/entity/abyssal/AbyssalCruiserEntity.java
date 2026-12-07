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

// 原型深海重巡（标准主动敌对海战实体，实现 Enemy）：重甲慢速水面迂回，带 12 tick 发射前兆后发射双发红光永不破块敌弹。
public final class AbyssalCruiserEntity extends AbstractAbyssalGunshipEntity {
    private static final GunshipProfile PROFILE = new GunshipProfile(
            30, 75, 14.0F, 18.0F, 12.0F, 30, "cruiser_fire", 0.68, 0.62, 1.38);

    public AbyssalCruiserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_CRUISER_ID, AbyssalShipSpec.ABYSSAL_CRUISER, 25, PROFILE);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_CRUISER, 0.85);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalCruiserEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    public static boolean isOpenDeepWater(ServerLevelAccessor level, BlockPos pos) {
        return AbstractAbyssalShipEntity.isOpenDeepWater(level, pos);
    }

    @Override
    protected void driveIdleHomeBehavior(AbyssalShipSpec spec) {
        if (homeAnchor == null) {
            clearSurfaceDrive();
            return;
        }
        double dx = homeAnchor.getX() + 0.5 - getX(), dz = homeAnchor.getZ() + 0.5 - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist > 44.0) {
            setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.65, (dz / dist) * spec.cruiseSpeed() * 0.65);
        } else {
            clearSurfaceDrive();
        }
    }
}
