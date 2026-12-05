package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.client.ClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 演习靶场信标垂直光柱渲染器：复刻原版信标光柱，激活时呈海蓝青色直冲云霄，受客户端 [perception] 开关控制。
public final class TargetBeaconBlockEntityRenderer implements BlockEntityRenderer<TargetBeaconBlockEntity> {
    private static final int BEAM_COLOR_ACTIVE = 0xFF32D8FF;
    private static final int BEAM_HEIGHT = 128;

    public TargetBeaconBlockEntityRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(TargetBeaconBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!ClientConfig.SHOW_TARGET_BEACON_VISUALS.get() || !be.isActive()) {
            return;
        }
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        poseStack.pushPose();
        poseStack.translate(0.0, 0.75, 0.0);
        BeaconRenderer.renderBeaconBeam(
                poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                1.0F, gameTime, 0, BEAM_HEIGHT, BEAM_COLOR_ACTIVE, 0.14F, 0.20F);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(TargetBeaconBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(TargetBeaconBlockEntity blockEntity, Vec3 cameraPos) {
        return Vec3.atCenterOf(blockEntity.getBlockPos()).multiply(1.0, 0.0, 1.0)
                .closerThan(cameraPos.multiply(1.0, 0.0, 1.0), getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(TargetBeaconBlockEntity blockEntity) {
        var pos = blockEntity.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, pos.getY() + BEAM_HEIGHT, pos.getZ() + 1.0);
    }
}
