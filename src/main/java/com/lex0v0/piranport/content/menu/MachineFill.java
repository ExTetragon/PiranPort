package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity;
import com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.content.recipe.ManufacturingRecipe;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.registry.ModItemTags;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.util.ManufacturingText;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

// 客户端只读预判。服务端从当前菜单重新规划，所有材料和容量检查通过后才一次性写入。
public final class MachineFill {
    public record Result(boolean allowed, String missing, List<Component> lines) {}
    private static final Result APPLIED = new Result(true, "", List.of());
    private static final String KEY = "gui.piranport.fill.";
    private static final Result SPACE = blocked("", "space");
    private MachineFill() {}

    private static Result blocked(String input, String key, Object... args) {
        return new Result(false, input, List.of(Component.translatable(KEY + key, args)));
    }

    public static Result preview(AbstractContainerMenu menu, Player player, ResourceLocation target, Object displayed) {
        return prepare(menu, player, target, displayed, false);
    }

    public static void execute(ServerPlayer player, ResourceLocation target) {
        var result = prepare(player.containerMenu, player, target, null, true);
        if (!result.allowed()) player.displayClientMessage(result.lines().getFirst(), true);
        else player.containerMenu.broadcastChanges();
    }

    private static Result prepare(AbstractContainerMenu menu, Player player, ResourceLocation target,
                                  @Nullable Object displayed, boolean commit) {
        if (player.isSpectator()) return blocked("", "unavailable");
        if (menu instanceof CargoBridgeHost host && host.cargoBridge().cargoViewActive()) return blocked("", "backpack");
        if (menu instanceof ManufacturingMenu<?, ?, ?> manufacturing) {
            if (!manufacturing.isBuildTabActive()) return blocked("", "build_tab");
            var recipe = manufacturing.machine.recipe(target);
            if (recipe == null || !commit && !recipe.equals(displayed)) return blocked("", "unavailable");
            var result = manufacturing(manufacturing, player, recipe, commit, false);
            return result == SPACE ? manufacturing(manufacturing, player, recipe, commit, true) : result;
        }
        if (menu instanceof AmmunitionFactoryMenu ammo) {
            var recipe = ammo.factory.recipe(target);
            if (recipe == null || !commit && !recipe.equals(displayed)) return blocked("", "unavailable");
            var result = ammunition(ammo, player, recipe, commit, false);
            return result == SPACE ? ammunition(ammo, player, recipe, commit, true) : result;
        }
        if (menu instanceof PortRefineryMenu refinery && refinery.blockEntity() != null) {
            if (!menu.getSlot(PortRefineryMenu.IN_START).isActive()) return blocked("", "process_tab");
            for (var recipe : PortRefineryCatalog.all()) {
                if (recipe.id().equals(target) && (commit || recipe.equals(displayed))) {
                    return refinery(refinery, player, recipe, commit);
                }
            }
        }
        return blocked("", "unavailable");
    }

    private static Result manufacturing(ManufacturingMenu<?, ?, ?> menu, Player player,
                                        ManufacturingRecipe recipe, boolean commit, boolean compact) {
        var machine = menu.machine;
        if (machine.job() != null) return blocked("", "busy");
        if (!machine.stack(ManufacturingBlockEntity.OUTPUT_SLOT).isEmpty()) return blocked("", "take_output");
        var plan = new FillInventory(menu, player, ManufacturingMenu.PLAYER_SLOTS_START,
                ManufacturingBlockEntity.CACHE_START, ManufacturingMaterials.SLOTS, compact);
        var blueprint = menu.getSlot(ManufacturingBlockEntity.BLUEPRINT_SLOT);
        var type = machine.requiredBlueprint(recipe.target());
        if (type == null) return blocked("", "unavailable");
        if (!BlueprintRules.allowsType(blueprint.getItem(), type)) {
            if (blueprint.hasItem()) return blocked("blueprint", "replace");
            boolean multiple = false;
            int selected = -1;
            for (int i = 0; i < plan.size(); i++) {
                ItemStack stack = plan.source(i);
                if (!plan.available(i) || !blueprint.mayPlace(stack) || !BlueprintRules.allowsType(stack, type)) continue;
                if (BlueprintRules.getAllowedTypes(stack).size() == 1) {
                    selected = i;
                    break;
                }
                multiple = true;
            }
            if (selected < 0) return multiple ? blocked("blueprint", "multiple")
                    : blocked("blueprint", "blueprint", Component.translatable(type.translationKey()));
            plan.takeBlueprint(selected);
        }
        int ammo = plan.supply((int) Math.max(0, recipe.ammunition() - ManufacturingMaterials.ammunition(plan.inputs)),
                s -> s.is(ModItemTags.AMMUNITION) ? AmmunitionItem.points(s) : 0);
        if (ammo != 0) return ammo < 0 ? SPACE : blocked("ammo", "ammo", ammo);
        for (String metal : List.of("steel", "aluminum")) {
            int ingots = metal.equals("steel") ? recipe.steel() : recipe.aluminum();
            long need = (long) ingots * ManufacturingText.NUGGETS_PER_INGOT - ManufacturingMaterials.available(plan.inputs, metal);
            int missing = plan.supply((int) Math.max(0, need), stack -> ManufacturingMaterials.value(stack, metal));
            if (missing != 0) return shortage(metal, missing);
        }
        if (ManufacturingMaterials.plan(plan.inputs, recipe) == null) return blocked("", "conflict");
        if (commit) {
            plan.commit(blueprint);
            menu.selectFilledRecipe(recipe.target());
            return APPLIED;
        }
        return success(plan, recipe.fuel() - machine.fuel().getAmount(), false);
    }

    private static Result ammunition(AmmunitionFactoryMenu menu, Player player,
                                       AmmunitionFactoryRecipe recipe, boolean commit, boolean compact) {
        var machine = menu.factory;
        if (machine.autoMode() != AmmunitionFactoryBlockEntity.AutoMode.MANUAL) return blocked("", "manual");
        if (machine.job() != null) return blocked("", "busy");
        if (!machine.canFit(recipe)) return blocked("", "output");
        var plan = new FillInventory(menu, player, AmmunitionFactoryMenu.PLAYER_SLOTS_START,
                0, AmmunitionFactoryBlockEntity.MATERIAL_SLOTS, compact);
        for (String material : AmmunitionMaterials.MATERIALS) {
            int need = recipe.cost(material);
            if (need == 0) continue;
            for (var stack : plan.inputs) need -= stack.getCount() * AmmunitionMaterials.value(stack, material);
            int missing = plan.supply(need, stack -> AmmunitionMaterials.value(stack, material));
            if (missing != 0) return shortage(material, missing);
        }
        if (AmmunitionMaterials.plan(plan.inputs, recipe) == null) return blocked("", "conflict");
        if (commit) {
            plan.commit(null);
            menu.selectFilledRecipe(recipe);
            return APPLIED;
        }
        return success(plan, 0, false);
    }

    private static Result refinery(PortRefineryMenu menu, Player player,
                                   PortRefineryRecipeDefinition recipe, boolean commit) {
        var machine = menu.blockEntity();
        int fuel = machine.fuelAmount();
        if (!commit) {
            var sync = ExpeditionNetworking.clientPortRefinerySync();
            if (sync != null && sync.pos().equals(menu.pos())) fuel = sync.fuelMb();
        }
        if (fuel < recipe.fuelCostMb()) return blocked("fuel", "fuel", recipe.fuelCostMb() - fuel);
        var plan = new FillInventory(menu, player, PortRefineryMenu.PLAYER_START,
                PortRefineryMenu.IN_START, PortRefineryBlockEntity.INPUT_SLOTS, false);
        // 同一份原料只能满足一项需求。先按实际消耗顺序扣除仓内已有数量。
        int[] free = plan.inputs.stream().mapToInt(ItemStack::getCount).toArray();
        for (int i = 0; i < recipe.inputs().size(); i++) {
            var spec = recipe.inputs().get(i);
            int need = spec.count();
            for (int j = 0; j < free.length && need > 0; j++) {
                if (free[j] == 0 || !PortRefineryBlockEntity.matchesIngredient(plan.inputs.get(j), spec)) continue;
                int count = Math.min(free[j], need);
                free[j] -= count;
                need -= count;
            }
            int missing = plan.supply(need, s -> PortRefineryBlockEntity.matchesIngredient(s, spec) ? 1 : 0);
            if (missing < 0) return SPACE;
            if (missing > 0) {
                if (spec.itemId() == null) return blocked("input_" + i, "ingredient", missing);
                return blocked("input_" + i, "missing", missing, BuiltInRegistries.ITEM.get(spec.itemId()).getDescription());
            }
        }
        var status = machine.checkFill(recipe, new ItemStackHandler(plan.inputs), fuel);
        if (status != PortRefineryBlockEntity.FillStatus.READY) {
            return switch (status) {
                case OTHER_WORK -> blocked("", "other");
                case OUTPUT_FULL -> blocked("", "output");
                default -> blocked("", "conflict");
            };
        }
        if (commit) {
            plan.commit(null);
            return APPLIED;
        }
        return success(plan, 0, true);
    }

    private static Result shortage(String material, int amount) {
        if (amount < 0) return SPACE;
        boolean whole = amount % ManufacturingText.NUGGETS_PER_INGOT == 0 && !material.equals("gunpowder");
        var item = switch (material) {
            case "steel" -> whole ? ModItems.STEEL_INGOT.get() : ModItems.STEEL_NUGGET.get();
            case "aluminum" -> whole ? ModItems.ALUMINUM_INGOT.get() : ModItems.ALUMINUM_NUGGET.get();
            case "copper" -> whole ? Items.COPPER_INGOT : ModItems.COPPER_NUGGET.get();
            default -> Items.GUNPOWDER;
        };
        return blocked(material, "missing", whole ? amount / ManufacturingText.NUGGETS_PER_INGOT : amount, item.getDescription());
    }

    private static Result success(FillInventory plan, int fuelMissing, boolean automatic) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable(KEY + (automatic ? "automatic" : "batch")));
        var amounts = new LinkedHashMap<Component, Integer>();
        for (int i = 0; i < plan.size(); i++) {
            int count = plan.moved(i);
            if (count > 0) amounts.merge(plan.source(i).getHoverName(), count, Integer::sum);
        }
        amounts.forEach((name, count) -> lines.add(Component.translatable(KEY + "amount", count, name)));
        if (lines.size() == 1) lines.set(0, Component.translatable(KEY + (automatic ? "ready" : "select")));
        if (fuelMissing > 0) lines.add(Component.translatable(KEY + "fuel", fuelMissing).withStyle(ChatFormatting.GOLD));
        return new Result(true, "", lines);
    }
}
