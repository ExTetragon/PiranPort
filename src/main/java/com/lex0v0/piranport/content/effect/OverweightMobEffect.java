package com.lex0v0.piranport.content.effect;

import java.util.Set;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.EffectCure;

// 船体越级超重专用效果：不可被牛奶净化，退出变身或卸下超重装备立即清除。
public final class OverweightMobEffect extends MobEffect {
    public OverweightMobEffect() {
        super(MobEffectCategory.HARMFUL, 0xB86A2E);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 船体超重效果不可被牛奶净化。
    }
}
