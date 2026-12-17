package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.content.block.FuelBarrelBlock;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.registry.ModFluids;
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
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

// 仅绘制视窗背后的动态油体，外壳与双桶接缝交由烘焙模型处理。
public final class FuelBarrelRenderer implements BlockEntityRenderer<FuelBarrelBlockEntity> {
    // 模型单位。液体在 0.38 的镂空刻度板与 0.52 的内衬之间，横放时桶心降至 7.45。
    private static final float GLASS = 0.45F / 16;
    private static final float VERTICAL_BOTTOM = 4F / 16;
    private static final float HORIZONTAL_BOTTOM = 5.95F / 16;

    public static float liquidHeight(Direction.Axis axis, FuelBarrelBlock.Part part, double fill) {
        if (!Double.isFinite(fill) || fill <= 0) return 0;
        // 竖向双桶的上下刻度窗各承担一半量程，接箍处没有读数盲区。
        if (axis == Direction.Axis.Y && part != FuelBarrelBlock.Part.SINGLE) {
            fill = fill * 2 - (part == FuelBarrelBlock.Part.UPPER ? 1 : 0);
            if (fill <= 0) return 0;
        }
        float fraction = (float) Math.min(1, fill);
        return axis == Direction.Axis.Y
                ? VERTICAL_BOTTOM + (8F / 16) * fraction
                : HORIZONTAL_BOTTOM + (3F / 16) * fraction;
    }

    @Override
    public void render(FuelBarrelBlockEntity barrel, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int light, int overlay) {
        var fluid = barrel.getDisplayFluid();
        if (fluid.isEmpty()) return;
        var state = barrel.getBlockState();
        Direction.Axis axis = state.getValue(FuelBarrelBlock.AXIS);
        float top = liquidHeight(axis, state.getValue(FuelBarrelBlock.PART), barrel.getDisplayFill());
        float bottom = axis == Direction.Axis.Y ? VERTICAL_BOTTOM : HORIZONTAL_BOTTOM;
        if (top <= bottom) return;
        var extensions = IClientFluidTypeExtensions.of(fluid.getFluid());
        ResourceLocation texture = extensions.getStillTexture(fluid);
        if (texture == null) return;
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
        int color = extensions.getTintColor(fluid);
        // 燃油的世界贴图半透明，窄视窗内使用实色采样，避免混入蓝色内衬。其他流体保留透明度。
        var layer = fluid.is(ModFluids.FUEL_OIL.get())
                ? RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS)
                : RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        var consumer = buffers.getBuffer(layer);
        float start = axis == Direction.Axis.Y ? 6.5F / 16 : 4F / 16;
        float end = 1 - start;
        PoseStack.Pose pose = poses.last();
        // 只在两侧视窗内绘制，避免整格油体穿出八角切面和端盖。
        if (axis == Direction.Axis.X) {
            window(consumer, pose, sprite, color, light, Direction.NORTH, end, start, bottom, top);
            window(consumer, pose, sprite, color, light, Direction.SOUTH, start, end, bottom, top);
        } else {
            window(consumer, pose, sprite, color, light, Direction.WEST, start, end, bottom, top);
            window(consumer, pose, sprite, color, light, Direction.EAST, end, start, bottom, top);
        }
    }

    private static void window(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                               int color, int light, Direction normal,
                               float left, float right, float bottom, float top) {
        float depth = normal.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? GLASS : 1 - GLASS;
        boolean alongX = normal.getAxis() == Direction.Axis.Z;
        float x0 = alongX ? left : depth, z0 = alongX ? depth : left;
        float x1 = alongX ? right : depth, z1 = alongX ? depth : right;
        emitVertex(out, pose, sprite, color, light, normal, x0, top, z0);
        emitVertex(out, pose, sprite, color, light, normal, x0, bottom, z0);
        emitVertex(out, pose, sprite, color, light, normal, x1, bottom, z1);
        emitVertex(out, pose, sprite, color, light, normal, x1, top, z1);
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
        float localV = 1 - vy;
        out.addVertex(pose, vx, vy, vz).setColor(color)
                .setUv(sprite.getU(localU), sprite.getV(localV))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, normal.getStepX(), normal.getStepY(), normal.getStepZ());
    }
}
