package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.client.gui.screen.HarborShopScreen;
import com.lex0v0.piranport.client.gui.screen.ManufacturingGuiStyle;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer;
import com.lex0v0.piranport.domain.npc.NpcTradeOffer.CurrencyType;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// 展示单次交易的基础费用和限额。玩家余额、已购次数和购买确认仍由商店处理。
final class HarborShopJeiCategory extends AbstractNavalJeiCategory<HarborShopJeiCategory.Trade> {
    record Trade(NpcTradeOffer offer, List<ItemStack> costs, ItemStack reward) {
        Component name() {
            return !offer.blueprintPermits().isEmpty() && !offer.titleKey().isBlank()
                    ? Component.translatable(offer.titleKey()) : reward.getHoverName();
        }

        MutableComponent limit() {
            int cap = Math.max(1, offer.limitCount());
            return switch (offer.limitType()) {
                case NONE -> Component.translatable("gui.piranport.harbor_shop.tag.permanent");
                case ONE_TIME -> Component.translatable("jei.piranport.shop.once", cap);
                case PER_DAILY -> Component.translatable("jei.piranport.shop.daily", cap);
                case PER_WEEKLY -> Component.translatable("jei.piranport.shop.weekly", cap);
            };
        }

        int color() {
            return switch (offer.currencyType()) {
                case TROPHY -> NavalGuiTheme.GOLD;
                case REQUISITION_TICKET -> NavalGuiTheme.CYAN;
                case MERIT -> NavalGuiTheme.MERIT;
            };
        }
    }

    HarborShopJeiCategory(IGuiHelper helper) {
        super(helper, "harbor_shop", Trade.class, ModItems.HARBOR_SHOP_ITEM.get(), 44);
    }

    static List<Trade> offers() {
        List<Trade> trades = new ArrayList<>();
        for (var currency : List.of(CurrencyType.TROPHY, CurrencyType.REQUISITION_TICKET, CurrencyType.MERIT)) {
            for (var offer : NpcCatalog.tradesForProfileAndCurrency(NpcCatalog.ELLA_PROFILE_ID, currency)) {
                var costs = NpcTransactionService.offerCosts(offer, 1).entrySet().stream()
                        .map(e -> new ItemStack(e.getKey(), e.getValue())).toList();
                ItemStack reward = NpcTransactionService.buildOfferReward(offer);
                if (!costs.isEmpty() && !reward.isEmpty()) {
                    reward.setCount(offer.rewardCount());
                    trades.add(new Trade(offer, costs, reward));
                }
            }
        }
        return trades;
    }

    @Override public ResourceLocation getRegistryName(Trade trade) { return trade.offer().id(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Trade trade, IFocusGroup focuses) {
        int n = trade.costs().size();
        int columns = Math.min(n, 4);
        for (int i = 0; i < n; i++) {
            int x = 70 - 6 * (columns - 1) + 18 * (i % columns);
            int y = n <= 4 ? 14 : 5 + 18 * (i / columns);
            input(builder, x, y).addItemStack(trade.costs().get(i))
                    .addRichTooltipCallback((view, tip) -> details(tip, trade));
        }
        // 创造栏按子类收录完整图纸；由此也可找到出售对应单项许可的交易。
        var permits = BlueprintRules.getAllowedTypes(trade.reward());
        if (permits.size() == 1) {
            builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT)
                    .addItemStack(BlueprintRules.create(permits.iterator().next().subclass()));
        }
        output(builder, 146, 14).addItemStack(trade.reward()).addRichTooltipCallback((view, tip) -> {
            if (permits.size() == 1) {
                tip.add(Component.translatable("jei.piranport.shop.single", trade.name()).withStyle(ChatFormatting.AQUA));
            }
            details(tip, trade);
        });
    }

    private static void details(ITooltipBuilder tip, Trade trade) {
        tip.add(trade.limit().withStyle(ChatFormatting.GOLD));
        var offer = trade.offer();
        if ("abyssal_relay_unlock".equals(offer.category())) {
            tip.add(Component.translatable("gui.piranport.harbor_shop.relay_locked_hint"));
        }
        if (offer.minCommissionsCompleted() > 0) {
            tip.add(Component.translatable("gui.piranport.harbor_shop.commissions_locked", offer.minCommissionsCompleted()));
        }
        if (offer.exclusiveGroup() != null) tip.add(Component.translatable("jei.piranport.shop.exclusive"));
    }

    private static int arrowX(Trade trade) {
        return Math.max(108, 78 + 12 * Math.min(trade.costs().size(), 4));
    }

    @Override
    public void draw(Trade trade, IRecipeSlotsView slots, GuiGraphics g, double mx, double my) {
        background(g);
        int color = trade.color();
        ManufacturingGuiStyle.previewGrid(g, 6, 5, 34, 34);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(HarborShopScreen.ELLA_AVATAR, 7, 6, 32, 32, 0, 0, 128, 128, 128, 128);
        RenderSystem.disableBlend();
        NavalGuiTheme.drawOutline(g, 6, 5, 34, 34, color);
        g.fill(45, 6, 46, 38, NavalGuiTheme.DIVIDER);
        flow(g, arrowX(trade), 20, color);
    }

    @Override
    public void getTooltip(ITooltipBuilder tip, Trade trade, IRecipeSlotsView slots, double x, double y) {
        if (x >= 6 && x < 40 && y >= 5 && y < 39) {
            tip.add(Component.translatable("entity.piranport.port_ella"));
        } else if (x >= arrowX(trade) - 4 && x < arrowX(trade) + 19 && y >= 13 && y < 31) {
            tip.add(trade.name());
            details(tip, trade);
        }
    }
}
