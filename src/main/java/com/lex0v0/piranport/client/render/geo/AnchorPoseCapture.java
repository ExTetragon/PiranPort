package com.lex0v0.piranport.client.render.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

// 敌我 L1 本体 -> L2 通用背架共享骨骼锚点采样器：在单次模型渲染遍历中零污染捕获主挂点（如 BackpackLocator）或回退挂点（rigging_anchor）矩阵。
public final class AnchorPoseCapture {
    private @Nullable String primaryBone;
    private @Nullable String fallbackBone;
    private @Nullable Matrix4f capturedPose;
    private @Nullable Matrix3f capturedNormal;
    private boolean matchedPrimary;

    public void begin(@Nullable String primaryBone, @Nullable String fallbackBone) {
        this.primaryBone = primaryBone;
        this.fallbackBone = fallbackBone;
        this.capturedPose = null;
        this.capturedNormal = null;
        this.matchedPrimary = false;
    }

    public void captureIfMatched(PoseStack poseStack, GeoBone bone, boolean isReRender) {
        if (isReRender || matchedPrimary || primaryBone == null) return;
        String name = bone.getName();
        boolean isPrimary = name.equals(primaryBone);
        boolean isFallback = !isPrimary && capturedPose == null
                && fallbackBone != null && !fallbackBone.equals(primaryBone) && name.equals(fallbackBone);
        if (!isPrimary && !isFallback) return;

        poseStack.pushPose();
        try {
            RenderUtil.translateMatrixToBone(poseStack, bone);
            RenderUtil.translateToPivotPoint(poseStack, bone);
            RenderUtil.rotateMatrixAroundBone(poseStack, bone);
            RenderUtil.scaleMatrixForBone(poseStack, bone);
            this.capturedPose = new Matrix4f(poseStack.last().pose());
            this.capturedNormal = new Matrix3f(poseStack.last().normal());
            if (isPrimary) {
                this.matchedPrimary = true;
            }
        } finally {
            poseStack.popPose();
        }
    }

    public boolean hasCaptured() {
        return capturedPose != null && capturedNormal != null;
    }

    public @Nullable Matrix4f pose() {
        return capturedPose;
    }

    public @Nullable Matrix3f normal() {
        return capturedNormal;
    }

    public void reset() {
        this.primaryBone = null;
        this.fallbackBone = null;
        this.capturedPose = null;
        this.capturedNormal = null;
        this.matchedPrimary = false;
    }
}
