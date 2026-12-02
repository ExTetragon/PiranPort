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

// 鱼雷命中附加的「进水」状态：固定 1 级纯减速（-25%，无持续扣血 DOT），不可被牛奶净化。
public final class FloodingMobEffect extends MobEffect {
    public static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "flooding_speed_penalty");

    public FloodingMobEffect() {
        super(MobEffectCategory.HARMFUL, 0x266B9C);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, SPEED_MODIFIER_ID, -0.25,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 进水状态不可被牛奶净化，需依赖时间消退、损管或满足门槛后的快修清除。
    }
}
