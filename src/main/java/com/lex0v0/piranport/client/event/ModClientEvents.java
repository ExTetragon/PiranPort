package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.hud.CombatHudProjection;
import com.lex0v0.piranport.client.gui.hud.RiggingHudOverlay;
import com.lex0v0.piranport.client.gui.hud.TacticalWheelOverlay;
import com.lex0v0.piranport.client.gui.screen.DevelopmentFactoryScreen;
import com.lex0v0.piranport.client.gui.screen.RiggingScreen;
import com.lex0v0.piranport.client.gui.screen.ShipyardScreen;
import com.lex0v0.piranport.client.gui.screen.TargetBeaconScreen;
import com.lex0v0.piranport.client.render.blockentity.TargetBeaconBlockEntityRenderer;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.client.render.abyssal.AerialTargetDummyRenderer;
import com.lex0v0.piranport.client.render.combat.DepthChargeRenderer;
import com.lex0v0.piranport.client.render.combat.NavalMissileRenderer;
import com.lex0v0.piranport.client.render.combat.NavalShellRenderer;
import com.lex0v0.piranport.client.render.combat.NavalTorpedoRenderer;
import com.lex0v0.piranport.client.render.combat.OrdnanceMesh;
import com.lex0v0.piranport.client.render.rigging.ConditionalPlayerLayer;
import com.lex0v0.piranport.client.render.rigging.PlayerRiggingRenderLayer;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.client.render.model.ConnectedTextureRegistry;
import com.lex0v0.piranport.content.item.EquipmentItem;
import com.lex0v0.piranport.content.item.FuelBarrelItem;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.IItemDecorator;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import com.lex0v0.piranport.registry.ModMenus;
import org.lwjgl.glfw.GLFW;

// 仅在客户端 Mod 总线（由 PiranPortClient 显式注册）挂接流体外观、动态模型烘焙、界面与按键绑定。
public final class ModClientEvents {
    // 终极极简 5 键单分类注册：G 舰装、R 射控（短按）/ 变身与解除变身（长按）、Tab 战术轮盘、中键锁定、Left Shift 潜艇下潜（独立可改绑）。
    public static final KeyMapping OPEN_RIGGING_KEY = new KeyMapping(
            "key.piranport.open_rigging", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.piranport");
    public static final KeyMapping TOGGLE_FIRE_CONTROL_KEY = new KeyMapping(
            "key.piranport.toggle_fire_control", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.piranport");
    public static final KeyMapping TACTICAL_WHEEL_KEY = new KeyMapping(
            "key.piranport.tactical_wheel", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_TAB, "key.categories.piranport");
    public static final KeyMapping LOCK_TARGET_KEY = new KeyMapping(
            "key.piranport.lock_target", KeyConflictContext.IN_GAME, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, "key.categories.piranport");
    public static final KeyMapping SUB_DIVE_KEY = new KeyMapping(
            "key.piranport.sub_dive", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, "key.categories.piranport");
    // 《港区指南》快捷键：默认未绑定，玩家可在控制设置中自行绑定并从任意局内画面直开。
    public static final KeyMapping OPEN_GUIDE_KEY = new KeyMapping(
            "key.piranport.open_guide", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.piranport");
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
                context -> new com.lex0v0.piranport.client.render.blockentity.FuelBarrelRenderer());
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.TARGET_BEACON.get(),
                TargetBeaconBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.ADMIRALTY.get(),
                com.lex0v0.piranport.client.render.blockentity.AdmiraltyBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.EXPEDITION_DESK.get(),
                com.lex0v0.piranport.client.render.blockentity.ExpeditionDeskBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.CAMPAIGN_COMMAND_BUOY.get(),
                com.lex0v0.piranport.client.render.blockentity.CampaignCommandBuoyBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(com.lex0v0.piranport.registry.ModBlockEntities.DECISIVE_COMMAND_BEACON.get(),
                com.lex0v0.piranport.client.render.blockentity.DecisiveCommandBeaconBlockEntityRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_SHELL.get(), NavalShellRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.DEPTH_CHARGE.get(), DepthChargeRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.AERIAL_BOMB.get(),
                com.lex0v0.piranport.client.render.combat.AerialBombRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_TORPEDO.get(), NavalTorpedoRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_MISSILE.get(), NavalMissileRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_TARGET_DUMMY.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.TARGET_DUMMY));
        event.registerEntityRenderer(ModEntityTypes.AERIAL_TARGET_DUMMY.get(), AerialTargetDummyRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_CRUISER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.CRUISER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.LIGHT_CARRIER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.SUPPLY_SHIP));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_DESTROYER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.DESTROYER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.LIGHT_CRUISER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_BATTLECRUISER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.BATTLECRUISER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_SUBMARINE.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.SUBMARINE));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_BATTLESHIP.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.BATTLESHIP));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_CARRIER.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.CARRIER));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.FORTRESS_TURRET));
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_DECISIVE_BOSS.get(), c -> AbyssalShipEntityRenderer.of(c, AbyssalShipEntityRenderer.Preset.DECISIVE_BOSS));
        event.registerEntityRenderer(ModEntityTypes.NAVAL_AIRCRAFT.get(),
                com.lex0v0.piranport.client.render.combat.NavalAircraftRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.PORT_ELLA.get(),
                com.lex0v0.piranport.client.render.npc.PortNpcRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.PORT_YUBARI.get(),
                com.lex0v0.piranport.client.render.npc.PortNpcRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.PORT_SECRETARY.get(),
                com.lex0v0.piranport.client.render.npc.PortNpcRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.PORT_CANTEEN_CHEF.get(),
                com.lex0v0.piranport.client.render.npc.PortNpcRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.PORT_VICTORY.get(),
                com.lex0v0.piranport.client.render.npc.PortNpcRenderer::new);
    }

    @SubscribeEvent
    public static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : List.of(PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM)) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new PlayerRiggingRenderLayer(playerRenderer));
                ConditionalPlayerLayer.wrapDefaults(playerRenderer);
            }
        }
    }

    @SubscribeEvent
    public static void registerClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(RiggingAssetRegistry.INSTANCE);
        event.registerReloadListener(OrdnanceMesh.RELOAD);
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                manager -> com.lex0v0.piranport.client.gui.guide.GuideData.resourcesChanged());
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var resourceManager = mc != null ? mc.getResourceManager() : null;
        for (ResourceLocation modelId : RiggingAssetRegistry.INSTANCE.collectWeaponModelsForBaking(resourceManager)) {
            event.register(ModelResourceLocation.standalone(modelId));
        }
        for (ResourceLocation modelId : DynamicIdentityItemModel.collectItemModelsForBaking(resourceManager)) {
            event.register(ModelResourceLocation.standalone(modelId));
        }
        event.register(com.lex0v0.piranport.client.render.blockentity.ExpeditionDeskBlockEntityRenderer.WHEEL_MODEL_LOCATION);
    }

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        DynamicIdentityItemModel.wrapBakedModels(event.getModels());
        ConnectedTextureRegistry.wrapBakedModels(event.getModels());
    }

    private static volatile Boolean lastConnectedTexturesEnabled;

    @SubscribeEvent
    public static void onClientConfigReload(net.neoforged.fml.event.config.ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != ClientConfig.SPEC) {
            return;
        }
        boolean current = ClientConfig.ENABLE_CONNECTED_TEXTURES.get();
        com.lex0v0.piranport.client.render.model.ConnectedTextureModel.setCachedEnabled(current);
        Boolean prev = lastConnectedTexturesEnabled;
        lastConnectedTexturesEnabled = current;
        if (prev != null && prev != current) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> {
                    if (mc.levelRenderer != null) {
                        mc.levelRenderer.allChanged();
                    }
                });
            }
        }
    }

    @SubscribeEvent
    public static void onClientConfigLoad(net.neoforged.fml.event.config.ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == ClientConfig.SPEC) {
            boolean current = ClientConfig.ENABLE_CONNECTED_TEXTURES.get();
            lastConnectedTexturesEnabled = current;
            com.lex0v0.piranport.client.render.model.ConnectedTextureModel.setCachedEnabled(current);
        }
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SHIPYARD.get(), ShipyardScreen::new);
        event.register(ModMenus.DEVELOPMENT_FACTORY.get(), DevelopmentFactoryScreen::new);
        event.register(ModMenus.AMMUNITION_FACTORY.get(), com.lex0v0.piranport.client.gui.screen.AmmunitionFactoryScreen::new);
        event.register(ModMenus.RIGGING.get(), RiggingScreen::new);
        event.register(ModMenus.TARGET_BEACON.get(), TargetBeaconScreen::new);
        event.register(ModMenus.ADMIRALTY.get(), com.lex0v0.piranport.client.gui.screen.AdmiraltyScreen::new);
        event.register(ModMenus.HARBOR_SHOP.get(), com.lex0v0.piranport.client.gui.screen.HarborShopScreen::new);
        event.register(ModMenus.ENGINEERING_BUREAU.get(), com.lex0v0.piranport.client.gui.screen.EngineeringBureauScreen::new);
        event.register(ModMenus.HARBOR_CANTEEN.get(), com.lex0v0.piranport.client.gui.screen.HarborCanteenScreen::new);
        event.register(ModMenus.HARBOR_ACADEMY.get(), com.lex0v0.piranport.client.gui.screen.HarborAcademyScreen::new);
        event.register(ModMenus.STARTER_SHIP_PACK.get(), com.lex0v0.piranport.client.gui.screen.StarterShipPackScreen::new);
        event.register(ModMenus.OIL_REFINERY.get(), com.lex0v0.piranport.client.gui.screen.OilRefineryScreen::new);
        event.register(ModMenus.EXPEDITION_DESK.get(), com.lex0v0.piranport.client.gui.screen.ExpeditionDeskScreen::new);
        event.register(ModMenus.PORT_REFINERY.get(), com.lex0v0.piranport.client.gui.screen.PortRefineryScreen::new);
    }

    @SubscribeEvent
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_RIGGING_KEY);
        event.register(TOGGLE_FIRE_CONTROL_KEY);
        event.register(TACTICAL_WHEEL_KEY);
        event.register(LOCK_TARGET_KEY);
        event.register(SUB_DIVE_KEY);
        event.register(OPEN_GUIDE_KEY);
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_hud"),
                RiggingHudOverlay::render);
        // 严格注册在原版玩家列表（TAB_LIST）之上，保证同绑 Tab 键时互不干扰且轮盘位于玩家列表上层。
        event.registerAbove(VanillaGuiLayers.TAB_LIST,
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "tactical_wheel"),
                TacticalWheelOverlay::render);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemBlockRenderTypes.setRenderLayer(ModFluids.CRUDE_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FLOWING_CRUDE_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FUEL_OIL.get(), RenderType.translucent());
            ItemBlockRenderTypes.setRenderLayer(ModFluids.FLOWING_FUEL_OIL.get(), RenderType.translucent());
            ClientRiggingCache.setFireEffectHandler(ModClientEvents::handleClientFireEffect);
            ClientRiggingCache.setHitFeedbackHandler(ModClientEvents::handleClientHitFeedback);
            com.lex0v0.piranport.network.NpcNetworking.setClientDeregisterPromptHandler(
                    ModClientEvents::handleHarborDeregisterPrompt);
            com.lex0v0.piranport.network.ExpeditionNetworking.setClientOverlayHandler(
                    com.lex0v0.piranport.client.harbor.ClientHarborOverlayState::applyLogisticsOverlay);
            com.lex0v0.piranport.network.DataCatalogNetworking.setClientObserver(
                    com.lex0v0.piranport.client.gui.guide.GuideData::catalogReceived);
            if (net.neoforged.fml.ModList.get().isLoaded("jei")) {
                com.lex0v0.piranport.network.LootPreviewNetworking.setClientObserver(
                        com.lex0v0.piranport.client.ClientLootPreview::receive);
            }
            com.lex0v0.piranport.content.item.HarborManualItem.setClientHandlers(
                    com.lex0v0.piranport.client.gui.screen.HarborGuideScreen::openManual,
                    com.lex0v0.piranport.client.gui.screen.HarborGuideScreen::appendKeyHint);
            TargetBeaconConfig.setClientGlowingSupplier(() -> ClientConfig.SHOW_TARGET_BEACON_VISUALS.get());
            RiggingZoomController.ensureRegistered();
            if (net.neoforged.fml.ModList.get().isLoaded("yes_steve_model")
                    && net.neoforged.fml.ModList.get().isLoaded("ysm_mapping_api")) {
                com.lex0v0.piranport.compat.ysm.client.YsmCompatClientHook.register();
            }
            ItemProperties.register(ModItems.FUEL_BARREL_ITEM.get(),
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "fill_level"),
                    (stack, level, entity, seed) -> FuelBarrelItem.fillTier(stack));
        });
    }

    private static void handleHarborDeregisterPrompt(
            com.lex0v0.piranport.network.payload.OpenHarborDeregisterConfirmPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.gui.screens.Screen parent = mc.screen;
        String displayName = payload.harborName().isEmpty()
                ? Component.translatable("gui.piranport.admiralty.default_name").getString()
                : payload.harborName();
        boolean remote = payload.fromRemoteMenu();
        Component body = payload.boundContainers() == 0
                ? Component.translatable(remote ? "gui.piranport.admiralty.deregister_none" : "gui.piranport.admiralty.deregister_body", displayName)
                : Component.translatable(remote ? "gui.piranport.admiralty.deregister_remote_body" : "gui.piranport.admiralty.deregister_limit_bound",
                        displayName, payload.boundContainers());
        mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(
                confirmed -> {
                    if (confirmed) {
                        com.lex0v0.piranport.network.NpcNetworking.sendDeregisterHarbor(payload.harborId());
                        com.lex0v0.piranport.client.harbor.ClientHarborOverlayState.clear();
                        mc.setScreen(null);
                    } else {
                        mc.setScreen(payload.fromRemoteMenu() ? parent : null);
                    }
                },
                Component.translatable("gui.piranport.admiralty.deregister_title"),
                body,
                Component.translatable("gui.piranport.admiralty.deregister_confirm"),
                Component.translatable("gui.piranport.admiralty.deregister_cancel")));
    }

    private static void handleClientHitFeedback(com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload feedback) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        CombatHudProjection.recordHit(feedback.hitKind(), now);
        if (!CombatHudProjection.shouldPlayHitSound(feedback.hitKind(), now)) return;
        if (feedback.hitKind() == com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload.HIT_KILL) {
            mc.player.playSound(com.lex0v0.piranport.registry.ModSounds.SHELL_IMPACT_ARMOR.get(), 0.65F, 1.35F);
        } else if (feedback.hitKind() == com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload.HIT_OVERPENETRATION) {
            mc.player.playSound(com.lex0v0.piranport.registry.ModSounds.SHELL_RICOCHET.get(), 0.48F, 1.18F);
        } else if (feedback.hitKind() == com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload.HIT_AP_PENETRATION) {
            mc.player.playSound(com.lex0v0.piranport.registry.ModSounds.SHELL_IMPACT_LIGHT.get(), 0.45F, 1.25F);
        } else {
            mc.player.playSound(com.lex0v0.piranport.registry.ModSounds.SHELL_IMPACT_LIGHT.get(), 0.32F, 1.0F);
        }
    }

    private static void handleClientFireEffect(com.lex0v0.piranport.network.payload.RiggingFireEffectPayload effect) {
        RiggingAnimationManager.triggerRecoil(effect.shooterEntityId(), effect.slotIndex());
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        int barrels = Math.clamp(effect.barrels(), 1, 4);
        var shooter = mc.level.getEntity(effect.shooterEntityId());
        double yawRad = shooter != null ? Math.toRadians(shooter.getYHeadRot()) : 0.0;
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);
        var rand = mc.level.random;
        for (int i = 0; i < barrels; i++) {
            double spread = (i - (barrels - 1) * 0.5) * 0.14;
            double x = effect.muzzleX() + rightX * spread;
            double y = effect.muzzleY();
            double z = effect.muzzleZ() + rightZ * spread;
            mc.level.addParticle(effect.depthCharge() ? ParticleTypes.CLOUD : ParticleTypes.FLAME,
                    x, y, z, (rand.nextDouble() - 0.5) * 0.08, (rand.nextDouble() - 0.5) * 0.06, (rand.nextDouble() - 0.5) * 0.08);
            mc.level.addParticle(ParticleTypes.SMOKE, x, y, z,
                    (rand.nextDouble() - 0.5) * 0.05, 0.04, (rand.nextDouble() - 0.5) * 0.05);
        }
    }

    @SubscribeEvent
    public static void registerFluidExtensions(RegisterClientExtensionsEvent event) {
        event.registerFluidType(CRUDE_OIL, ModFluids.CRUDE_OIL_TYPE.get());
        event.registerFluidType(FUEL_OIL, ModFluids.FUEL_OIL_TYPE.get());
        event.registerItem(new net.neoforged.neoforge.client.extensions.common.IClientItemExtensions() {
            private com.lex0v0.piranport.client.render.item.AdmiraltyItemRenderer admiraltyRenderer;

            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (admiraltyRenderer == null) {
                    admiraltyRenderer = new com.lex0v0.piranport.client.render.item.AdmiraltyItemRenderer();
                }
                return admiraltyRenderer;
            }
        }, ModItems.ADMIRALTY_ITEM.get());
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0 ? fuelBarrelLiquidTint(stack) : 0xFFFFFFFF,
                ModItems.FUEL_BARREL_ITEM.get());
        event.register((stack, tintIndex) -> tintIndex == DynamicIdentityItemModel.FRAME_RIM_TINT_INDEX
                        ? riggingCoreFrameTint(stack)
                        : 0xFFFFFFFF,
                ModItems.RIGGING_CORE.get());
    }

    @SubscribeEvent
    public static void registerItemDecorations(RegisterItemDecorationsEvent event) {
        IItemDecorator aircraftFuelBar = (guiGraphics, font, stack, xOffset, yOffset) -> {
            if (!EquipmentItem.isAircraftFuelBarVisible(stack)) {
                return false;
            }
            int barX = xOffset + 2;
            int barY = yOffset + EquipmentItem.aircraftFuelBarOffsetY(stack.isBarVisible());
            int width = EquipmentItem.aircraftFuelBarWidth(stack);
            guiGraphics.fill(RenderType.guiOverlay(), barX, barY, barX + 13, barY + 2, 0xFF000000);
            if (width > 0) {
                guiGraphics.fill(RenderType.guiOverlay(), barX, barY, barX + width, barY + 1,
                        0xFF000000 | EquipmentItem.AIRCRAFT_FUEL_BAR_COLOR);
            }
            return false;
        };
        event.register(ModItems.FIGHTER.get(), aircraftFuelBar);
        event.register(ModItems.BOMBER.get(), aircraftFuelBar);
        event.register(ModItems.TORPEDO_BOMBER.get(), aircraftFuelBar);
        event.register(ModItems.RECONNAISSANCE_AIRCRAFT.get(), aircraftFuelBar);
    }

    private static int riggingCoreFrameTint(ItemStack stack) {
        var ship = com.lex0v0.piranport.content.item.rigging.RiggingCoreRules.definition(stack).orElse(null);
        return com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel.riggingCoreFrameTintColor(
                ship == null ? null : ship.tier());
    }

    private static int fuelBarrelLiquidTint(ItemStack stack) {
        var content = stack.get(ModDataComponents.FLUID_CONTENT.get());
        if (content == null || content.isEmpty()) return 0xFFFFFFFF;
        var fluidStack = content.copy();
        if (fluidStack.is(ModFluids.FUEL_OIL.get())) return 0xFFFFDE7A;
        if (fluidStack.is(ModFluids.CRUDE_OIL.get())) return 0xFF343432;
        if (fluidStack.is(Fluids.LAVA)) return 0xFFFF6A1A;
        if (fluidStack.is(Fluids.WATER)) return 0xFF3F76E4;
        int extTint = IClientFluidTypeExtensions.of(fluidStack.getFluid()).getTintColor(fluidStack);
        if ((extTint & 0x00FFFFFF) != 0x00FFFFFF) {
            return 0xFF000000 | (extTint & 0x00FFFFFF);
        }
        return 0xFF7FA8C4;
    }
}
