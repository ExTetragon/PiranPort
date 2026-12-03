package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.content.block.FuelBarrelBlock;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

// 仅绘制视窗背后的动态油体，外壳与双桶接缝交由烘焙模型处理。
public final class FuelBarrelRenderer implements BlockEntityRenderer<FuelBarrelBlockEntity> {
    private static final float INSET = .002F;

    public static float liquidHeight(Direction.Axis axis, FuelBarrelBlock.Part part, double fill) {
        if (fill <= 0) return 0;
        boolean verticalPair = axis == Direction.Axis.Y && part != FuelBarrelBlock.Part.SINGLE;
        double height = 6.0 / 32 + (verticalPair ? 52.0 / 32 : 20.0 / 32) * Math.min(1, fill);
        if (verticalPair && part == FuelBarrelBlock.Part.UPPER) height--;
        return Mth.clamp((float) height, 0, 1 - INSET);
    }

    @Override
    public void render(FuelBarrelBlockEntity barrel, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int light, int overlay) {
        var fluid = barrel.getDisplayFluid();
        if (fluid.isEmpty()) return;
        float height = liquidHeight(barrel.getBlockState().getValue(FuelBarrelBlock.AXIS),
                barrel.getBlockState().getValue(FuelBarrelBlock.PART), barrel.getDisplayFill());
        if (height <= INSET) return;
        var extensions = IClientFluidTypeExtensions.of(fluid.getFluid());
        ResourceLocation texture = extensions.getStillTexture(fluid);
        if (texture == null) return;
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
        int color = extensions.getTintColor(fluid);
        var consumer = buffers.getBuffer(RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS));
        float a = INSET, b = 1 - INSET;
        PoseStack.Pose pose = poses.last();
        // 真实动画图集和流体色调同时用于自有油品及其他模组流体（零数组分配标量写入）。
        quad(consumer, pose, sprite, color, light, Direction.NORTH, b, height, a, b, a, a, a, a, a, a, height, a);
        quad(consumer, pose, sprite, color, light, Direction.SOUTH, a, height, b, a, a, b, b, a, b, b, height, b);
        quad(consumer, pose, sprite, color, light, Direction.WEST, a, height, a, a, a, a, a, a, b, a, height, b);
        quad(consumer, pose, sprite, color, light, Direction.EAST, b, height, b, b, a, b, b, a, a, b, height, a);
        quad(consumer, pose, sprite, color, light, Direction.UP, a, height, b, b, height, b, b, height, a, a, height, a);
        quad(consumer, pose, sprite, color, light, Direction.DOWN, a, a, a, b, a, a, b, a, b, a, a, b);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                             int color, int light, Direction normal,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3) {
        emitVertex(out, pose, sprite, color, light, normal, x0, y0, z0);
        emitVertex(out, pose, sprite, color, light, normal, x1, y1, z1);
        emitVertex(out, pose, sprite, color, light, normal, x2, y2, z2);
        emitVertex(out, pose, sprite, color, light, normal, x3, y3, z3);
    }

    private static void emitVertex(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                                   int color, int light, Direction normal, float vx, float vy, float vz) {
        // 每格固定一个纹理周期，按顶点位置裁剪，液位变化不缩放已显示的纹理。
        float localU = switch (normal) {
            case NORTH -> 1 - vx;
            case EAST -> 1 - vz;
            case WEST -> vz;
            default -> vx;
        };
        float localV = switch (normal) {
            case UP -> vz;
            case DOWN -> 1 - vz;
            default -> 1 - vy;
        };
        out.addVertex(pose, vx, vy, vz).setColor(color)
                .setUv(sprite.getU(localU), sprite.getV(localV))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, normal.getStepX(), normal.getStepY(), normal.getStepZ());
    }
}
