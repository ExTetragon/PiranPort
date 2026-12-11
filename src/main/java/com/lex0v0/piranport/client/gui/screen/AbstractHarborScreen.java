package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.content.menu.CargoBridgeHost;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 全港区设施界面共享等比缩放基类（384×236）：内置 UiFrame 命中区/提示/滚轮录制、顶栏按钮、侧边立绘栏与背包槽位。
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

    private static final CargoBottomPanelHelper.Geometry CARGO_GEO = new CargoBottomPanelHelper.Geometry(
            AbstractHarborFacilityMenu.INV_X - 1,
            AbstractHarborFacilityMenu.INV_Y - 1,
            AbstractHarborFacilityMenu.INV_X - 1,
            AbstractHarborFacilityMenu.INV_Y - 1,
            334,
            AbstractHarborFacilityMenu.INV_Y - 1,
            326,
            170,
            40,
            14,
            true,
            true);

    protected final UiFrame ui = new UiFrame().withClickSound();
    private final CargoBottomPanelHelper cargoPanel = new CargoBottomPanelHelper(CARGO_GEO);

    protected AbstractHarborScreen(M menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = AbstractHarborFacilityMenu.GUI_WIDTH;
        this.imageHeight = AbstractHarborFacilityMenu.GUI_HEIGHT;
    }

    protected abstract Component windowTitle();

    protected boolean showSummonButton() {
        return !menu.remoteMode();
    }

    protected GuideChapterId helpChapter() {
        return GuideChapterId.HARBOR_LOGISTICS;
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
    protected void containerTick() {
        super.containerTick();
        cargoPanel.cancelScrollbarIfInvalid(menu);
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

    protected void renderHarborTooltips(GuiGraphics g, int scaledMouseX, int scaledMouseY, int screenMouseX, int screenMouseY) {
        ui.renderTooltips(g, font, scaledMouseX, scaledMouseY, screenMouseX, screenMouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (ui.click(smx, smy, button)
                || cargoPanel.handleMouseClicked(smx, smy, button, leftPos, topPos, menu, null, this::sendCargoAction)
                || handleHarborMouseClicked(smx, smy, button)) {
            return true;
        }
        return superMouseClickedScaled(smx, smy, button);
    }

    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (cargoPanel.handleMouseDragged(mouseY / screenScale, button, topPos, menu, this::sendCargoAction)) {
            return true;
        }
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (cargoPanel.handleMouseReleased(mouseY / screenScale, button, topPos, menu, this::sendCargoAction)) {
            return true;
        }
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (ui.scroll(smx, smy, scrollY)
                || cargoPanel.handleMouseScrolled(smx, smy, scrollY, leftPos, topPos, menu, this::sendCargoAction)
                || handleHarborMouseScrolled(smx, smy, scrollY)) {
            return true;
        }
        return superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    private void sendCargoAction(int action, CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameMode == null) return;
        if (action == CargoBridgeHost.ACTION_SET_CARGO_VIEW) {
            int id = data.getBoolean("CargoView")
                    ? CargoBridgeHost.BUTTON_SET_CARGO_VIEW_CARGO
                    : CargoBridgeHost.BUTTON_SET_CARGO_VIEW_INVENTORY;
            mc.gameMode.handleInventoryButtonClick(menu.containerId, id);
        } else if (action == CargoBridgeHost.ACTION_SET_CARGO_ROW) {
            int row = Math.clamp(data.getByte("Row"), 0, 1);
            mc.gameMode.handleInventoryButtonClick(menu.containerId, CargoBridgeHost.BUTTON_SET_CARGO_ROW_BASE + row);
        }
    }

    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        return false;
    }

    protected final void renderHarborChrome(
            GuiGraphics g, NavalWindowStyle style, int mouseX, int mouseY, PlayerNpcLedgerData.Snapshot snap) {
        ui.begin(g, font, style, mouseX, mouseY);
        int x = leftPos;
        int y = topPos;
        int liveCooldownSec = NpcNetworking.liveClientCooldownSeconds();

        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, fullTitle);

        int helpX = x + imageWidth - 18;
        GuideHelpButtonSupport.drawHelpButton(ui, font, helpX, y + 3, helpChapter());

        int nextRight = helpX - 4;
        if (showSummonButton()) {
            int summonX = nextRight - 42;
            String summonText = liveCooldownSec > 0
                    ? liveCooldownSec + "s"
                    : Component.translatable("gui.piranport.port_ella.summon").getString();
            ui.button(summonX, y + 3, 42, 14, Component.literal(summonText), liveCooldownSec == 0, false,
                    () -> sendAction(PortNpcActionPayload.ActionType.SUMMON_NPC, PortNpcActionPayload.NONE_ID));
            nextRight = summonX - 4;
        }
        if (showBackToAdmiraltyButton(snap)) {
            int backX = nextRight - 60;
            ui.button(backX, y + 3, 60, 14, Component.translatable("gui.piranport.harbor.back_admiralty"), true, true,
                    () -> sendAction(PortNpcActionPayload.ActionType.SWITCH_FACILITY, HarborFacilityType.ADMIRALTY.actionId()));
        }

        // 底部居中「物品栏｜舰舱」槽位区（无有效舰装核心时隐藏右侧切换按钮）
        g.fill(x + RIGHT_X, y + 148, x + RIGHT_X + RIGHT_W, y + 149, NavalGuiTheme.DIVIDER);
        if (!menu.cargoBridge().cargoViewActive()) {
            UiFrame.drawPlayerInventorySlots(g, x + AbstractHarborFacilityMenu.INV_X - 1,
                    y + AbstractHarborFacilityMenu.INV_Y - 1, y + AbstractHarborFacilityMenu.HOTBAR_Y - 1);
        }
        cargoPanel.render(g, font, x, y, mouseX, mouseY, menu, null, false);
    }

    protected final void sendAction(PortNpcActionPayload.ActionType type, ResourceLocation target) {
        NpcNetworking.sendAction(menu.containerId, type, target);
    }

    protected final void sendAction(PortNpcActionPayload.ActionType type, ResourceLocation target, int count) {
        NpcNetworking.sendAction(menu.containerId, type, target, count);
    }

    // 左侧档案面板 + 3D 预览框 + 分割线，返回分割线 Y 坐标。
    protected final int renderPortraitSidebar(
            GuiGraphics g, NavalWindowStyle style, int portraitH,
            @Nullable LivingEntity previewEntity, Component fallbackLabel) {
        int lx = leftPos + LEFT_X;
        int ly = topPos + LEFT_Y;
        NavalGuiTheme.drawPanel(g, style, lx, ly, LEFT_W, LEFT_H);
        renderScaledPortrait(g, style, lx + 5, ly + 5, LEFT_W - 10, portraitH, previewEntity, fallbackLabel);
        int divY = ly + portraitH + (portraitH >= 77 ? 9 : 8);
        g.fill(lx + 4, divY, lx + LEFT_W - 4, divY + 1, NavalGuiTheme.DIVIDER);
        return divY;
    }

    protected final void renderSpeechBox(GuiGraphics g, int speechTop, Component text, int maxLines, int textOffsetY) {
        int lx = leftPos + LEFT_X;
        g.fill(lx + 4, speechTop - 2, lx + LEFT_W - 4, speechTop - 1, NavalGuiTheme.DIVIDER);
        UiFrame.drawWrappedText(g, font, text, lx + 6, speechTop + textOffsetY, LEFT_W - 12, maxLines, 10, NavalGuiTheme.TEXT_MAIN);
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

    protected static Component resolveProfileGreeting(
            ResourceLocation profileId, String defaultKey,
            @Nullable PlayerNpcLedgerData.Snapshot snap, @Nullable Boolean hasCore) {
        NpcProfileDefinition profile = NpcCatalog.profile(profileId).orElse(null);
        if (profile == null || profile.greetingStages().isEmpty()) {
            return Component.translatable(defaultKey);
        }
        for (var stage : profile.greetingStages()) {
            if (hasCore != null && stage.requireHasCore() != null && stage.requireHasCore() != hasCore) continue;
            if (stage.requireItemId() != null) {
                Item req = BuiltInRegistries.ITEM.getOptional(stage.requireItemId()).orElse(Items.AIR);
                if (req == Items.AIR || countPlayerItem(req) <= 0) continue;
            }
            if (snap != null) {
                if (hasCore != null && stage.requireUnlockedBriefing() != null
                        && !snap.unlockedBriefings().contains(stage.requireUnlockedBriefing())) continue;
                if (snap.totalCommissionsCompleted() < stage.minCommissionsCompleted()) continue;
            }
            return Component.translatable(stage.textKey());
        }
        return Component.translatable(defaultKey);
    }

    protected static int countPlayerItem(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null || item == null || item == Items.AIR) return 0;
        long invCount = InventoryUtil.countMatching(player.getInventory(), s -> s.is(item));
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        int cargoCount = Math.max(0, NpcNetworking.clientSnapshot().harbor().cargoItemCounts().getOrDefault(itemId, 0));
        return (int) Math.min(Integer.MAX_VALUE, invCount + cargoCount);
    }

    protected static int countPlayerMatching(Predicate<ItemStack> invPredicate, Predicate<Item> cargoItemPredicate) {
        var player = Minecraft.getInstance().player;
        if (player == null || invPredicate == null || cargoItemPredicate == null) return 0;
        long total = InventoryUtil.countMatching(player.getInventory(), invPredicate);
        for (var entry : NpcNetworking.clientSnapshot().harbor().cargoItemCounts().entrySet()) {
            int count = entry.getValue();
            if (count <= 0) continue;
            Item item = BuiltInRegistries.ITEM.getOptional(entry.getKey()).orElse(Items.AIR);
            if (item != Items.AIR && cargoItemPredicate.test(item)) {
                total += count;
                if (total >= Integer.MAX_VALUE) return Integer.MAX_VALUE;
            }
        }
        return (int) total;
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
        return UiHitRecorder.contains(mx, my, x, y, w, h);
    }

    protected static void playClick() {
        UiFrame.playClick();
    }
}
