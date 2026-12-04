package com.lex0v0.piranport.domain.npc;

// 玩家个人交战保险模式：默认保护友方免受模组误伤，解除保险后允许手动火控锁定与打击任意存活生物。
public enum EngagementRule {
    IFF_SAFE,
    WEAPONS_FREE;

    public static EngagementRule fromWeaponsFree(boolean weaponsFree) {
        return weaponsFree ? WEAPONS_FREE : IFF_SAFE;
    }

    public boolean isWeaponsFree() {
        return this == WEAPONS_FREE;
    }
}
