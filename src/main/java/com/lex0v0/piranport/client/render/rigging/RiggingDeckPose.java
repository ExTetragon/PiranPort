package com.lex0v0.piranport.client.render.rigging;

import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

// 计算游泳态舰载机甲板在父空间的水平补偿旋转，保持挂点枢轴不动。
final class RiggingDeckPose {
    private RiggingDeckPose() {}

    static Matrix3f levelingRotation(Matrix4fc playerPose, float swimPitch, float swimAmount,
                                      float bodyX, float bodyY, float bodyZ, float tilt) {
        Matrix3f base = new Matrix3f(playerPose);
        Matrix3f tiltedBody = new Matrix3f().rotationZYX(bodyZ, bodyY, bodyX + tilt);
        float retained = 1.0F - swimAmount;
        // 原版先绕 X 旋转再应用 scale(-1, -1, 1)，在镜像后用同号角度抵消。
        // 在父空间修正躯干俯仰和横滚，不改变后续的视觉偏航与挂点骨骼。
        return new Matrix3f(base).rotateX(swimPitch)
                .rotateZYX(bodyZ * retained, bodyY, (bodyX + tilt) * retained)
                .mul(tiltedBody.transpose())
                .mul(base.invert());
    }

    static void apply(Matrix4f pose, Matrix3f normal, Matrix3fc rotation) {
        // 仅左乘朝向与法线矩阵，保持挂点枢轴位置紧贴舰装骨骼。
        pose.set3x3(new Matrix3f(rotation).mul(new Matrix3f(pose)));
        normal.mulLocal(rotation);
    }
}
