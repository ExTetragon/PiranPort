package com.lex0v0.piranport.client.gui.screens;

import com.lex0v0.piranport.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryFilter;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryCatalog;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryEntry;
import com.lex0v0.piranport.text.ClassificationText;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

// 开发工厂界面：预览和列表使用产物图标，维修页签锁定。
public final class DevelopmentFactoryScreen extends ManufacturingScreen<DevelopmentFactoryMenu, FactoryEntry, FactoryFilter, FactoryFilterDialog> {
    private static final Layout LAYOUT = new Layout(36, List.of("tab_build", "tab_repair"), 48, 114, 112);

    public DevelopmentFactoryScreen(DevelopmentFactoryMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, LAYOUT); }

    @Override protected ManufacturingBlockEntity<DevelopmentFactoryRecipe, ?> machine() { return menu.factory; }
    @Override protected FactoryEntry entry(ResourceLocation id) { return FactoryCatalog.byId(id); }
    @Override protected FactoryEntry outputEntry() { return FactoryCatalog.definition(menu.factory.stack(DevelopmentFactoryBlockEntity.OUTPUT_SLOT)).orElse(null); }
    @Override protected String translationKey(FactoryEntry entry) { return entry.translationKey(); }
    @Override protected Component classification(FactoryEntry entry) {
        return EquipmentDefinitions.find(entry.id()).map(ClassificationText::equipment)
                .orElseGet(() -> ClassificationText.equipment(entry.category()));
    }
    @Override protected List<FactoryEntry> visible(FactoryFilter filter) { return menu.visibleEntries(filter); }
    @Override protected FactoryFilter currentFilter() { return menu.browse.filter; }
    @Override protected void applyFilter(FactoryFilter filter) { menu.browse.filter = filter; }
    @Override protected FactoryFilter emptyFilter() { return FactoryFilter.NONE; }
    @Override protected FactoryFilterDialog openDialog(FactoryFilter initial) {
        return new FactoryFilterDialog(font, dialogCenterX(), dialogCenterY(), initial, menu.browse.all,
                value -> menu.visibleEntries(value).size(), this::filterApplied, this::closeFilter);
    }

    @Override protected void drawPreview(GuiGraphics g, FactoryEntry preview, int mouseX, int mouseY) {
        if (preview == null) return;
        g.pose().pushPose();
        g.pose().translate(leftPos + 40, topPos + 32, 0);
        g.pose().scale(2, 2, 1);
        g.renderItem(preview.create(1), 0, 0);
        g.pose().popPose();
        center(g, name(preview, "", 96), 56, 80, WHITE);
        var definition = EquipmentDefinitions.find(preview.id());
        center(g, Component.literal(shorten(classification(preview).getString(), 96)), 56, 94, MUTED);
        var recipe = menu.factory.recipe(preview.id());
        if (definition.isPresent()) {
            var value = definition.get(); center(g, tr("durability", value.maxDurability()), 56, 108, MUTED);
            if (value.fuelCapacity() > 0) center(g, tr("fuel_capacity", value.fuelCapacity()), 56, 122, MUTED);
        } else if (recipe != null && recipe.count() > 1) center(g, tr("output_count", recipe.count()), 56, 108, MUTED);
        if (recipe == null) center(g, Component.literal(shorten(tr("no_recipe").getString(), 96)), 56, 122, MUTED);
    }

    @Override protected void drawListIcon(GuiGraphics g, FactoryEntry entry, int x, int y, boolean available) {
        g.renderItem(entry.create(1), x + 2, y + 3);
    }

    @Override protected void drawBuildTab(GuiGraphics g, int x, int y) {
        g.fill(x + 7, y + 17, x + 20, y + 20, 0xffccdfeb); g.fill(x + 10, y + 14, x + 17, y + 17, 0xffb1cadc);
        g.fill(x + 6, y + 11, x + 21, y + 14, 0xffccdfeb); g.fill(x + 5, y + 10, x + 12, y + 12, WHITE);
        for (int row = 0; row < 7; row++) g.fill(x + 12 + row / 2, y + 5 + row, x + 14 + row / 2, y + 6 + row, 0xffb1cadc);
        g.fill(x + 10, y + 4, x + 17, y + 7, WHITE);
    }

    // 需求区逐行悬浮显示所需与现有数量，弹药行另附扣料规划。
    @Override protected void requirementTooltip(List<Component> lines, int x, int y) {
        if (!inside(x, y, 252, 41, 120, 40)) return;
        int row = Math.clamp((y - topPos - 41) / 10, 0, 3); var cache = menu.factory.materials(); var value = recipe();
        String[] keys = {"fuel", "ammunition", "steel", "aluminum"};
        long have = switch (row) { case 0 -> menu.factory.fuel().getAmount(); case 1 -> ManufacturingMaterials.ammunition(cache); default -> ManufacturingMaterials.available(cache, keys[row]) / 9; };
        int need = switch (row) { case 0 -> value.fuel(); case 1 -> value.ammunition(); case 2 -> value.steel(); default -> value.aluminum(); };
        lines.add(tr(keys[row]).copy().append(": " + need + " / " + have + " ").append(row == 0 ? Component.literal("mB") : tr(row == 1 ? "unit_points" : "unit_ingots")));
        if (row == 1) ammunitionPlan(lines, value);
    }
}
