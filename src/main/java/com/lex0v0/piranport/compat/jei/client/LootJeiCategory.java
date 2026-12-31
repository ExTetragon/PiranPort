package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.loot.LootPreview.Entry;
import com.lex0v0.piranport.content.loot.LootPreview.Pool;
import com.lex0v0.piranport.content.loot.LootPreview.Source;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintSubclass;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.registry.ModItems;
import java.util.stream.Collectors;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// 各战利品池独立抽取，候选物品轮播。查询指定物品时，JEI 固定展示匹配项。
final class LootJeiCategory extends AbstractNavalJeiCategory<Source> {
    private final boolean chest;
    private final ItemStack fallbackIcon;

    LootJeiCategory(IGuiHelper helper, boolean chest) {
        super(helper, chest ? "chest_loot" : "enemy_drop", Source.class,
                chest ? Items.CHEST : ModItems.NAVAL_TROPHY.get(), chest ? 70 : 48);
        this.chest = chest;
        fallbackIcon = new ItemStack(chest ? Items.CHEST : Items.CROSSBOW);
    }

    @Override public ResourceLocation getRegistryName(Source r) { return r.id(); }

    private static int x(Source r, int i) {
        int cols = Math.min(4, r.pools().size() - i / 4 * 4);
        return 107 + (i % 4 * 2 - cols + 1) * 15;
    }

    private int y(Source r, int i) {
        return chest && r.pools().size() <= 4 ? 34 : 22 + i / 4 * 24;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Source r, IFocusGroup focuses) {
        boolean smallShips = focuses.getItemStackFocuses().anyMatch(f -> f.getRole() == RecipeIngredientRole.OUTPUT
                && BlueprintRules.coversSubclass(f.getTypedValue().getIngredient(), BlueprintSubclass.SMALL));
        for (int i = 0; i < r.pools().size(); i++) {
            Pool pool = r.pools().get(i);
            var stacks = pool.entries().stream().map(Entry::stack).toList();
            // 小型船分类图标含暂未投放的浅水重炮舰许可。检索可命中，槽内只显示实有组合。
            if (stacks.stream().anyMatch(s -> BlueprintRules.allowsSubclass(s, BlueprintSubclass.SMALL))) {
                builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemStack(BlueprintRules.create(BlueprintSubclass.SMALL));
                if (smallShips) stacks = stacks.stream().filter(s -> BlueprintRules.allowsSubclass(s, BlueprintSubclass.SMALL)).toList();
            }
            output(builder, x(r, i) - 8, y(r, i)).addItemStacks(stacks)
                    .addRichTooltipCallback((view, tip) -> view.getDisplayedItemStack().map(pool::find)
                            .ifPresent(e -> describe(tip, e)));
        }
    }

    private static void describe(ITooltipBuilder tip, Entry entry) {
        var rate = entry.probability() < 0 ? Component.translatable("jei.piranport.loot.conditional")
                : Component.translatable("jei.piranport.loot.rate", percent(entry.probability()));
        tip.add(rate.withStyle(ChatFormatting.GOLD));
        if (!entry.quantity().isEmpty() && !entry.quantity().equals("1")) {
            tip.add(Component.translatable("jei.piranport.loot.count", entry.quantity(), entry.stack().getHoverName())
                    .withStyle(ChatFormatting.AQUA));
        }
        if (!entry.durability().isEmpty()) tip.add(Component.translatable("jei.piranport.loot.durability", entry.durability()));
        if (!entry.fuel().isEmpty()) tip.add(Component.translatable("jei.piranport.loot.fuel", entry.fuel()));
    }

    @Override
    public void draw(Source r, IRecipeSlotsView slots, GuiGraphics g, double mx, double my) {
        background(g);
        int middle = getHeight() / 2;
        if (r.skin() != null) {
            abyssalFace(g, r.skin(), 7, middle - 16, r.tiers().getFirst().radarBracketColor());
        } else {
            ManufacturingGuiStyle.previewGrid(g, 6, middle - 17, 34, 34);
            drawItem(g, fallbackIcon, 9, middle - 14, 28);
        }
        number(g, r.name().getString(), chest ? 107 : 83, 6, chest ? 122 : 78, NavalGuiTheme.TEXT_MAIN);
        if (!chest) {
            String tiers = r.tiers().stream().map(t -> t == AbyssalTier.ELITE ? "★" : "T" + (t.ordinal() + 1))
                    .collect(Collectors.joining("/"));
            number(g, tiers, 147, 6, 44, NavalGuiTheme.GOLD);
        }
        g.fill(45, 17, 169, 18, NavalGuiTheme.DIVIDER);
    }

    @Override
    public void getTooltip(ITooltipBuilder tip, Source r, IRecipeSlotsView slots, double x, double y) {
        if (x < 42 || y < 19) {
            tip.add(r.name());
            for (var key : r.modelKeys()) tip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
