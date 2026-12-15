package com.lex0v0.piranport.domain.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 敌我航母通用甲板起飞位姿值对象：统一封装起滑点、离舰点、甲板航向与初始爬升仰角，零客户端/实体依赖。
public record DeckTakeoffPose(
        Vec3 deckStartPos,
        Vec3 liftoffPos,
        float takeoffYawDeg,
        float climbPitchDeg) {

    public static final float DEFAULT_FRIENDLY_CLIMB_PITCH_DEG = -14.0F;
    public static final float DEFAULT_ABYSSAL_CLIMB_PITCH_DEG = -12.0F;

    public DeckTakeoffPose {
        if (deckStartPos == null || !isFinite(deckStartPos)) {
            throw new IllegalArgumentException("DeckTakeoffPose deckStartPos must be finite");
        }
        if (liftoffPos == null || !isFinite(liftoffPos)) {
            throw new IllegalArgumentException("DeckTakeoffPose liftoffPos must be finite");
        }
        takeoffYawDeg = Float.isFinite(takeoffYawDeg) ? Mth.wrapDegrees(takeoffYawDeg) : 0.0F;
        climbPitchDeg = Float.isFinite(climbPitchDeg) ? Mth.clamp(climbPitchDeg, -38.0F, 15.0F) : DEFAULT_ABYSSAL_CLIMB_PITCH_DEG;
    }

    public static DeckTakeoffPose fromDeckPoint(Vec3 deckStartPos, float takeoffYawDeg,
                                                double rollDistance, float climbPitchDeg) {
        float wrappedYaw = Float.isFinite(takeoffYawDeg) ? Mth.wrapDegrees(takeoffYawDeg) : 0.0F;
        double safeRoll = Double.isFinite(rollDistance) ? Math.max(0.0, rollDistance) : 0.0;
        double yawRad = wrappedYaw * Mth.DEG_TO_RAD;
        Vec3 deckForward = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 liftoff = deckStartPos.add(deckForward.scale(safeRoll));
        return new DeckTakeoffPose(deckStartPos, liftoff, wrappedYaw, climbPitchDeg);
    }

    public Vec3 launchDirection() {
        float yawRad = takeoffYawDeg * Mth.DEG_TO_RAD;
        float pitchRad = climbPitchDeg * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosPitch, -Math.sin(pitchRad), Math.cos(yawRad) * cosPitch).normalize();
    }

    private static boolean isFinite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
