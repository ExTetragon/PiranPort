package com.lex0v0.piranport.domain.combat;

/** 只计算地形破坏。标定伤害不包含实体护甲、伏击和 PVP/PVE 倍率。 */
public final class NavalTerrainMath {
    public enum Weapon {
        MAIN_HE(1.0, 7.5, false),
        SURFACE_SECONDARY(0.4, 1.4, false),
        ANTI_SHIP_MISSILE(0.8, 6.0, false),
        BOMB(0.8, 4.5, false),
        AIR_TORPEDO(0.8, 4.5, true),
        TORPEDO(0.9, 5.2, true),
        DEPTH_CHARGE(0.5, 3.0, true);

        private final double factor;
        private final double cap;
        private final boolean underwater;

        Weapon(double factor, double cap, boolean underwater) {
            this.factor = factor;
            this.cap = cap;
            this.underwater = underwater;
        }

        public boolean underwater() { return underwater; }

        public float power(float damage, boolean hitEntity) {
            if (!Float.isFinite(damage) || damage <= 0 || (underwater && hitEntity)) return 0;
            double full = Math.min(cap, factor * Math.sqrt(damage));
            return Math.round((hitEntity ? 5 : 10) * full) / 10.0F;
        }
    }

    public static final int MAX_AP_BLOCKS = 12;
    private static final int MAX_AP_DAMAGE = 60;

    private NavalTerrainMath() {}

    public static double radius(float power) {
        if (!Float.isFinite(power) || power <= 0) return 0;
        return Math.min(4.0, 1.0 + power * power / 16.0);
    }

    // AP 全程使用十分之一点的整数，同一弹道至多扣费 12 次。
    public static int apBudget(float damage) {
        return Float.isFinite(damage) && damage > 0 ? Math.round(10 * Math.min(damage, MAX_AP_DAMAGE)) : 0;
    }

    public static int apCost(float resistance) {
        if (!Float.isFinite(resistance) || resistance < 0 || resistance >= MAX_AP_DAMAGE) return Integer.MAX_VALUE;
        return 10 + Math.round(10 * resistance);
    }

    public static boolean canContinue(int remaining, int initial) {
        return initial > 0 && 10L * remaining >= initial;
    }
}
