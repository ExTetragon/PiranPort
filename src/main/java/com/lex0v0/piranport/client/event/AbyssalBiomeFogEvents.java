package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.4 / 0.4.0 多群系平滑海雾控制器：
// 按相机位置平滑插值主世界 abyssal_waters（10–84 格）与深海意志世界三核心群系
// darktide_ocean（18–136 格）/ shrouded_fjord（8–48 格浓雾）/ crimson_tide_sea（12–96 格），换维与登出即时清零。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class AbyssalBiomeFogEvents {
    private static final float OVERWORLD_NEAR = 10.0F;
    private static final float OVERWORLD_FAR = 84.0F;
    private static final float BLEND_STEP_PER_TICK = 0.025F;
    private static final float PROFILE_LERP_ALPHA = 0.06F;

    private static float fogBlend = 0.0F;
    private static float currentNear = OVERWORLD_NEAR;
    private static float currentFar = OVERWORLD_FAR;
    private static @Nullable ResourceKey<Level> lastDimension;

    private AbyssalBiomeFogEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        ResourceKey<Level> currentDim = mc.level.dimension();
        if (!currentDim.equals(lastDimension)) {
            reset();
            lastDimension = currentDim;
        }

        BlockPos samplePos = mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null
                ? mc.gameRenderer.getMainCamera().getBlockPosition()
                : mc.player.blockPosition();
        Holder<Biome> biome = mc.level.getBiome(samplePos);

        float targetNear;
        float targetFar;
        boolean active = true;
        if (biome.is(AbyssalDimensions.SHROUDED_FJORD)) {
            targetNear = AbyssalDimensionConstants.SHROUDED_FJORD_FOG_NEAR;
            targetFar = AbyssalDimensionConstants.SHROUDED_FJORD_FOG_FAR;
        } else if (biome.is(AbyssalDimensions.CRIMSON_TIDE_SEA)) {
            targetNear = AbyssalDimensionConstants.CRIMSON_TIDE_FOG_NEAR;
            targetFar = AbyssalDimensionConstants.CRIMSON_TIDE_FOG_FAR;
        } else if (biome.is(AbyssalDimensions.DARKTIDE_OCEAN)) {
            targetNear = AbyssalDimensionConstants.DARKTIDE_FOG_NEAR;
            targetFar = AbyssalDimensionConstants.DARKTIDE_FOG_FAR;
        } else if (biome.is(AbyssalBiomeInjection.ABYSSAL_WATERS)) {
            targetNear = OVERWORLD_NEAR;
            targetFar = OVERWORLD_FAR;
        } else {
            active = false;
            targetNear = currentNear;
            targetFar = currentFar;
        }

        if (active) {
            if (fogBlend <= 0.001F) {
                currentNear = targetNear;
                currentFar = targetFar;
            } else {
                currentNear = Mth.lerp(PROFILE_LERP_ALPHA, currentNear, targetNear);
                currentFar = Mth.lerp(PROFILE_LERP_ALPHA, currentFar, targetFar);
            }
            fogBlend = Math.min(1.0F, fogBlend + BLEND_STEP_PER_TICK);
        } else {
            fogBlend = Math.max(0.0F, fogBlend - BLEND_STEP_PER_TICK);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.NONE || fogBlend <= 0.001F) {
            return;
        }
        float origNear = event.getNearPlaneDistance();
        float origFar = event.getFarPlaneDistance();
        float clampedNear = Math.min(origNear, currentNear);
        float clampedFar = Math.min(origFar, currentFar);
        event.setNearPlaneDistance(Mth.lerp(fogBlend, origNear, clampedNear));
        event.setFarPlaneDistance(Mth.lerp(fogBlend, origFar, clampedFar));
        event.setCanceled(true);
    }

    private static void reset() {
        fogBlend = 0.0F;
        currentNear = OVERWORLD_NEAR;
        currentFar = OVERWORLD_FAR;
        lastDimension = null;
    }
}
