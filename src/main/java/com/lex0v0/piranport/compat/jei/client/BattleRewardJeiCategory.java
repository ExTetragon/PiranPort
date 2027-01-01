package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.campaign.CampaignDimensionScope;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
import com.lex0v0.piranport.domain.decisive.DecisiveRewardMath;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModItems;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 决战保底会替代额外武器抽取，核心独立结算。战役与副岛的档案均来自奖励箱。
final class BattleRewardJeiCategory extends AbstractNavalJeiCategory<BattleRewardJeiCategory.Reward> {
    record Prize(ItemStack stack, String weakened, String full, boolean weapon) {}
    record Reward(ResourceLocation id, @Nullable DecisiveBossVariant boss, Component title, Component hint,
                  ItemStack source, List<Prize> prizes) {}

    BattleRewardJeiCategory(IGuiHelper helper) {
        super(helper, "battle_reward", Reward.class, ModItems.DECISIVE_COMMAND_BEACON_ITEM.get(), 44);
    }

    static List<Reward> rewards() {
        List<Reward> result = new ArrayList<>();
        for (var boss : DecisiveBossVariant.values()) {
            var ship = DecisiveRewardMath.pickLegendaryShip(boss);
            var pool = DecisiveRewardMath.weaponPool(boss);
            var prizes = new ArrayList<Prize>();
            if (ShipDefinitions.byId(ship) != null) {
                prizes.add(new Prize(RiggingCoreRules.create(ship), percent(DecisiveRewardMath.legendaryCoreChance(false)),
                        percent(DecisiveRewardMath.legendaryCoreChance(true)), false));
            }
            addWeapon(prizes, pool.first(), pool.firstChance());
            addWeapon(prizes, pool.second(), 1 - pool.firstChance());
            if (!prizes.isEmpty()) {
                result.add(new Reward(boss.specId(), boss, Component.translatable(boss.variantNameKey()),
                        Component.translatable(boss.titleKey()), ModItems.DECISIVE_COMMAND_BEACON_ITEM.toStack(), prizes));
            }
        }
        if (EquipmentDefinitions.find(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID).isPresent()) {
            result.add(event("first", ModItems.DECISIVE_COMMAND_BEACON_ITEM.toStack(),
                    EquipmentRules.create(DecisiveRewardMath.EXPERIMENTAL_COILGUN_ID),
                    Component.translatable("jei.piranport.battle.shared")));
        }
        result.add(event("relay", ModItems.DECISIVE_COMMAND_BEACON_ITEM.toStack(),
                ModItems.ABYSSAL_COMBAT_ARCHIVE.toStack(), Component.translatable("jei.piranport.loot.rate", percent(DecisiveRewardMath.SUB_NODE_ARCHIVE_CHANCE))));
        result.add(event("pursuit", ModItems.CAMPAIGN_COMMAND_BUOY_ITEM.toStack(),
                ModItems.ABYSSAL_COMBAT_ARCHIVE.toStack(), Component.translatable("jei.piranport.battle.worlds",
                        percent(CampaignRewardMath.pursuitArchiveChance(false)), percent(CampaignRewardMath.pursuitArchiveChance(true)))));
        result.add(event("relay_core", ModItems.CAMPAIGN_COMMAND_BUOY_ITEM.toStack(),
                ModItems.DIMENSIONAL_RELAY_CORE.toStack(), Component.translatable("jei.piranport.battle.relay_chance",
                        percent(CampaignRewardMath.FIRST_CLEAR_RELAY_FALLBACK_CHANCE))));
        // 可从商店原料槽反查基础收入，不将个人科技加成、站点首通奖励计入通用数量。
        result.add(event("main_merit", ModItems.DECISIVE_COMMAND_BEACON_ITEM.toStack(), ModItems.MERIT_MEDAL.toStack(),
                Component.translatable("jei.piranport.battle.merit_rates",
                        merit(false, false), merit(false, true), merit(true, true))));
        result.add(event("relay_merit", ModItems.DECISIVE_COMMAND_BEACON_ITEM.toStack(), ModItems.MERIT_MEDAL.toStack(),
                Component.translatable("jei.piranport.battle.base", range(DecisiveRewardMath.SUB_NODE_MERIT_MIN,
                        DecisiveRewardMath.SUB_NODE_MERIT_MAX))));
        for (boolean pursuit : List.of(false, true)) {
            result.add(event(pursuit ? "pursuit_tickets" : "tickets", ModItems.CAMPAIGN_COMMAND_BUOY_ITEM.toStack(),
                    ModItems.REQUISITION_TICKET.toStack(), Component.translatable("jei.piranport.battle.ticket_amounts",
                            tickets(CampaignDimensionScope.OVERWORLD, pursuit), tickets(CampaignDimensionScope.ABYSSAL_WILL, pursuit))));
        }
        return result;
    }

    private static String range(int min, int max) {
        return min == max ? Integer.toString(min) : min + "–" + max;
    }

    private static String merit(boolean rematch, boolean full) {
        return range(DecisiveRewardMath.computeMainVictoryMerit(rematch, full, 0),
                DecisiveRewardMath.computeMainVictoryMerit(rematch, full, Math.nextDown(1.0)));
    }

    private static String tickets(CampaignDimensionScope scope, boolean pursuit) {
        // 远端战役不随 JEI 同步。两种维度均展示内置战役的参考范围。
        var sites = SeaCampaignCatalog.builtins().stream().filter(site -> site.dimensionScope() == scope).toList();
        int min = sites.stream().mapToInt(SeaCampaignDefinition::baseTicketsMin).min().orElseThrow();
        int max = sites.stream().mapToInt(SeaCampaignDefinition::baseTicketsMax).max().orElseThrow();
        return pursuit ? range(CampaignRewardMath.pursuitTickets(min), CampaignRewardMath.pursuitTickets(max)) : range(min, max);
    }

    private static void addWeapon(List<Prize> prizes, ResourceLocation id, double share) {
        if (EquipmentDefinitions.find(id).isEmpty()) return;
        prizes.add(new Prize(EquipmentRules.create(id), percent(DecisiveRewardMath.bonusWeaponChance(false) * share),
                percent(DecisiveRewardMath.bonusWeaponChance(true) * share), true));
    }

    private static Reward event(String id, ItemStack source, ItemStack stack, Component hint) {
        return new Reward(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, id), null,
                Component.translatable("jei.piranport.battle." + id), hint.copy().withStyle(ChatFormatting.GOLD), source,
                List.of(new Prize(stack, "", "", false)));
    }

    @Override public ResourceLocation getRegistryName(Reward r) { return r.id(); }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Reward r, IFocusGroup focuses) {
        builder.addInvisibleIngredients(RecipeIngredientRole.CATALYST).addItemStack(r.source());
        for (int i = 0; i < r.prizes().size(); i++) {
            Prize p = r.prizes().get(i);
            int x = r.boss() == null ? 146 : 102 + 24 * i;
            var slot = p.weapon() ? bonus(builder, x, 14) : output(builder, x, 14);
            slot.addItemStack(p.stack()).addRichTooltipCallback((view, tip) -> {
                if (r.boss() == null) tip.add(r.hint());
                else {
                    tip.add(Component.translatable("jei.piranport.battle.rates", p.weakened(), p.full()).withStyle(ChatFormatting.AQUA));
                    if (p.weapon()) tip.add(Component.translatable("jei.piranport.battle.weapon").withStyle(ChatFormatting.GOLD));
                }
            });
        }
    }

    @Override
    public void draw(Reward r, IRecipeSlotsView slots, GuiGraphics g, double mx, double my) {
        background(g);
        if (r.boss() == null) {
            drawItem(g, r.source(), 9, 8, 28);
            number(g, r.title().getString(), 79, 18, 74, NavalGuiTheme.TEXT_MAIN);
            flow(g, 121, 20, NavalGuiTheme.GOLD);
            return;
        }
        abyssalFace(g, r.id().withPath(path -> "textures/abyssal/" + path + ".png"), 7, 6, r.boss().beamColorArgb());
        number(g, r.title().getString(), 60, 18, 36, NavalGuiTheme.TEXT_MAIN);
        flow(g, 81, 20, NavalGuiTheme.CYAN);
    }

    @Override
    public void getTooltip(ITooltipBuilder tip, Reward r, IRecipeSlotsView slots, double x, double y) {
        if (y < 5 || y >= 39 || x < 6) return;
        if (r.boss() == null) {
            if (x < 40) tip.add(r.source().getHoverName());
            else if (x < 140) tip.add(r.hint());
        } else if (x < 98) {
            if (x < 80) tip.add(r.hint());
            tip.add(Component.translatable("jei.piranport.battle.condition"));
        }
    }
}
