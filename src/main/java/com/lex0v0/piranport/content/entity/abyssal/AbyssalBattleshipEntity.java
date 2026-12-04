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

// 0.3.3 深海战列舰（深海基地主力重炮）：560 HP / 26 护甲 / 8 韧性，20t 蓄力前兆后打出 4 连发 20 伤重型红光齐射（永不破块）。
public final class AbyssalBattleshipEntity extends AbstractAbyssalGunshipEntity {
    public AbyssalBattleshipEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_BATTLESHIP_ID, AbyssalShipSpec.ABYSSAL_BATTLESHIP, 45);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_BATTLESHIP, 0.95);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalBattleshipEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }
}
