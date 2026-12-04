package com.lex0v0.piranport.client.gui.theme;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.resources.ResourceLocation;

// 海军蓝/扩展主题色板与独立贴片配置，驱动 NavalGuiTheme 四层尺寸解耦渲染。
public record NavalWindowStyle(
        int baseDarkTop,
        int baseMidCenter,
        int baseDarkBottom,
        int vignetteColor,
        int outerFrameColor,
        int innerBevelColor,
        int titleFillColor,
        int titleBorderColor,
        int panelFillColor,
        int panelBorderColor,
        int rowIdleColor,
        int rowHoverColor,
        int rowSelectedColor,
        int buttonIdleColor,
        int buttonHoverColor,
        int buttonAccentColor,
        int buttonDisabledColor,
        int textPrimaryColor,
        int textSecondaryColor,
        int textAccentColor,
        int textDisabledColor,
        ResourceLocation diamondPatternTexture,
        ResourceLocation titleSlashTexture,
        ResourceLocation cornerBlTexture,
        ResourceLocation cornerBrTexture,
        ResourceLocation triDiamondTexture) {

    public static final NavalWindowStyle HARBOR_NAVY = new NavalWindowStyle(
            0xF010192E,
            0xF0224566,
            0xF20D1729,
            0x5008101D,
            0xFF397FA6,
            0xCC1B3B59,
            0xEE1A5382,
            0xFF56B7E6,
            0xC80B1829,
            0xCC2A5B80,
            0xB811243B,
            0xD81A3D61,
            0xE81F5580,
            0xDD153352,
            0xEE225680,
            0xEE1F6A9A,
            0xAA17202C,
            0xFFEAF6FF,
            0xFFA6C6DE,
            0xFF68EAFF,
            0xFF6D7D8C,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/theme/diamond_pattern.png"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/theme/title_slash.png"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/theme/corner_bl.png"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/theme/corner_br.png"),
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/theme/tri_diamond.png"));
}
