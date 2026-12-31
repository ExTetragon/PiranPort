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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;

// 船坞界面：未选择时显示玩家模型，舰船预览为默认剪影，保留建造与锁定改造双页签；复用基类底部「物品栏｜舰仓」切换。
public final class ShipyardScreen extends ManufacturingScreen<ShipyardMenu, ShipDefinition, ShipyardFilter, ShipyardFilterDialog> {
    private static final Layout LAYOUT = new Layout(0, List.of("tab_build", "tab_refit"), 86, 0, 114,
            GuideHelpButtonSupport.Target.SHIPYARD);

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
            LivingEntity ship = preview != null && NpcCatalog.hasCuteShipModel(preview.id())
                    ? ClientNpcPreviewCache.shipPreview(preview.id()) : null;
            LivingEntity target = ship != null ? ship : minecraft.player;
            RiggingRenderState state = preview == null ? RiggingRenderState.HIDDEN : RiggingRenderState.forShipyardPreview(preview);
            boolean rotate = preview != null && ClientConfig.AUTO_ROTATE_SHIPYARD_PREVIEW.get();
            RiggingPreviewContext.withPreview(state, () -> EntityPortrait.render(g,
                    leftPos + 10, topPos + 26, leftPos + 66, topPos + 108, 32,
                    target, screenScale(), rawMouseX(), rawMouseY(), rotate));
        }
        if (preview == null) {
            return;
        }
        g.drawString(font, preview.tier().starString(), leftPos + 11, topPos + 27, preview.tier().colorRgb(), false);
        center(g, name(preview, "", 60), 38, 116, preview.tier().colorRgb());
        center(g, Component.literal(shorten(ClassificationText.ship(preview).getString(), 64)), 38, 128, MUTED);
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
