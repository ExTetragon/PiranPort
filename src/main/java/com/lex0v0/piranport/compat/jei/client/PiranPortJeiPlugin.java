package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientLootPreview;
import com.lex0v0.piranport.client.gui.screen.AmmunitionFactoryScreen;
import com.lex0v0.piranport.client.gui.screen.DevelopmentFactoryScreen;
import com.lex0v0.piranport.client.gui.screen.HarborCanteenScreen;
import com.lex0v0.piranport.client.gui.screen.HarborShopScreen;
import com.lex0v0.piranport.client.gui.screen.OilRefineryScreen;
import com.lex0v0.piranport.client.gui.screen.PortRefineryScreen;
import com.lex0v0.piranport.client.gui.screen.ScaledContainerScreen;
import com.lex0v0.piranport.client.gui.screen.ShipyardScreen;
import com.lex0v0.piranport.content.item.blueprint.BlueprintContent;
import com.lex0v0.piranport.content.item.equipment.EquipmentIdentity;
import com.lex0v0.piranport.content.item.harbor.SalvageCrateItem;
import com.lex0v0.piranport.content.item.rigging.RiggingIdentity;
import com.lex0v0.piranport.content.loot.LootPreview;
import com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.menu.ManufacturingMenu;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.content.menu.ShipyardMenu;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.content.recipe.BlueprintExpandRecipe;
import com.lex0v0.piranport.content.recipe.BlueprintMergeRecipe;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModMenus;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

// CL07 JEI 可选插件入口（严格隔离于 compat.jei.client，满足 ArchUnit R1/R2/R19）。
@JeiPlugin
public final class PiranPortJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "jei_plugin");

    private ShipyardJeiCategory shipyardCategory;
    private DevelopmentFactoryJeiCategory developmentCategory;
    private AmmunitionFactoryJeiCategory ammunitionCategory;
    private OilRefineryJeiCategory oilRefineryCategory;
    private PortRefineryJeiCategory portRefineryCategory;
    private HarborCanteenJeiCategory canteenCategory;
    private HarborShopJeiCategory shopCategory;
    private BattleRewardJeiCategory battleCategory;
    private LootJeiCategory chestCategory;
    private LootJeiCategory dropCategory;
    private @Nullable BlueprintCrafting blueprintCrafting;
    private LootPreview loot = LootPreview.EMPTY;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    // JEI 的新接口用 null 表示无子类型，旧配置用空字符串。两者共用同一套标识。
    private record ItemSubtype(Function<ItemStack, String> key) implements ISubtypeInterpreter<ItemStack> {
        @Override public @Nullable String getSubtypeData(ItemStack stack, UidContext context) {
            return key.apply(stack);
        }

        @Override public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            return Objects.toString(key.apply(stack), "");
        }
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(ModItems.RIGGING_CORE.get(), new ItemSubtype(stack -> {
            RiggingIdentity id = stack.get(ModDataComponents.RIGGING_IDENTITY.get());
            return id == null ? null : id.shipId().toString();
        }));
        var equipment = new ItemSubtype(stack -> {
            EquipmentIdentity id = stack.get(ModDataComponents.EQUIPMENT_IDENTITY.get());
            return id == null ? null : id.model().toString();
        });
        for (EquipmentCategory category : EquipmentCategory.values()) {
            if (category != EquipmentCategory.QUICK_REPAIR && category != EquipmentCategory.DAMAGE_CONTROL) {
                registration.registerSubtypeInterpreter(ModItems.equipment(category), equipment);
            }
        }
        registration.registerSubtypeInterpreter(ModItems.SALVAGE_CRATE.get(),
                new ItemSubtype(stack -> SalvageCrateItem.kindOf(stack).id()));
        var blueprint = new ItemSubtype(stack -> {
            BlueprintContent content = stack.get(ModDataComponents.BLUEPRINT_CONTENT.get());
            if (content == null || content.permissions().isEmpty()) return null;
            return content.permissions().stream().map(ResourceLocation::toString).collect(Collectors.joining(","));
        });
        registration.registerSubtypeInterpreter(ModItems.SHIP_BLUEPRINT.get(), blueprint);
        registration.registerSubtypeInterpreter(ModItems.EQUIPMENT_BLUEPRINT.get(), blueprint);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        shipyardCategory = new ShipyardJeiCategory(guiHelper);
        developmentCategory = new DevelopmentFactoryJeiCategory(guiHelper);
        ammunitionCategory = new AmmunitionFactoryJeiCategory(guiHelper);
        oilRefineryCategory = new OilRefineryJeiCategory(guiHelper);
        portRefineryCategory = new PortRefineryJeiCategory(guiHelper);
        canteenCategory = new HarborCanteenJeiCategory(guiHelper);
        shopCategory = new HarborShopJeiCategory(guiHelper);
        battleCategory = new BattleRewardJeiCategory(guiHelper);
        chestCategory = new LootJeiCategory(guiHelper, true);
        dropCategory = new LootJeiCategory(guiHelper, false);
        registration.addRecipeCategories(
                shipyardCategory, developmentCategory, ammunitionCategory,
                oilRefineryCategory, portRefineryCategory, canteenCategory,
                shopCategory, battleCategory, chestCategory, dropCategory);
    }

    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
        RecipeManager manager = activeRecipeManager();
        blueprintCrafting = manager == null ? null : new BlueprintCrafting(manager);
        if (blueprintCrafting == null) return;
        var crafting = registration.getCraftingCategory();
        crafting.addExtension(BlueprintExpandRecipe.class, blueprintCrafting);
        crafting.addExtension(BlueprintMergeRecipe.class, blueprintCrafting);
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        if (blueprintCrafting != null) {
            registration.addTypedRecipeManagerPlugin(RecipeTypes.CRAFTING, blueprintCrafting);
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        RecipeManager manager = activeRecipeManager();
        if (manager != null) {
            registration.addRecipes(shipyardCategory.getRecipeType(),
                    manager.getAllRecipesFor(ModRecipeTypes.SHIPYARD.get()).stream()
                            .map(RecipeHolder::value).filter(ShipyardRecipe::knownTarget).toList());
            registration.addRecipes(developmentCategory.getRecipeType(),
                    manager.getAllRecipesFor(ModRecipeTypes.DEVELOPMENT_FACTORY.get()).stream()
                            .map(RecipeHolder::value).filter(DevelopmentFactoryRecipe::knownTarget).toList());
            registration.addRecipes(ammunitionCategory.getRecipeType(),
                    manager.getAllRecipesFor(ModRecipeTypes.AMMUNITION_FACTORY.get()).stream()
                            .map(RecipeHolder::value).filter(AmmunitionFactoryRecipe::valid).toList());
        }
        registration.addRecipes(oilRefineryCategory.getRecipeType(), List.of(OilRefineryJeiCategory.OilRefineryJeiRecipe.DEFAULT));
        registration.addRecipes(portRefineryCategory.getRecipeType(), PortRefineryCatalog.all());
        registration.addRecipes(canteenCategory.getRecipeType(), HarborCanteenJeiCategory.dishes());
        registration.addRecipes(shopCategory.getRecipeType(), HarborShopJeiCategory.offers());
        registration.addRecipes(battleCategory.getRecipeType(), BattleRewardJeiCategory.rewards());
        loot = ClientLootPreview.current();
        registration.addRecipes(chestCategory.getRecipeType(), loot.chests());
        registration.addRecipes(dropCategory.getRecipeType(), loot.enemies());
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        MachineTransfer.register(registration, ShipyardMenu.class, ModMenus.SHIPYARD.get(), shipyardCategory);
        MachineTransfer.register(registration, DevelopmentFactoryMenu.class, ModMenus.DEVELOPMENT_FACTORY.get(), developmentCategory);
        MachineTransfer.register(registration, AmmunitionFactoryMenu.class, ModMenus.AMMUNITION_FACTORY.get(), ammunitionCategory);
        MachineTransfer.register(registration, PortRefineryMenu.class, ModMenus.PORT_REFINERY.get(), portRefineryCategory);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (var category : List.of(shipyardCategory, developmentCategory, ammunitionCategory,
                oilRefineryCategory, portRefineryCategory, shopCategory, canteenCategory)) {
            registration.addRecipeCatalysts(category.getRecipeType(), category.iconItem);
        }
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registerArea(registration, ShipyardScreen.class, shipyardCategory);
        registerArea(registration, DevelopmentFactoryScreen.class, developmentCategory);
        registerArea(registration, AmmunitionFactoryScreen.class, ammunitionCategory);
        registerArea(registration, OilRefineryScreen.class, oilRefineryCategory);
        registerArea(registration, PortRefineryScreen.class, portRefineryCategory);
        registerArea(registration, HarborShopScreen.class, shopCategory);
        registerArea(registration, HarborCanteenScreen.class, canteenCategory);
    }

    private static <S extends ScaledContainerScreen<?>> void registerArea(IGuiHandlerRegistration registration,
            Class<S> screenClass, AbstractNavalJeiCategory<?> category) {
        registration.addGuiContainerHandler(screenClass, new IGuiContainerHandler<>() {
            @Override public List<IGuiClickableArea> getGuiClickableAreas(S screen, double mouseX, double mouseY) {
                Rect2i area = screen.recipeClickArea();
                if (area == null) return List.of();
                // 开工后箭头已有剩余时间和已扣材料提示，仍可点击，但不让 JEI 覆盖它。
                boolean running = screen.getMenu() instanceof ManufacturingMenu<?, ?, ?> menu && menu.machine.job() != null;
                return List.of(new RecipeArea(area, category.getRecipeType(), !running));
            }
        });
    }

    private record RecipeArea(Rect2i area, RecipeType<?> type, boolean tooltip) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return area; }
        @Override public boolean isTooltipEnabled() { return tooltip; }
        @Override public void onClick(IFocusFactory factory, IRecipesGui gui) { gui.showTypes(List.of(type)); }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiGuideBridge.onRuntimeAvailable(jeiRuntime);
        ClientLootPreview.onChange(() -> refreshLoot(jeiRuntime));
        refreshLoot(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        // 数据包重载会在下一次客户端 tick 前重建 JEI。旧界面仍引用上一轮的配方布局。
        if (loot != ClientLootPreview.current()) JeiGuideBridge.closeOutdatedRecipes();
        ClientLootPreview.onChange(null);
        loot = LootPreview.EMPTY;
        JeiGuideBridge.onRuntimeUnavailable();
    }

    private void refreshLoot(IJeiRuntime runtime) {
        var next = ClientLootPreview.current();
        if (loot == next) return;
        // 旧布局持有旧物品槽，关掉过期页面，避免继续显示已被数据包删除的奖励。
        JeiGuideBridge.closeOutdatedRecipes();
        var recipes = runtime.getRecipeManager();
        recipes.hideRecipes(chestCategory.getRecipeType(), loot.chests());
        recipes.hideRecipes(dropCategory.getRecipeType(), loot.enemies());
        recipes.addRecipes(chestCategory.getRecipeType(), next.chests());
        recipes.addRecipes(dropCategory.getRecipeType(), next.enemies());
        loot = next;
    }

    private static @Nullable RecipeManager activeRecipeManager() {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getRecipeManager();
    }
}
