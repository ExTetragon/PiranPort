package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardFilter;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.render.npc.ClientNpcPreviewCache;
import com.lex0v0.piranport.client.render.rigging.RiggingPreviewContext;
import com.lex0v0.piranport.client.render.rigging.RiggingRenderState;
import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.ShipyardMenu;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.util.ClassificationText;
import java.util.List;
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

// 船坞界面：未选择时显示玩家模型，舰船预览为默认剪影，三个页签中强化与改造锁定；复用基类底部「物品栏｜舰仓」切换。
public final class ShipyardScreen extends ManufacturingScreen<ShipyardMenu, ShipDefinition, ShipyardFilter, ShipyardFilterDialog> {
    private static final Layout LAYOUT = new Layout(0, List.of("tab_build", "tab_enhance", "tab_refit"), 86, 0, 114);

    public ShipyardScreen(ShipyardMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, LAYOUT); }

    @Override protected ManufacturingBlockEntity<ShipyardRecipe, ?> machine() { return menu.shipyard; }
    @Override protected ShipDefinition entry(ResourceLocation id) { return ShipDefinitions.byId(id); }
    @Override protected ShipDefinition outputEntry() { return RiggingCoreRules.definition(menu.shipyard.stack(ShipyardBlockEntity.OUTPUT_SLOT)).orElse(null); }
    @Override protected String translationKey(ShipDefinition ship) { return ship.translationKey(); }
    @Override protected NavalTier entryTier(ShipDefinition ship) { return ship.tier(); }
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
                    LivingEntity previewEntity = NpcCatalog.hasCuteShipModel(preview.id())
                            ? ClientNpcPreviewCache.shipPreview(preview.id())
                            : null;
                    LivingEntity renderTarget = previewEntity != null ? previewEntity : minecraft.player;
                    RiggingRenderState state = RiggingRenderState.forShipyardPreview(preview);
                    RiggingPreviewContext.withPreview(state, () -> {
                        if (ClientConfig.AUTO_ROTATE_SHIPYARD_PREVIEW.get()) {
                            renderAutoRotatingPreview(g, sx1, sy1, sx2, sy2, entitySize, renderTarget);
                        } else {
                            InventoryScreen.renderEntityInInventoryFollowsMouse(g, sx1, sy1, sx2, sy2,
                                    entitySize, 0.0625F, rawMouseX(), rawMouseY(), renderTarget);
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
        g.drawString(font, preview.tier().starString(), leftPos + 11, topPos + 27, preview.tier().colorRgb(), false);
        center(g, name(preview, "", 60), 38, 116, preview.tier().colorRgb());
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
        if (ShipgirlSkinResolver.hasShipListIcon(ship.id())) {
            g.fill(x + 2, y + 3, x + 18, y + 19, available ? 0xff284f68 : 0xff192e3d);
            ShipgirlSkinResolver.drawShipListIcon(g, ship.id(), x + 3, y + 4, 14, available ? 1.0F : 0.55F);
            return;
        }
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
