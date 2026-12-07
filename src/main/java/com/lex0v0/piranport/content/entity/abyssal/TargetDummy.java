package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jetbrains.annotations.Nullable;

// 海空演习标靶公共标记接口与静态辅助：收口信标托管校验、游离靶看门狗/受击清除、护甲属性刷新与客户端发光轮廓。
public sealed interface TargetDummy permits NavalTargetDummyEntity, AerialTargetDummyEntity {
    static boolean hasActiveManagedBeacon(Mob entity, @Nullable BlockPos beaconPos) {
        if (beaconPos == null || !(entity.level() instanceof ServerLevel sl)) return false;
        return sl.isLoaded(beaconPos)
                && sl.getBlockEntity(beaconPos) instanceof TargetBeaconBlockEntity be
                && be.isActive()
                && entity.getUUID().equals(be.managedTargetUuid());
    }

    static boolean tickOrphanWatchdog(Mob entity, @Nullable BlockPos beaconPos) {
        if (!entity.level().isClientSide && beaconPos != null && entity.tickCount % 20 == 0
                && !hasActiveManagedBeacon(entity, beaconPos)) {
            entity.discard();
            return true;
        }
        return false;
    }

    static boolean discardOnPositiveHit(Mob entity, float amount) {
        if (!Float.isNaN(amount) && amount > 0.0F) {
            entity.discard();
            return true;
        }
        return false;
    }

    static void applyArmorAttributes(LivingEntity entity, double armorValue, double toughnessValue) {
        AttributeInstance armor = entity.getAttribute(Attributes.ARMOR);
        if (armor != null) armor.setBaseValue(armorValue);
        AttributeInstance toughness = entity.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (toughness != null) toughness.setBaseValue(toughnessValue);
    }

    static boolean isClientGlowing(LivingEntity entity) {
        return entity.level().isClientSide && TargetBeaconConfig.isClientTargetGlowingEnabled();
    }

    static String format1(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
