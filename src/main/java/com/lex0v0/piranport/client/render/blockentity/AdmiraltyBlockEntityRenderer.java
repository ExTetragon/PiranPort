package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/**
 * 提督府（LOWER 主锚）BlockEntityRenderer（纯客户端）：
 * 静态基座与上格地球仪本体保持 RenderShape.MODEL 原版区块烘焙与完整 AO，
 * 由唯一主锚 BE 在 pos.above() 处叠加绘制旋转的银色子午环与黄铜刻度环，并显式扩展 1×2 视锥裁剪盒。
 */
public final class AdmiraltyBlockEntityRenderer implements BlockEntityRenderer<AdmiraltyBlockEntity> {
    public AdmiraltyBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(AdmiraltyBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        BlockState lowerState = be.getBlockState();
        if (!lowerState.is(ModBlocks.ADMIRALTY.get())
                || !lowerState.hasProperty(AdmiraltyBlock.HALF)
                || lowerState.getValue(AdmiraltyBlock.HALF) != DoubleBlockHalf.LOWER) {
            return;
        }
        BlockPos upperPos = be.getBlockPos().above();
        BlockState upperState = level.getBlockState(upperPos);
        if (!upperState.is(ModBlocks.ADMIRALTY.get())
                || !upperState.hasProperty(AdmiraltyBlock.HALF)
                || upperState.getValue(AdmiraltyBlock.HALF) != DoubleBlockHalf.UPPER) {
            return;
        }

        float timeTicks = (float) (level.getGameTime() % AdmiraltyArmillaryRenderer.WORLD_PERIOD_TICKS) + partialTick;
        BlockPos pos = be.getBlockPos();
        float phaseOffset = ((pos.getX() * 29 + pos.getZ() * 17) & 63) * 0.1F;
        int upperLight = LevelRenderer.getLightColor(level, upperPos);

        poseStack.pushPose();
        poseStack.translate(0.0D, 1.0D, 0.0D);
        AdmiraltyArmillaryRenderer.renderRings(poseStack, buffer, timeTicks, phaseOffset, upperLight, packedOverlay);
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(AdmiraltyBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 2.0D, pos.getZ() + 1.0D);
    }
}
