package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.domain.food.FoodBonusData;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDataMaps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

// 数据驱动食物效果与舰娘续航增益结算钩子：仅服务端在物品食用完成时按 ModDataMaps.FOOD_EFFECTS 生效。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class FoodBonusEvents {
    private FoodBonusEvents() {}

    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide()) return;
        applyFoodBonus(entity, event.getItem());
    }

    public static boolean applyFoodBonus(LivingEntity entity, ItemStack stack) {
        if (entity == null || entity.level().isClientSide() || stack == null || stack.isEmpty()) {
            return false;
        }
        FoodBonusData bonus = stack.getItemHolder().getData(ModDataMaps.FOOD_EFFECTS);
        if (bonus == null || bonus.isEmpty()) {
            return false;
        }
        ServerPlayer sp = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        boolean transformed = sp != null && PlayerRiggingRules.hasData(sp)
                && sp.getData(ModAttachments.PLAYER_RIGGING).transformed();
        boolean applied = false;

        for (FoodBonusData.EffectEntry entry : bonus.effects()) {
            if (entry.transformedOnly() && !transformed) continue;
            if (entry.probability() < 1.0F && entity.getRandom().nextFloat() >= entry.probability()) continue;
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(entry.effectId());
            if (holder.isPresent()) {
                entity.addEffect(new MobEffectInstance(holder.get(), entry.durationTicks(), entry.amplifier()));
                applied = true;
            }
        }

        if (transformed) {
            if (bonus.transformedBonusHeal() > 0.0F && sp.getHealth() < sp.getMaxHealth()) {
                sp.heal(bonus.transformedBonusHeal());
                applied = true;
            }
            if (bonus.diveRestoreTicks() > 0) {
                if (RiggingTransformRules.restoreDiveTicks(sp, bonus.diveRestoreTicks()) > 0) {
                    applied = true;
                }
            }
        }
        return applied;
    }
}
