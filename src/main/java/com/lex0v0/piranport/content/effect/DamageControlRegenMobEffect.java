package com.lex0v0.piranport.content.effect;

import com.lex0v0.piranport.rigging.PlayerRiggingSurvivalController;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.EffectCure;

// 损管触发后的 10 秒专用抢修续航效果：脉冲与到期严格共用效果自身时钟，满血即停，不可被牛奶净化。
public final class DamageControlRegenMobEffect extends MobEffect {
    public DamageControlRegenMobEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x46D28C);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (!(entity instanceof ServerPlayer player)) return true;
        return PlayerRiggingSurvivalController.tickDamageControlRegenFromEffect(player);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 专用抢修续航不可被牛奶移除。
    }
}
