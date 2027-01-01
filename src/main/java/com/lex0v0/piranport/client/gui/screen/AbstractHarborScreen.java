package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.rigging.npc.HarborHubSnapshot;
import com.lex0v0.piranport.content.harbor.HarborChunkLoadManager;
import com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModMobEffects;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 全港区设施界面共享等比缩放基类：统一顶栏右侧按钮与 `?` 坐标、外探页签 `topPos` 下移防顶裁、
// 缩放外真实视口 Tooltip、外探图标页签、`18×18` 迷你 NPC 头像、3D 实体反缩放与跨舰舱计数。
public abstract class AbstractHarborScreen<M extends AbstractHarborFacilityMenu> extends ScaledContainerScreen<M> {
    protected static final int COLOR_CYAN = NavalGuiTheme.CYAN;
    protected static final int COLOR_GOLD = NavalGuiTheme.GOLD;
    protected static final int COLOR_GOLD_WARM = NavalGuiTheme.GOLD;
    protected static final int COLOR_GREEN = NavalGuiTheme.GREEN;
    protected static final int COLOR_RED = NavalGuiTheme.RED;
    protected static final int COLOR_ORANGE = NavalGuiTheme.AMBER;
    protected static final int COLOR_AMBER = NavalGuiTheme.AMBER;
    protected static final int COLOR_DIM = NavalGuiTheme.TEXT_DIM;
    protected static final int SUB_DIVIDER = NavalGuiTheme.SUB_DIVIDER;
    protected static final int BAND_TINT = NavalGuiTheme.BAND_TINT;
    protected static final int COLOR_SELECTED = NavalGuiTheme.SELECTED_BRIGHT;

    protected final UiFrame ui = new UiFrame().withClickSound();

    protected AbstractHarborScreen(M menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = AbstractHarborFacilityMenu.GUI_WIDTH;
        this.imageHeight = AbstractHarborFacilityMenu.GUI_HEIGHT;
    }

    protected abstract Component windowTitle();

    protected boolean showSummonButton() {
        return !menu.remoteMode();
    }

    private GuideHelpButtonSupport.Target helpTarget() {
        return switch (menu.facilityType()) {
            case ADMIRALTY -> GuideHelpButtonSupport.Target.ADMIRALTY;
            case SHOP -> GuideHelpButtonSupport.Target.SHOP;
            case ENGINEERING -> GuideHelpButtonSupport.Target.ENGINEERING;
            case ACADEMY -> GuideHelpButtonSupport.Target.ACADEMY;
            case CANTEEN -> GuideHelpButtonSupport.Target.CANTEEN;
        };
    }

    protected boolean showBackToAdmiraltyButton(PlayerNpcLedgerData.Snapshot snap) {
        return menu.facilityType() != HarborFacilityType.ADMIRALTY
                && (menu.admiraltyPos() != null || snap.harbor().hasAdmiralty());
    }

    protected int verticalScalePadding() {
        return 8;
    }

    @Override
    protected void init() {
        int pad = verticalScalePadding();
        initScale(imageWidth, imageHeight + pad);
        super.init();
        if (pad >= 24) {
            topPos = Math.max(25, (height - imageHeight) / 2 + 12);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, partialTick, () -> renderHarborTooltips(g, smx, smy, mouseX, mouseY));
    }

    protected void renderHarborTooltips(GuiGraphics g, int scaledMouseX, int scaledMouseY, int screenMouseX, int screenMouseY) {
        ui.renderTooltips(g, font, scaledMouseX, scaledMouseY, screenMouseX, screenMouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (ui.click(smx, smy, button) || handleHarborMouseClicked(smx, smy, button)) {
            return true;
        }
        return superMouseClickedScaled(smx, smy, button);
    }

    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        return false;
    }

    protected boolean handleHarborMouseDragged(double smx, double smy, int button, double dx, double dy) {
        return false;
    }

    protected boolean handleHarborMouseReleased(double smx, double smy, int button) {
        return false;
    }

    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        double sdx = dx / screenScale;
        double sdy = dy / screenScale;
        if (handleHarborMouseDragged(smx, smy, button, sdx, sdy)) {
            return true;
        }
        return superMouseDraggedScaled(smx, smy, button, sdx, sdy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (handleHarborMouseReleased(smx, smy, button)) {
            return true;
        }
        return superMouseReleasedScaled(smx, smy, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (ui.scroll(smx, smy, scrollY) || handleHarborMouseScrolled(smx, smy, scrollY)) {
            return true;
        }
        return superMouseScrolledScaled(smx, smy, scrollX, scrollY);
    }

    protected final void renderHarborChrome(
            GuiGraphics g, NavalWindowStyle style, int mouseX, int mouseY, PlayerNpcLedgerData.Snapshot snap) {
        ui.begin(g, font, style, mouseX, mouseY);
        int x = leftPos;
        int y = topPos;
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        NavalGuiTheme.drawWindow(g, style, x, y, imageWidth, imageHeight);
        int rightLeft = renderHarborHeader(g, x, y, snap, liveCooldownSec, null);
        Component clamped = clampedWindowTitle(rightLeft - (x + 26));
        NavalGuiTheme.drawTitleBand(g, font, style, x, y, imageWidth, 68, clamped);
    }

    protected final Component clampedWindowTitle(int maxWidth) {
        Component fullTitle = menu.remoteMode()
                ? windowTitle().copy().append(Component.literal(" "))
                        .append(Component.translatable("gui.piranport.harbor.remote_badge"))
                : windowTitle();
        return Component.literal(NavalGuiTheme.shorten(font, fullTitle.getString(), Math.max(40, maxWidth)));
    }

    protected final boolean isRemoteReadOnly(PlayerNpcLedgerData.Snapshot snap) {
        return menu.remoteMode() && snap != null && !snap.harbor().harborLoaded();
    }

    protected final boolean isClientOp() {
        var player = minecraft != null ? minecraft.player : null;
        return player != null && player.hasPermissions(2);
    }

    protected static boolean isClientCreative() {
        var player = Minecraft.getInstance().player;
        return player != null && player.isCreative();
    }

    // 统一顶栏右侧按钮序列（`?` @ W-19、动态宽 `隐藏/传召`、动态宽 `返回提督府`、远程常载胶囊、可选锚点胶囊），返回最左缘 X。
    protected final int renderHarborHeader(
            GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap,
            int liveCooldownSec, @Nullable IntUnaryOperator anchorPillDrawer) {
        int btnY = y + NavalGuiTheme.HEADER_BTN_Y;
        int btnH = NavalGuiTheme.HEADER_BTN_H;
        int helpX = x + imageWidth - NavalGuiTheme.HELP_OFFSET_RIGHT;
        GuideHelpButtonSupport.drawHelpButton(ui, helpX, btnY, helpTarget());
        int nextRight = helpX - 3;

        if (showSummonButton() && menu.clientLocalAnchorLoaded()) {
            boolean visible = menu.clientNpcVisible();
            Component label = liveCooldownSec > 0
                    ? Component.literal(liveCooldownSec + "s")
                    : Component.translatable(visible ? "gui.piranport.harbor.hide_npc" : "gui.piranport.port_ella.summon");
            int sw = Math.max(32, font.width(label) + 6);
            int sx = nextRight - sw;
            ui.button(sx, btnY, sw, btnH, label, liveCooldownSec == 0, false, this::sendToggleNpcVisible);
            if (liveCooldownSec == 0 && visible && !snap.npcAlive()) {
                ui.tooltip(sx, btnY, sw, btnH, () -> List.of(
                        Component.translatable("gui.piranport.harbor.hide_npc_blocked_hint")));
            }
            nextRight = sx - 3;
        }

        if (showBackToAdmiraltyButton(snap)) {
            Component backLbl = Component.translatable("gui.piranport.harbor.back_admiralty");
            int bw = Math.max(44, font.width(backLbl) + 6);
            int bx = nextRight - bw;
            ui.button(bx, btnY, bw, btnH, backLbl, true, true,
                    () -> sendAction(PortNpcActionPayload.ActionType.SWITCH_FACILITY, HarborFacilityType.ADMIRALTY.actionId()));
            nextRight = bx - 3;
        }

        if (menu.remoteMode() && snap != null && snap.harbor().hasAdmiralty()) {
            var hub = snap.harbor();
            boolean chunkOn = hub.chunkLoadingEnabled();
            boolean loaded = hub.harborLoaded();
            boolean serverAllowed = hub.serverChunkLoadingAllowed();
            boolean canToggle = !hub.unowned() && (hub.isOwner() || isClientOp()) && (chunkOn || serverAllowed);
            Component pillLbl = chunkOn
                    ? Component.translatable("gui.piranport.harbor.chunkload_pill_on").withStyle(ChatFormatting.GREEN)
                    : (loaded
                            ? Component.translatable("gui.piranport.harbor.chunkload_pill_off")
                            : Component.translatable("gui.piranport.harbor.chunkload_pill_off_ro").withStyle(ChatFormatting.GOLD));
            int cw = Math.max(42, font.width(pillLbl) + 6);
            int cx = nextRight - cw;
            ui.button(cx, btnY, cw, btnH, pillLbl, canToggle, chunkOn,
                    () -> sendAction(PortNpcActionPayload.ActionType.TOGGLE_HARBOR_CHUNK_LOADING, PortNpcActionPayload.NONE_ID));
            ui.tooltip(cx, btnY, cw, btnH, () -> chunkLoadingTip(hub));
            nextRight = cx - 3;
        }

        if (anchorPillDrawer != null) {
            return anchorPillDrawer.applyAsInt(nextRight - 1);
        }
        return nextRight;
    }

    // 统一外探 26×25 物品图标页签（选中跳过点击、未选压暗 Z=200、状态点 Z=210/211、序号角标 Z=220 0.625F）。
    protected final void drawTopIconTab(
            GuiGraphics g, int tx, int ty, int w, int h, ItemStack icon,
            boolean selected, boolean enabled, int dotColor, String indexBadge,
            @Nullable Runnable onClick, Supplier<List<Component>> tooltipSupplier) {
        boolean hovered = enabled && ui.hovered(tx, ty, w, h);
        ManufacturingGuiStyle.drawTabShape(g, tx, ty, w, h, selected, hovered, true);
        g.renderFakeItem(icon, tx + 5, ty + 4);
        if (!enabled) {
            NavalGuiTheme.fillElevated(g, tx + 3, ty + 1, tx + w - 1, ty + h - 1, 0x66061320, 200.0F);
        } else if (!selected && !hovered) {
            NavalGuiTheme.fillElevated(g, tx + 5, ty + 4, tx + 21, ty + 20, 0x36142A3D, 200.0F);
        }
        if (dotColor != 0) {
            NavalGuiTheme.fillElevated(g, tx + 20, ty + 3, tx + 24, ty + 7, 0xFF132637, 210.0F);
            NavalGuiTheme.fillElevated(g, tx + 21, ty + 4, tx + 24, ty + 7, dotColor, 211.0F);
        }
        if (indexBadge != null && !indexBadge.isEmpty()) {
            NavalGuiTheme.drawCornerBadge(g, font, tx + w - 2, ty + h - 7, indexBadge,
                    selected ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED);
        }
        if (!selected && enabled && onClick != null) {
            ui.onClick(tx, ty, w, h, true, true, onClick);
        }
        ui.tooltip(tx, ty, w, h, tooltipSupplier);
    }

    // 统一 18×18 边框迷你 NPC 头像（128×128 高清三视图正脸头像直绘，配合 blur/clamp mcmeta 适配多档 GUI Scale）。
    protected final boolean drawMiniNpcAvatar(
            GuiGraphics g, int avX, int avY, int mouseX, int mouseY, ResourceLocation avatarTexture) {
        return drawMiniNpcAvatar(g, avX, avY, mouseX, mouseY, avatarTexture, 128, 128, 0, 0, 128, 128, false);
    }

    // 统一 18×18 边框迷你 NPC 头像（深海底 0xFF0E2638、悬停亮青边、Z=250.0F 防 3D 立绘穿模）。
    protected final boolean drawMiniNpcAvatar(
            GuiGraphics g, int avX, int avY, int mouseX, int mouseY,
            ResourceLocation texture, int texW, int texH, int u, int v, int uw, int vh, boolean hatOverlay) {
        boolean hovered = inRect(mouseX, mouseY, avX - 1, avY - 1, 18, 18);
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 250.0F);
        ManufacturingGuiStyle.outline(g, avX - 1, avY - 1, 18, 18, hovered ? COLOR_SELECTED : 0xFF4B8BB0);
        g.fill(avX, avY, avX + 16, avY + 16, 0xFF0E2638);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(texture, avX, avY, 16, 16, u, v, uw, vh, texW, texH);
        if (hatOverlay) {
            g.blit(texture, avX, avY, 16, 16, 40, 8, 8, 8, texW, texH);
        }
        RenderSystem.disableBlend();
        g.pose().popPose();
        return hovered;
    }

    protected final List<Component> buildNpcGreetingTooltip(
            String nameKey, ResourceLocation profileId, String fallbackKey,
            @Nullable PlayerNpcLedgerData.Snapshot snap, @Nullable Boolean hasCore, int liveCooldownSec) {
        List<Component> tip = new ArrayList<>(5);
        tip.add(Component.translatable(nameKey).withStyle(ChatFormatting.GOLD));
        Component greeting = resolveProfileGreeting(profileId, fallbackKey, snap, hasCore);
        tip.addAll(NavalGuiTheme.wrapTooltipLines(greeting.getString(), ChatFormatting.WHITE));
        if (liveCooldownSec > 0) {
            tip.add(Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec)
                    .withStyle(ChatFormatting.GOLD));
        }
        return tip;
    }

    protected final void renderEntityPortrait(
            GuiGraphics g, int x1, int y1, int x2, int y2, int pixelsPerBlock, LivingEntity entity) {
        EntityPortrait.render(g, x1, y1, x2, y2, pixelsPerBlock, entity, screenScale(), rawMouseX(), rawMouseY(), false);
    }

    protected static void renderScaledItem(GuiGraphics g, ItemStack stack, float x, float y, float scale, boolean slotBackdrop) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        if (slotBackdrop) {
            try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                g.renderFakeItem(stack, 0, 0);
            }
        } else {
            g.renderFakeItem(stack, 0, 0);
        }
        g.pose().popPose();
    }

    protected final List<Component> chunkLoadingTip(HarborHubSnapshot hub) {
        boolean on = hub.chunkLoadingEnabled();
        if (hub.unowned()) return List.of(Component.translatable("message.piranport.harbor.chunkload_requires_owner"));
        if (!on && !hub.serverChunkLoadingAllowed()) return List.of(Component.translatable("message.piranport.harbor.chunkload_disabled_by_server"));
        if (!hub.isOwner() && !isClientOp()) {
            return List.of(Component.translatable(on ? "gui.piranport.harbor.unload_owner" : "gui.piranport.harbor.load_owner"));
        }
        if (on) return List.of(Component.translatable("gui.piranport.harbor.chunkload_tip_title_on"));
        if (hub.chunkLoadingReplacements() > 0) {
            return List.of(Component.translatable("gui.piranport.harbor.chunkload_tip_online_only", hub.chunkLoadingReplacements())
                    .withStyle(ChatFormatting.YELLOW));
        }
        return List.of(Component.translatable("gui.piranport.harbor.chunkload_tip_title_off"),
                Component.translatable("gui.piranport.harbor.chunkload_tip_chunks",
                        HarborChunkLoadManager.countCoveredChunks(hub.admiraltyPos(), hub.activeRadius())));
    }

    protected final @Nullable List<Component> blockedActionTip(PlayerNpcLedgerData.Snapshot snap) {
        if (!menu.remoteMode()) {
            int seconds = NpcNetworking.liveClientCooldownSeconds();
            return seconds > 0 ? List.of(Component.translatable("gui.piranport.ui.wait", seconds)) : null;
        }
        if (!isRemoteReadOnly(snap)) return null;
        HarborHubSnapshot hub = snap.harbor();
        String key = HarborHubSnapshot.readOnlyReasonKey(hub.unowned(), hub.chunkLoadingEnabled(),
                hub.serverChunkLoadingAllowed(), hub.isOwner() || isClientOp());
        return Component.translatable(key).getString().lines().<Component>map(Component::literal).toList();
    }

    protected final List<Component> blessingTip(PlayerNpcLedgerData.Snapshot snap, int merit) {
        var unavailable = blockedActionTip(snap);
        if (unavailable != null) return unavailable;
        int cost = FlagshipBlessingMobEffect.MERIT_COST;
        List<Component> lines = new ArrayList<>();
        if (!isClientCreative()) {
            if (merit < cost) return List.of(UiAmounts.missing(UiAmounts.amount(cost - merit, ModItems.MERIT_MEDAL.get())));
            lines.add(UiAmounts.cost(UiAmounts.amount(cost, ModItems.MERIT_MEDAL.get())));
        }
        boolean active = minecraft.player.hasEffect(ModMobEffects.FLAGSHIP_BLESSING);
        lines.add(Component.translatable(active ? "gui.piranport.flagship_blessing.tip_cost" : "gui.piranport.flagship_blessing.tip_title",
                FlagshipBlessingMobEffect.DURATION_TICKS / 1200));
        if (!active) lines.add(Component.translatable("gui.piranport.flagship_blessing.tip_effect").withStyle(ChatFormatting.AQUA));
        return lines;
    }

    private static boolean hasCargo() {
        var self = ClientRiggingCache.self();
        return self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID && self.shipSize().isPresent();
    }

    protected static Component spaceTip(int free) {
        if (free == 0) return Component.translatable(hasCargo() ? "gui.piranport.ui.no_space" : "gui.piranport.ui.no_pack_space");
        return Component.translatable(hasCargo() ? "gui.piranport.ui.space" : "gui.piranport.ui.pack_space", free);
    }

    protected final int freeDeliverySlots() {
        var player = minecraft != null ? minecraft.player : null;
        if (player == null) return 0;
        Inventory inv = player.getInventory();
        int empty = 0;
        int limit = Math.min(36, inv.items.size());
        for (int i = 0; i < limit; i++) {
            if (inv.items.get(i).isEmpty()) empty++;
        }
        var self = ClientRiggingCache.self();
        return hasCargo() ? empty + self.shipSize().orElseThrow().cargo() - self.cargoOccupied() : empty;
    }

    protected final void sendToggleNpcVisible() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameMode != null) {
            mc.gameMode.handleInventoryButtonClick(menu.containerId, AbstractHarborFacilityMenu.BUTTON_TOGGLE_NPC_VISIBLE);
        }
    }

    protected final void sendAction(PortNpcActionPayload.ActionType type, ResourceLocation target) {
        NpcNetworking.sendAction(menu.containerId, type, target);
    }

    protected final void sendAction(PortNpcActionPayload.ActionType type, ResourceLocation target, int count) {
        NpcNetworking.sendAction(menu.containerId, type, target, count);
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

    protected static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return UiHitRecorder.contains(mx, my, x, y, w, h);
    }

    protected static void playClick() {
        UiFrame.playClick();
    }
}
