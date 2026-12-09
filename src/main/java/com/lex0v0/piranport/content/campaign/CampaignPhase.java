package com.lex0v0.piranport.content.campaign;

import net.minecraft.util.StringRepresentable;

// 海上指挥浮标运行阶段（胜利后立即转入 COOLDOWN，领奖解耦至维度 SavedData）。
public enum CampaignPhase implements StringRepresentable {
    IDLE("idle", 9),
    ACTIVE("active", 15),
    ACTIVE_OMINOUS("active_ominous", 15),
    EXTRA_WAVE_OFFERED("extra_wave_offered", 14),
    COOLDOWN("cooldown", 5);

    private final String serializedName;
    private final int lightLevel;

    CampaignPhase(String serializedName, int lightLevel) {
        this.serializedName = serializedName;
        this.lightLevel = lightLevel;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public int lightLevel() {
        return lightLevel;
    }

    public boolean isActive() {
        return this == ACTIVE || this == ACTIVE_OMINOUS;
    }

    public boolean isExtraWaveOffered() {
        return this == EXTRA_WAVE_OFFERED;
    }

    public static CampaignPhase byName(String name) {
        for (CampaignPhase phase : values()) {
            if (phase.serializedName.equals(name) || phase.name().equalsIgnoreCase(name)) {
                return phase;
            }
        }
        return IDLE;
    }
}
