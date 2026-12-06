package com.lex0v0.piranport.client.render.harbor;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.harbor.ClientHarborOverlayState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

// 提督府 25×25×25（±12 格对称）客户端青蓝半透明领域线框渲染器（#55CCFF，零网络包/零服务端负担）。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class HarborBoundaryOverlayRenderer {
    private HarborBoundaryOverlayRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (!ClientHarborOverlayState.isVisible()) return;
        BlockPos center = ClientHarborOverlayState.admiraltyPos();
        Minecraft mc = Minecraft.getInstance();
        if (center == null || mc.level == null || mc.level.dimension() != Level.OVERWORLD
                || (mc.player != null && mc.player.blockPosition().distSqr(center) > 96.0D * 96.0D)) {
            ClientHarborOverlayState.clear();
            return;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        poseStack.pushPose();
        try {
            poseStack.translate(-cam.x, -cam.y, -cam.z);
            int r = ClientHarborOverlayState.radius();
            double minX = center.getX() - r;
            double minY = center.getY() - r;
            double minZ = center.getZ() - r;
            double maxX = center.getX() + r + 1.0D;
            double maxY = center.getY() + r + 1.0D;
            double maxZ = center.getZ() + r + 1.0D;
            // 外轮廓 25×25×25 青蓝线框（#55CCFF）
            LevelRenderer.renderLineBox(poseStack, lines, minX, minY, minZ, maxX, maxY, maxZ,
                    0.333F, 0.800F, 1.000F, 0.82F);
            // 中心 1×2 提督府本体高亮角标（浅金色）
            LevelRenderer.renderLineBox(poseStack, lines,
                    center.getX() - 0.02D, center.getY() - 0.02D, center.getZ() - 0.02D,
                    center.getX() + 1.02D, center.getY() + 2.02D, center.getZ() + 1.02D,
                    0.949F, 0.784F, 0.357F, 0.95F);
        } finally {
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.lines());
    }
}
