package com.lex0v0.piranport.compat.jei.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.screen.AmmunitionFactoryScreen;
import com.lex0v0.piranport.client.gui.screen.DevelopmentFactoryScreen;
import com.lex0v0.piranport.client.gui.screen.OilRefineryScreen;
import com.lex0v0.piranport.client.gui.screen.PortRefineryScreen;
import com.lex0v0.piranport.client.gui.screen.ShipyardScreen;
import com.lex0v0.piranport.content.item.blueprint.BlueprintContent;
import com.lex0v0.piranport.content.item.blueprint.BlueprintFamily;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintSubclass;
import com.lex0v0.piranport.content.item.equipment.EquipmentIdentity;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingIdentity;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

// CL07 JEI 可选插件入口（严格隔离于 compat.jei.client，满足 ArchUnit R1/R2/R19）。
@JeiPlugin
public final class PiranPortJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "jei_plugin");

    private @Nullable ShipyardJeiCategory shipyardCategory;
    private @Nullable DevelopmentFactoryJeiCategory developmentCategory;
    private @Nullable AmmunitionFactoryJeiCategory ammunitionCategory;
    private @Nullable OilRefineryJeiCategory oilRefineryCategory;
    private @Nullable PortRefineryJeiCategory portRefineryCategory;
    private @Nullable HarborCanteenJeiCategory canteenCategory;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, ModItems.RIGGING_CORE.get(),
                new ISubtypeInterpreter<>() {
                    @Override
                    public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                        RiggingIdentity id = stack.get(ModDataComponents.RIGGING_IDENTITY.get());
                        return id != null ? id.shipId().toString() : null;
                    }

                    @Override
                    public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                        RiggingIdentity id = stack.get(ModDataComponents.RIGGING_IDENTITY.get());
                        return id != null ? id.shipId().toString() : "";
                    }
                });

        ISubtypeInterpreter<ItemStack> equipmentInterpreter = new ISubtypeInterpreter<>() {
            @Override
            public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                EquipmentIdentity id = stack.get(ModDataComponents.EQUIPMENT_IDENTITY.get());
                return id != null ? id.model().toString() : null;
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                EquipmentIdentity id = stack.get(ModDataComponents.EQUIPMENT_IDENTITY.get());
                return id != null ? id.model().toString() : "";
            }
        };
        for (EquipmentCategory category : EquipmentCategory.values()) {
            if (category != EquipmentCategory.QUICK_REPAIR && category != EquipmentCategory.DAMAGE_CONTROL) {
                registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, ModItems.equipment(category), equipmentInterpreter);
            }
        }

        ISubtypeInterpreter<ItemStack> blueprintInterpreter = new ISubtypeInterpreter<>() {
            @Override
            public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                BlueprintContent content = stack.get(ModDataComponents.BLUEPRINT_CONTENT.get());
                if (content == null || content.permissions().isEmpty()) {
                    return null;
                }
                return content.permissions().stream().map(ResourceLocation::toString).collect(Collectors.joining(","));
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                BlueprintContent content = stack.get(ModDataComponents.BLUEPRINT_CONTENT.get());
                if (content == null || content.permissions().isEmpty()) {
                    return "";
                }
                return content.permissions().stream().map(ResourceLocation::toString).collect(Collectors.joining(","));
            }
        };
        registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, ModItems.SHIP_BLUEPRINT.get(), blueprintInterpreter);
        registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, ModItems.EQUIPMENT_BLUEPRINT.get(), blueprintInterpreter);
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
        registration.addRecipeCategories(
                shipyardCategory, developmentCategory, ammunitionCategory,
                oilRefineryCategory, portRefineryCategory, canteenCategory);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        RecipeManager manager = activeRecipeManager();
        if (manager != null) {
            if (shipyardCategory != null) {
                List<ShipyardRecipe> shipRecipes = manager.getAllRecipesFor(ModRecipeTypes.SHIPYARD.get()).stream()
                        .map(RecipeHolder::value)
                        .filter(ShipyardRecipe::knownTarget)
                        .toList();
                registration.addRecipes(shipyardCategory.getRecipeType(), shipRecipes);
            }
            if (developmentCategory != null) {
                List<DevelopmentFactoryRecipe> devRecipes = manager.getAllRecipesFor(ModRecipeTypes.DEVELOPMENT_FACTORY.get()).stream()
                        .map(RecipeHolder::value)
                        .filter(DevelopmentFactoryRecipe::knownTarget)
                        .toList();
                registration.addRecipes(developmentCategory.getRecipeType(), devRecipes);
            }
            if (ammunitionCategory != null) {
                List<AmmunitionFactoryRecipe> ammoRecipes = manager.getAllRecipesFor(ModRecipeTypes.AMMUNITION_FACTORY.get()).stream()
                        .map(RecipeHolder::value)
                        .filter(AmmunitionFactoryRecipe::valid)
                        .toList();
                registration.addRecipes(ammunitionCategory.getRecipeType(), ammoRecipes);
            }
        }
        if (oilRefineryCategory != null) {
            registration.addRecipes(oilRefineryCategory.getRecipeType(),
                    List.of(OilRefineryJeiCategory.OilRefineryJeiRecipe.DEFAULT));
        }
        if (portRefineryCategory != null) {
            registration.addRecipes(portRefineryCategory.getRecipeType(), PortRefineryCatalog.all());
        }
        if (canteenCategory != null) {
            List<HarborCanteenJeiCategory.HarborCanteenJeiRecipe> dishes = new ArrayList<>();
            for (CanteenCuisineDefinition cuisine : NpcCatalog.canteenCuisines()) {
                for (CanteenCuisineDefinition.Dish dish : cuisine.dishes()) {
                    BuiltInRegistries.ITEM.getOptional(dish.itemId()).ifPresent(item ->
                            dishes.add(new HarborCanteenJeiCategory.HarborCanteenJeiRecipe(
                                    cuisine, dish, new ItemStack(item, dish.count()))));
                }
            }
            registration.addRecipes(canteenCategory.getRecipeType(), dishes);
        }

        registerSourceInfoPages(registration);
    }

    private static void registerSourceInfoPages(IRecipeRegistration registration) {
        registerShipInfoIfPresent(registration, "missouri", "jei.piranport.info.ship.missouri");
        registerShipInfoIfPresent(registration, "lion", "jei.piranport.info.ship.lion");
        registerShipInfoIfPresent(registration, "taihou", "jei.piranport.info.ship.taihou");

        registerEquipInfoIfPresent(registration, "experimental_coilgun", "jei.piranport.info.equip.experimental_coilgun");
        registerEquipInfoIfPresent(registration, "b25_doolittle", "jei.piranport.info.equip.b25_doolittle");
        registerEquipInfoIfPresent(registration, "british_triple_16in_mkiii", "jei.piranport.info.equip.british_triple_16in_mkiii");
        registerEquipInfoIfPresent(registration, "type93_mod3_oxygen", "jei.piranport.info.equip.type93_mod3_oxygen");
        registerEquipInfoIfPresent(registration, "tomahawk_box_launcher", "jei.piranport.info.equip.tomahawk_box_launcher");

        for (BlueprintSubclass sub : BlueprintSubclass.values()) {
            String key = sub.family() == BlueprintFamily.SHIP
                    ? "jei.piranport.info.ship_blueprint"
                    : "jei.piranport.info.equipment_blueprint";
            registration.addItemStackInfo(BlueprintRules.create(sub), Component.translatable(key));
        }
        registration.addIngredientInfo(ModItems.ABYSSAL_COMBAT_ARCHIVE.get(),
                Component.translatable("jei.piranport.info.abyssal_combat_archive"));
    }

    private static void registerShipInfoIfPresent(IRecipeRegistration registration, String idPath, String key) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, idPath);
        if (ShipDefinitions.byId(id) != null) {
            registration.addItemStackInfo(RiggingCoreRules.create(id), Component.translatable(key));
        }
    }

    private static void registerEquipInfoIfPresent(IRecipeRegistration registration, String idPath, String key) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, idPath);
        if (EquipmentDefinitions.find(id).isPresent()) {
            registration.addItemStackInfo(EquipmentRules.create(id), Component.translatable(key));
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        if (shipyardCategory != null) registration.addRecipeCatalyst(ModItems.SHIPYARD.get(), shipyardCategory.getRecipeType());
        if (developmentCategory != null) registration.addRecipeCatalyst(ModItems.DEVELOPMENT_FACTORY.get(), developmentCategory.getRecipeType());
        if (ammunitionCategory != null) registration.addRecipeCatalyst(ModItems.AMMUNITION_FACTORY.get(), ammunitionCategory.getRecipeType());
        if (oilRefineryCategory != null) registration.addRecipeCatalyst(ModItems.OIL_REFINERY_ITEM.get(), oilRefineryCategory.getRecipeType());
        if (portRefineryCategory != null) registration.addRecipeCatalyst(ModItems.PORT_REFINERY_ITEM.get(), portRefineryCategory.getRecipeType());
        if (canteenCategory != null) registration.addRecipeCatalyst(ModItems.HARBOR_CANTEEN_ITEM.get(), canteenCategory.getRecipeType());
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        if (shipyardCategory != null) {
            registration.addRecipeClickArea(ShipyardScreen.class, 224, 18, 90, 14, shipyardCategory.getRecipeType());
        }
        if (developmentCategory != null) {
            registration.addRecipeClickArea(DevelopmentFactoryScreen.class, 260, 18, 90, 14, developmentCategory.getRecipeType());
        }
        if (ammunitionCategory != null) {
            registration.addRecipeClickArea(AmmunitionFactoryScreen.class, 286, 42, 22, 22, ammunitionCategory.getRecipeType());
        }
        if (oilRefineryCategory != null) {
            registration.addRecipeClickArea(OilRefineryScreen.class, 92, 48, 148, 12, oilRefineryCategory.getRecipeType());
        }
        if (portRefineryCategory != null) {
            registration.addRecipeClickArea(PortRefineryScreen.class, 136, 48, 84, 16, portRefineryCategory.getRecipeType());
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiGuideBridge.onRuntimeAvailable(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiGuideBridge.onRuntimeUnavailable();
    }

    private static @Nullable RecipeManager activeRecipeManager() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }
        return Optional.ofNullable(mc.getConnection())
                .map(conn -> conn.getRecipeManager())
                .or(() -> Optional.ofNullable(mc.level).map(lvl -> lvl.getRecipeManager()))
                .orElse(null);
    }
}
