package com.lex0v0.piranport.domain.abyssal;

// 船只型号或单个武器槽的友伤覆写配置（damageMultiplier < 0 表示继承上级/公共配置倍率）。
public record AbyssalFriendlyFireSpec(
        AbyssalFriendlyFireMode mode,
        float damageMultiplier) {

    public static final float INHERIT_MULTIPLIER = -1.0F;
    public static final AbyssalFriendlyFireSpec INHERIT =
            new AbyssalFriendlyFireSpec(AbyssalFriendlyFireMode.INHERIT, INHERIT_MULTIPLIER);
    public static final AbyssalFriendlyFireSpec NEVER =
            new AbyssalFriendlyFireSpec(AbyssalFriendlyFireMode.NEVER, 0.0F);

    public AbyssalFriendlyFireSpec {
        mode = mode == null ? AbyssalFriendlyFireMode.INHERIT : mode;
        if (!Float.isFinite(damageMultiplier) || damageMultiplier > 2.0F) {
            throw new IllegalArgumentException("Invalid AbyssalFriendlyFireSpec damageMultiplier: " + damageMultiplier);
        }
        if (damageMultiplier < 0.0F) {
            damageMultiplier = INHERIT_MULTIPLIER;
        }
    }

    public boolean hasMultiplierOverride() {
        return damageMultiplier >= 0.0F;
    }

    public float resolveMultiplier(float fallbackMultiplier) {
        return hasMultiplierOverride() ? damageMultiplier : fallbackMultiplier;
    }
}
