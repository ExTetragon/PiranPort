package com.lex0v0.piranport.client.render.harbor;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.harbor.ClientHarborOverlayState;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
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

            // 已绑定外部容器状态框（青绿=在线，红=离线，琥珀=超距）
            for (HarborOverlaySyncPayload.NodeEntry node : ClientHarborOverlayState.nodes()) {
                BlockPos np = node.pos();
                float rCol = node.status() == HarborOverlaySyncPayload.STATUS_OK ? 0.25F : 0.95F;
                float gCol = node.status() == HarborOverlaySyncPayload.STATUS_OK ? 0.92F
                        : (node.status() == HarborOverlaySyncPayload.STATUS_OOR ? 0.68F : 0.25F);
                float bCol = node.status() == HarborOverlaySyncPayload.STATUS_OK ? 0.65F : 0.22F;
                LevelRenderer.renderLineBox(poseStack, lines,
                        np.getX() - 0.03D, np.getY() - 0.03D, np.getZ() - 0.03D,
                        np.getX() + 1.03D, np.getY() + 1.03D, np.getZ() + 1.03D,
                        rCol, gCol, bCol, 0.92F);
            }

            // 无线物流轻量流向连线（原油灰紫 / 燃油金黄 / 物品天青）
            PoseStack.Pose pose = poseStack.last();
            for (HarborOverlaySyncPayload.FlowEdge edge : ClientHarborOverlayState.edges()) {
                float x1 = edge.fromPos().getX() + 0.5F;
                float y1 = edge.fromPos().getY() + 0.75F;
                float z1 = edge.fromPos().getZ() + 0.5F;
                float x2 = edge.toPos().getX() + 0.5F;
                float y2 = edge.toPos().getY() + 0.75F;
                float z2 = edge.toPos().getZ() + 0.5F;
                float er = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.96F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.55F : 0.35F);
                float eg = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.78F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.50F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_OVERRIDE ? 1.00F : 0.86F));
                float eb = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.22F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.72F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_OVERRIDE ? 0.58F : 1.00F));
                lines.addVertex(pose, x1, y1, z1).setColor(er, eg, eb, 0.78F).setNormal(pose, 0.0F, 1.0F, 0.0F);
                lines.addVertex(pose, x2, y2, z2).setColor(er, eg, eb, 0.78F).setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
        } finally {
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.lines());
    }
}
