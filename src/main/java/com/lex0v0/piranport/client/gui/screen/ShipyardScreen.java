package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardFilter;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.render.rigging.RiggingPreviewContext;
import com.lex0v0.piranport.client.render.rigging.RiggingRenderState;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.ShipCargoMenuBridge;
import com.lex0v0.piranport.content.menu.ShipyardMenu;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.util.ClassificationText;
import java.util.List;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// 船坞界面：未选择时显示玩家模型，舰船预览为默认剪影，三个页签中强化与改造锁定；接入共享底部「物品栏｜舰仓」切换。
public final class ShipyardScreen extends ManufacturingScreen<ShipyardMenu, ShipDefinition, ShipyardFilter, ShipyardFilterDialog> {
    private static final Layout LAYOUT = new Layout(0, List.of("tab_build", "tab_enhance", "tab_refit"), 86, 0, 114);
    private static final CargoBottomPanelHelper.Geometry CARGO_GEO =
            new CargoBottomPanelHelper.Geometry(150, 164, 150, 151, 240, 149, 316, 172);
    private final CargoBottomPanelHelper cargoPanel = new CargoBottomPanelHelper(CARGO_GEO);

    public ShipyardScreen(ShipyardMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, LAYOUT); }

    @Override protected boolean isCustomBottomRightActive() { return menu.cargoBridge().cargoViewActive(); }

    private int currentLayoutKey() {
        ShipCargoMenuBridge bridge = menu.cargoBridge();
        return Objects.hash(bridge.cargoViewActive(), bridge.rowOffset(), bridge.layoutRevision(), menu.observedCoreGeneration());
    }

    private void cancelClientDragGesture(boolean swallowReleaseIfActive) {
        boolean wasBar = cargoPanel.cancelScrollbar();
        if (swallowReleaseIfActive && wasBar) cargoPanel.setSwallowNextRelease();
        cancelItemSlotDrag(swallowReleaseIfActive);
    }

    private void cancelItemSlotDrag(boolean swallowReleaseIfActive) {
        boolean active = cargoPanel.isDragGestureActive() || this.isQuickCrafting || !this.quickCraftSlots.isEmpty();
        this.isQuickCrafting = false;
        this.quickCraftSlots.clear();
        clearDraggingState();
        cargoPanel.clearDragGestureTracking();
        if (swallowReleaseIfActive && active) cargoPanel.setSwallowNextRelease();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        cargoPanel.cancelScrollbarIfInvalid(menu);
        if (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey()) {
            cancelItemSlotDrag(true);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (cargoPanel.blockButtonWhileDragging(button)) return true;
        cargoPanel.clearSwallowNextRelease();
        boolean handled = super.mouseClicked(x, y, button);
        if (this.isQuickCrafting || !this.quickCraftSlots.isEmpty()) {
            cargoPanel.markDragGesture(currentLayoutKey());
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (cargoPanel.handleMouseDragged(y / screenScale(), button, topPos, menu, () -> cancelItemSlotDrag(true), this::action)) {
            return true;
        }
        if (cargoPanel.isButtonBlocked(button) || cargoPanel.isSwallowNextRelease()) return true;
        if (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey()) {
            cancelItemSlotDrag(true);
            return true;
        }
        boolean handled = super.mouseDragged(x, y, button, dx, dy);
        if (this.isQuickCrafting && !cargoPanel.isDragGestureActive()) {
            cargoPanel.markDragGesture(currentLayoutKey());
        }
        return handled;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (cargoPanel.handleMouseReleased(y / screenScale(), button, topPos, menu, () -> cancelItemSlotDrag(true), this::action)) {
            return true;
        }
        if (cargoPanel.isSwallowNextRelease()
                || (cargoPanel.isDragGestureActive() && currentLayoutKey() != cargoPanel.dragGestureLayoutKey())) {
            cancelItemSlotDrag(false);
            cargoPanel.clearSwallowNextRelease();
            return true;
        }
        boolean handled = super.mouseReleased(x, y, button);
        cargoPanel.clearDragGestureTracking();
        return handled;
    }

    @Override
    protected void renderCustomBottom(GuiGraphics g, int mouseX, int mouseY) {
        cargoPanel.render(g, font, leftPos, topPos, mouseX, mouseY, menu, playerInventoryTitle, false);
    }

    @Override
    protected boolean handleCustomMouseClicked(double x, double y, int button) {
        return cargoPanel.handleMouseClicked(x, y, button, leftPos, topPos, menu,
                null, () -> cancelItemSlotDrag(true), () -> cancelClientDragGesture(true), this::action);
    }

    @Override
    protected boolean handleCustomMouseScrolled(double x, double y, double vertical) {
        return cargoPanel.handleMouseScrolled(x, y, vertical, leftPos, topPos, menu, () -> cancelItemSlotDrag(true), this::action);
    }

    @Override
    protected boolean hasCustomHoverTooltip(int mx, int my) {
        return cargoPanel.hasDisabledCargoTooltip(mx, my, leftPos, topPos, menu);
    }

    @Override
    protected void drawCustomTooltips(GuiGraphics g, int mx, int my, int screenX, int screenY) {
        if (cargoPanel.hasDisabledCargoTooltip(mx, my, leftPos, topPos, menu)) {
            cargoPanel.renderDisabledCargoTooltip(g, font, screenX, screenY);
        }
    }

    @Override protected ManufacturingBlockEntity<ShipyardRecipe, ?> machine() { return menu.shipyard; }
    @Override protected ShipDefinition entry(ResourceLocation id) { return ShipDefinitions.byId(id); }
    @Override protected ShipDefinition outputEntry() { return RiggingCoreRules.definition(menu.shipyard.stack(ShipyardBlockEntity.OUTPUT_SLOT)).orElse(null); }
    @Override protected String translationKey(ShipDefinition ship) { return ship.translationKey(); }
    @Override protected Component classification(ShipDefinition ship) { return ClassificationText.ship(ship); }
    @Override protected List<ShipDefinition> visible(ShipyardFilter filter) { return menu.visibleShips(filter); }
    @Override protected ShipyardFilter currentFilter() { return menu.browse.filter; }
    @Override protected void applyFilter(ShipyardFilter filter) { menu.browse.filter = filter; }
    @Override protected ShipyardFilter emptyFilter() { return ShipyardFilter.NONE; }
    @Override protected ShipyardFilterDialog openDialog(ShipyardFilter initial) {
        return new ShipyardFilterDialog(font, dialogCenterX(), dialogCenterY(), initial, menu.browse.all,
                value -> menu.visibleShips(value).size(), this::filterApplied, this::closeFilter);
    }

    // 已放图纸时不回退显示待取核心，保持选择前的玩家模型。
    @Override protected ShipDefinition preview() {
        ShipDefinition preview = selected();
        if (preview == null && menu.shipyard.stack(ShipyardBlockEntity.BLUEPRINT_SLOT).isEmpty()) preview = outputEntry();
        return preview;
    }

    @Override protected void drawPreview(GuiGraphics g, ShipDefinition preview, int mouseX, int mouseY) {
        if (minecraft != null && minecraft.player != null) {
            float scale = screenScale();
            int sx1 = Math.round((leftPos + 10) * scale);
            int sy1 = Math.round((topPos + 26) * scale);
            int sx2 = Math.round((leftPos + 66) * scale);
            int sy2 = Math.round((topPos + 108) * scale);
            int entitySize = Math.max(8, Math.round((preview == null ? 32 : 24) * scale));
            g.pose().pushPose();
            try {
                g.pose().scale(1.0F / scale, 1.0F / scale, 1.0F);
                if (preview == null) {
                    RiggingPreviewContext.withPreview(RiggingRenderState.HIDDEN, () ->
                            InventoryScreen.renderEntityInInventoryFollowsMouse(g, sx1, sy1, sx2, sy2,
                                    entitySize, 0.0625F, rawMouseX(), rawMouseY(), minecraft.player));
                } else {
                    RiggingRenderState state = RiggingRenderState.forShipyardPreview(preview);
                    RiggingPreviewContext.withPreview(state, () -> {
                        if (ClientConfig.AUTO_ROTATE_SHIPYARD_PREVIEW.get()) {
                            renderAutoRotatingPreview(g, sx1, sy1, sx2, sy2, entitySize, minecraft.player);
                        } else {
                            InventoryScreen.renderEntityInInventoryFollowsMouse(g, sx1, sy1, sx2, sy2,
                                    entitySize, 0.0625F, rawMouseX(), rawMouseY(), minecraft.player);
                        }
                    });
                }
            } finally {
                g.pose().popPose();
            }
        }
        if (preview == null) {
            return;
        }
        center(g, name(preview, "", 60), 38, 116, WHITE);
        center(g, Component.literal(shorten(ClassificationText.ship(preview).getString(), 64)), 38, 128, MUTED);
    }

    private static void renderAutoRotatingPreview(GuiGraphics g, int x1, int y1, int x2, int y2, int size, LivingEntity entity) {
        float cx = (x1 + x2) * 0.5F;
        float cy = (y1 + y2) * 0.5F;
        float yawRad = ((Util.getMillis() % 11250L) / 11250.0F) * Mth.TWO_PI;
        Quaternionf pose = new Quaternionf().rotateZ(Mth.PI).rotateX(8.0F * Mth.DEG_TO_RAD).rotateY(yawRad);
        Quaternionf cam = new Quaternionf().rotateX(8.0F * Mth.DEG_TO_RAD);
        float oldBody = entity.yBodyRot;
        float oldYaw = entity.getYRot();
        float oldPitch = entity.getXRot();
        float oldHeadO = entity.yHeadRotO;
        float oldHead = entity.yHeadRot;
        entity.yBodyRot = 180.0F;
        entity.setYRot(180.0F);
        entity.setXRot(0.0F);
        entity.yHeadRot = 180.0F;
        entity.yHeadRotO = 180.0F;
        g.enableScissor(x1, y1, x2, y2);
        try {
            float entityScale = entity.getScale();
            Vector3f translation = new Vector3f(0.0F, entity.getBbHeight() * 0.5F + 0.0625F * entityScale, 0.0F);
            InventoryScreen.renderEntityInInventory(g, cx, cy, size / entityScale, translation, pose, cam, entity);
        } finally {
            g.disableScissor();
            entity.yBodyRot = oldBody;
            entity.setYRot(oldYaw);
            entity.setXRot(oldPitch);
            entity.yHeadRotO = oldHeadO;
            entity.yHeadRot = oldHead;
        }
    }

    @Override protected void drawListIcon(GuiGraphics g, ShipDefinition ship, int x, int y, boolean available) {
        g.fill(x + 3, y + 4, x + 16, y + 19, available ? 0xff99afbd : 0xff506574);
        g.drawString(font, "?", x + 7, y + 7, available ? WHITE : MUTED, false);
    }

    @Override protected void drawBuildTab(GuiGraphics g, int x, int y) {
        int center = x + 13; g.fill(center - 7, y + 14, center + 7, y + 18, 0xffccdfeb); g.fill(center - 5, y + 18, center + 5, y + 20, 0xffccdfeb);
        g.fill(center - 2, y + 10, center + 3, y + 15, 0xffb1cadc); g.fill(center, y + 7, center + 1, y + 10, WHITE);
    }

    @Override protected void requirementTooltip(List<Component> lines, int x, int y) {
        if (inside(x, y, 212, 50, 128, 12)) ammunitionPlan(lines, recipe());
    }
}
