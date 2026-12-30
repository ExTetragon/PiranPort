package com.lex0v0.piranport.client.render.rigging;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.util.RenderUtil;

// 第一人称沿用本体的手臂子树、逐面 UV 和腕饰。只读共享骨骼，避免串入第三人称动画。
record ShipgirlArm(BakedGeoModel model, ResourceLocation texture, GeoBone root, GeoBone grip, float x, float scale) {
    static @Nullable ShipgirlArm bind(BakedGeoModel model, ResourceLocation texture, HumanoidArm side) {
        boolean right = side == HumanoidArm.RIGHT;
        GeoBone root = model.getBone(right ? "RightArm" : "LeftArm").orElse(null);
        if (root == null || root.getCubes().isEmpty()) return null;
        GeoBone grip = model.searchForChildBone(root, right ? "RightHandLocator" : "LeftHandLocator");
        if (grip == null) return null;
        float length = root.getPivotY() - grip.getPivotY();
        if (!Float.isFinite(length) || length <= 0) return null;
        // 以握点对齐原版手臂末端附近，统一不同舰娘的肩腕距离。U-47 的手直接建在前臂上。
        return new ShipgirlArm(model, texture, root, grip, right ? -6 : 6, 10 / length);
    }

    void render(GeoRenderer<?> renderer, PoseStack pose, VertexConsumer buffer, int light) {
        pose.pushPose();
        try {
            pose.translate(x / 16, 11.5F / 16, 0);
            pose.scale(-scale, -scale, scale);
            RenderUtil.translateAwayFromPivotPoint(pose, grip);
            drawBone(renderer, pose, buffer, light, root);
        } finally {
            pose.popPose();
        }
    }

    private static void drawBone(GeoRenderer<?> renderer, PoseStack pose, VertexConsumer buffer, int light, GeoBone bone) {
        renderer.renderCubesOfBone(pose, bone, buffer, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        for (GeoBone child : bone.getChildBones()) {
            pose.pushPose();
            try {
                // 原版提供整臂姿势，子骨保留绑定角度。模型首次参与动画计算前尚无初始快照。
                RenderUtil.translateToPivotPoint(pose, child);
                var initial = child.getInitialSnapshot();
                if (initial != null) {
                    RenderUtil.optionalRotateZYX(pose, initial.getRotZ(), initial.getRotY(), initial.getRotX());
                } else {
                    RenderUtil.rotateMatrixAroundBone(pose, child);
                }
                RenderUtil.translateAwayFromPivotPoint(pose, child);
                drawBone(renderer, pose, buffer, light, child);
            } finally {
                pose.popPose();
            }
        }
    }
}
