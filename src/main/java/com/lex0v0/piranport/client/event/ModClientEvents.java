package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.CombatHudProjection;
import com.lex0v0.piranport.client.gui.RiggingHudOverlay;
import com.lex0v0.piranport.client.gui.screens.DevelopmentFactoryScreen;
import com.lex0v0.piranport.client.gui.screens.RiggingScreen;
import com.lex0v0.piranport.client.gui.screens.ShipyardScreen;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.client.render.abyssal.AerialTargetDummyRenderer;
import com.lex0v0.piranport.client.render.projectile.DepthChargeRenderer;
import com.lex0v0.piranport.client.render.projectile.NavalMissileRenderer;
import com.lex0v0.piranport.client.render.projectile.NavalShellRenderer;
import com.lex0v0.piranport.client.render.projectile.NavalTorpedoRenderer;
import com.lex0v0.piranport.client.render.rigging.ConditionalCapeLayer;
import com.lex0v0.piranport.client.render.rigging.ConditionalHeldItemLayer;
import com.lex0v0.piranport.client.render.rigging.PlayerRiggingRenderLayer;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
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
    public static final KeyMapping CYCLE_SHELL_KEY = new KeyMapping(
            "key.piranport.cycle_shell", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.piranport");
    public static final KeyMapping TOGGLE_FIRE_MODE_KEY = new KeyMapping(
            "key.piranport.toggle_fire_mode", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.piranport");
    public static final KeyMapping LOCK_TARGET_KEY = new KeyMapping(
            "key.piranport.lock_target", KeyConflictContext.IN_GAME, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, "key.categories.piranport");
    public static final KeyMapping TOGGLE_SENTRY_KEY = new KeyMapping(
            "key.piranport.toggle_sentry", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport");
    public static final KeyMapping TOGGLE_MISSILE_GUARD_KEY = new KeyMapping(
            "key.piranport.toggle_missile_guard", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport");
    // 潜艇水下六方向全部可自由改绑键位：下潜默认 X（绝不撞 Shift+左键），其余五向默认 UNKNOWN 自动跟随原版移动/跳跃键、改绑后优先读专属键。
    public static final KeyMapping SUB_FORWARD_KEY = new KeyMapping(
            "key.piranport.sub_forward", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport.submarine");
    public static final KeyMapping SUB_BACK_KEY = new KeyMapping(
            "key.piranport.sub_back", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport.submarine");
    public static final KeyMapping SUB_LEFT_KEY = new KeyMapping(
            "key.piranport.sub_left", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport.submarine");
    public static final KeyMapping SUB_RIGHT_KEY = new KeyMapping(
            "key.piranport.sub_right", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport.submarine");
    public static final KeyMapping SUB_ASCEND_KEY = new KeyMapping(
            "key.piranport.sub_ascend", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.piranport.submarine");
    public static final KeyMapping SUB_DIVE_KEY = new KeyMapping(
            "key.piranport.sub_dive", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, "key.categories.piranport.submarine");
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
        event.registerEntityRenderer(ModEntityTypes.NAVAL_SHELL.get(), NavalShellRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.DEPTH_CHARGE.get(), DepthChargeRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_TORPEDO.get(), NavalTorpedoRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_MISSILE.get(), NavalMissileRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.NAVAL_TARGET_DUMMY.get(), AbyssalShipEntityRenderer::targetDummy);
        event.registerEntityRenderer(ModEntityTypes.AERIAL_TARGET_DUMMY.get(), AerialTargetDummyRenderer::new);
        event.registerEntityRenderer(ModEntityTypes.ABYSSAL_CRUISER.get(), AbyssalShipEntityRenderer::abyssalCruiser);
    }

    @SubscribeEvent
    public static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : List.of(PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM)) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new PlayerRiggingRenderLayer(playerRenderer));
                ConditionalCapeLayer.wrapPlayerCapeLayer(playerRenderer);
                ConditionalHeldItemLayer.wrapPlayerItemInHandLayer(playerRenderer);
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
        event.register(CYCLE_SHELL_KEY);
        event.register(TOGGLE_FIRE_MODE_KEY);
        event.register(LOCK_TARGET_KEY);
        event.register(TOGGLE_SENTRY_KEY);
        event.register(TOGGLE_MISSILE_GUARD_KEY);
        event.register(SUB_FORWARD_KEY);
        event.register(SUB_BACK_KEY);
        event.register(SUB_LEFT_KEY);
        event.register(SUB_RIGHT_KEY);
        event.register(SUB_ASCEND_KEY);
        event.register(SUB_DIVE_KEY);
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
            ClientRiggingCache.setFireEffectHandler(ModClientEvents::handleClientFireEffect);
            ClientRiggingCache.setHitFeedbackHandler(ModClientEvents::handleClientHitFeedback);
        });
    }

    private static void handleClientHitFeedback(com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload feedback) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        CombatHudProjection.recordHit(feedback.hitKind(), now);
        if (!CombatHudProjection.shouldPlayHitSound(feedback.hitKind(), now)) return;
        if (feedback.hitKind() == com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload.HIT_KILL) {
            mc.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 0.55F, 1.45F);
        } else if (feedback.hitKind() == com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload.HIT_AP_PENETRATION) {
            mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.38F, 1.85F);
        } else {
            mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.26F, 1.25F);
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
    }
}
