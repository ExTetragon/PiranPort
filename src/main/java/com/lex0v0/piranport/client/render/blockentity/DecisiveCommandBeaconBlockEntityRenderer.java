package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.decisive.DecisiveBeaconState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

// 决战主岛中枢信标冲天光柱与近距悬浮标签渲染器（复用原版 BeaconRenderer，扩充垂直渲染裁剪盒）。
public final class DecisiveCommandBeaconBlockEntityRenderer implements BlockEntityRenderer<DecisiveCommandBeaconBlockEntity> {
    private static final double LABEL_MAX_DISTANCE_SQR = 64.0 * 64.0;
    private static final int IDLE_BEAM_HEIGHT = 64;
    private static final int ACTIVE_BEAM_HEIGHT = 128;
    private static final int LABEL_BG_COLOR = 0xB0081628;

    private final Font font;

    public DecisiveCommandBeaconBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(DecisiveCommandBeaconBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!ClientConfig.SHOW_TARGET_BEACON_VISUALS.get()) {
            return;
        }
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        DecisiveBeaconState st = be.beaconState();
        int beamHeight = st.isActive() ? ACTIVE_BEAM_HEIGHT : IDLE_BEAM_HEIGHT;
        int beamColor = switch (st) {
            case IDLE -> 0xFFB068FF;
            case ACTIVE -> 0xFFFF2A55;
            case ACTIVE_REMATCH -> pulseRematchColor(gameTime + partialTick);
            case CONQUERED -> gameTime < be.lastVictoryHighlightUntil() ? 0xFFFFD84A : 0xFF42E6B5;
        };
        float inner = st.isActive() ? 0.22F : 0.14F;
        float outer = st.isActive() ? 0.30F : 0.20F;
        BeaconRenderer.renderBeaconBeam(
                poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                1.0F, gameTime, 1, beamHeight, beamColor, inner, outer);

        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        BlockPos pos = be.getBlockPos();
        if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 2.8, pos.getZ() + 0.5) > LABEL_MAX_DISTANCE_SQR) {
            return;
        }
        Component line1 = Component.translatable("label.piranport.decisive_beacon.title");
        Component line2 = switch (st) {
            case IDLE -> Component.translatable("label.piranport.decisive_beacon.idle");
            case ACTIVE -> Component.translatable("label.piranport.decisive_beacon.active");
            case ACTIVE_REMATCH -> Component.translatable("label.piranport.decisive_beacon.rematch");
            case CONQUERED -> Component.translatable("label.piranport.decisive_beacon.conquered");
        };
        renderLabel(poseStack, buffer, mc, line1, 0xFFFF9AD5, line2, beamColor);
    }

    private void renderLabel(PoseStack poseStack, MultiBufferSource buffer, Minecraft mc,
                             Component line1, int color1, Component line2, int color2) {
        poseStack.pushPose();
        poseStack.translate(0.5, 2.75, 0.5);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        float scale = 0.028F;
        poseStack.scale(scale, -scale, scale);
        Matrix4f mat = poseStack.last().pose();
        font.drawInBatch(line1, -font.width(line1) * 0.5F, -11.0F, color1, false, mat, buffer,
                Font.DisplayMode.NORMAL, LABEL_BG_COLOR, LightTexture.FULL_BRIGHT);
        font.drawInBatch(line2, -font.width(line2) * 0.5F, 1.0F, color2, false, mat, buffer,
                Font.DisplayMode.NORMAL, LABEL_BG_COLOR, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static int pulseRematchColor(float ticks) {
        float t = 0.5F + 0.5F * Mth.sin(ticks * 0.14F);
        int r = (int) Mth.lerp(t, 0xD8, 0xFF);
        int g = (int) Mth.lerp(t, 0x4E, 0xD0);
        int b = (int) Mth.lerp(t, 0xFF, 0x48);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean shouldRenderOffScreen(DecisiveCommandBeaconBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(DecisiveCommandBeaconBlockEntity blockEntity, Vec3 cameraPos) {
        return Vec3.atCenterOf(blockEntity.getBlockPos()).multiply(1.0, 0.0, 1.0)
                .closerThan(cameraPos.multiply(1.0, 0.0, 1.0), getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(DecisiveCommandBeaconBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        return new AABB(
                pos.getX() - 4, pos.getY() - 2, pos.getZ() - 4,
                pos.getX() + 5, pos.getY() + ACTIVE_BEAM_HEIGHT + 2, pos.getZ() + 5);
    }
}
