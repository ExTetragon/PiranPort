package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.domain.food.FoodBonusData;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDataMaps;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

// 数据驱动食物效果与舰娘续航增益结算钩子：仅服务端在物品食用完成时按 ModDataMaps.FOOD_EFFECTS 生效。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class FoodBonusEvents {
    private static final TagKey<Item> FEAST_TAG = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "feast"));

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
        ServerPlayer sp = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        boolean isFeast = stack.is(FEAST_TAG);
        boolean applied = false;
        double durationMultiplier = 1.0;

        if (sp != null && isFeast) {
            var eng = EngineeringAttributeApplier.bonusesFor(sp, null);
            double extraSaturation = eng.effectValue("food_saturation");
            if (extraSaturation > 0.0) {
                var foodData = sp.getFoodData();
                float targetSat = Math.min((float) foodData.getFoodLevel(),
                        foodData.getSaturationLevel() + (float) extraSaturation);
                if (targetSat > foodData.getSaturationLevel()) {
                    foodData.setSaturation(targetSat);
                    applied = true;
                }
            }
            durationMultiplier = 1.0 + Math.max(0.0, eng.effectValue("food_effect_duration"));
        }

        FoodBonusData bonus = stack.getItemHolder().getData(ModDataMaps.FOOD_EFFECTS);
        if (bonus == null || bonus.isEmpty()) {
            return applied;
        }
        boolean transformed = sp != null && PlayerRiggingRules.hasData(sp)
                && sp.getData(ModAttachments.PLAYER_RIGGING).transformed();

        for (FoodBonusData.EffectEntry entry : bonus.effects()) {
            if (entry.transformedOnly() && !transformed) continue;
            if (entry.probability() < 1.0F && entity.getRandom().nextFloat() >= entry.probability()) continue;
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(entry.effectId());
            if (holder.isPresent()) {
                var effHolder = holder.get();
                // 0.6.5 四类海战主餐效互斥：后吃自动替换其余 3 类主餐效，杜绝同时叠 4 层主餐效。
                if (com.lex0v0.piranport.registry.ModMobEffects.isRationEffect(effHolder)) {
                    for (var ration : com.lex0v0.piranport.registry.ModMobEffects.rationEffects()) {
                        if (!ration.equals(effHolder)) {
                            entity.removeEffect(ration);
                        }
                    }
                }
                int scaledDuration = Math.max(1, (int) Math.round(entry.durationTicks() * durationMultiplier));
                entity.addEffect(new MobEffectInstance(effHolder, scaledDuration, entry.amplifier()));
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
