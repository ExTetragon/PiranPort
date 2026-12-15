package com.lex0v0.piranport.domain.equipment;

// 自动快修三档血量触发策略（纯领域枚举，零 MC 依赖）。
public enum AutoQuickRepairMode {
    BALANCED("balanced"),
    HIGH_SAFETY("high_safety"),
    MANUAL_ONLY("manual_only");

    private final String id;

    AutoQuickRepairMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "message.piranport.survival.auto_qr_mode." + id;
    }

    public String wheelLabelKey(boolean unsinkableEquipped) {
        return switch (this) {
            case BALANCED -> unsinkableEquipped
                    ? "gui.piranport.tactical_wheel.auto_qr_30"
                    : "gui.piranport.tactical_wheel.auto_qr_50";
            case HIGH_SAFETY -> "gui.piranport.tactical_wheel.auto_qr_80";
            case MANUAL_ONLY -> "gui.piranport.tactical_wheel.auto_qr_manual";
        };
    }

    public AutoQuickRepairMode next() {
        AutoQuickRepairMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static AutoQuickRepairMode fromOrdinal(int ordinal) {
        AutoQuickRepairMode[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : BALANCED;
    }
}
