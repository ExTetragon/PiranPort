package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.equipment.MissileRole;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 纯领域导弹弹道、离架净空向量、MAWS 与 MK-10 自动反导几何预测数学（零 Entity/Level 依赖，供服务端实体与 JUnit 5 共用）。
public final class MissileBallisticsMath {
    private MissileBallisticsMath() {}

    // 发射架通用净空与干湿预留常量
    public static final float LAUNCH_PITCH_UP_DEG = 45.0F;
    public static final double LAUNCH_CLEARANCE_RADIUS = 0.5;
    public static final double LAUNCH_CLEARANCE_LENGTH = 8.0;
    public static final double MUZZLE_WET_CHECK_STEP = 2.0;

    // SY-1 反舰导弹确定性数值锚点（0.2.11）
    public static final float SY1_LAUNCH_SPEED = 0.95F;
    public static final float SY1_CRUISE_SPEED = 1.65F;
    public static final float SY1_DIVE_SPEED = 2.10F;
    public static final int SY1_CLIMB_TICKS = 12;
    public static final double SY1_CRUISE_ALT_ABOVE_TARGET = 10.0;
    public static final float SY1_MAX_TURN_DEG_PER_TICK = 7.0F;
    public static final double SY1_TERMINAL_DIVE_RANGE = 28.0;
    public static final int SY1_MAX_FLIGHT_TICKS = 140;
    public static final float SY1_PROXIMITY_RADIUS = 0.8F;
    public static final float SY1_BASE_DAMAGE = 38.0F;
    public static final float SY1_ARMOR_IGNORE = 0.35F;

    // MK-10 防空/反导导弹确定性数值锚点（0.2.11）
    public static final float MK10_LAUNCH_SPEED = 1.20F;
    public static final float MK10_PURSUIT_SPEED = 2.80F;
    public static final int MK10_ALIGN_TICKS = 4;
    public static final float MK10_MAX_TURN_DEG_PER_TICK = 14.0F;
    public static final double MK10_MAX_ENGAGE_RANGE = 72.0;
    public static final int MK10_MAX_FLIGHT_TICKS = 60;
    public static final float MK10_PROXIMITY_RADIUS = 2.5F;
    public static final float MK10_AIR_DAMAGE = 24.0F;
    public static final int MK10_AUTO_GUARD_COOLDOWN_TICKS = 120;

    // MAWS 与自动反导两道威胁门槛
    public static final double MAWS_DETECT_RANGE = 96.0;
    public static final double MAWS_PREDICT_WINDOW_SECONDS = 3.5;
    public static final double MAWS_CPA_THRESHOLD = 16.0;
    public static final double AUTO_GUARD_PREDICT_WINDOW_TICKS = 40.0; // 0..2.0s 预测窗
    public static final double AUTO_GUARD_SHIP_PADDING = 1.5;

    // 潜射预留常量（0.2.11 仅保留水下出水阶段钩子，默认不新增第 3 个物品）
    public static final double SUBMARINE_ASCENT_CLEARANCE_DEPTH = 0.5;
    public static final float SUBMARINE_ASCENT_SPEED = 1.15F;

    public record ThreatAssessment(
            boolean mawsAlert,
            boolean autoInterceptQualified,
            double predictedImpactTicks,
            double closestApproachDist) {
        public static final ThreatAssessment NONE = new ThreatAssessment(false, false, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    // 根据船体平面前向（由 bodyYawDeg 决定）与出筒固定上仰角计算世界出筒向量。
    public static Vec3 missileLaunchDirection(float bodyYawDeg, float pitchUpDeg) {
        float clampedUp = Mth.clamp(pitchUpDeg, 5.0F, 85.0F);
        double yawRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double pitchRad = clampedUp * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(
                -Math.sin(yawRad) * cosPitch,
                Math.sin(pitchRad),
                Math.cos(yawRad) * cosPitch).normalize();
    }

    // 有界角速度转向（与鱼雷声自导共用三维球面插值数学风格，绝不瞬时折角）。
    public static Vec3 steerDirectionToward(Vec3 currentDir, Vec3 desiredDir, float maxTurnDegPerTick) {
        Vec3 cur = currentDir.lengthSqr() > 1.0E-8 ? currentDir.normalize() : new Vec3(0.0, 1.0, 0.0);
        Vec3 des = desiredDir.lengthSqr() > 1.0E-8 ? desiredDir.normalize() : cur;
        double dot = Mth.clamp(cur.dot(des), -1.0, 1.0);
        double angleDeg = Math.toDegrees(Math.acos(dot));
        if (angleDeg <= 1.0E-4 || maxTurnDegPerTick <= 0.0F) {
            return des;
        }
        if (angleDeg <= maxTurnDegPerTick) {
            return des;
        }
        double frac = maxTurnDegPerTick / angleDeg;
        double theta = Math.acos(dot);
        double sinTheta = Math.sin(theta);
        if (sinTheta < 1.0E-6) {
            // 近似反向 180° 时优先拉高避开直接奇异点
            Vec3 upAxis = Math.abs(cur.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
            Vec3 ortho = cur.cross(upAxis).normalize();
            double stepRad = maxTurnDegPerTick * Mth.DEG_TO_RAD;
            return cur.scale(Math.cos(stepRad)).add(ortho.scale(Math.sin(stepRad))).normalize();
        }
        double w1 = Math.sin((1.0 - frac) * theta) / sinTheta;
        double w2 = Math.sin(frac * theta) / sinTheta;
        return cur.scale(w1).add(des.scale(w2)).normalize();
    }

    // 提前量解算：给出 MK-10 等高速拦截弹的一阶提前交会瞄准点。
    public static Vec3 computeInterceptPoint(Vec3 shooterPos, Vec3 targetPos, Vec3 targetVel, double interceptorSpeed, double maxLeadTicks) {
        Vec3 delta = targetPos.subtract(shooterPos);
        double speed = Math.max(0.1, interceptorSpeed);
        double estTicks = Mth.clamp(delta.length() / speed, 0.0, Math.max(0.0, maxLeadTicks));
        return targetPos.add(targetVel.scale(estTicks));
    }

    // MAWS 与 MK-10 自动反导两道几何门槛：区分「接近告警」与「0..2.0s 必穿扩张舰体包围盒且拦截可早于撞舰」。
    public static ThreatAssessment assessThreat(
            Vec3 missilePos,
            Vec3 missileVel,
            int missileRemainingTicks,
            boolean targetedAtSelf,
            AABB shipHitbox,
            Vec3 shipVel,
            double maxInterceptRange) {
        double dist = missilePos.distanceTo(shipHitbox.getCenter());
        if (dist > MAWS_DETECT_RANGE || missileRemainingTicks <= 0) {
            return ThreatAssessment.NONE;
        }
        Vec3 relPos = missilePos.subtract(shipHitbox.getCenter());
        Vec3 relVel = missileVel.subtract(shipVel);
        double relSpeedSqr = relVel.lengthSqr();
        double windowTicks = MAWS_PREDICT_WINDOW_SECONDS * 20.0;
        double tCpa = relSpeedSqr > 1.0E-6 ? Mth.clamp(-relPos.dot(relVel) / relSpeedSqr, 0.0, windowTicks) : 0.0;
        double cpaDist = relPos.add(relVel.scale(tCpa)).length();
        boolean maws = targetedAtSelf || (cpaDist < MAWS_CPA_THRESHOLD && relPos.dot(relVel) < 0.0);

        // 自动反导严限门槛：必须在 0..min(40, missileRemainingTicks) 内穿入玩家扩张舰体包围盒（+1.5 格），且拦截弹可在撞舰前赶到。
        double guardWindow = Math.min(AUTO_GUARD_PREDICT_WINDOW_TICKS, missileRemainingTicks);
        double tImpact = intersectRayAabbWithin(missilePos, relVel, shipHitbox.inflate(AUTO_GUARD_SHIP_PADDING), guardWindow);
        if (!Double.isFinite(tImpact) || dist > maxInterceptRange) {
            return new ThreatAssessment(maws, false, Double.POSITIVE_INFINITY, cpaDist);
        }
        // 最快可拦截时间需严格小于撞舰时刻与导弹剩余寿命，防止浪费拦截弹打已经必撞的贴脸死弹。
        double minLead = Math.max(0.0, (dist - MK10_PROXIMITY_RADIUS) / MK10_PURSUIT_SPEED);
        boolean canBeatImpact = dist > MK10_PROXIMITY_RADIUS && (minLead + MK10_ALIGN_TICKS * 0.5) < tImpact
                && minLead <= MK10_MAX_FLIGHT_TICKS;
        return new ThreatAssessment(maws, canBeatImpact, tImpact, cpaDist);
    }

    // 精确线段-AABB 相交测试：返回 0..maxTicks 内最先触碰时间（未相交返回 +Inf）。
    public static double intersectRayAabbWithin(Vec3 origin, Vec3 velPerTick, AABB box, double maxTicks) {
        if (maxTicks <= 0.0) return Double.POSITIVE_INFINITY;
        if (box.contains(origin)) return 0.0;
        Vec3 delta = velPerTick.scale(maxTicks);
        double tMin = 0.0;
        double tMax = 1.0;

        for (int axis = 0; axis < 3; axis++) {
            double o = axis == 0 ? origin.x : (axis == 1 ? origin.y : origin.z);
            double d = axis == 0 ? delta.x : (axis == 1 ? delta.y : delta.z);
            double minB = axis == 0 ? box.minX : (axis == 1 ? box.minY : box.minZ);
            double maxB = axis == 0 ? box.maxX : (axis == 1 ? box.maxY : box.maxZ);
            if (Math.abs(d) < 1.0E-9) {
                if (o < minB || o > maxB) return Double.POSITIVE_INFINITY;
            } else {
                double inv = 1.0 / d;
                double t1 = (minB - o) * inv;
                double t2 = (maxB - o) * inv;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) return Double.POSITIVE_INFINITY;
            }
        }
        return tMin * maxTicks;
    }

    // 按导弹角色判定有效末段散布圆半径乘子。
    public static double effectiveTerminalScatterRadius(MissileRole role, float dispersionMultiplier) {
        double mult = Math.max(1.0, dispersionMultiplier);
        double baseRadius = role == MissileRole.ANTI_SHIP ? 0.30 : 0.25;
        return baseRadius * mult;
    }

    // 连续精确解析线段 [a, b] 到轴对齐包围盒 box 的最短欧氏距离（分段二次凸函数解析极值，彻底消除离散采样角落漏壁）。
    public static double segmentToAabbDistance(Vec3 a, Vec3 b, AABB box) {
        Vec3 delta = b.subtract(a);
        double[] breaks = new double[8];
        int count = 0;
        breaks[count++] = 0.0;
        breaks[count++] = 1.0;
        for (int axis = 0; axis < 3; axis++) {
            double o = axisCoord(a, axis);
            double d = axisCoord(delta, axis);
            if (Math.abs(d) < 1.0E-9) continue;
            double minB = axis == 0 ? box.minX : (axis == 1 ? box.minY : box.minZ);
            double maxB = axis == 0 ? box.maxX : (axis == 1 ? box.maxY : box.maxZ);
            double t1 = (minB - o) / d;
            double t2 = (maxB - o) / d;
            if (t1 > 0.0 && t1 < 1.0) breaks[count++] = t1;
            if (t2 > 0.0 && t2 < 1.0) breaks[count++] = t2;
        }
        java.util.Arrays.sort(breaks, 0, count);

        double minDistSqr = Double.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            minDistSqr = Math.min(minDistSqr, pointToAabbDistSqr(a.lerp(b, breaks[i]), box));
            if (i + 1 >= count) continue;
            double t0 = breaks[i];
            double t1 = breaks[i + 1];
            if (t1 - t0 < 1.0E-9) continue;
            double mid = 0.5 * (t0 + t1);
            Vec3 midPt = a.lerp(b, mid);
            double quadA = 0.0;
            double quadB = 0.0;
            for (int axis = 0; axis < 3; axis++) {
                double m = axisCoord(midPt, axis);
                double minB = axis == 0 ? box.minX : (axis == 1 ? box.minY : box.minZ);
                double maxB = axis == 0 ? box.maxX : (axis == 1 ? box.maxY : box.maxZ);
                double d = axisCoord(delta, axis);
                double o = axisCoord(a, axis);
                if (m < minB) {
                    quadA += d * d;
                    quadB += 2.0 * d * (o - minB);
                } else if (m > maxB) {
                    quadA += d * d;
                    quadB += 2.0 * d * (o - maxB);
                }
            }
            if (quadA > 1.0E-9) {
                double tStar = Mth.clamp(-quadB / (2.0 * quadA), t0, t1);
                minDistSqr = Math.min(minDistSqr, pointToAabbDistSqr(a.lerp(b, tStar), box));
            }
        }
        return Math.sqrt(Math.max(0.0, minDistSqr));
    }

    // 基于实际发射挂点、+45° 初段爬升 4t 与 14°/t 有界追击转弯推演 MK-10 真实可拦截性，杜绝近距必漏高飞时误触发自动反导。
    public static boolean canMk10KinematicIntercept(
            Vec3 launchOrigin,
            Vec3 launchDir,
            Vec3 missilePos,
            Vec3 missileVel,
            int missileRemainingTicks,
            double maxInterceptRange,
            double proximityRadius,
            AABB shipHitbox,
            Vec3 shipVel) {
        if (missileRemainingTicks <= 0 || launchOrigin.distanceTo(missilePos) > maxInterceptRange) {
            return false;
        }
        Vec3 relVel = missileVel.subtract(shipVel);
        double tImpact = intersectRayAabbWithin(
                missilePos, relVel, shipHitbox.inflate(AUTO_GUARD_SHIP_PADDING), AUTO_GUARD_PREDICT_WINDOW_TICKS);
        if (!Double.isFinite(tImpact) || tImpact <= 0.0) {
            return false;
        }

        Vec3 mkPos = launchOrigin;
        Vec3 curDir = launchDir.lengthSqr() > 1.0E-8 ? launchDir.normalize() : new Vec3(0.0, 1.0, 0.0);
        Vec3 mPos = missilePos;
        double effectiveProx = Math.max(0.5,
                proximityRadius - effectiveTerminalScatterRadius(MissileRole.ANTI_AIR, 1.0F) - 0.10);
        boolean mkFirstCaught = false;
        boolean mFirstCaught = false;
        int maxSteps = Math.min(MK10_MAX_FLIGHT_TICKS, missileRemainingTicks);
        for (int t = 1; t <= maxSteps; t++) {
            if ((t - 1) >= tImpact) {
                break;
            }
            Vec3 stepMkVel;
            if (t == 1) {
                stepMkVel = curDir.scale(MK10_LAUNCH_SPEED);
            } else if (t <= MK10_ALIGN_TICKS) {
                curDir = steerDirectionToward(curDir, mPos.subtract(mkPos), MK10_MAX_TURN_DEG_PER_TICK);
                stepMkVel = curDir.scale(MK10_LAUNCH_SPEED);
            } else {
                Vec3 interceptPt = computeInterceptPoint(mkPos, mPos, missileVel, MK10_PURSUIT_SPEED, maxSteps - t + 1);
                curDir = steerDirectionToward(curDir, interceptPt.subtract(mkPos), MK10_MAX_TURN_DEG_PER_TICK);
                stepMkVel = curDir.scale(MK10_PURSUIT_SPEED);
            }
            Vec3 mkNext = mkPos.add(stepMkVel);
            Vec3 mNext = mPos.add(missileVel);
            if (!mkFirstCaught && pointToSegmentDist(mPos, mkPos, mkNext) <= effectiveProx) {
                mkFirstCaught = true;
            }
            if (!mFirstCaught && t < tImpact && pointToSegmentDist(mNext, mkPos, mkNext) <= effectiveProx) {
                mFirstCaught = true;
            }
            if (mkFirstCaught && mFirstCaught) {
                return true;
            }
            mkPos = mkNext;
            mPos = mNext;
        }
        return false;
    }

    private static double pointToSegmentDist(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSqr = ab.lengthSqr();
        if (lenSqr < 1.0E-9) return p.distanceTo(a);
        double s = Mth.clamp(p.subtract(a).dot(ab) / lenSqr, 0.0, 1.0);
        return p.distanceTo(a.add(ab.scale(s)));
    }

    private static double axisCoord(Vec3 v, int axis) {
        return axis == 0 ? v.x : (axis == 1 ? v.y : v.z);
    }

    private static double pointToAabbDistSqr(Vec3 p, AABB box) {
        double dx = p.x < box.minX ? box.minX - p.x : (p.x > box.maxX ? p.x - box.maxX : 0.0);
        double dy = p.y < box.minY ? box.minY - p.y : (p.y > box.maxY ? p.y - box.maxY : 0.0);
        double dz = p.z < box.minZ ? box.minZ - p.z : (p.z > box.maxZ ? p.z - box.maxZ : 0.0);
        return dx * dx + dy * dy + dz * dz;
    }
}
