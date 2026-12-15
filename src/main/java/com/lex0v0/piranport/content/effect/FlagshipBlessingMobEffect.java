package com.lex0v0.piranport.content.effect;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

// 0.6.5 功勋旗舰出击加护：10 分钟变身油耗 -10%（守 0.60 下限）、水面巡航 +5%（守硬上限）与幸运 +1，零攻防硬数值膨胀。
public final class FlagshipBlessingMobEffect extends MobEffect {
    public static final int DURATION_TICKS = 12_000;
    public static final int MERIT_COST = 2;
    public static final double FUEL_MULTIPLIER = 0.90;
    public static final double SPEED_MULTIPLIER = 1.05;
    public static final ResourceLocation LUCK_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "flagship_blessing_luck");

    public FlagshipBlessingMobEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x6EE7FF);
        addAttributeModifier(Attributes.LUCK, LUCK_MODIFIER_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
    }
}
