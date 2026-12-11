package com.lex0v0.piranport.client.gui.hud;

// 可在 HudLayoutConfigScreen 中独立拖拽定位与缩放的战斗 HUD 模块清单（准星与世界投影标记严格固定，不入此表）。
public enum HudModuleId {
    HULL_STATUS("hull_status", HudAnchor.BOTTOM_LEFT, 10, -10, 1.0D),
    WEAPON_RACK("weapon_rack", HudAnchor.BOTTOM_RIGHT, -10, -10, 1.0D),
    LOCK_BAR("lock_bar", HudAnchor.TOP_CENTER, 0, 14, 1.0D),
    ALERT_BANNER("alert_banner", HudAnchor.TOP_CENTER, 0, 44, 1.0D),
    SENSOR_ALERT("sensor_alert", HudAnchor.BOTTOM_LEFT, 10, -48, 1.0D);

    public static final double MIN_SCALE = 0.60D;
    public static final double MAX_SCALE = 1.60D;

    private final String configKey;
    private final HudAnchor defaultAnchor;
    private final int defaultOffsetX;
    private final int defaultOffsetY;
    private final double defaultScale;

    HudModuleId(String configKey, HudAnchor defaultAnchor, int defaultOffsetX, int defaultOffsetY, double defaultScale) {
        this.configKey = configKey;
        this.defaultAnchor = defaultAnchor;
        this.defaultOffsetX = defaultOffsetX;
        this.defaultOffsetY = defaultOffsetY;
        this.defaultScale = defaultScale;
    }

    public String configKey() {
        return configKey;
    }

    public HudAnchor defaultAnchor() {
        return defaultAnchor;
    }

    public int defaultOffsetX() {
        return defaultOffsetX;
    }

    public int defaultOffsetY() {
        return defaultOffsetY;
    }

    public double defaultScale() {
        return defaultScale;
    }

    public String translationKey() {
        return "gui.piranport.hud_layout.module." + configKey;
    }
}
