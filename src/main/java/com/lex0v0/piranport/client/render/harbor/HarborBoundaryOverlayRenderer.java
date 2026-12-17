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

// 提督府动态半径（±12~±24 格）客户端青蓝半透明领域线框与按需无线物流叠加层渲染器。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class HarborBoundaryOverlayRenderer {
    private static final double MAX_LINE_SEGMENT_LENGTH = 4.0D;
    private static final double GROUND_RING_Y_OFFSET = 0.06D;
    private static final double EYE_RING_Y_OFFSET = 2.06D;
    private static final double POST_HEIGHT = 4.0D;
    private static final double POST_SPACING = 4.0D;
    private static final double FULL_COLUMN_SPACING = 8.0D;
    private static final double EDGE_POST_MARGIN = 2.0D;

    private HarborBoundaryOverlayRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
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
            PoseStack.Pose pose = poseStack.last();
            int r = ClientHarborOverlayState.radius();
            double minX = center.getX() - r;
            double minY = center.getY() - r;
            double minZ = center.getZ() - r;
            double maxX = center.getX() + r + 1.0D;
            double maxY = center.getY() + r + 1.0D;
            double maxZ = center.getZ() + r + 1.0D;

            // 外轮廓立方体 12 条主棱（分段提交，避免近裁剪面畸变）
            addHorizontalRing(pose, lines, minX, maxX, minY, minZ, maxZ, 0.333F, 0.800F, 1.000F, 0.78F);
            addHorizontalRing(pose, lines, minX, maxX, maxY, minZ, maxZ, 0.333F, 0.800F, 1.000F, 0.78F);
            addSegmentedLine(pose, lines, minX, minY, minZ, minX, maxY, minZ, 0.333F, 0.800F, 1.000F, 0.78F);
            addSegmentedLine(pose, lines, maxX, minY, minZ, maxX, maxY, minZ, 0.333F, 0.800F, 1.000F, 0.78F);
            addSegmentedLine(pose, lines, minX, minY, maxZ, minX, maxY, maxZ, 0.333F, 0.800F, 1.000F, 0.78F);
            addSegmentedLine(pose, lines, maxX, minY, maxZ, maxX, maxY, maxZ, 0.333F, 0.800F, 1.000F, 0.78F);

            // 提督府基准高度水平主环 + 视平线水平辅环（让平地与海面平视一眼看清真实边界）
            double baseRingY = center.getY() + GROUND_RING_Y_OFFSET;
            double eyeRingY = center.getY() + EYE_RING_Y_OFFSET;
            addHorizontalRing(pose, lines, minX, maxX, baseRingY, minZ, maxZ, 0.370F, 0.910F, 1.000F, 0.96F);
            addHorizontalRing(pose, lines, minX, maxX, eyeRingY, minZ, maxZ, 0.333F, 0.800F, 1.000F, 0.68F);

            // 四边贴地短标尺柱（每 4 格）与穿山全高参考竖线（每 8 格）
            double postTopY = Math.min(maxY, baseRingY + POST_HEIGHT);
            addPerimeterMarkers(pose, lines, minX, maxX, minY, maxY, minZ, maxZ, baseRingY, postTopY);

            // 中心 1×2 提督府本体低干扰浅金定位框
            LevelRenderer.renderLineBox(poseStack, lines,
                    center.getX() - 0.02D, center.getY() - 0.02D, center.getZ() - 0.02D,
                    center.getX() + 1.02D, center.getY() + 2.02D, center.getZ() + 1.02D,
                    0.949F, 0.784F, 0.357F, 0.55F);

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

            // 无线物流轻量流向连线（原油灰紫 / 燃油金黄 / 物品天青，走分段真实方向法线）
            for (HarborOverlaySyncPayload.FlowEdge edge : ClientHarborOverlayState.edges()) {
                double x1 = edge.fromPos().getX() + 0.5D;
                double y1 = edge.fromPos().getY() + 0.75D;
                double z1 = edge.fromPos().getZ() + 0.5D;
                double x2 = edge.toPos().getX() + 0.5D;
                double y2 = edge.toPos().getY() + 0.75D;
                double z2 = edge.toPos().getZ() + 0.5D;
                float er = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.96F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.55F : 0.35F);
                float eg = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.78F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.50F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_OVERRIDE ? 1.00F : 0.86F));
                float eb = edge.colorKind() == HarborOverlaySyncPayload.COLOR_FUEL ? 0.22F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_CRUDE ? 0.72F
                        : (edge.colorKind() == HarborOverlaySyncPayload.COLOR_OVERRIDE ? 0.58F : 1.00F));
                addSegmentedLine(pose, lines, x1, y1, z1, x2, y2, z2, er, eg, eb, 0.78F);
            }
        } finally {
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void addHorizontalRing(
            PoseStack.Pose pose, VertexConsumer lines,
            double minX, double maxX, double y, double minZ, double maxZ,
            float r, float g, float b, float a) {
        addSegmentedLine(pose, lines, minX, y, minZ, maxX, y, minZ, r, g, b, a);
        addSegmentedLine(pose, lines, maxX, y, minZ, maxX, y, maxZ, r, g, b, a);
        addSegmentedLine(pose, lines, maxX, y, maxZ, minX, y, maxZ, r, g, b, a);
        addSegmentedLine(pose, lines, minX, y, maxZ, minX, y, minZ, r, g, b, a);
    }

    private static void addPerimeterMarkers(
            PoseStack.Pose pose, VertexConsumer lines,
            double minX, double maxX, double minY, double maxY, double minZ, double maxZ,
            double baseRingY, double postTopY) {
        for (double x = minX + POST_SPACING; x <= maxX - EDGE_POST_MARGIN; x += POST_SPACING) {
            boolean fullHeight = Math.round(x - minX) % Math.round(FULL_COLUMN_SPACING) == 0;
            addPerimeterPost(pose, lines, x, minZ, minY, maxY, baseRingY, postTopY, fullHeight);
            addPerimeterPost(pose, lines, x, maxZ, minY, maxY, baseRingY, postTopY, fullHeight);
        }
        for (double z = minZ + POST_SPACING; z <= maxZ - EDGE_POST_MARGIN; z += POST_SPACING) {
            boolean fullHeight = Math.round(z - minZ) % Math.round(FULL_COLUMN_SPACING) == 0;
            addPerimeterPost(pose, lines, minX, z, minY, maxY, baseRingY, postTopY, fullHeight);
            addPerimeterPost(pose, lines, maxX, z, minY, maxY, baseRingY, postTopY, fullHeight);
        }
    }

    private static void addPerimeterPost(
            PoseStack.Pose pose, VertexConsumer lines,
            double x, double z, double minY, double maxY,
            double baseRingY, double postTopY, boolean fullHeight) {
        if (fullHeight) {
            addSegmentedLine(pose, lines, x, minY, z, x, maxY, z, 0.333F, 0.800F, 1.000F, 0.36F);
        }
        addSegmentedLine(pose, lines, x, baseRingY, z, x, postTopY, z, 0.370F, 0.910F, 1.000F, 0.72F);
    }

    private static void addSegmentedLine(
            PoseStack.Pose pose, VertexConsumer lines,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            float r, float g, float b, float a) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-5D) return;
        float nx = (float) (dx / len);
        float ny = (float) (dy / len);
        float nz = (float) (dz / len);
        int segments = Math.max(1, (int) Math.ceil(len / MAX_LINE_SEGMENT_LENGTH));
        for (int i = 0; i < segments; i++) {
            double t0 = (double) i / segments;
            double t1 = (double) (i + 1) / segments;
            float sx = (float) (x1 + dx * t0);
            float sy = (float) (y1 + dy * t0);
            float sz = (float) (z1 + dz * t0);
            float ex = (float) (x1 + dx * t1);
            float ey = (float) (y1 + dy * t1);
            float ez = (float) (z1 + dz * t1);
            lines.addVertex(pose, sx, sy, sz).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
            lines.addVertex(pose, ex, ey, ez).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        }
    }
}
