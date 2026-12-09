package com.lex0v0.piranport.domain.equipment;

import java.util.Objects;

// 导弹发射器纯领域能力描述：区分反舰/防空用途并预留潜艇水下发射标识（0.2.12 之前暂不新增第 3 个物品）。
public record MissileSpec(MissileRole role, boolean submarineCapable) {
    public static final MissileSpec SURFACE_ANTI_SHIP = new MissileSpec(MissileRole.ANTI_SHIP, false);
    public static final MissileSpec SUBMARINE_ANTI_SHIP = new MissileSpec(MissileRole.ANTI_SHIP, true);
    public static final MissileSpec SURFACE_ANTI_AIR = new MissileSpec(MissileRole.ANTI_AIR, false);

    public MissileSpec {
        Objects.requireNonNull(role);
    }

    public boolean isAntiShip() {
        return role == MissileRole.ANTI_SHIP;
    }

    public boolean isAntiAir() {
        return role == MissileRole.ANTI_AIR;
    }
}
