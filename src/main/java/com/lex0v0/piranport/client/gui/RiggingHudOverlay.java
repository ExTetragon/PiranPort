package com.lex0v0.piranport.client.gui;

import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.item.RiggingCoreItem;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;

// 轻量舰娘状态与战斗 HUD：左上角显示油量/姿态/射控模式与实时快捷键提示、装填条与火控锁定读数，避开原版血条与快捷栏。
public final class RiggingHudOverlay {
    private static final int HUD_X = 8;
    private static final int HUD_Y = 8;
    private static final int HUD_W = 172;
    private static final int HUD_H = 38;
    private static final int BG_FILL = 0xcc0d2233;
    private static final int BORDER_NORMAL = 0xff3b7396;
    private static final int BORDER_FIRE_CONTROL = 0xffe4b949;
    private static final int BORDER_CHANNEL = 0xff8cc8e8;
    private static final int BORDER_LOW_FUEL = 0xffd9534f;
    private static final int TEXT_WHITE = ManufacturingGuiStyle.TEXT;
    private static final int TEXT_MUTED = ManufacturingGuiStyle.MUTED;
    private static final int TEXT_GOLD = 0xffe4b949;
    private static final int TEXT_AMBER = 0xfff0a030;
    private static final int TEXT_CYAN = 0xff78d8ff;
    private static final int TEXT_GREEN = 0xff7be08a;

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
            badge = Component.literal(Component.translatable("hud.piranport.rigging.transformed").getString()
                    + " [" + shortKeyName(ModClientEvents.TOGGLE_FIRE_CONTROL_KEY) + "]");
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

        // 射控态武器通道、弹种余量、装填条与火控锁定读数。
        if (self.fireControlActive()) {
            renderCombatPanel(g, mc, font, self, now);
            if (mc.screen == null) {
                renderCrosshairBrackets(g, mc, self.combat());
            }
        }
    }

    private static void renderCombatPanel(GuiGraphics g, Minecraft mc, Font font,
                                          PlayerRiggingSummary.SelfSummary self, long now) {
        var combat = self.combat();
        var appearance = ClientRiggingCache.appearance(mc.player.getId());
        WeaponCombatSpec selectedSpec = resolveSlotSpec(appearance, combat.selectedSlot());
        boolean depthChannel = selectedSpec != null && selectedSpec.isDepthCharge();

        Entity lockedEntity = combat.lockedEntityId() >= 0 && mc.level != null
                ? mc.level.getEntity(combat.lockedEntityId()) : null;
        int panelY = HUD_Y + HUD_H + 3;
        int panelH = lockedEntity != null ? 55 : 37;

        g.fill(HUD_X, panelY, HUD_X + HUD_W, panelY + panelH, BG_FILL);
        ManufacturingGuiStyle.outline(g, HUD_X, panelY, HUD_W, panelH, BORDER_FIRE_CONTROL);

        // 第 1 行：带动态键位提示的发射模式 + 弹种/深弹余量 + 本轮就绪炮座数。
        String modeKey = shortKeyName(ModClientEvents.TOGGLE_FIRE_MODE_KEY);
        String shellKey = shortKeyName(ModClientEvents.CYCLE_SHELL_KEY);
        String modeStr = "[" + modeKey + "]" + Component.translatable(combat.fireMode().translationKey()).getString();
        String ammoLabel = depthChannel
                ? Component.translatable("hud.piranport.combat.shell.dc").getString()
                : "[" + shellKey + "]" + Component.translatable(combat.selectedShell().translationKey()).getString();
        String readyStr = combat.readySalvoCount() + "/" + combat.totalChannelCount();
        int readyW = font.width(readyStr);
        String leftLine = modeStr + " " + ammoLabel + " " + combat.selectedAmmoCount();
        int maxLeftW = Math.max(40, HUD_W - 14 - readyW);
        if (font.width(leftLine) > maxLeftW) {
            leftLine = font.plainSubstrByWidth(leftLine, Math.max(0, maxLeftW - font.width("…"))) + "…";
        }
        int ammoColor = combat.selectedAmmoCount() > 0 ? TEXT_WHITE : BORDER_LOW_FUEL;
        g.drawString(font, leftLine, HUD_X + 5, panelY + 4, ammoColor, false);

        int readyColor = combat.readySalvoCount() > 0 ? TEXT_GREEN : TEXT_MUTED;
        g.drawString(font, readyStr, HUD_X + HUD_W - 5 - readyW, panelY + 4, readyColor, false);

        // 第 2 行：最多 6 格紧凑武器槽装填条（选中槽金框，齐射模式下同通道参与槽亮蓝框提示）。
        int visibleSlots = self.shipSize().map(s -> s.weapons()).orElse(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
        int slotGap = 3;
        int innerW = HUD_W - 10;
        int slotW = Math.max(12, (innerW - slotGap * (visibleSlots - 1)) / visibleSlots);
        int barY = panelY + 16;
        boolean salvoHighlight = combat.fireMode() == FireMode.SALVO && selectedSpec != null;
        for (int i = 0; i < visibleSlots; i++) {
            int sx = HUD_X + 5 + i * (slotW + slotGap);
            WeaponCombatSpec spec = resolveSlotSpec(appearance, i);
            boolean selected = i == combat.selectedSlot();
            boolean inSalvoChannel = salvoHighlight && spec != null
                    && (depthChannel ? spec.isDepthCharge() : spec.isMainGun());
            g.fill(sx, barY, sx + slotW, barY + 6, 0xff091622);
            if (spec != null) {
                long end = combat.reloadEndTick(i);
                float ratio = end <= now ? 1.0F : 1.0F - Math.clamp((float) (end - now) / Math.max(1, spec.reloadTicks()), 0.0F, 1.0F);
                int fillW = Math.round((slotW - 2) * ratio);
                int fillColor = end <= now ? (spec.isDepthCharge() ? 0xff49c6e4 : TEXT_CYAN) : TEXT_GOLD;
                if (fillW > 0) {
                    g.fill(sx + 1, barY + 1, sx + 1 + fillW, barY + 5, fillColor);
                }
            }
            int frameColor = selected ? TEXT_GOLD : inSalvoChannel ? BORDER_CHANNEL : BORDER_NORMAL;
            ManufacturingGuiStyle.outline(g, sx, barY, slotW, 6, frameColor);
        }

        // 第 3–4 行（存在锁定目标时）：目标名/距离 + 收敛条 + 预估命中档位/遮挡/偏离视界提示。
        int hintY = panelY + 25;
        if (lockedEntity != null) {
            LockStatus lockStatus = combat.lockStatus();
            double dist = mc.player.getEyePosition().distanceTo(lockedEntity.getBoundingBox().getCenter());
            String targetName = lockedEntity.getDisplayName().getString();
            String distStr = Math.round(dist) + "m";
            int distW = font.width(distStr);
            int maxTargetW = Math.max(24, HUD_W - 14 - distW);
            String clipped = font.width(targetName) <= maxTargetW ? targetName
                    : font.plainSubstrByWidth(targetName, Math.max(0, maxTargetW - font.width("…"))) + "…";
            int targetColor = lockStatus == LockStatus.TRACKING ? TEXT_GOLD
                    : lockStatus == LockStatus.OFF_ANGLE ? TEXT_AMBER : BORDER_LOW_FUEL;
            g.drawString(font, clipped, HUD_X + 5, panelY + 25, targetColor, false);
            g.drawString(font, distStr, HUD_X + HUD_W - 5 - distW, panelY + 25, TEXT_WHITE, false);

            WeaponCombatSpec refSpec = selectedSpec != null && selectedSpec.isMainGun() ? selectedSpec : firstMainGun(appearance);
            float progress = refSpec != null
                    ? refSpec.lockProgress(combat.accumulatedLockTicks(), LockSensorProfile.OPTICAL_DEFAULT)
                    : 1.0F;
            int convW = HUD_W - 56;
            int convY = panelY + 36;
            g.fill(HUD_X + 5, convY, HUD_X + 5 + convW, convY + 4, 0xff091622);
            int filled = Math.round((convW - 2) * progress);
            if (filled > 0) {
                int barColor = lockStatus == LockStatus.OCCLUDED ? BORDER_LOW_FUEL
                        : lockStatus == LockStatus.OFF_ANGLE ? TEXT_AMBER
                        : (progress >= 0.99F ? TEXT_GREEN : TEXT_GOLD);
                g.fill(HUD_X + 6, convY + 1, HUD_X + 6 + filled, convY + 3, barColor);
            }
            ManufacturingGuiStyle.outline(g, HUD_X + 5, convY, convW, 4, BORDER_NORMAL);

            Component statusText;
            int statusColor;
            if (lockStatus == LockStatus.OCCLUDED) {
                statusText = Component.translatable("hud.piranport.combat.lock_occluded");
                statusColor = BORDER_LOW_FUEL;
            } else if (lockStatus == LockStatus.OFF_ANGLE) {
                statusText = Component.translatable("hud.piranport.combat.lock_off_angle");
                statusColor = TEXT_AMBER;
            } else if (refSpec != null) {
                float sigma = refSpec.effectiveSigmaDeg(combat.accumulatedLockTicks(), LockSensorProfile.OPTICAL_DEFAULT, 1.0F);
                var tier = BallisticFcsSolver.estimateHitTier(dist, sigma, refSpec.heSplashRadius(), combat.selectedShell() == ShellType.HE);
                statusText = Component.translatable(tier.translationKey());
                statusColor = tier == BallisticFcsSolver.HitTier.HIGH ? TEXT_GREEN
                        : tier == BallisticFcsSolver.HitTier.MEDIUM ? TEXT_GOLD : BORDER_LOW_FUEL;
            } else {
                statusText = Component.translatable("hud.piranport.combat.locked");
                statusColor = TEXT_GOLD;
            }
            String sStr = statusText.getString();
            g.drawString(font, sStr, HUD_X + HUD_W - 5 - font.width(sStr), panelY + 34, statusColor, false);
            hintY = panelY + 44;
        }

        // 底行动态快捷键提示（锁定键与退射控键，随玩家改绑实时更新）。
        String lockKey = shortKeyName(ModClientEvents.LOCK_TARGET_KEY);
        String fcKey = shortKeyName(ModClientEvents.TOGGLE_FIRE_CONTROL_KEY);
        String hintLine = Component.translatable("hud.piranport.combat.hint.bar", lockKey, fcKey).getString();
        int maxHintW = HUD_W - 10;
        if (font.width(hintLine) > maxHintW) {
            hintLine = font.plainSubstrByWidth(hintLine, Math.max(0, maxHintW - font.width("…"))) + "…";
        }
        g.drawString(font, hintLine, HUD_X + 5, hintY, TEXT_MUTED, false);
    }

    private static void renderCrosshairBrackets(GuiGraphics g, Minecraft mc, PlayerRiggingSummary.CombatSnapshot combat) {
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        boolean locked = combat.lockedEntityId() >= 0;
        int r = locked ? 11 : 9;
        int len = 3;
        int c;
        if (!locked) {
            c = 0xdce4b949;
        } else if (combat.lockStatus() == LockStatus.OCCLUDED) {
            c = 0xeed9534f;
        } else if (combat.lockStatus() == LockStatus.OFF_ANGLE) {
            c = 0xeef0a030;
        } else {
            c = 0xee7be08a;
        }
        // 四角射控外框
        g.fill(cx - r, cy - r, cx - r + len, cy - r + 1, c);
        g.fill(cx - r, cy - r, cx - r + 1, cy - r + len, c);
        g.fill(cx + r - len + 1, cy - r, cx + r + 1, cy - r + 1, c);
        g.fill(cx + r, cy - r, cx + r + 1, cy - r + len, c);
        g.fill(cx - r, cy + r, cx - r + len, cy + r + 1, c);
        g.fill(cx - r, cy + r - len + 1, cx - r + 1, cy + r + 1, c);
        g.fill(cx + r - len + 1, cy + r, cx + r + 1, cy + r + 1, c);
        g.fill(cx + r, cy + r - len + 1, cx + r + 1, cy + r + 1, c);
    }

    private static String shortKeyName(KeyMapping mapping) {
        if (mapping.isUnbound()) return "-";
        InputConstants.Key key = mapping.getKey();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return switch (key.getValue()) {
                case GLFW.GLFW_MOUSE_BUTTON_LEFT -> Component.translatable("hud.piranport.combat.key.lmb").getString();
                case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> Component.translatable("hud.piranport.combat.key.rmb").getString();
                case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> Component.translatable("hud.piranport.combat.key.mmb").getString();
                default -> "M" + (key.getValue() + 1);
            };
        }
        String raw = mapping.getTranslatedKeyMessage().getString().trim();
        return raw.isEmpty() ? "?" : raw;
    }

    private static WeaponCombatSpec resolveSlotSpec(PlayerRiggingSummary.AppearanceSnapshot appearance, int slot) {
        if (slot < 0 || slot >= appearance.weaponModels().size()) return null;
        Optional<ResourceLocation> id = appearance.weaponModels().get(slot);
        return id.flatMap(WeaponCombatCatalog::find).orElse(null);
    }

    private static WeaponCombatSpec firstMainGun(PlayerRiggingSummary.AppearanceSnapshot appearance) {
        for (Optional<ResourceLocation> id : appearance.weaponModels()) {
            WeaponCombatSpec spec = id.flatMap(WeaponCombatCatalog::find).orElse(null);
            if (spec != null && spec.isMainGun()) return spec;
        }
        return null;
    }
}
