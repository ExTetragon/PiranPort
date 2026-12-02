package com.lex0v0.piranport.content.effect;

import java.util.Set;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.EffectCure;

// 变身态手动灌油触发的易燃减益：独立存续、不叠倍率、不可被牛奶或变身净化，在护甲减免前提高火焰伤害。
public final class FlammableMobEffect extends MobEffect {
    public static final int DEFAULT_DURATION_TICKS = 300;
    public static final float FIRE_DAMAGE_MULTIPLIER = 1.5F;

    public FlammableMobEffect() {
        super(MobEffectCategory.HARMFUL, 0xE06020);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 灌油易燃不注册牛奶净化，解除变身后仍存续至计时结束。
    }
}
