package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.4 深渊海域平滑海雾增强：按实际相机位置采样 piranport:abyssal_waters，收拢为近 10 格、远 84 格，换维与登出即时清零。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class AbyssalBiomeFogEvents {
    private static final float TARGET_NEAR_DISTANCE = 10.0F;
    private static final float TARGET_FAR_DISTANCE = 84.0F;
    private static final float BLEND_STEP_PER_TICK = 0.025F;

    private static float abyssalFogBlend = 0.0F;
    private static @Nullable ResourceKey<Level> lastDimension;

    private AbyssalBiomeFogEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            abyssalFogBlend = 0.0F;
            lastDimension = null;
            return;
        }
        ResourceKey<Level> currentDim = mc.level.dimension();
        if (!currentDim.equals(lastDimension)) {
            abyssalFogBlend = 0.0F;
            lastDimension = currentDim;
        }
        BlockPos samplePos = mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null
                ? mc.gameRenderer.getMainCamera().getBlockPosition()
                : mc.player.blockPosition();
        boolean inAbyssal = mc.level.getBiome(samplePos).is(AbyssalBiomeInjection.ABYSSAL_WATERS);
        abyssalFogBlend = inAbyssal
                ? Math.min(1.0F, abyssalFogBlend + BLEND_STEP_PER_TICK)
                : Math.max(0.0F, abyssalFogBlend - BLEND_STEP_PER_TICK);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        abyssalFogBlend = 0.0F;
        lastDimension = null;
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.NONE || abyssalFogBlend <= 0.001F) {
            return;
        }
        float origNear = event.getNearPlaneDistance();
        float origFar = event.getFarPlaneDistance();
        float targetNear = Math.min(origNear, TARGET_NEAR_DISTANCE);
        float targetFar = Math.min(origFar, TARGET_FAR_DISTANCE);
        event.setNearPlaneDistance(Mth.lerp(abyssalFogBlend, origNear, targetNear));
        event.setFarPlaneDistance(Mth.lerp(abyssalFogBlend, origFar, targetFar));
        event.setCanceled(true);
    }
}
