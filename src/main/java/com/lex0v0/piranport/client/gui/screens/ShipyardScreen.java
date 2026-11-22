package com.lex0v0.piranport.client.gui.screens;

import com.lex0v0.piranport.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.blockentity.shipyard.ShipyardFilter;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.menu.ShipyardMenu;
import com.lex0v0.piranport.recipe.ShipyardRecipe;
import com.lex0v0.piranport.text.ClassificationText;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

// 船坞界面：未选择时显示玩家模型，舰船预览为默认剪影，三个页签中强化与改造锁定。
public final class ShipyardScreen extends ManufacturingScreen<ShipyardMenu, ShipDefinition, ShipyardFilter, ShipyardFilterDialog> {
    private static final Layout LAYOUT = new Layout(0, List.of("tab_build", "tab_enhance", "tab_refit"), 86, 0, 114);

    public ShipyardScreen(ShipyardMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, LAYOUT); }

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
        if (preview == null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, leftPos + 10, topPos + 26, leftPos + 66, topPos + 108,
                    32, .0625f, mouseX, mouseY, minecraft.player);
            return;
        }
        int x = leftPos + 22, y = topPos + 38;
        g.fill(x + 9, y, x + 22, y + 14, 0xffa3b1b9); g.fill(x + 7, y + 15, x + 24, y + 40, 0xff899ba5);
        g.fill(x, y + 15, x + 6, y + 39, 0xff748892); g.fill(x + 25, y + 15, x + 31, y + 39, 0xff748892);
        g.fill(x + 8, y + 41, x + 15, y + 64, 0xff6e838f); g.fill(x + 17, y + 41, x + 24, y + 64, 0xff6e838f);
        center(g, name(preview, "", 60), 38, 116, WHITE);
        center(g, Component.literal(shorten(ClassificationText.ship(preview).getString(), 64)), 38, 128, MUTED);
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
