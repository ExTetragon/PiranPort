package com.lex0v0.piranport.domain.rigging;

import java.util.Objects;

// 单个武器挂点定义：记录躯干局部偏移（格）、关联骨骼名、中立朝向、机械俯仰/偏航限位与炮管长度。
public record RiggingMountSlot(
        int slotIndex,
        String boneName,
        double offsetX,
        double offsetY,
        double offsetZ,
        float neutralYawDeg,
        float neutralPitchDeg,
        float minYawDeg,
        float maxYawDeg,
        float minPitchDeg,
        float maxPitchDeg,
        double barrelLength) {

    public RiggingMountSlot {
        if (slotIndex < 0) throw new IllegalArgumentException("slotIndex must be >= 0: " + slotIndex);
        boneName = Objects.requireNonNull(boneName, "boneName");
        if (minYawDeg > maxYawDeg) throw new IllegalArgumentException("minYawDeg > maxYawDeg");
        if (minPitchDeg > maxPitchDeg) throw new IllegalArgumentException("minPitchDeg > maxPitchDeg");
        if (!Double.isFinite(barrelLength) || barrelLength < 0.0) {
            throw new IllegalArgumentException("Invalid barrelLength: " + barrelLength);
        }
    }

    public float clampYaw(float yawDeg) {
        return Math.max(minYawDeg, Math.min(maxYawDeg, yawDeg));
    }

    public float clampPitch(float pitchDeg) {
        return Math.max(minPitchDeg, Math.min(maxPitchDeg, pitchDeg));
    }
}
