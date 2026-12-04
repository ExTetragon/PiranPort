package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

// 全港区设施界面共享等比缩放基类（384×236，继承 ScaledContainerScreen 完整适配 854×480 小窗与顶部返回提督府/传召/关闭顶栏）。
public abstract class AbstractHarborScreen<M extends AbstractHarborFacilityMenu> extends ScaledContainerScreen<M> {
    protected static final int LEFT_X = 8;
    protected static final int LEFT_Y = 25;
    protected static final int LEFT_W = 96;
    protected static final int LEFT_H = 203;

    protected static final int RIGHT_X = 110;
    protected static final int RIGHT_Y = 25;
    protected static final int RIGHT_W = 266;
    protected static final int RIGHT_H = 120;

    protected static final int COLOR_CYAN = 0xFF78D8FF;
    protected static final int COLOR_GOLD = 0xFFF2C85B;
    protected static final int COLOR_GREEN = 0xFF8ACB98;
    protected static final int COLOR_RED = 0xFFEC7979;
    protected static final int COLOR_ORANGE = 0xFFEDB05D;

    protected AbstractHarborScreen(M menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = AbstractHarborFacilityMenu.GUI_WIDTH;
        this.imageHeight = AbstractHarborFacilityMenu.GUI_HEIGHT;
    }

    protected abstract Component windowTitle();

    protected boolean showSummonButton() {
        return !menu.remoteMode();
    }

    protected boolean showBackToAdmiraltyButton(PlayerNpcLedgerData.Snapshot snap) {
        return menu.facilityType() != HarborFacilityType.ADMIRALTY
                && (menu.admiraltyPos() != null || snap.harbor().hasAdmiralty());
    }

    @Override
    protected void init() {
        initScale(imageWidth, imageHeight + 8);
        super.init();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        rawMouseX = mouseX;
        rawMouseY = mouseY;
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        g.pose().pushPose();
        try {
            if (screenScale < 1.0F) {
                g.pose().scale(screenScale, screenScale, 1.0F);
            }
            superRenderScaled(g, smx, smy, partialTick);
        } finally {
            g.pose().popPose();
        }
        renderTooltip(g, mouseX, mouseY);
        renderHarborTooltips(g, smx, smy, mouseX, mouseY);
    }

    protected void renderHarborTooltips(GuiGraphics g, int scaledMouseX, int scaledMouseY, int screenMouseX, int screenMouseY) {}

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (button == 0 && handleTopBarClick(smx, smy)) {
            return true;
        }
        if (handleHarborMouseClicked(smx, smy, button)) {
            return true;
        }
        return superMouseClickedScaled(smx, smy, button);
    }

    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (handleHarborMouseScrolled(smx, smy, scrollY)) {
            return true;
        }
        return superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        return false;
    }

    protected final void renderHarborChrome(
            GuiGraphics g, NavalWindowStyle style, int mouseX, int mouseY, PlayerNpcLedgerData.Snapshot snap) {
        int x = leftPos;
        int y = topPos;
        int liveCooldownSec = NpcNetworking.liveClientCooldownSeconds();

        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, fullTitle);

        int closeX = x + imageWidth - 18;
        int closeY = y + 3;
        NavalGuiTheme.drawButton(g, font, style, closeX, closeY, 14, 14,
                Component.literal("×"), inRect(mouseX, mouseY, closeX, closeY, 14, 14), true, false);

        int nextRight = closeX - 4;
        if (showSummonButton()) {
            int summonX = nextRight - 42;
            int summonY = y + 3;
            String summonText = liveCooldownSec > 0
                    ? liveCooldownSec + "s"
                    : Component.translatable("gui.piranport.port_ella.summon").getString();
            NavalGuiTheme.drawButton(g, font, style, summonX, summonY, 42, 14,
                    Component.literal(summonText), inRect(mouseX, mouseY, summonX, summonY, 42, 14),
                    liveCooldownSec == 0, false);
            nextRight = summonX - 4;
        }
        if (showBackToAdmiraltyButton(snap)) {
            int backW = 60;
            int backX = nextRight - backW;
            int backY = y + 3;
            NavalGuiTheme.drawButton(g, font, style, backX, backY, backW, 14,
                    Component.translatable("gui.piranport.harbor.back_admiralty"),
                    inRect(mouseX, mouseY, backX, backY, backW, 14), true, true);
        }

        // 底部玩家物品栏凹槽
        g.fill(x + RIGHT_X, y + 148, x + RIGHT_X + RIGHT_W, y + 149, NavalGuiTheme.DIVIDER);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + AbstractHarborFacilityMenu.INV_X - 1 + col * 18,
                        y + AbstractHarborFacilityMenu.INV_Y - 1 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + AbstractHarborFacilityMenu.INV_X - 1 + col * 18,
                    y + AbstractHarborFacilityMenu.HOTBAR_Y - 1);
        }
    }

    private boolean handleTopBarClick(double smx, double smy) {
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        int liveCooldownSec = NpcNetworking.liveClientCooldownSeconds();

        int closeX = x + imageWidth - 18;
        int closeY = y + 3;
        if (inRect(smx, smy, closeX, closeY, 14, 14)) {
            playClick();
            onClose();
            return true;
        }
        int nextRight = closeX - 4;
        if (showSummonButton()) {
            int summonX = nextRight - 42;
            int summonY = y + 3;
            if (inRect(smx, smy, summonX, summonY, 42, 14)) {
                if (liveCooldownSec == 0) {
                    playClick();
                    NpcNetworking.sendAction(menu.containerId,
                            PortNpcActionPayload.ActionType.SUMMON_NPC, PortNpcActionPayload.NONE_ID);
                }
                return true;
            }
            nextRight = summonX - 4;
        }
        if (showBackToAdmiraltyButton(snap)) {
            int backW = 60;
            int backX = nextRight - backW;
            int backY = y + 3;
            if (inRect(smx, smy, backX, backY, backW, 14)) {
                playClick();
                NpcNetworking.sendAction(menu.containerId,
                        PortNpcActionPayload.ActionType.SWITCH_FACILITY, HarborFacilityType.ADMIRALTY.actionId());
                return true;
            }
        }
        return false;
    }

    // 兼容 ScaledContainerScreen 等比缩放的 3D 实体预览渲染（与 ShipyardScreen 同源反解 pose 缩放）。
    protected final void renderScaledPortrait(
            GuiGraphics g, NavalWindowStyle style, int px, int py, int w, int h,
            @Nullable LivingEntity previewEntity, Component fallbackLabel) {
        NavalGuiTheme.drawPreviewPanel(g, style, px, py, w, h);
        if (previewEntity != null) {
            float scale = screenScale();
            int sx1 = Math.round((px + 2) * scale);
            int sy1 = Math.round((py + 2) * scale);
            int sx2 = Math.round((px + w - 2) * scale);
            int sy2 = Math.round((py + h - 2) * scale);
            int entitySize = Math.max(8, Math.round(30 * scale));
            g.pose().pushPose();
            try {
                if (scale < 1.0F) {
                    g.pose().scale(1.0F / scale, 1.0F / scale, 1.0F);
                }
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, sx1, sy1, sx2, sy2, entitySize, 0.0625F, rawMouseX(), rawMouseY(), previewEntity);
            } finally {
                g.pose().popPose();
            }
        } else if (fallbackLabel != null) {
            g.drawString(font, fallbackLabel, px + (w - font.width(fallbackLabel)) / 2, py + h / 2 - 4,
                    NavalGuiTheme.TEXT_MUTED, false);
        }
    }

    protected static void drawScrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        if (total <= visible || h <= 6) return;
        g.fill(x, y, x + 2, y + h, 0xFF0A1D2D);
        int maxScroll = total - visible;
        int thumbH = Math.max(12, h * visible / total);
        int thumbY = y + (h - thumbH) * scroll / Math.max(1, maxScroll);
        g.fill(x, thumbY, x + 2, thumbY + thumbH, NavalGuiTheme.ACCENT_CYAN);
    }

    protected static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    protected static void playClick() {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45F, 1.15F);
        }
    }
}
