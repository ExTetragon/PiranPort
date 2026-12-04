package com.lex0v0.piranport.domain.abyssal;

// 深海友伤最终裁决结果：指示是否允许造成伤害及对应的伤害倍率。
public record AbyssalFriendlyFireDecision(boolean allowDamage, float damageMultiplier) {
    public static final AbyssalFriendlyFireDecision DENY = new AbyssalFriendlyFireDecision(false, 0.0F);

    public AbyssalFriendlyFireDecision {
        if (!Float.isFinite(damageMultiplier) || damageMultiplier < 0.0F) {
            damageMultiplier = 0.0F;
        }
        if (damageMultiplier <= 0.0F) {
            allowDamage = false;
            damageMultiplier = 0.0F;
        }
    }

    public static AbyssalFriendlyFireDecision allow(float multiplier) {
        if (!Float.isFinite(multiplier) || multiplier <= 0.0F) {
            return DENY;
        }
        return new AbyssalFriendlyFireDecision(true, Math.min(2.0F, multiplier));
    }

    public static AbyssalFriendlyFireDecision evaluateConcrete(
            AbyssalFriendlyFireMode mode, boolean directHit, float damageMultiplier) {
        if (mode == null || mode == AbyssalFriendlyFireMode.NEVER || mode == AbyssalFriendlyFireMode.INHERIT) {
            return DENY;
        }
        if (mode == AbyssalFriendlyFireMode.SPLASH_ONLY) {
            return directHit ? DENY : allow(damageMultiplier);
        }
        return allow(damageMultiplier);
    }
}
