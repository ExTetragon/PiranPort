package com.lex0v0.piranport.client.gui.screen;

import static com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle.outline;

import com.lex0v0.piranport.content.menu.CargoBridgeHost;
import com.lex0v0.piranport.content.menu.ShipCargoMenuBridge;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

// 开发工厂、船坞、弹药生产线共享的底部「物品栏｜舰仓」渲染与 5px 滚动条拖拽控制辅助类。
final class CargoBottomPanelHelper {
    private static final int WHITE = ManufacturingGuiStyle.TEXT;
    private static final int MUTED = ManufacturingGuiStyle.MUTED;
    private static final int CYAN = 0xff78d8ff;
    private static final int TOGGLE_HALF_W = 36;
    private static final int TOGGLE_H = 12;

    record Geometry(
            int gridX,
            int gridY,
            int titleX,
            int titleY,
            int toggleX,
            int toggleY,
            int scrollbarX,
            int scrollAreaW,
            int toggleW,
            int toggleH,
            boolean verticalToggle,
            boolean hideToggleWhenUnavailable) {
        Geometry(int gridX, int gridY, int titleX, int titleY,
                 int toggleX, int toggleY, int scrollbarX, int scrollAreaW) {
            this(gridX, gridY, titleX, titleY, toggleX, toggleY, scrollbarX, scrollAreaW,
                    TOGGLE_HALF_W, TOGGLE_H, false, false);
        }

        int titleMaxWidth() {
            return Math.max(24, toggleX - titleX - 6);
        }
    }

    private int cargoToggleX() {
        return geo.verticalToggle ? geo.toggleX : geo.toggleX + geo.toggleW;
    }

    private int cargoToggleY() {
        return geo.verticalToggle ? geo.toggleY + geo.toggleH : geo.toggleY;
    }

    private boolean isToggleVisible(ShipCargoMenuBridge bridge) {
        return !geo.hideToggleWhenUnavailable || bridge.canUseCargoView() || bridge.cargoViewActive();
    }

    private final Geometry geo;
    private final CargoScrollbarDrag scrollbar = new CargoScrollbarDrag();

    CargoBottomPanelHelper(Geometry geo) {
        this.geo = geo;
    }

    boolean isDraggingScrollbar() { return scrollbar.isDragging(); }

    void cancelScrollbarIfInvalid(CargoBridgeHost host) {
        ShipCargoMenuBridge bridge = host.cargoBridge();
        if (scrollbar.isDragging() && (!bridge.cargoViewActive() || bridge.maxRowOffset() <= 0)) {
            scrollbar.cancel();
        }
    }

    void render(GuiGraphics g, Font font, int leftPos, int topPos, int mouseX, int mouseY,
                CargoBridgeHost host, Component inventoryTitle, boolean drawInventoryTitle) {
        ShipCargoMenuBridge bridge = host.cargoBridge();
        boolean cargoActive = bridge.cargoViewActive();
        boolean canCargo = bridge.canUseCargoView();

        if (cargoActive) {
            int cap = bridge.cargoCapacity();
            if (!geo.verticalToggle) {
                Component titleComp = cap > ShipCargoMenuBridge.VIEWPORT_SLOTS
                        ? tr(bridge.rowOffset() == 0 ? "cargo.title_rows_1_4" : "cargo.title_rows_2_5")
                        : tr("cargo.title_fixed", cap);
                g.drawString(font, shorten(font, titleComp.getString(), geo.titleMaxWidth()),
                        leftPos + geo.titleX, topPos + geo.titleY, CYAN, false);
            }

            for (int row = 0; row < ShipCargoMenuBridge.VIEWPORT_ROWS; row++) {
                for (int col = 0; col < ShipCargoMenuBridge.COLS; col++) {
                    int backing = (bridge.rowOffset() + row) * ShipCargoMenuBridge.COLS + col;
                    int sx = leftPos + geo.gridX + col * 18;
                    int sy = topPos + geo.gridY + row * 18;
                    if (backing < cap) ManufacturingGuiStyle.slot(g, sx, sy);
                    else ManufacturingGuiStyle.unavailableSlot(g, sx, sy);
                }
            }

            if (cap > ShipCargoMenuBridge.VIEWPORT_SLOTS) {
                int px = leftPos + geo.scrollbarX;
                int py = topPos + geo.gridY;
                int maxOff = bridge.maxRowOffset();
                int visualRow = scrollbar.visualRow(bridge.rowOffset(), maxOff);
                int thumbH = CargoScrollbarDrag.thumbHeight(cap);
                int thumbTop = CargoScrollbarDrag.thumbTop(cap, visualRow, maxOff);
                boolean hoverBar = scrollbar.isDragging()
                        || inside(mouseX, mouseY, leftPos + geo.scrollbarX - 1, topPos + geo.gridY, 7, CargoScrollbarDrag.TRACK_HEIGHT);
                g.fill(px, py, px + 5, py + CargoScrollbarDrag.TRACK_HEIGHT, 0xff142737);
                g.fill(px + 1, py + thumbTop, px + 4, py + thumbTop + thumbH, hoverBar ? 0xff7fa2ba : 0xff617d91);
                if (geo.verticalToggle && isToggleVisible(bridge)) {
                    String page = bridge.rowOffset() == 0 ? "1-4/5" : "2-5/5";
                    g.drawString(font, page, leftPos + geo.toggleX + (geo.toggleW - font.width(page)) / 2,
                            topPos + geo.toggleY + geo.toggleH * 2 + 4, CYAN, false);
                }
            }
        } else if (drawInventoryTitle && inventoryTitle != null) {
            g.drawString(font, shorten(font, inventoryTitle.getString(), geo.titleMaxWidth()),
                    leftPos + geo.titleX, topPos + geo.titleY, MUTED, false);
        }

        if (isToggleVisible(bridge)) {
            drawSegmentHalf(g, font, leftPos + geo.toggleX, topPos + geo.toggleY,
                    geo.toggleW, geo.toggleH, !cargoActive, true, tr("bottom_toggle.inventory"));
            drawSegmentHalf(g, font, leftPos + cargoToggleX(), topPos + cargoToggleY(),
                    geo.toggleW, geo.toggleH, cargoActive, canCargo, tr("bottom_toggle.cargo"));
        }
    }

    // 处理 [物品栏|舰仓] 切换点击与右侧 5px 滚动条按下；返回 true 表示已消费点击。
    boolean handleMouseClicked(double scaledX, double scaledY, int button, int leftPos, int topPos,
                               CargoBridgeHost host, Runnable onBeforeSwitchToCargo,
                               BiConsumer<Integer, CompoundTag> sendAction) {
        if (button != 0) return false;
        ShipCargoMenuBridge bridge = host.cargoBridge();
        if (isToggleVisible(bridge)) {
            if (inside(scaledX, scaledY, leftPos + geo.toggleX, topPos + geo.toggleY, geo.toggleW, geo.toggleH)) {
                if (bridge.cargoViewActive()) {
                    scrollbar.cancel();
                    sendCargoView(false, sendAction);
                    playClickSound();
                }
                return true;
            }
            if (inside(scaledX, scaledY, leftPos + cargoToggleX(), topPos + cargoToggleY(), geo.toggleW, geo.toggleH)) {
                if (bridge.canUseCargoView() && !bridge.cargoViewActive()) {
                    if (onBeforeSwitchToCargo != null) onBeforeSwitchToCargo.run();
                    scrollbar.cancel();
                    sendCargoView(true, sendAction);
                    playClickSound();
                }
                return true;
            }
        }
        if (bridge.cargoViewActive() && bridge.maxRowOffset() > 0
                && inside(scaledX, scaledY, leftPos + geo.scrollbarX - 1, topPos + geo.gridY, 7, CargoScrollbarDrag.TRACK_HEIGHT)) {
            int next = scrollbar.beginPress(scaledY - (topPos + geo.gridY), bridge.rowOffset(),
                    bridge.cargoCapacity(), bridge.maxRowOffset());
            if (next >= 0) {
                sendCargoRow(next, sendAction);
                playClickSound();
            }
            return true;
        }
        return false;
    }

    boolean handleMouseDragged(double scaledY, int button, int topPos, CargoBridgeHost host,
                               BiConsumer<Integer, CompoundTag> sendAction) {
        if (!scrollbar.isDragging()) return false;
        if (button == 0) {
            ShipCargoMenuBridge bridge = host.cargoBridge();
            int next = scrollbar.dragTo(scaledY - (topPos + geo.gridY), bridge.cargoCapacity(), bridge.maxRowOffset());
            if (next >= 0) {
                sendCargoRow(next, sendAction);
            }
        }
        return true;
    }

    boolean handleMouseReleased(double scaledY, int button, int topPos, CargoBridgeHost host,
                                BiConsumer<Integer, CompoundTag> sendAction) {
        if (!scrollbar.isDragging()) return false;
        if (button != 0) return true;
        ShipCargoMenuBridge bridge = host.cargoBridge();
        int finalRow = scrollbar.finish(scaledY - (topPos + geo.gridY), bridge.cargoCapacity(), bridge.maxRowOffset());
        if (finalRow >= 0) {
            sendCargoRow(finalRow, sendAction);
        }
        return true;
    }

    boolean handleMouseScrolled(double scaledX, double scaledY, double vertical, int leftPos, int topPos,
                                CargoBridgeHost host, BiConsumer<Integer, CompoundTag> sendAction) {
        ShipCargoMenuBridge bridge = host.cargoBridge();
        if (bridge.cargoViewActive() && bridge.maxRowOffset() > 0
                && inside(scaledX, scaledY, leftPos + geo.gridX, topPos + geo.gridY, geo.scrollAreaW, CargoScrollbarDrag.TRACK_HEIGHT)) {
            int next = Math.clamp(bridge.rowOffset() + (vertical < 0 ? 1 : -1), 0, bridge.maxRowOffset());
            if (next != bridge.rowOffset()) {
                sendCargoRow(next, sendAction);
                playClickSound();
            }
            return true;
        }
        return false;
    }

    boolean hasDisabledCargoTooltip(int scaledX, int scaledY, int leftPos, int topPos, CargoBridgeHost host) {
        ShipCargoMenuBridge bridge = host.cargoBridge();
        return isToggleVisible(bridge)
                && inside(scaledX, scaledY, leftPos + cargoToggleX(), topPos + cargoToggleY(), geo.toggleW, geo.toggleH)
                && !bridge.canUseCargoView();
    }

    void renderDisabledCargoTooltip(GuiGraphics g, Font font, int screenX, int screenY) {
        g.renderComponentTooltip(font, List.of(tr("cargo.no_core_tooltip").copy().withStyle(ChatFormatting.GRAY)), screenX, screenY);
    }

    private static void sendCargoView(boolean cargo, BiConsumer<Integer, CompoundTag> sendAction) {
        CompoundTag data = new CompoundTag();
        data.putBoolean("CargoView", cargo);
        sendAction.accept(CargoBridgeHost.ACTION_SET_CARGO_VIEW, data);
    }

    private static void sendCargoRow(int row, BiConsumer<Integer, CompoundTag> sendAction) {
        CompoundTag data = new CompoundTag();
        data.putByte("Row", (byte) row);
        sendAction.accept(CargoBridgeHost.ACTION_SET_CARGO_ROW, data);
    }

    private static void drawSegmentHalf(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        boolean selected, boolean enabled, Component label) {
        if (selected) {
            g.fillGradient(x, y, x + w, y + h, 0xff2e86bd, 0xff195889);
            outline(g, x, y, w, h, 0xff52c8ff);
        } else {
            g.fillGradient(x, y, x + w, y + h, enabled ? 0xff1b384e : 0xff142838, enabled ? 0xff12283a : 0xff0e1e2b);
            outline(g, x, y, w, h, enabled ? 0xff3b6480 : 0xff254257);
        }
        String text = shorten(font, label.getString(), w - 4);
        int col = selected ? WHITE : (enabled ? MUTED : 0xff536e82);
        g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, col, false);
    }

    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }

    private static String shorten(Font font, String value, int maxW) {
        if (font.width(value) <= maxW) return value;
        return font.plainSubstrByWidth(value, Math.max(0, maxW - font.width("…"))) + "…";
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.piranport.development_factory." + key, args);
    }

    private static void playClickSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
