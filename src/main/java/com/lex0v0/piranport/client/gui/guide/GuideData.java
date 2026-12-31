package com.lex0v0.piranport.client.gui.guide;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.harbor.SalvageCrateItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.SalvageCrateKind;
import com.lex0v0.piranport.domain.guide.GuideBlock.ItemEntry;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.payload.DataCatalogSyncPayload;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import org.jetbrains.annotations.Nullable;

// 客户端仅记同步进度与轻量统计。配方和展示栈的快照由当前指南持有。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class GuideData {
    private static Connection connection;
    private static RecipeManager recipes;
    private static int abyssalCount;
    private static long revision;
    private static long resources;

    public static void catalogReceived(Connection source, DataCatalogSyncPayload payload) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null || source != listener.getConnection()) return;
        connection = source;
        // 登录和数据包重载均先下发目录，再下发配方。禁止跨批次使用旧配方。
        recipes = null;
        abyssalCount = (int) payload.abyssalShips().values().stream().filter(spec -> switch (spec.hullClass()) {
            case TARGET_DUMMY, FORTRESS_TURRET, DECISIVE_BOSS -> false;
            default -> true;
        }).count();
        revision++;
    }

    @SubscribeEvent
    public static void recipesUpdated(RecipesUpdatedEvent event) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null && listener.getConnection() == connection
                && listener.getRecipeManager() == event.getRecipeManager()) {
            recipes = event.getRecipeManager();
            revision++;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        connection = null;
        recipes = null;
        abyssalCount = 0;
        revision++;
    }

    public static void resourcesChanged() { resources++; }
    public static long resourceRevision() { return resources; }
    public static long revision() { return revision; }

    private final Map<String, Integer> values = new HashMap<>();
    private final Set<ResourceLocation> ships = new HashSet<>();
    private final Set<ResourceLocation> models = new HashSet<>();
    private final Set<BlueprintType> developmentPlans = new HashSet<>();
    private final boolean ready;
    private final boolean equipmentReady;
    private final Map<ResourceLocation, ItemStack> categories = new HashMap<>();

    public GuideData(@Nullable Integer menuFuel) {
        values.put("campaigns", GuideCatalog.BUILTIN_CAMPAIGNS);
        var mc = Minecraft.getInstance();
        var listener = mc.getConnection();
        ready = listener != null && listener.getConnection() == connection && mc.level != null;
        // 主菜单有完整的内置装备目录可供图标预览。连接过程中等待同步，不沿用上一世界的型号。
        equipmentReady = ready || listener == null && mc.level == null;
        if (listener != null && mc.level != null) {
            if (listener.getConnection().isMemoryConnection()) values.put("min_fuel", Config.minTransformFuelMb());
            else if (menuFuel != null) values.put("min_fuel", menuFuel);
        }
        if (!ready) return;
        values.put("ships", ShipDefinitions.all().size());
        values.put("equipment", EquipmentDefinitions.all().size());
        values.put("aircraft", AircraftCombatCatalog.all().size());
        values.put("engineering_nodes", NpcCatalog.effectiveEngineeringNodes().size());
        values.put("tactics", NpcCatalog.effectiveCoreTactics().size());
        values.put("dishes", NpcCatalog.canteenCuisines().stream().mapToInt(c -> c.dishes().size()).sum());
        values.put("expeditions", ExpeditionCatalog.all().size());
        values.put("abyssal_ships", abyssalCount);
        if (recipes == null || recipes != listener.getRecipeManager()) return;
        for (var holder : recipes.getAllRecipesFor(ModRecipeTypes.SHIPYARD.get())) {
            var recipe = holder.value();
            if (recipe.knownTarget()) ships.add(recipe.ship());
        }
        for (var holder : recipes.getAllRecipesFor(ModRecipeTypes.DEVELOPMENT_FACTORY.get())) {
            var recipe = holder.value();
            if (!recipe.knownTarget()) continue;
            var target = FactoryCatalog.byId(recipe.target());
            if (target == null) continue;
            var plan = BlueprintType.forCategory(target.category());
            if (plan != null) developmentPlans.add(plan);
            if (recipe.model() && EquipmentDefinitions.find(recipe.target()).isPresent()) models.add(recipe.target());
        }
        values.put("standard_ships", ships.size());
        values.put("standard_equipment", models.size());
        values.put("exclusive_equipment", (int) EquipmentDefinitions.all().stream()
                .filter(e -> e.tier() == NavalTier.T4 && !models.contains(e.id())).count());
    }

    String interpolate(String text) {
        return GuideCatalog.interpolateLiveMetrics(text, values);
    }

    private static ItemStack plain(ResourceLocation id) {
        var item = BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    ItemStack icon(ResourceLocation id) {
        return id.getPath().equals("main_gun") ? category(id) : plain(id);
    }

    private ItemStack category(ResourceLocation item) {
        if (!equipmentReady) return ItemStack.EMPTY;
        return categories.computeIfAbsent(item, id -> EquipmentDefinitions.all().stream()
                .filter(e -> e.category().path().equals(id.getPath()))
                .min(Comparator.comparing((EquipmentDefinition e) -> !models.contains(e.id()))
                        .thenComparing(e -> e.id().toString()))
                .map(EquipmentRules::create).orElse(ItemStack.EMPTY));
    }

    private static final Comparator<BlueprintType> PLAN_ORDER = Comparator.comparing(type -> type.id().toString());

    // 总览可展示所有合法许可。具体工厂只展示当前配方能使用的许可。
    private static ItemStack firstPlan(BlueprintFamily family) {
        return blueprint(Arrays.stream(BlueprintType.values()).filter(type -> type.family() == family)
                .min(PLAN_ORDER).orElse(null));
    }

    private static ItemStack blueprint(@Nullable BlueprintType type) {
        return type == null ? ItemStack.EMPTY : BlueprintRules.create(type);
    }

    private @Nullable ResourceLocation shipyardExample() {
        return ships.stream().min(Comparator.comparing(ResourceLocation::toString)).orElse(null);
    }

    ItemStack resolve(ItemEntry entry) {
        if (!BuiltInRegistries.ITEM.containsKey(entry.itemId())) return ItemStack.EMPTY;
        try {
            return switch (entry.kind()) {
                case PLAIN -> plain(entry.itemId());
                case CRATE -> SalvageCrateItem.create(SalvageCrateKind.OCEAN, 1);
                case CATEGORY -> category(entry.itemId());
                case MODEL -> !equipmentReady ? ItemStack.EMPTY : EquipmentDefinitions.find(entry.equipModelId())
                        .filter(e -> e.category().path().equals(entry.itemId().getPath()))
                        .map(EquipmentRules::create).orElse(ItemStack.EMPTY);
                case STARTER_CORE -> !ready ? ItemStack.EMPTY : NpcCatalog.defaultStarterPack().stream()
                        .flatMap(pack -> pack.options().stream()).filter(StarterPackDefinition.Option::enabled)
                        .map(StarterPackDefinition.Option::shipId).filter(id -> ShipDefinitions.byId(id) != null)
                        .min(Comparator.comparing(ResourceLocation::toString))
                        .map(RiggingCoreRules::create).orElse(ItemStack.EMPTY);
                case SHIPYARD_CORE -> {
                    var id = shipyardExample();
                    yield id == null ? ItemStack.EMPTY : RiggingCoreRules.create(id);
                }
                case SHIP_PLAN -> firstPlan(BlueprintFamily.SHIP);
                case EQUIPMENT_PLAN -> firstPlan(BlueprintFamily.EQUIPMENT);
                case SHIPYARD_PLAN -> {
                    var id = shipyardExample();
                    var ship = id == null ? null : ShipDefinitions.byId(id);
                    yield ship == null ? ItemStack.EMPTY : blueprint(BlueprintType.byId(ship.type().id()));
                }
                case DEVELOPMENT_PLAN -> blueprint(developmentPlans.stream().min(PLAN_ORDER).orElse(null));
            };
        } catch (IllegalArgumentException invalidated) {
            // 数据重载使型号或许可失效时，只显示标签。
            return ItemStack.EMPTY;
        }
    }
}
