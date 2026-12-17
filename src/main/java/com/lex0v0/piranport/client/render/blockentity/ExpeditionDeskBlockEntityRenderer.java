package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.ExpeditionDeskBlock;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * 远征调度台（LOWER 主锚）BlockEntityRenderer（纯客户端）：
 * 静态图柜与上格海图架走原版区块烘焙，木舵独立模型 {@code block/expedition_desk_wheel}
 * 在 {@code pos.above()} 处绕转轴 (8, 7, 4) 旋转，存在 RUNNING 编队时平滑自动转动。
 */
public final class ExpeditionDeskBlockEntityRenderer implements BlockEntityRenderer<ExpeditionDeskBlockEntity> {
    public static final ResourceLocation WHEEL_MODEL_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "block/expedition_desk_wheel");
    public static final ModelResourceLocation WHEEL_MODEL_LOCATION =
            ModelResourceLocation.standalone(WHEEL_MODEL_ID);

    private static final float WHEEL_PIVOT_X = 8.0F / 16.0F;
    private static final float WHEEL_PIVOT_Y = 7.0F / 16.0F;
    private static final float WHEEL_PIVOT_Z = 4.0F / 16.0F;
    private static final Direction[] DIRECTIONS_WITH_NULL = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
    };

    private final ModelManager modelManager;
    private final RandomSource quadRandom = RandomSource.create(42L);

    public ExpeditionDeskBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.modelManager = context.getBlockRenderDispatcher().getBlockModelShaper().getModelManager();
    }

    public static float facingYawDegrees(Direction facing) {
        return switch (facing) {
            case EAST -> -90.0F;
            case SOUTH -> 180.0F;
            case WEST -> 90.0F;
            default -> 0.0F;
        };
    }

    @Override
    public void render(ExpeditionDeskBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) return;

        BlockState lowerState = be.getBlockState();
        if (!lowerState.is(ModBlocks.EXPEDITION_DESK.get())
                || lowerState.getValue(ExpeditionDeskBlock.HALF) != DoubleBlockHalf.LOWER) {
            return;
        }
        BlockPos upperPos = be.getBlockPos().above();
        BlockState upperState = level.getBlockState(upperPos);
        if (!upperState.is(ModBlocks.EXPEDITION_DESK.get())
                || upperState.getValue(ExpeditionDeskBlock.HALF) != DoubleBlockHalf.UPPER) {
            return;
        }

        BakedModel wheelModel = modelManager.getModel(WHEEL_MODEL_LOCATION);
        if (wheelModel == modelManager.getMissingModel()) return;

        Direction facing = lowerState.getValue(ExpeditionDeskBlock.FACING);
        int upperLight = LevelRenderer.getLightColor(level, upperPos);
        float angleDeg = be.wheelAngleDegrees(partialTick);
        VertexConsumer consumer = buffer.getBuffer(Sheets.cutoutBlockSheet());

        poseStack.pushPose();
        poseStack.translate(0.5F, 1.0F, 0.5F);
        poseStack.mulPose(Axis.YP.rotationDegrees(facingYawDegrees(facing)));
        poseStack.translate(WHEEL_PIVOT_X - 0.5F, WHEEL_PIVOT_Y, WHEEL_PIVOT_Z - 0.5F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(angleDeg));
        poseStack.translate(-WHEEL_PIVOT_X, -WHEEL_PIVOT_Y, -WHEEL_PIVOT_Z);
        PoseStack.Pose pose = poseStack.last();
        for (Direction dir : DIRECTIONS_WITH_NULL) {
            quadRandom.setSeed(42L);
            List<BakedQuad> quads = wheelModel.getQuads(null, dir, quadRandom, ModelData.EMPTY, null);
            for (BakedQuad quad : quads) {
                consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, upperLight, packedOverlay, true);
            }
        }
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(ExpeditionDeskBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 2.0D, pos.getZ() + 1.0D);
    }
}
