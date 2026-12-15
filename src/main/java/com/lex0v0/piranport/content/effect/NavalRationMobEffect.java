package com.lex0v0.piranport.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

// 0.6.5 港区餐厅 4 类互斥海战专属主餐效（后吃覆盖前吃，单类复用于炮火/装填/节油/损管整备）。
public final class NavalRationMobEffect extends MobEffect {
    public enum Kind {
        FIREPOWER(0xF06A4E),
        RELOAD(0xF2C96B),
        ECONOMY(0x52D6B8),
        DAMAGE_CONTROL(0x58B4F2);

        private final int color;

        Kind(int color) {
            this.color = color;
        }

        public int color() {
            return color;
        }
    }

    private final Kind kind;

    public NavalRationMobEffect(Kind kind) {
        super(MobEffectCategory.BENEFICIAL, kind.color());
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    // I 级（amplifier=0）：+6% 伤害 / -6% 装填 / -12% 油耗 & +3% 航速 / -25% 进水燃烧 & +2 抗冲击；
    // II 级及以上（amplifier>=1）：+10% 伤害 / -10% 装填 / -20% 油耗 & +5% 航速 / -40% 进水燃烧 & +4 抗冲击。
    public static float firepowerMultiplier(int amplifier) {
        return amplifier >= 1 ? 1.10F : 1.06F;
    }

    public static double reloadMultiplier(int amplifier) {
        return amplifier >= 1 ? 0.90 : 0.94;
    }

    public static double economyFuelMultiplier(int amplifier) {
        return amplifier >= 1 ? 0.80 : 0.88;
    }

    public static double economySpeedMultiplier(int amplifier) {
        return amplifier >= 1 ? 1.05 : 1.03;
    }

    public static double damageControlHazardMultiplier(int amplifier) {
        return amplifier >= 1 ? 0.60 : 0.75;
    }

    public static double damageControlArmorBonus(int amplifier) {
        return amplifier >= 1 ? 4.0 : 2.0;
    }
}
