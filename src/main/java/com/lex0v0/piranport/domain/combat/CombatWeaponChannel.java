package com.lex0v0.piranport.domain.combat;

// 武器战斗用途通道枚举：隔离主炮、深弹、鱼雷、反舰导弹、防空导弹与未来舰载机各通道，避免仅按 EquipmentCategory 误混槽或串弹。
public enum CombatWeaponChannel {
    MAIN_GUN,
    DEPTH_CHARGE,
    TORPEDO,
    ANTI_SHIP_MISSILE,
    ANTI_AIR_MISSILE,
    SECONDARY_GUN,
    FIGHTER,
    BOMBER,
    TORPEDO_BOMBER,
    RECONNAISSANCE;

    public boolean isMissile() {
        return this == ANTI_SHIP_MISSILE || this == ANTI_AIR_MISSILE;
    }

    public boolean isAircraft() {
        return this == FIGHTER || this == BOMBER || this == TORPEDO_BOMBER || this == RECONNAISSANCE;
    }

    public boolean isActiveManualChannel() {
        return this == MAIN_GUN || this == DEPTH_CHARGE || this == TORPEDO
                || this == ANTI_SHIP_MISSILE || this == ANTI_AIR_MISSILE
                || isAircraft();
    }
}
