package com.lex0v0.piranport.content.effect;

import com.lex0v0.piranport.PiranPort;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

// 油尽强退专用减益：提供虚弱与减速，不注册牛奶净化，防止被下次变身或牛奶误洗。
public final class OutOfFuelMobEffect extends MobEffect {
    public static final ResourceLocation ATTACK_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "out_of_fuel_weakness");
    public static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "out_of_fuel_slowness");

    public OutOfFuelMobEffect() {
        super(MobEffectCategory.HARMFUL, 0x7A5C2E);
        addAttributeModifier(Attributes.ATTACK_DAMAGE, ATTACK_MODIFIER_ID, -4.0, AttributeModifier.Operation.ADD_VALUE);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, SPEED_MODIFIER_ID, -0.15, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 专用惩罚效果不可被牛奶或变身净化移除。
    }
}
