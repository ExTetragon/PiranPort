package com.lex0v0.piranport.domain.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// 敌我航母通用甲板着舰位姿值对象：统一封装下滑道切入点、阻拦索接地点、甲板停机点、跑道航向与下滑俯角，零客户端/实体依赖。
public record DeckLandingPose(
        Vec3 approachEntryPos,
        Vec3 touchdownPos,
        Vec3 parkPos,
        float landingYawDeg,
        float glidePitchDeg) {

    public static final float DEFAULT_FRIENDLY_GLIDE_PITCH_DEG = 14.0F;
    public static final float DEFAULT_ABYSSAL_GLIDE_PITCH_DEG = 12.0F;
    public static final double DEFAULT_APPROACH_DISTANCE = 6.5;
    public static final double DEFAULT_TOUCHDOWN_BACK_OFFSET = 0.85;
    public static final double TOUCHDOWN_CAPTURE_RADIUS = 2.0;
    public static final double HIGH_SPEED_CAPTURE_RADIUS = 3.0;
    public static final double HIGH_SPEED_CARRIER_THRESHOLD = 0.35;
    private static final double FINAL_APPROACH_FUNNEL_DIST = 11.5;
    private static final double FINAL_APPROACH_FUNNEL_LATERAL = 5.0;
    private static final double APPROACH_ENTRY_CAPTURE_RADIUS = 4.2;
    private static final double DIRECT_FINAL_RADIUS = 6.5;

    public DeckLandingPose {
        if (approachEntryPos == null || !isFinite(approachEntryPos)) {
            throw new IllegalArgumentException("DeckLandingPose approachEntryPos must be finite");
        }
        if (touchdownPos == null || !isFinite(touchdownPos)) {
            throw new IllegalArgumentException("DeckLandingPose touchdownPos must be finite");
        }
        if (parkPos == null || !isFinite(parkPos)) {
            throw new IllegalArgumentException("DeckLandingPose parkPos must be finite");
        }
        landingYawDeg = Float.isFinite(landingYawDeg) ? Mth.wrapDegrees(landingYawDeg) : 0.0F;
        glidePitchDeg = Float.isFinite(glidePitchDeg) ? Mth.clamp(glidePitchDeg, 2.0F, 35.0F) : DEFAULT_ABYSSAL_GLIDE_PITCH_DEG;
    }

    public static DeckLandingPose fromDeckPoint(Vec3 parkPos, float landingYawDeg,
                                                double touchdownBackOffset, double approachDistance,
                                                float glidePitchDeg) {
        float wrappedYaw = Float.isFinite(landingYawDeg) ? Mth.wrapDegrees(landingYawDeg) : 0.0F;
        double safeBack = Double.isFinite(touchdownBackOffset) ? Math.max(0.0, touchdownBackOffset) : DEFAULT_TOUCHDOWN_BACK_OFFSET;
        double safeApproach = Double.isFinite(approachDistance) ? Math.max(0.5, approachDistance) : DEFAULT_APPROACH_DISTANCE;
        float clampedPitch = Float.isFinite(glidePitchDeg) ? Mth.clamp(glidePitchDeg, 2.0F, 35.0F) : DEFAULT_ABYSSAL_GLIDE_PITCH_DEG;
        double yawRad = wrappedYaw * Mth.DEG_TO_RAD;
        Vec3 deckForward = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 touchdown = parkPos.subtract(deckForward.scale(safeBack));
        double approachHeight = safeApproach * Math.tan(clampedPitch * Mth.DEG_TO_RAD);
        Vec3 approachEntry = touchdown.subtract(deckForward.scale(safeApproach)).add(0.0, approachHeight, 0.0);
        return new DeckLandingPose(approachEntry, touchdown, parkPos, wrappedYaw, clampedPitch);
    }

    public Vec3 deckForward() {
        double yawRad = landingYawDeg * Mth.DEG_TO_RAD;
        return new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
    }

    // 沿跑道航向向下倾斜的着舰下滑单位向量（y < 0）。
    public Vec3 glideDirection() {
        float yawRad = landingYawDeg * Mth.DEG_TO_RAD;
        float pitchRad = glidePitchDeg * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosPitch, -Math.sin(pitchRad), Math.cos(yawRad) * cosPitch).normalize();
    }

    // 判断机群是否已进入舰尾五边下滑道（已贴近接地点、抵达切入点，或落入舰尾下滑漏斗内）。
    public boolean isOnFinalApproach(Vec3 planePos) {
        if (planePos == null || !isFinite(planePos)) return true;
        Vec3 rel = planePos.subtract(touchdownPos);
        double distSq = rel.lengthSqr();
        if (distSq <= DIRECT_FINAL_RADIUS * DIRECT_FINAL_RADIUS) {
            return true;
        }
        if (planePos.distanceToSqr(approachEntryPos) <= APPROACH_ENTRY_CAPTURE_RADIUS * APPROACH_ENTRY_CAPTURE_RADIUS) {
            return true;
        }
        if (distSq > FINAL_APPROACH_FUNNEL_DIST * FINAL_APPROACH_FUNNEL_DIST) {
            return false;
        }
        Vec3 fwd = deckForward();
        double alongDeck = rel.x * fwd.x + rel.z * fwd.z;
        double horizSq = rel.x * rel.x + rel.z * rel.z;
        double crossSq = Math.max(0.0, horizSq - alongDeck * alongDeck);
        return alongDeck <= 1.0 && crossSq <= FINAL_APPROACH_FUNNEL_LATERAL * FINAL_APPROACH_FUNNEL_LATERAL;
    }

    // 两段式返航前馈导航点：外圈切入舰尾下滑道入口，进入五边后直指阻拦索接地点。
    public Vec3 resolveSteerTarget(Vec3 planePos, Vec3 carrierVel, float planeSpeedBpt, double maxLeadTicks) {
        Vec3 anchor = isOnFinalApproach(planePos) ? touchdownPos : approachEntryPos;
        double vx = carrierVel != null && Double.isFinite(carrierVel.x) ? carrierVel.x : 0.0;
        double vy = carrierVel != null && Double.isFinite(carrierVel.y) ? carrierVel.y : 0.0;
        double vz = carrierVel != null && Double.isFinite(carrierVel.z) ? carrierVel.z : 0.0;
        double[] lead = AircraftBallisticsMath.predictCarrierInterceptPoint(
                planePos.x, planePos.y, planePos.z,
                anchor.x, anchor.y, anchor.z,
                vx, vy, vz,
                planeSpeedBpt, maxLeadTicks);
        return new Vec3(lead[0], lead[1], lead[2]);
    }

    // 扫掠线段着舰接地判定：常规航速紧贴甲板接地点回收，高速机动航母自动放宽至安全拦截半径防穿模盘旋。
    public boolean hasReachedTouchdown(Vec3 prevPos, Vec3 curPos, double carrierSpeedBpt) {
        if (curPos == null || !isFinite(curPos)) return false;
        Vec3 start = (prevPos != null && isFinite(prevPos)) ? prevPos : curPos;
        double radius = carrierSpeedBpt > HIGH_SPEED_CARRIER_THRESHOLD ? HIGH_SPEED_CAPTURE_RADIUS : TOUCHDOWN_CAPTURE_RADIUS;
        double radiusSq = radius * radius;
        return distanceSqToSegment(touchdownPos, start, curPos) <= radiusSq
                || distanceSqToSegment(parkPos, start, curPos) <= radiusSq;
    }

    private static double distanceSqToSegment(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSq = ab.lengthSqr();
        if (lenSq <= 1.0E-8) {
            return point.distanceToSqr(a);
        }
        double t = Mth.clamp(point.subtract(a).dot(ab) / lenSq, 0.0, 1.0);
        Vec3 closest = a.add(ab.scale(t));
        return point.distanceToSqr(closest);
    }

    private static boolean isFinite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
