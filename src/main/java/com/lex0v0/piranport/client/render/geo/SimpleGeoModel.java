package com.lex0v0.piranport.client.render.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.AnimationProcessor;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;

// 共享 GeckoLib 模型路由与零居中偏移对象渲染器（严格位于 client.render.geo，满足 ArchUnit R7）。
public class SimpleGeoModel<T extends SimpleGeoAnimatable> extends GeoModel<T> {
    // 仰头（headPitchRad > 0）时对挂在 Head 子树下的后发根骨施加重力垂落反补偿，避免垂发向前穿入躯干。
    public static final float BACK_HAIR_PITCH_COMPENSATION = 1.20F;

    private static final Set<String> BACK_HAIR_COMPENSATION_BONES = Set.of(
            "LongHair", "Nape", "NapeEnds", "Bob", "BackLocks", "TiedHair", "hair_back");
    private static final Set<String> HANGING_HAIR = Set.of("LongHair", "FLongHair", "Nape", "TiedHair", "hair_back");
    private static final float MAX_HEAD_PITCH = (float) Math.toRadians(35);

    // 未执行动画求值的独立姿势预览以绑定姿势为基准，避免逐帧累加。
    public static void applyHeadPoseWithHairCompensation(AnimationProcessor<?> processor,
                                                        float relHeadYawRad, float headPitchRad) {
        applyHeadPose(processor, relHeadYawRad, headPitchRad, false);
    }

    // GeckoLib 4.9.3 在 tickAnimation 末尾清空变化标记，此时骨上仍是本帧动画或回正插值。
    public static void applyHeadPoseAfterAnimation(AnimationProcessor<?> processor,
                                                   float relHeadYawRad, float headPitchRad) {
        applyHeadPose(processor, relHeadYawRad, headPitchRad, true);
    }

    private static void applyHeadPose(AnimationProcessor<?> processor, float relHeadYawRad,
                                      float headPitchRad, boolean animationTicked) {
        if (processor == null) return;
        GeoBone head = processor.getBone("Head");
        if (head == null) head = processor.getBone("head");
        if (head == null) return;
        head.setRotY(relHeadYawRad);
        head.setRotX(headPitchRad);
        float compensation = headPitchRad > 0.0F ? headPitchRad * BACK_HAIR_PITCH_COMPENSATION : 0.0F;
        compensateBackHairChildren(head, head, compensation, animationTicked);
    }

    private static void compensateBackHairChildren(GeoBone head, GeoBone parent, float compensation,
                                                   boolean animationTicked) {
        for (GeoBone child : parent.getChildBones()) {
            String name = child.getName();
            boolean match = BACK_HAIR_COMPENSATION_BONES.contains(name)
                    || ("FLongHair".equals(name) && !hasDescendantBone(child, "LongHair"));
            if (match) {
                BoneSnapshot init = child.getInitialSnapshot();
                float baseRotX = animationTicked || child.hasRotationChanged()
                        ? child.getRotX()
                        : (init != null ? init.getRotX() : 0.0F);
                child.setRotX(baseRotX - compensation);
                if (animationTicked && compensation > 0 && head.getRotY() != 0 && HANGING_HAIR.contains(name)) {
                    relieveShoulderTurn(head, child);
                }
                // setRotX 会标记旋转，避免下一帧无动画时跳过 GeckoLib 的回正。
                child.resetStateChanges();
                // 已在顶层垂发根骨施加补偿，不再向同分支子孙骨叠加。
                continue;
            }
            compensateBackHairChildren(head, child, compensation, animationTicked);
        }
    }

    // 仰头转身时垂发绕颈轴少跟转，给外侧肩领留出背隙。平视、低头和贴头短发保持原偏航。
    private static void relieveShoulderTurn(GeoBone head, GeoBone hair) {
        float pitch = head.getRotX();
        float yaw = head.getRotY();
        float depth = (hair.getPivotZ() - head.getPivotZ()) * (float) Math.cos(pitch)
                + (hair.getPivotY() - head.getPivotY()) * (float) Math.sin(pitch);
        if (depth <= 0) return;

        float weight = Math.min(1, pitch / MAX_HEAD_PITCH);
        weight *= weight;
        // 将躯干竖轴上的反转转换到已俯仰的头部坐标系，再叠加本帧局部姿势。
        Vector3f angles = new Matrix3f().rotationX(-pitch).rotateY(-0.8F * weight * yaw).rotateX(pitch)
                .rotateZYX(hair.getRotZ(), hair.getRotY(), hair.getRotX()).getEulerAnglesZYX(new Vector3f());
        hair.updateRotation(angles.x, angles.y, angles.z);

        // 发根保留部分横向位移，补回转头损失的纵深。GeckoLib 平移的 X 轴与模型坐标反向。
        float lateral = (float) Math.sin(yaw);
        Vector3f shift = new Vector3f(-0.6F * lateral, 0, 1 - (float) Math.cos(yaw) + 0.36F * Math.abs(lateral))
                .mul(weight * depth).rotateY(-yaw).rotateX(-pitch);
        hair.updatePosition(hair.getPosX() - shift.x, hair.getPosY() + shift.y, hair.getPosZ() + shift.z);
    }

    private static boolean hasDescendantBone(GeoBone bone, String targetName) {
        for (GeoBone child : bone.getChildBones()) {
            if (targetName.equals(child.getName()) || hasDescendantBone(child, targetName)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public ResourceLocation getModelResource(T animatable, @Nullable GeoRenderer<T> renderer) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return animatable.geoModel();
    }

    @Override
    public ResourceLocation getTextureResource(T animatable, @Nullable GeoRenderer<T> renderer) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        return animatable.texture();
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return animatable.animation();
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation texture) {
        return RenderType.entityCutoutNoCull(texture);
    }

    // 去除 GeoObjectRenderer 默认的 (0.5, 0.51, 0.5) 方块居中偏移，直接锚定在调用方原点。
    public static class OriginRenderer<T extends SimpleGeoAnimatable> extends GeoObjectRenderer<T> {
        public OriginRenderer(GeoModel<T> model) {
            super(model);
        }

        @Override
        public void preRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                              @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer,
                              boolean isReRender, float partialTick, int packedLight, int packedOverlay, int colour) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender,
                    partialTick, packedLight, packedOverlay);
        }
    }
}
