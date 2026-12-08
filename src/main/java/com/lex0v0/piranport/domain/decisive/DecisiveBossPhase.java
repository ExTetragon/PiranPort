package com.lex0v0.piranport.domain.decisive;

// 帕奇娜阶段阈值、战斗节奏及副岛削弱系数。
public enum DecisiveBossPhase {
    PHASE_1, PHASE_2, PHASE_3;

    public static final double PHASE_2_THRESHOLD = 0.65;
    public static final double PHASE_3_THRESHOLD = 0.30;
    public static final int P3_PULSE_TICKS = 120;
    public static final int P3_TELEGRAPH_TICKS = 70;
    public static final int P3_COOLDOWN_WINDOW_TICKS = 160;
    public static final int P3_CYCLE_TICKS = P3_PULSE_TICKS + P3_COOLDOWN_WINDOW_TICKS;
    public static final int P2_MISSILE_INTERVAL_TICKS = 280;
    public static final int P2_MISSILE_TELEGRAPH_TICKS = 30;
    public static final long INACTIVITY_EXPIRY_TICKS = 48_000L;
    public static final double LEASH_RADIUS = 96.0;
    public static final int TERMINAL_JAM_RADIUS = 128;
    public static final int PATROL_SUPPRESS_RADIUS = 72;

    public static DecisiveBossPhase fromHealthRatio(double ratio) {
        if (ratio <= PHASE_3_THRESHOLD) return PHASE_3;
        if (ratio <= PHASE_2_THRESHOLD) return PHASE_2;
        return PHASE_1;
    }

    public static double willDamageScale(boolean subCWeakened, boolean p3PulseActive) {
        if (p3PulseActive) return subCWeakened ? 0.80 : 0.50;
        return subCWeakened ? 1.0 : 0.70;
    }

    public static int escortWaveCount(boolean subAWeakened) {
        return subAWeakened ? 2 : 4;
    }

    public static double airWingCooldownMultiplier(boolean subAWeakened) {
        return subAWeakened ? 1.35 : 1.0;
    }

    public static double weaponCooldownMultiplier(boolean subBWeakened) {
        return subBWeakened ? 1.0 : 0.85;
    }

    public static boolean isP3PulseActive(int p3CycleTick) {
        return p3CycleTick >= 0 && p3CycleTick % P3_CYCLE_TICKS < P3_PULSE_TICKS;
    }
}
