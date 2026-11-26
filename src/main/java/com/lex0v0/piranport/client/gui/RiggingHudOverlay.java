package com.lex0v0.piranport.client.gui;

import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.item.RiggingCoreItem;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

// 轻量舰娘状态 HUD：仅在变身态或冷却中显示于左上角，避开原版血条/快捷栏/Boss 栏/药水栏。
public final class RiggingHudOverlay {
    private static final int HUD_X = 8;
    private static final int HUD_Y = 8;
    private static final int HUD_W = 154;
    private static final int HUD_H = 38;
    private static final int BG_FILL = 0xcc0d2233;
    private static final int BORDER_NORMAL = 0xff3b7396;
    private static final int BORDER_FIRE_CONTROL = 0xffe4b949;
    private static final int BORDER_LOW_FUEL = 0xffd9534f;
    private static final int TEXT_WHITE = ManufacturingGuiStyle.TEXT;
    private static final int TEXT_MUTED = ManufacturingGuiStyle.MUTED;
    private static final int TEXT_GOLD = 0xffe4b949;
    private static final int TEXT_CYAN = 0xff78d8ff;

    private RiggingHudOverlay() {}

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator() || mc.level == null) return;
        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        long now = mc.level.getGameTime();
        long remainingCd = Math.max(0L, self.cooldownEndTick() - now);
        boolean showPanel = self.transformed() || (self.hasCore() && remainingCd > 0L);
        if (!showPanel) return;

        Font font = mc.font;
        boolean lowFuel = self.transformed() && self.fuelCapacity() > 0 && self.fuelAmount() * 5 < self.fuelCapacity();
        boolean flashWarn = lowFuel && ((now / 10L) % 2L == 0L);
        int border = flashWarn ? BORDER_LOW_FUEL : self.fireControlActive() ? BORDER_FIRE_CONTROL : BORDER_NORMAL;

        g.fill(HUD_X, HUD_Y, HUD_X + HUD_W, HUD_Y + HUD_H, BG_FILL);
        ManufacturingGuiStyle.outline(g, HUD_X, HUD_Y, HUD_W, HUD_H, border);

        // 第一行：舰名 + 姿态徽标（或冷却读秒）。
        String shipName = self.shipId().map(ShipDefinitions::byId)
                .map(ship -> Component.translatable(ship.translationKey()).getString())
                .orElseGet(() -> self.shipId().map(ResourceLocation::toString).orElse("?"));
        Component badge;
        int badgeColor;
        if (self.fireControlActive()) {
            badge = Component.translatable("hud.piranport.rigging.fire_control");
            badgeColor = TEXT_GOLD;
        } else if (self.transformed()) {
            badge = Component.translatable("hud.piranport.rigging.transformed");
            badgeColor = TEXT_CYAN;
        } else {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            badge = Component.translatable("hud.piranport.rigging.cooldown", sec);
            badgeColor = TEXT_MUTED;
        }
        String badgeStr = badge.getString();
        int badgeW = font.width(badgeStr);
        int maxNameW = Math.max(24, HUD_W - 14 - badgeW);
        String clippedName = font.width(shipName) <= maxNameW ? shipName
                : font.plainSubstrByWidth(shipName, Math.max(0, maxNameW - font.width("…"))) + "…";
        g.drawString(font, clippedName, HUD_X + 5, HUD_Y + 4,
                self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID ? RiggingCoreItem.NAME_COLOR : TEXT_MUTED, false);
        g.drawString(font, badgeStr, HUD_X + HUD_W - 5 - badgeW, HUD_Y + 4, badgeColor, false);

        // 第二行：横向带刻度暖金燃油条。
        ManufacturingGuiStyle.horizontalFuel(g, HUD_X + 5, HUD_Y + 15, HUD_W - 10, 9, self.fuelAmount(), self.fuelCapacity());

        // 第三行：当前航行油耗档位（左）+ 燃油数值与冷却提示（右）。
        if (self.transformed()) {
            CruiseGear gear = self.cruiseGear();
            Component gearText = Component.translatable("hud.piranport.rigging.gear." + gear.name().toLowerCase(java.util.Locale.ROOT));
            int gearColor = gear == CruiseGear.SPRINT ? TEXT_GOLD : gear == CruiseGear.CRUISE ? TEXT_CYAN : TEXT_MUTED;
            g.drawString(font, gearText, HUD_X + 5, HUD_Y + 26, gearColor, false);
        } else if (remainingCd > 0L) {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            g.drawString(font, Component.translatable("hud.piranport.rigging.cooldown", sec), HUD_X + 5, HUD_Y + 26, TEXT_MUTED, false);
        }
        String fuelStr = self.fuelAmount() + " / " + self.fuelCapacity() + " mB";
        if (self.transformed() && remainingCd > 0L) {
            int sec = (int) Math.ceil(remainingCd / 20.0);
            fuelStr = "CD " + sec + "s  " + self.fuelAmount() + " mB";
        }
        g.drawString(font, fuelStr, HUD_X + HUD_W - 5 - font.width(fuelStr), HUD_Y + 26, lowFuel ? BORDER_LOW_FUEL : TEXT_WHITE, false);

        // 射控就绪准星外圈四角括号（不遮挡准星中心）。
        if (self.fireControlActive() && mc.screen == null) {
            int cx = mc.getWindow().getGuiScaledWidth() / 2;
            int cy = mc.getWindow().getGuiScaledHeight() / 2;
            int r = 9;
            int len = 3;
            int c = 0xdce4b949;
            // 左上
            g.fill(cx - r, cy - r, cx - r + len, cy - r + 1, c);
            g.fill(cx - r, cy - r, cx - r + 1, cy - r + len, c);
            // 右上
            g.fill(cx + r - len + 1, cy - r, cx + r + 1, cy - r + 1, c);
            g.fill(cx + r, cy - r, cx + r + 1, cy - r + len, c);
            // 左下
            g.fill(cx - r, cy + r, cx - r + len, cy + r + 1, c);
            g.fill(cx - r, cy + r - len + 1, cx - r + 1, cy + r + 1, c);
            // 右下
            g.fill(cx + r - len + 1, cy + r, cx + r + 1, cy + r + 1, c);
            g.fill(cx + r, cy + r - len + 1, cx + r + 1, cy + r + 1, c);
        }
    }
}
