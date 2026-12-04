package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;

// 敌方投射物/舰载机携带的友伤策略快照契约，发射时冻结，确保射手阵亡后在飞弹药仍按原始规则结算。
public interface AbyssalProjectileContext {
    AbyssalFriendlyFireMode friendlyFireMode();

    default float friendlyFireDamageMultiplier() {
        return AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
    }
}
