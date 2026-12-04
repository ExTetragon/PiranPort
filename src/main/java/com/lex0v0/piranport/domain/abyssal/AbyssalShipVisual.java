package com.lex0v0.piranport.domain.abyssal;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域深海型号视觉覆写定义：字段可为 null 表示沿用承载舰种骨架的默认模型/贴图/动画。
public record AbyssalShipVisual(
        @Nullable ResourceLocation geoModel,
        @Nullable ResourceLocation texture,
        @Nullable ResourceLocation animation,
        float renderScale,
        float shadowRadius,
        int chargingTintArgb) {

    public static final int DEFAULT_CHARGING_TINT = 0xFFFFB8B8;
    public static final AbyssalShipVisual INHERIT = new AbyssalShipVisual(null, null, null, 1.0F, -1.0F, DEFAULT_CHARGING_TINT);

    public AbyssalShipVisual {
        if (!Float.isFinite(renderScale) || renderScale < 0.25F || renderScale > 4.0F) {
            throw new IllegalArgumentException("AbyssalShipVisual renderScale out of bounds: " + renderScale);
        }
        if (!Float.isFinite(shadowRadius) || shadowRadius > 4.0F) {
            throw new IllegalArgumentException("AbyssalShipVisual shadowRadius out of bounds: " + shadowRadius);
        }
    }

    public boolean hasShadowOverride() {
        return shadowRadius >= 0.0F;
    }

    public static int parseHexTint(@Nullable String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        else if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        try {
            if (s.length() == 6) {
                return 0xFF000000 | Integer.parseUnsignedInt(s, 16);
            }
            if (s.length() == 8) {
                return Integer.parseUnsignedInt(s, 16);
            }
        } catch (NumberFormatException ignored) {
            // 回落默认值
        }
        return fallback;
    }
}
