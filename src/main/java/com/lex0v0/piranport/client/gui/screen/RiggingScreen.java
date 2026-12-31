package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.gui.hud.HudLayoutConfigScreen;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.client.render.rigging.RiggingPreviewContext;
import com.lex0v0.piranport.client.render.rigging.RiggingRenderState;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingProficiency;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingTooltips;
import com.lex0v0.piranport.content.menu.RiggingMenu;
import com.lex0v0.piranport.network.payload.RiggingMenuActionPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ClassificationText;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

// 完整核心版舰装界面：364×228 本体加顶部 26×25 框外斜切图标页签，左栏常驻展示核心与燃油，右栏双页签共享固定背包。
public final class RiggingScreen extends ScaledContainerScreen<RiggingMenu> {
    private static final int WHITE = NavalGuiTheme.TEXT_MAIN, MUTED = NavalGuiTheme.TEXT_MUTED;
    private static final int SUBTLE = NavalGuiTheme.TEXT_DIM, GREEN = NavalGuiTheme.GREEN, AMBER = NavalGuiTheme.AMBER;
    private static final int WARMUP_FILL = 0x88362208, WARMUP_EDGE = 0xffe4b949;
    private static final int RELOAD_FILL = 0x880c3042, RELOAD_EDGE = 0xff52d4ff;
    private static final int QR_CD_FILL = 0x880e3b28, QR_CD_EDGE = 0xff4ee896;
    private static final int DC_CD_FILL = 0x883f151e, DC_CD_EDGE = 0xffff6e86;
    private static final int WINDOW_WIDTH = 364, WINDOW_HEIGHT = 228, VISUAL_TOTAL_HEIGHT = 252;
    private static final int CORE_SLOT_X = 15, CORE_SLOT_Y = 137;
    private static final int FUEL_BAR_X = 15, FUEL_BAR_Y = 185, FUEL_BAR_W = 155, FUEL_BAR_H = 16;

    private boolean customPointerCapture;
    private TabButton armamentTab;
    private TabButton cargoTab;
    private TransformButton transformButton;
    private Mk10GuardButton mk10GuardButton;
    private Button helpButton;
    private ResourceLocation cachedPreviewShipId;
    private RiggingCoreRules.IdentityStatus cachedPreviewStatus;
    private ItemStack cachedPreviewStack = ItemStack.EMPTY;

    public RiggingScreen(RiggingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WINDOW_WIDTH;
        this.imageHeight = WINDOW_HEIGHT;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.piranport.rigging." + key, args);
    }

    @Override
    protected void init() {
        initScale(WINDOW_WIDTH, VISUAL_TOTAL_HEIGHT);
        super.init();
        topPos = Math.max(25, topPos);
        armamentTab = addRenderableWidget(new TabButton(leftPos + 8, topPos - 24, RiggingMenu.Tab.ARMAMENT));
        cargoTab = addRenderableWidget(new TabButton(leftPos + 36, topPos - 24, RiggingMenu.Tab.CARGO));
        transformButton = addRenderableWidget(new TransformButton(leftPos + 80, topPos + 135, 96, 22));
        mk10GuardButton = addRenderableWidget(new Mk10GuardButton(leftPos + 307, topPos + 35, 47, 18));
        mk10GuardButton.syncState();
        addRenderableWidget(new HudLayoutButton(
                leftPos + WINDOW_WIDTH - GuideHelpButtonSupport.OFFSET_RIGHT - GuideHelpButtonSupport.SIZE - 2,
                topPos + GuideHelpButtonSupport.OFFSET_Y));
        helpButton = addRenderableWidget(GuideHelpButtonSupport.createWidget(
                leftPos + WINDOW_WIDTH - GuideHelpButtonSupport.OFFSET_RIGHT, topPos + GuideHelpButtonSupport.OFFSET_Y,
                () -> menu.summary().transformed()
                        ? GuideHelpButtonSupport.Target.ARTILLERY : GuideHelpButtonSupport.Target.RIGGING));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (mk10GuardButton != null) {
            mk10GuardButton.syncState();
        }
    }

    @Override
    public void removed() {
        ClientRiggingCache.setLastMenuTab((byte) menu.activeTab().ordinal());
        super.removed();
    }

    private void switchTab(RiggingMenu.Tab tab) {
        if (menu.activeTab() == tab) return;
        menu.setClientTabOptimistic(tab);
        if (mk10GuardButton != null) mk10GuardButton.syncState();
        ClientRiggingCache.setLastMenuTab((byte) tab.ordinal());
        PacketDistributor.sendToServer(RiggingMenuActionPayload.setTab(menu.containerId, (byte) tab.ordinal()));
        UiFrame.playClick();
    }

    private boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= leftPos + left && x < leftPos + left + w && y >= topPos + top && y < topPos + top + h;
    }

    private String shorten(String value, int maxWidth) {
        return NavalGuiTheme.shorten(font, value, maxWidth);
    }

    private static final ThreadLocal<DecimalFormat> NUMBER_FORMAT =
            ThreadLocal.withInitial(() -> new DecimalFormat("0.######", DecimalFormatSymbols.getInstance(Locale.ROOT)));

    private static String formatNumber(double value) {
        return NUMBER_FORMAT.get().format(value);
    }

    private ItemStack corePreviewIcon(PlayerRiggingSummary.SelfSummary summary) {
        if (!summary.hasCore()) {
            cachedPreviewStack = ItemStack.EMPTY;
            cachedPreviewShipId = null;
            cachedPreviewStatus = RiggingCoreRules.IdentityStatus.MISSING;
            return ItemStack.EMPTY;
        }
        ResourceLocation id = summary.shipId().orElse(null);
        RiggingCoreRules.IdentityStatus status = summary.identityStatus();
        if (cachedPreviewStack.isEmpty() || cachedPreviewStatus != status || !java.util.Objects.equals(cachedPreviewShipId, id)) {
            cachedPreviewStatus = status;
            cachedPreviewShipId = id;
            cachedPreviewStack = status == RiggingCoreRules.IdentityStatus.VALID && id != null
                    ? RiggingCoreRules.create(id)
                    : new ItemStack(ModItems.RIGGING_CORE.get());
        }
        return cachedPreviewStack;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        var summary = menu.summary();
        Component header = tr(menu.activeTab() == RiggingMenu.Tab.ARMAMENT ? "title.armament" : "title.cargo");
        int titleSpan = Math.max(90, font.width(header));
        // 先画未选中框外页签，再画主窗口外壳，选中页签在按钮层覆盖衔接蓝色标题带。
        if (armamentTab != null && menu.activeTab() != RiggingMenu.Tab.ARMAMENT) {
            armamentTab.drawTab(g, false, inside(mouseX, mouseY, 8, -24, 26, 25));
        }
        if (cargoTab != null && menu.activeTab() != RiggingMenu.Tab.CARGO) {
            cargoTab.drawTab(g, false, inside(mouseX, mouseY, 36, -24, 26, 25));
        }

        ManufacturingGuiStyle.shell(g, leftPos, topPos, imageWidth, imageHeight, titleSpan);
        g.drawString(font, header, leftPos + 9, topPos + 6, WHITE, false);
        g.fill(leftPos + 184, topPos + 24, leftPos + 185, topPos + 219, ManufacturingGuiStyle.DIVIDER);

        drawLeftColumn(g, summary, mouseX, mouseY);
        drawRightColumn(g, summary);
    }

    private void drawLeftColumn(GuiGraphics g, PlayerRiggingSummary.SelfSummary summary, int mouseX, int mouseY) {
        // 玩家模型预览凹框与 8px 网格（沿用原版全局鼠标跟转；切回真实屏幕坐标系对齐 enableScissor 裁剪框）。
        ManufacturingGuiStyle.previewGrid(g, leftPos + 9, topPos + 24, 66, 94);
        if (minecraft != null && minecraft.player != null) {
            int sx1 = Math.round((leftPos + 11) * screenScale);
            int sy1 = Math.round((topPos + 26) * screenScale);
            int sx2 = Math.round((leftPos + 73) * screenScale);
            int sy2 = Math.round((topPos + 116) * screenScale);
            int entitySize = Math.max(8, Math.round(26 * screenScale));
            List<Optional<ResourceLocation>> slotModels = new ArrayList<>(RiggingMenu.WEAPONS_COUNT);
            for (int i = 0; i < RiggingMenu.WEAPONS_COUNT; i++) {
                slotModels.add(EquipmentRules.definition(menu.getSlot(RiggingMenu.WEAPONS_START + i).getItem())
                        .map(def -> def.id()));
            }
            RiggingRenderState previewState = RiggingRenderState.forRiggingMenu(summary, slotModels);
            g.pose().pushPose();
            try {
                g.pose().scale(1.0F / screenScale, 1.0F / screenScale, 1.0F);
                RiggingPreviewContext.withPreview(previewState, () -> InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, sx1, sy1, sx2, sy2, entitySize, 0.0625F, rawMouseX, rawMouseY, minecraft.player));
            } finally {
                g.pose().popPose();
            }
        }

        // 身份与属性摘要凹框。
        ManufacturingGuiStyle.frame(g, leftPos + 80, topPos + 24, 96, 94);
        g.fill(leftPos + 84, topPos + 63, leftPos + 172, topPos + 64, NavalGuiTheme.SUB_DIVIDER);
        drawSummaryBox(g, summary);

        g.fill(leftPos + 9, topPos + 123, leftPos + 176, topPos + 124, ManufacturingGuiStyle.DIVIDER);

        // 虚拟核心槽（去外层嵌套凹框，直接落于海军底板并带悬停高亮）。
        ManufacturingGuiStyle.slot(g, leftPos + CORE_SLOT_X, topPos + CORE_SLOT_Y);
        boolean coreHovered = inside(mouseX, mouseY, CORE_SLOT_X, CORE_SLOT_Y, 18, 18);
        int ringColor = coreHovered ? NavalGuiTheme.SELECTED_BRIGHT
                : !summary.hasCore() ? ManufacturingGuiStyle.EDGE
                : summary.identityStatus() == RiggingCoreRules.IdentityStatus.VALID ? ManufacturingGuiStyle.SELECTED : AMBER;
        ManufacturingGuiStyle.outline(g, leftPos + CORE_SLOT_X - 1, topPos + CORE_SLOT_Y - 1, 20, 20, ringColor);
        ItemStack icon = corePreviewIcon(summary);
        if (!icon.isEmpty()) {
            try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                g.renderItem(icon, leftPos + CORE_SLOT_X + 1, topPos + CORE_SLOT_Y + 1);
            }
        }
        g.drawString(font, tr("core_label"), leftPos + 37, topPos + 136, MUTED, false);
        Component coreState = !summary.hasCore() ? tr("core_empty")
                : summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID ? tr("core_abnormal")
                : !menu.canReplaceOrExtractCore() ? tr("core_locked") : tr("core_equipped");
        int coreStateColor = !summary.hasCore() ? SUBTLE
                : summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID ? AMBER
                : !menu.canReplaceOrExtractCore() ? MUTED : GREEN;
        g.drawString(font, shorten(coreState.getString(), 36), leftPos + 37, topPos + 148, coreStateColor, false);

        // 横向带刻度燃油箱（去外层嵌套凹框，由分隔线与内凹油条本体直接承载）。
        g.fill(leftPos + 9, topPos + 167, leftPos + 176, topPos + 168, NavalGuiTheme.SUB_DIVIDER);
        g.drawString(font, tr("fuel_label"), leftPos + 15, topPos + 174, WHITE, false);
        String fuelText = summary.fuelAmount() + "/" + summary.fuelCapacity() + " mB";
        g.drawString(font, fuelText, leftPos + 170 - font.width(fuelText), topPos + 174, MUTED, false);
        ManufacturingGuiStyle.horizontalFuel(g, leftPos + FUEL_BAR_X, topPos + FUEL_BAR_Y, FUEL_BAR_W, FUEL_BAR_H,
                summary.fuelAmount(), summary.fuelCapacity());
        if (inside(mouseX, mouseY, FUEL_BAR_X, FUEL_BAR_Y, FUEL_BAR_W, FUEL_BAR_H) && !menu.getCarried().isEmpty()) {
            ManufacturingGuiStyle.outline(g, leftPos + FUEL_BAR_X, topPos + FUEL_BAR_Y, FUEL_BAR_W, FUEL_BAR_H, NavalGuiTheme.SELECTED_BRIGHT);
        }
        Component fuelHint = !summary.hasCore() ? tr("fuel_hint.no_core")
                : summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID ? tr("fuel_hint.abnormal")
                : !menu.canDrainFuel() ? tr("fuel_hint.no_drain") : tr("fuel_hint.default");
        String shortHint = shorten(fuelHint.getString(), 158);
        g.drawString(font, shortHint, leftPos + 92 - font.width(shortHint) / 2, topPos + 206, SUBTLE, false);
    }

    private void drawSummaryBox(GuiGraphics g, PlayerRiggingSummary.SelfSummary summary) {
        if (!summary.hasCore()) {
            g.fill(leftPos + 85, topPos + 31, leftPos + 89, topPos + 35, 0xff537288);
            g.drawString(font, shorten(tr("no_core_hint").getString(), 80), leftPos + 92, topPos + 29, MUTED, false);
            drawStatRows(g, 0, 0, 0, false);
            return;
        }
        if (summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
            g.fill(leftPos + 85, topPos + 31, leftPos + 89, topPos + 35, AMBER);
            g.drawString(font, shorten(tr("abnormal_title").getString(), 80), leftPos + 92, topPos + 29, AMBER, false);
            String reason = tr("invalid." + summary.identityStatus().name().toLowerCase(Locale.ROOT)).getString();
            g.drawString(font, shorten(reason, 86), leftPos + 85, topPos + 41, MUTED, false);
            String prof = tr("proficiency", summary.proficiency(), RiggingProficiency.MAX).getString();
            g.drawString(font, shorten(prof, 86), leftPos + 85, topPos + 52, WHITE, false);
            drawStatRows(g, 0, 0, 0, false);
            return;
        }
        ShipDefinition ship = summary.shipId().map(ShipDefinitions::byId).orElse(null);
        g.fill(leftPos + 85, topPos + 31, leftPos + 89, topPos + 35, ManufacturingGuiStyle.SELECTED);
        String nameText = ship != null ? Component.translatable(ship.translationKey()).getString() : summary.shipId().map(ResourceLocation::toString).orElse("?");
        g.drawString(font, shorten(nameText, 79), leftPos + 92, topPos + 29, RiggingCoreItem.NAME_COLOR, false);
        if (ship != null) {
            g.drawString(font, shorten(ClassificationText.ship(ship).getString(), 86), leftPos + 85, topPos + 40, MUTED, false);
        }
        String prof = tr("proficiency", summary.proficiency(), RiggingProficiency.MAX).getString();
        g.drawString(font, shorten(prof, 86), leftPos + 85, topPos + 52, WHITE, false);
        drawStatRows(g, summary.totalStats().durability(), summary.totalStats().armor(), summary.totalStats().speed(), true);
    }

    private void drawStatRows(GuiGraphics g, double durability, double armor, double speed, boolean valid) {
        g.drawString(font, tr("stat.durability"), leftPos + 85, topPos + 68, MUTED, false);
        String durText = valid ? "+" + formatNumber(durability) : "--";
        g.drawString(font, durText, leftPos + 171 - font.width(durText), topPos + 68, valid ? WHITE : SUBTLE, false);

        g.drawString(font, tr("stat.armor"), leftPos + 85, topPos + 79, MUTED, false);
        String armText = valid ? "+" + formatNumber(armor) : "--";
        g.drawString(font, armText, leftPos + 171 - font.width(armText), topPos + 79, valid ? WHITE : SUBTLE, false);

        g.drawString(font, tr("stat.speed"), leftPos + 85, topPos + 90, MUTED, false);
        String spdText = valid ? tr("stat.speed_value", String.format(Locale.ROOT, "%.2f", speed)).getString() : "--";
        g.drawString(font, shorten(spdText, 64), leftPos + 171 - font.width(shorten(spdText, 64)), topPos + 90, valid ? WHITE : SUBTLE, false);

        String note = tr("panel_stats_note").getString();
        var overweight = menu.summary().overweightLevel();
        if (valid && overweight.isOverweight()) {
            String ow = tr("overweight." + overweight.name().toLowerCase(Locale.ROOT)).getString();
            int owColor = overweight == com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.OverweightLevel.HEAVY
                    ? NavalGuiTheme.RED : AMBER;
            String shortOw = shorten(ow, 86);
            g.drawString(font, shortOw, leftPos + 128 - font.width(shortOw) / 2, topPos + 105, owColor, false);
        } else {
            String shortNote = shorten(note, 86);
            g.drawString(font, shortNote, leftPos + 128 - font.width(shortNote) / 2, topPos + 105, SUBTLE, false);
        }
    }

    private void drawRightColumn(GuiGraphics g, PlayerRiggingSummary.SelfSummary summary) {
        if (menu.activeTab() == RiggingMenu.Tab.ARMAMENT) {
            int wCap = menu.regionCapacity(RiggingRegion.WEAPONS);
            int eCap = menu.regionCapacity(RiggingRegion.EQUIPMENT);
            int aCap = menu.regionCapacity(RiggingRegion.AMMUNITION);

            g.drawString(font, tr("section.weapons"), leftPos + 194, topPos + 24, WHITE, false);
            String wCount = summary.weaponOccupied() + "/" + wCap;
            g.drawString(font, wCount, leftPos + 300 - font.width(wCount), topPos + 24, MUTED, false);

            g.drawString(font, tr("section.equipment"), leftPos + 194, topPos + 56, WHITE, false);
            String eCount = summary.equipmentOccupied() + "/" + eCap;
            g.drawString(font, eCount, leftPos + 264 - font.width(eCount), topPos + 56, MUTED, false);

            g.drawString(font, tr("section.ammunition"), leftPos + 194, topPos + 88, WHITE, false);
            String orderHint = tr("section.ammo_order").getString();
            int hintX = leftPos + 198 + font.width(tr("section.ammunition"));
            String aCount = summary.ammunitionOccupied() + "/" + aCap;
            int maxHintW = Math.max(0, leftPos + 354 - font.width(aCount) - 4 - hintX);
            if (maxHintW > 12) {
                g.drawString(font, shorten(orderHint, maxHintW), hintX, topPos + 88, SUBTLE, false);
            }
            g.drawString(font, aCount, leftPos + 354 - font.width(aCount), topPos + 88, MUTED, false);

            for (int i = RiggingMenu.WEAPONS_START; i < RiggingMenu.CARGO_START; i++) {
                drawRiggingSlotBase(g, (RiggingMenu.RiggingRegionSlot) menu.getSlot(i));
            }
        } else {
            int cCap = menu.regionCapacity(RiggingRegion.CARGO);
            g.drawString(font, tr("section.cargo"), leftPos + 194, topPos + 24, WHITE, false);
            String cCount = summary.cargoOccupied() + "/" + cCap;
            g.drawString(font, cCount, leftPos + 354 - font.width(cCount), topPos + 24, MUTED, false);
            for (int i = RiggingMenu.CARGO_START; i < RiggingMenu.RIGGING_SLOT_COUNT; i++) {
                drawRiggingSlotBase(g, (RiggingMenu.RiggingRegionSlot) menu.getSlot(i));
            }
        }

        // 玩家物品栏分隔线与固定 36 格槽位。
        g.fill(leftPos + 193, topPos + 130, leftPos + 355, topPos + 131, ManufacturingGuiStyle.DIVIDER);
        g.drawString(font, playerInventoryTitle, leftPos + 194, topPos + 133, MUTED, false);
        for (int i = RiggingMenu.PLAYER_MAIN_START; i < RiggingMenu.TOTAL_SLOTS; i++) {
            Slot slot = menu.getSlot(i);
            ManufacturingGuiStyle.slot(g, leftPos + slot.x - 1, topPos + slot.y - 1);
        }
    }

    private void drawRiggingSlotBase(GuiGraphics g, RiggingMenu.RiggingRegionSlot slot) {
        if (slot.isUnlockedByCore()) {
            ManufacturingGuiStyle.slot(g, leftPos + slot.x - 1, topPos + slot.y - 1);
        } else {
            ManufacturingGuiStyle.unavailableSlot(g, leftPos + slot.x - 1, topPos + slot.y - 1);
        }
    }

    private long calibratedNow() {
        return minecraft != null && minecraft.level != null
                ? ClientRiggingCache.calibratedOverworldTick(minecraft.level.getGameTime())
                : 0L;
    }

    private static void drawSlotCooldownBar(GuiGraphics g, int x, int y, float ratio, int fillColor, int edgeColor) {
        float clamped = Math.clamp(ratio, 0.0F, 1.0F);
        if (clamped <= 0.0F) return;
        int h = Math.max(1, Math.round(16 * clamped));
        g.fill(x, y + 16 - h, x + 16, y + 16, fillColor);
        g.fill(x, y + 16 - h, x + 16, y + 16 - h + 1, edgeColor);
    }

    private static void drawConsumableCooldownBar(GuiGraphics g, Slot slot, PlayerRiggingSummary.SelfSummary summary, long now) {
        ItemStack stack = slot.getItem();
        if (stack.is(ModItems.QUICK_REPAIR.get())) {
            long end = summary.quickRepairCooldownEndTick();
            if (end > now) {
                float ratio = (end - now) / (float) Math.max(1, summary.quickRepairCooldownTicks());
                drawSlotCooldownBar(g, slot.x, slot.y, ratio, QR_CD_FILL, QR_CD_EDGE);
            }
        } else if (stack.is(ModItems.DAMAGE_CONTROL.get())) {
            long end = summary.damageControlCooldownEndTick();
            if (end > now) {
                float ratio = (end - now) / (float) EquipmentSurvivalMath.DAMAGE_CONTROL_COOLDOWN_TICKS;
                drawSlotCooldownBar(g, slot.x, slot.y, ratio, DC_CD_FILL, DC_CD_EDGE);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // 在物品图标上方叠画策略暂锁罩层、4s 预热（琥珀金）、武器/副炮装填（冰蓝）与快修/损管冷却读条（翠绿/珊瑚红）。
        var summary = menu.summary();
        long now = calibratedNow();
        long totalWarmup = Math.max(1L, menu.hotSwapWarmupTicks());
        g.pose().pushPose();
        g.pose().translate(0, 0, 260);
        if (summary.hasCore() && !menu.canReplaceOrExtractCore()) {
            ManufacturingGuiStyle.policyLockOverlay(g, CORE_SLOT_X, CORE_SLOT_Y);
        }
        for (int i = 0; i < RiggingMenu.TOTAL_SLOTS; i++) {
            Slot rawSlot = menu.getSlot(i);
            if (!rawSlot.isActive()) continue;
            if (rawSlot instanceof RiggingMenu.RiggingRegionSlot slot) {
                if (slot.isPolicyLocked()
                        || (slot.region == RiggingRegion.WEAPONS && summary.isAircraftSlotLocked(slot.localSlot))) {
                    ManufacturingGuiStyle.policyLockOverlay(g, slot.x - 1, slot.y - 1);
                    continue;
                }
                if (!slot.hasItem()) continue;
                boolean covered = false;
                if (slot.region == RiggingRegion.WEAPONS || slot.region == RiggingRegion.EQUIPMENT) {
                    long warmupEnd = menu.slotWarmupEndTick(slot.region, slot.localSlot);
                    if (warmupEnd > now) {
                        drawSlotCooldownBar(g, slot.x, slot.y, (warmupEnd - now) / (float) totalWarmup, WARMUP_FILL, WARMUP_EDGE);
                        covered = true;
                    } else {
                        long reloadEnd = slot.region == RiggingRegion.WEAPONS
                                ? summary.combat().reloadEndTick(slot.localSlot)
                                : summary.secondaryReloadEndTick(slot.localSlot);
                        if (reloadEnd > now) {
                            long totalReload = Math.max(1L, slot.region == RiggingRegion.WEAPONS
                                    ? summary.combat().reloadDurationTicks(slot.localSlot)
                                    : summary.secondaryReloadDurationTicks(slot.localSlot));
                            drawSlotCooldownBar(g, slot.x, slot.y, (reloadEnd - now) / (float) totalReload, RELOAD_FILL, RELOAD_EDGE);
                            covered = true;
                        }
                    }
                    if (slot.region == RiggingRegion.WEAPONS && summary.isWeaponSlotUnfit(slot.localSlot)) {
                        g.fill(slot.x + 11, slot.y, slot.x + 16, slot.y + 6, 0xdd362008);
                        g.fill(slot.x + 13, slot.y + 1, slot.x + 14, slot.y + 4, 0xfff0a030);
                        g.fill(slot.x + 13, slot.y + 5, slot.x + 14, slot.y + 6, 0xfff0a030);
                    }
                }
                if (!covered) {
                    drawConsumableCooldownBar(g, slot, summary, now);
                }
            } else if (rawSlot.hasItem()) {
                drawConsumableCooldownBar(g, rawSlot, summary, now);
            }
        }
        g.pose().popPose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.rawMouseX = mouseX;
        this.rawMouseY = mouseY;
        int mx = (int) (mouseX / screenScale), my = (int) (mouseY / screenScale);
        g.pose().pushPose();
        g.pose().scale(screenScale, screenScale, 1.0F);
        superRenderScaled(g, mx, my, partialTick);
        g.pose().popPose();

        runWithRawScreenSize(() -> {
            if (hoveredSlot != null && hoveredSlot.hasItem()) {
                renderTooltip(g, mouseX, mouseY);
            } else {
                drawCustomTooltips(g, mx, my, mouseX, mouseY);
            }
        });
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        var summary = menu.summary();
        long now = calibratedNow();
        if (hoveredSlot instanceof RiggingMenu.RiggingRegionSlot regionSlot) {
            if (regionSlot.region == RiggingRegion.WEAPONS && summary.isAircraftSlotLocked(regionSlot.localSlot)) {
                lines.add(tr("slot_aircraft_locked").copy().withStyle(ChatFormatting.GOLD));
            } else if (regionSlot.isPolicyLocked()) {
                lines.add(tr("slot_policy_locked").copy().withStyle(ChatFormatting.GOLD));
            } else if (regionSlot.region == RiggingRegion.WEAPONS || regionSlot.region == RiggingRegion.EQUIPMENT) {
                long rem = menu.slotWarmupEndTick(regionSlot.region, regionSlot.localSlot) - now;
                if (rem > 0L) {
                    lines.add(tr("slot_warming_up", formatNumber(rem / 20.0)).copy().withStyle(ChatFormatting.GOLD));
                } else {
                    long reloadEnd = regionSlot.region == RiggingRegion.WEAPONS
                            ? summary.combat().reloadEndTick(regionSlot.localSlot)
                            : summary.secondaryReloadEndTick(regionSlot.localSlot);
                    long reloadRem = reloadEnd - now;
                    if (reloadRem > 0L) {
                        lines.add(tr("slot_reloading", formatNumber(reloadRem / 20.0)).copy().withStyle(ChatFormatting.AQUA));
                    }
                }
                if (regionSlot.region == RiggingRegion.WEAPONS && summary.isWeaponSlotUnfit(regionSlot.localSlot)) {
                    lines.add(tr("slot_unfit").copy().withStyle(ChatFormatting.GOLD));
                    boolean light = summary.equippedTactics().contains(CoreTacticMath.LIGHT_EQUIPMENT);
                    Component penalty = light && NpcCatalog.coreTactic(CoreTacticMath.LIGHT_EQUIPMENT).isEmpty()
                            ? tr("slot_unfit_unknown")
                            : tr("slot_unfit_penalty",
                                    formatNumber((CoreTacticRuntime.unfitReloadMultiplier(light) - 1.0) * 100),
                                    formatNumber((CoreTacticRuntime.unfitDispersionMultiplier(light) - 1.0) * 100));
                    lines.add(penalty.copy().withStyle(ChatFormatting.GOLD));
                }
            }
        }
        if (stack.is(ModItems.QUICK_REPAIR.get())) {
            long rem = summary.quickRepairCooldownEndTick() - now;
            if (rem > 0L) {
                lines.add(tr("quick_repair_cooldown", String.format(Locale.ROOT, "%.1f", rem / 20.0)).copy().withStyle(ChatFormatting.GREEN));
            }
        } else if (stack.is(ModItems.DAMAGE_CONTROL.get())) {
            long rem = summary.damageControlCooldownEndTick() - now;
            if (rem > 0L) {
                lines.add(tr("damage_control_cooldown", String.format(Locale.ROOT, "%.1f", rem / 20.0)).copy().withStyle(ChatFormatting.RED));
            }
        }
        return lines;
    }

    private void drawCustomTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {
        List<Component> lines = new ArrayList<>();
        var summary = menu.summary();
        if (inside(mx, my, 8, -24, 26, 25)) {
            lines.add(tr("tab.armament"));
        } else if (inside(mx, my, 36, -24, 26, 25)) {
            lines.add(tr("tab.cargo"));
        } else if (inside(mx, my, CORE_SLOT_X, CORE_SLOT_Y, 18, 18)) {
            buildCoreSlotTooltip(lines, summary);
        } else if (mk10GuardButton != null && mk10GuardButton.visible && inside(mx, my, 307, 35, 47, 18)) {
            int guardTicks = com.lex0v0.piranport.Config.mk10AutoGuardCooldownTicks();
            String guardSec = (guardTicks % 20 == 0)
                    ? Integer.toString(guardTicks / 20)
                    : String.format(java.util.Locale.ROOT, "%.1f", guardTicks / 20.0);
            lines.add(tr("mk10_guard_tooltip", guardSec));
        } else if (inside(mx, my, 80, 135, 96, 22)) {
            buildTransformTooltip(lines, summary);
        } else if (inside(mx, my, FUEL_BAR_X, FUEL_BAR_Y, FUEL_BAR_W, FUEL_BAR_H)) {
            buildFuelTooltip(lines, summary);
        } else if (inside(mx, my, 80, 26, 94, 24) && summary.hasCore() && summary.identityStatus() == RiggingCoreRules.IdentityStatus.VALID) {
            summary.shipId().map(ShipDefinitions::byId).ifPresent(ship -> {
                lines.add(Component.translatable(ship.translationKey()).withStyle(style -> style.withColor(RiggingCoreItem.NAME_COLOR)));
                lines.add(ClassificationText.ship(ship).copy().withStyle(ChatFormatting.GRAY));
            });
        } else if (inside(mx, my, 85, 104, 86, 11) && menu.isCoreValid() && summary.overweightLevel().isOverweight()) {
            lines.add(tr("overweight." + summary.overweightLevel().name().toLowerCase(Locale.ROOT)));
        } else if (hoveredSlot instanceof RiggingMenu.RiggingRegionSlot regionSlot && !regionSlot.hasItem()) {
            buildEmptyRiggingSlotTooltip(lines, regionSlot, summary);
        }
        if (!lines.isEmpty()) {
            g.renderComponentTooltip(font, lines, screenX, screenY);
        }
    }

    private void buildCoreSlotTooltip(List<Component> lines, PlayerRiggingSummary.SelfSummary summary) {
        if (!summary.hasCore()) {
            if (!menu.canReplaceOrExtractCore()) lines.add(tr("core_slot.locked_empty").copy().withStyle(ChatFormatting.GOLD));
            return;
        }
        if (summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
            lines.add(tr("abnormal_title").copy().withStyle(ChatFormatting.GOLD));
            lines.add(tr("invalid." + summary.identityStatus().name().toLowerCase(Locale.ROOT)).copy().withStyle(ChatFormatting.RED));
            addCoreAction(lines, summary, "core_slot.abnormal_hint");
            return;
        }
        ShipDefinition ship = summary.shipId().map(ShipDefinitions::byId).orElse(null);
        if (ship != null) {
            lines.add(Component.translatable(ship.translationKey()).withStyle(style -> style.withColor(RiggingCoreItem.NAME_COLOR)));
            lines.add(ClassificationText.ship(ship).copy().withStyle(ChatFormatting.GRAY));
        }
        lines.add(tr("proficiency", summary.proficiency(), RiggingProficiency.MAX).copy().withStyle(ChatFormatting.GRAY));
        summary.shipSize().ifPresent(size -> RiggingTooltips.appendCapacity(lines, size, summary.fuelAmount(),
                summary.weaponOccupied(), summary.equipmentOccupied(), summary.ammunitionOccupied(), summary.cargoOccupied()));
        addCoreAction(lines, summary, "core_slot.controls");
    }

    private void addCoreAction(List<Component> lines, PlayerRiggingSummary.SelfSummary summary, String action) {
        if (menu.canReplaceOrExtractCore()) {
            lines.add(tr(action).copy().withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(tr(summary.transformed() ? "core_slot.locked_hint" : "core_slot.await_aircraft")
                    .copy().withStyle(ChatFormatting.GOLD));
        }
    }

    private void buildTransformTooltip(List<Component> lines, PlayerRiggingSummary.SelfSummary summary) {
        boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
        long now = calibratedNow();
        long remCd = Math.max(0L, summary.cooldownEndTick() - now);
        if (!summary.hasCore()) {
            lines.add(tr("no_core_hint").copy().withStyle(ChatFormatting.GRAY));
        } else if (summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
            lines.add(tr("invalid." + summary.identityStatus().name().toLowerCase(Locale.ROOT)).copy().withStyle(ChatFormatting.RED));
        } else if (!creative && remCd > 0L) {
            lines.add(tr("transform_cooldown", (int) Math.ceil(remCd / 20.0)).copy().withStyle(ChatFormatting.GOLD));
        } else if (!summary.transformed() && !creative && summary.fuelAmount() < menu.minTransformFuelMb()) {
            lines.add(tr("transform_low_fuel", menu.minTransformFuelMb() - summary.fuelAmount()).copy().withStyle(ChatFormatting.RED));
        } else if (!summary.transformed()) {
            lines.add(tr("transform_hint").copy().withStyle(ChatFormatting.GRAY));
        }
    }

    private void buildFuelTooltip(List<Component> lines, PlayerRiggingSummary.SelfSummary summary) {
        if (!summary.hasCore()) {
            lines.add(tr("fuel_hint.no_core").copy().withStyle(ChatFormatting.GRAY));
            return;
        }
        if (summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
            lines.add(tr("fuel_hint.abnormal").copy().withStyle(ChatFormatting.RED));
            return;
        }
        int fuel = summary.fuelAmount();
        int capacity = summary.fuelCapacity();
        lines.add(tr("fuel_tooltip.amount", TankTransferTooltip.number(fuel), TankTransferTooltip.number(capacity)));
        ItemStack carried = menu.getCarried();
        if (!RiggingMenu.isAircraftItem(carried)) {
            TankTransferTooltip.fuel(lines, carried, fuel, capacity, menu.canDrainFuel());
            return;
        }
        int reserve = menu.aircraftRefuelReserveMb();
        boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
        if (creative || fuel > reserve) {
            lines.add(tr("fuel_tooltip.aircraft_auto").copy().withStyle(ChatFormatting.GRAY));
        } else if (capacity <= reserve) {
            lines.add(tr("fuel_tooltip.aircraft_reserve_limit").copy().withStyle(ChatFormatting.GOLD));
        } else {
            lines.add(tr("fuel_tooltip.aircraft_reserve_paused", TankTransferTooltip.number(reserve - fuel + 1))
                    .copy().withStyle(ChatFormatting.GOLD));
        }
    }

    private void buildEmptyRiggingSlotTooltip(List<Component> lines, RiggingMenu.RiggingRegionSlot slot, PlayerRiggingSummary.SelfSummary summary) {
        if (!summary.hasCore()) return;
        if (summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID) {
            lines.add(tr("invalid." + summary.identityStatus().name().toLowerCase(Locale.ROOT)).copy().withStyle(ChatFormatting.RED));
        } else if (!slot.isUnlockedByCore()) {
            ShipSize required = RiggingMenu.requiredShipSize(slot.region, slot.localSlot);
            String key = required == ShipSize.LARGE ? "slot_requires_size_only" : "slot_requires_size";
            lines.add(tr(key, Component.translatable(required.translationKey())).copy().withStyle(ChatFormatting.GRAY));
        } else if (slot.region == RiggingRegion.WEAPONS && summary.isAircraftSlotLocked(slot.localSlot)) {
            lines.add(tr("slot_aircraft_locked").copy().withStyle(ChatFormatting.GOLD));
        } else if (slot.isPolicyLocked()) {
            lines.add(tr("slot_policy_locked").copy().withStyle(ChatFormatting.GOLD));
        }
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {
        // 武装页签且核心槽为空时，Shift 点击背包合法核心改走专用装核事务，与原版 quickMoveStack 严格互斥。
        if (type == ClickType.QUICK_MOVE && slot != null
                && slot.index >= RiggingMenu.PLAYER_MAIN_START && slot.index < RiggingMenu.TOTAL_SLOTS
                && menu.activeTab() == RiggingMenu.Tab.ARMAMENT
                && !menu.summary().hasCore()
                && menu.canReplaceOrExtractCore()
                && PlayerRiggingRules.canInsertCore(slot.getItem())) {
            PacketDistributor.sendToServer(RiggingMenuActionPayload.equipCoreFromMenuSlot(menu.containerId, slot.index, menu.coreRevision()));
            return;
        }
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    @Override
    protected boolean isInsideExtraBounds(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return isInsideTopTabStrip(mouseX, mouseY, guiLeft, guiTop, 8, -24, 2, 26, 25, 28);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        double sx = x / screenScale, sy = y / screenScale;
        if (button == 0 && inside(sx, sy, CORE_SLOT_X, CORE_SLOT_Y, 18, 18)) {
            customPointerCapture = true;
            UiFrame.playClick();
            if (Screen.hasShiftDown()) {
                PacketDistributor.sendToServer(RiggingMenuActionPayload.extractCore(menu.containerId, menu.coreRevision()));
            } else {
                PacketDistributor.sendToServer(RiggingMenuActionPayload.swapCoreWithCarried(menu.containerId, menu.coreRevision()));
            }
            return true;
        }
        if ((button == 0 || button == 1) && inside(sx, sy, FUEL_BAR_X, FUEL_BAR_Y, FUEL_BAR_W, FUEL_BAR_H) && !menu.getCarried().isEmpty()) {
            customPointerCapture = true;
            UiFrame.playClick();
            PacketDistributor.sendToServer(RiggingMenuActionPayload.fuelTransfer(
                    menu.containerId, button == 0, menu.coreRevision(), button == 0 && Screen.hasShiftDown()));
            return true;
        }
        return superMouseClickedScaled(sx, sy, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (customPointerCapture) return true;
        return superMouseDraggedScaled(x / screenScale, y / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (customPointerCapture) {
            customPointerCapture = false;
            return true;
        }
        return superMouseReleasedScaled(x / screenScale, y / screenScale, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ModClientEvents.OPEN_RIGGING_KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // 船坞/开发工厂同款 26×25 顶部框外斜切图标页签。
    private final class TabButton extends Button {
        private final RiggingMenu.Tab tab;

        TabButton(int x, int y, RiggingMenu.Tab tab) {
            super(x, y, 26, 25, tr(tab == RiggingMenu.Tab.ARMAMENT ? "tab.armament" : "tab.cargo"), b -> switchTab(tab), DEFAULT_NARRATION);
            this.tab = tab;
        }

        void drawTab(GuiGraphics g, boolean selected, boolean hovered) {
            ManufacturingGuiStyle.drawTabShape(g, getX(), getY(), width, height, selected, hovered, true);
            int iconColor = selected ? WHITE : 0xff9fb8c9;
            if (tab == RiggingMenu.Tab.ARMAMENT) {
                g.fill(getX() + 6, getY() + 14, getX() + 20, getY() + 18, iconColor);
                g.fill(getX() + 8, getY() + 10, getX() + 17, getY() + 15, selected ? WHITE : 0xffb3c9d9);
                g.fill(getX() + 16, getY() + 9, getX() + 22, getY() + 11, iconColor);
                g.fill(getX() + 16, getY() + 12, getX() + 21, getY() + 13, 0xff8ea9bc);
            } else {
                ManufacturingGuiStyle.outline(g, getX() + 6, getY() + 8, 14, 11, iconColor);
                g.fill(getX() + 6, getY() + 12, getX() + 20, getY() + 13, iconColor);
                g.fill(getX() + 11, getY() + 11, getX() + 15, getY() + 14, selected ? WHITE : 0xffb3c9d9);
            }
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (menu.activeTab() == tab) {
                drawTab(g, true, isHoveredOrFocused());
            }
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            // 仅在实际切换页签时于 switchTab 播放点击音，重复点击当前页签保持安静。
        }
    }

    private void sendTransformIntent() {
        var summary = menu.summary();
        PacketDistributor.sendToServer(RiggingMenuActionPayload.setTransform(
                menu.containerId, !summary.transformed(), menu.coreRevision()));
    }

    // 正式变身按钮：按核心状态、燃油门槛、冷却与变身态展示四态并发送显式进入/解除意图。
    private final class TransformButton extends Button {
        TransformButton(int x, int y, int width, int height) {
            super(x, y, width, height, tr("transform_button"), b -> sendTransformIntent(), DEFAULT_NARRATION);
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            UiFrame.playClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            var summary = menu.summary();
            boolean creative = minecraft != null && minecraft.player != null && minecraft.player.isCreative();
            long now = calibratedNow();
            long remCd = Math.max(0L, summary.cooldownEndTick() - now);
            boolean validCore = summary.hasCore() && summary.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;
            boolean blockedByCd = !creative && remCd > 0L;
            boolean blockedByFuel = !summary.transformed() && !creative && summary.fuelAmount() < menu.minTransformFuelMb();
            this.active = validCore && !blockedByCd && !blockedByFuel;

            Component labelComp = tr(summary.transformed() ? "detransform_button" : "transform_button");
            String label = shorten(labelComp.getString(), width - (this.active ? 10 : 18));
            boolean hovered = this.active && isHoveredOrFocused();
            ManufacturingGuiStyle.button(g, getX(), getY(), width, height, this.active, hovered);
            if (!this.active) {
                int totalW = 8 + font.width(label);
                int startX = getX() + (width - totalW) / 2;
                ManufacturingGuiStyle.drawPadlock(g, startX, getY() + 7, 0xff7a95a8);
                g.drawString(font, label, startX + 9, getY() + 7, 0xff7a95a8, false);
            } else {
                int textColor = summary.transformed() ? AMBER : WHITE;
                g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + 7, textColor, false);
            }
        }
    }

    private boolean hasInstalledMk10Slot() {
        for (int i = 0; i < RiggingMenu.WEAPONS_COUNT; i++) {
            ItemStack stack = menu.getSlot(RiggingMenu.WEAPONS_START + i).getItem();
            if (!stack.isEmpty() && EquipmentRules.definition(stack)
                    .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                    .map(WeaponCombatSpec::isAntiAirMissile)
                    .orElse(false)) {
                return true;
            }
        }
        return false;
    }

    // 标题栏 HUD 布局编辑直达按钮（紧邻 `?` 指南左侧；按 HarborGuideScreen 惯例不回传已关闭容器屏）。
    private final class HudLayoutButton extends Button {
        HudLayoutButton(int x, int y) {
            super(x, y, GuideHelpButtonSupport.SIZE, GuideHelpButtonSupport.SIZE, Component.empty(), btn -> {
                if (minecraft != null) {
                    minecraft.setScreen(new HudLayoutConfigScreen(null));
                }
            }, DEFAULT_NARRATION);
            setTooltip(Tooltip.create(Component.translatable("gui.piranport.hud_layout.open_tooltip")));
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            UiFrame.playClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hov = isHoveredOrFocused();
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY,
                    getX(), getY(), width, height, Component.empty(), hov, active, false);
            int c = hov ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED;
            int x0 = getX() + 3, y0 = getY() + 3, x1 = getX() + width - 3, y1 = getY() + height - 3;
            g.fill(x0, y0, x0 + 3, y0 + 1, c);
            g.fill(x0, y0, x0 + 1, y0 + 3, c);
            g.fill(x1 - 3, y0, x1, y0 + 1, c);
            g.fill(x1 - 1, y0, x1, y0 + 3, c);
            g.fill(x0, y1 - 1, x0 + 3, y1, c);
            g.fill(x0, y1 - 3, x0 + 1, y1, c);
            g.fill(x1 - 3, y1 - 1, x1, y1, c);
            g.fill(x1 - 1, y1 - 3, x1, y1, c);
            g.fill(getX() + 6, getY() + 6, getX() + 8, getY() + 8, hov ? AMBER : c);
        }
    }

    // MK-10 自动反导警戒开关：仅在武装页签且核心装有 mk10_launcher 时显示，避免占满无导弹舰种布局。
    private final class Mk10GuardButton extends Button {
        Mk10GuardButton(int x, int y, int width, int height) {
            super(x, y, width, height, tr("mk10_guard_off"), b -> PacketDistributor.sendToServer(
                    RiggingMenuActionPayload.toggleMissileGuard(menu.containerId, menu.coreRevision())), DEFAULT_NARRATION);
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            UiFrame.playClick();
        }

        void syncState() {
            boolean show = menu.activeTab() == RiggingMenu.Tab.ARMAMENT && menu.summary().hasCore() && hasInstalledMk10Slot();
            this.visible = show;
            this.active = show;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean enabled = menu.summary().combat().missileAutoGuardEnabled();
            String text = shorten(tr(enabled ? "mk10_guard_on" : "mk10_guard_off").getString(), width - 6);
            ManufacturingGuiStyle.button(g, getX(), getY(), width, height, this.active, isHoveredOrFocused());
            g.drawString(font, text, getX() + (width - font.width(text)) / 2, getY() + 5, enabled ? GREEN : MUTED, false);
        }
    }
}
