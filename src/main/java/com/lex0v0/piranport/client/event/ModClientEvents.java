package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.client.gui.RiggingHudOverlay;
import com.lex0v0.piranport.client.gui.screens.DevelopmentFactoryScreen;
import com.lex0v0.piranport.client.gui.screens.RiggingScreen;
import com.lex0v0.piranport.client.gui.screens.ShipyardScreen;
import com.lex0v0.piranport.client.render.rigging.ConditionalCapeLayer;
import com.lex0v0.piranport.client.render.rigging.PlayerRiggingRenderLayer;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import com.lex0v0.piranport.registry.ModMenus;
import org.lwjgl.glfw.GLFW;

// 仅在客户端注册流体外观、核心身份模型属性、界面与按键绑定。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ModClientEvents {
    public static final KeyMapping OPEN_RIGGING_KEY = new KeyMapping(
            "key.piranport.open_rigging", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.piranport");
    public static final KeyMapping TRANSFORM_RIGGING_KEY = new KeyMapping(
            "key.piranport.transform_rigging", KeyConflictContext.IN_GAME, KeyModifier.ALT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.piranport");
    public static final KeyMapping TOGGLE_FIRE_CONTROL_KEY = new KeyMapping(
            "key.piranport.toggle_fire_control", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.piranport");
    private static final IClientFluidTypeExtensions CRUDE_OIL = new IClientFluidTypeExtensions() {
        @Override
        public ResourceLocation getStillTexture() {
            return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "block/crude_oil_still");
        }

        @Override
        public ResourceLocation getFlowingTexture() {
            return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "block/crude_oil_flow");
        }

        @Override
        public int getTintColor() {
            // 原版水动画已按油色重着色，保持白色 tint 避免再次乘暗。
            return 0xFFFFFFFF;
        }
    };

    private static final IClientFluidTypeExtensions FUEL_OIL = new IClientFluidTypeExtensions() {
        @Override
        public ResourceLocation getStillTexture() {
            return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "block/fuel_oil_still");
        }

        @Override
        public ResourceLocation getFlowingTexture() {
            return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "block/fuel_oil_flow");
        }

        @Override
        public int getTintColor() {
            return 0xFFFFFFFF;
        }
    };

    private ModClientEvents() {
    }
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.FUEL_BARREL.get(),
                context -> new com.lex0v0.piranport.client.renderer.FuelBarrelRenderer());
    }

    @SubscribeEvent
    public static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : List.of(PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM)) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new PlayerRiggingRenderLayer(playerRenderer));
                ConditionalCapeLayer.wrapPlayerCapeLayer(playerRenderer);
            }
        }
    }

    @SubscribeEvent
    public static void registerClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(RiggingAssetRegistry.INSTANCE);
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var resourceManager = mc != null ? mc.getResourceManager() : null;
        for (ResourceLocation modelId : RiggingAssetRegistry.INSTANCE.collectWeaponModelsForBaking(resourceManager)) {
            event.register(ModelResourceLocation.standalone(modelId));
        }
    }
    @SubscribeEvent public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SHIPYARD.get(), ShipyardScreen::new);
        event.register(ModMenus.DEVELOPMENT_FACTORY.get(), DevelopmentFactoryScreen::new);
        event.register(ModMenus.AMMUNITION_FACTORY.get(), com.lex0v0.piranport.client.gui.screens.AmmunitionFactoryScreen::new);
        event.register(ModMenus.RIGGING.get(), RiggingScreen::new);
    }

    @SubscribeEvent public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_RIGGING_KEY);
        event.register(TRANSFORM_RIGGING_KEY);
        event.register(TOGGLE_FIRE_CONTROL_KEY);
    }

    @SubscribeEvent public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_hud"),
                RiggingHudOverlay::render);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (var ship : ShipDefinitions.ALL) {
                ItemProperties.register(ModItems.RIGGING_CORE.get(),
                        ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ship/" + ship.id().getPath()),
                        (stack, level, entity, seed) -> RiggingCoreRules.definition(stack).filter(value -> value.id().equals(ship.id())).isPresent() ? 1.0F : 0.0F);
            }
            for (var model : com.lex0v0.piranport.domain.equipment.EquipmentDefinitions.ALL) {
                ItemProperties.register(ModItems.equipment(model.category()), model.id().withPath("equipment/" + model.id().getPath()),
                        (stack, level, entity, seed) -> com.lex0v0.piranport.item.equipment.EquipmentRules.definition(stack)
                                .filter(value -> value.id().equals(model.id())).isPresent() ? 1.0F : 0.0F);
            }
            ItemBlockRenderTypes.setRenderLayer(ModFluids.CRUDE_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FLOWING_CRUDE_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FUEL_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FLOWING_FUEL_OIL.get(), RenderType.translucent());
        });
    }

    @SubscribeEvent
    public static void registerFluidExtensions(RegisterClientExtensionsEvent event) {
        event.registerFluidType(CRUDE_OIL, ModFluids.CRUDE_OIL_TYPE.get());
        event.registerFluidType(FUEL_OIL, ModFluids.FUEL_OIL_TYPE.get());
    }
}
