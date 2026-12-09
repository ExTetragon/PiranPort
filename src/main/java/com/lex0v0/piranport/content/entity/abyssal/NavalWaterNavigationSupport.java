package com.lex0v0.piranport.content.entity.abyssal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// M4 共享水面与潜航三向 ±35° 避障与低位移脱困支持：由帕奇娜环湾避障抽离，严格通过 getChunkNow 零区块强载。
public final class NavalWaterNavigationSupport {
    public static final float THREE_WAY_PROBE_ANGLE_RAD = (float) Math.toRadians(35.0);
    public static final int STUCK_THRESHOLD_TICKS = 35;
    public static final int UNSTUCK_DURATION_TICKS = 22;
    public static final double STUCK_DISP_SQR = 0.04 * 0.04;
    private static final double[] PROBE_DISTANCES = {1.5, 3.0, 4.8};

    public record ClearanceResult(double dirX, double dirZ, boolean flipStrafe, boolean blocked) {}

    public static final class AvoidanceState {
        private double lastX;
        private double lastZ;
        private boolean hasLastPos;
        private int stuckTicks;
        private int unstuckTicks;
        private @Nullable Vec3 unstuckDir;

        public void reset() {
            hasLastPos = false;
            stuckTicks = 0;
            unstuckTicks = 0;
            unstuckDir = null;
        }
    }

    private NavalWaterNavigationSupport() {}

    public static boolean isWaterNavigable(ServerLevel sl, double x, double y, double z) {
        return isWaterNavigable(sl, x, y, z, false);
    }

    public static boolean isWaterNavigable(ServerLevel sl, double x, double y, double z, boolean submergedNav) {
        BlockPos body = BlockPos.containing(x, y, z);
        if (sl.getChunkSource().getChunkNow(body.getX() >> 4, body.getZ() >> 4) == null) {
            return false;
        }
        if (submergedNav) {
            return sl.getFluidState(body).is(FluidTags.WATER)
                    && sl.getBlockState(body).getCollisionShape(sl, body).isEmpty()
                    && sl.getBlockState(body.above()).getCollisionShape(sl, body.above()).isEmpty();
        }
        BlockPos below = body.below();
        boolean hasWater = sl.getFluidState(body).is(FluidTags.WATER) || sl.getFluidState(below).is(FluidTags.WATER);
        if (!hasWater) {
            return false;
        }
        return sl.getBlockState(body).getCollisionShape(sl, body).isEmpty()
                && sl.getBlockState(body.above()).getCollisionShape(sl, body.above()).isEmpty();
    }

    public static int probeWaterClearance(ServerLevel sl, Vec3 origin, Vec3 dir, boolean submergedNav) {
        int score = 0;
        for (double dist : PROBE_DISTANCES) {
            if (!isWaterNavigable(sl, origin.x + dir.x * dist, origin.y, origin.z + dir.z * dist, submergedNav)) {
                break;
            }
            score++;
        }
        return score;
    }

    public static Vec3 findOpenWaterEscape(ServerLevel sl, Vec3 origin, Vec3 preferred, boolean submergedNav) {
        Vec3 bestDir = preferred.lengthSqr() > 1.0E-4
                ? new Vec3(preferred.x, 0.0, preferred.z).normalize()
                : new Vec3(0.0, 0.0, 1.0);
        int bestScore = -1;
        for (int i = 0; i < 8; i++) {
            float angle = (float) (i * (Math.PI * 0.25));
            Vec3 cand = bestDir.yRot(angle);
            int score = probeWaterClearance(sl, origin, cand, submergedNav);
            if (score > bestScore) {
                bestScore = score;
                bestDir = cand;
            }
        }
        return bestDir;
    }

    public static ClearanceResult steerWithThreeWayClearance(
            ServerLevel sl, Vec3 origin, double desiredX, double desiredZ,
            boolean submergedNav, @Nullable AvoidanceState state) {
        double len = Math.hypot(desiredX, desiredZ);
        if (len < 1.0E-4) {
            if (state != null) state.reset();
            return new ClearanceResult(0.0, 0.0, false, true);
        }
        Vec3 desiredNorm = new Vec3(desiredX / len, 0.0, desiredZ / len);

        if (state != null) {
            if (state.hasLastPos) {
                double dx = origin.x - state.lastX;
                double dz = origin.z - state.lastZ;
                if (dx * dx + dz * dz < STUCK_DISP_SQR) {
                    state.stuckTicks++;
                } else {
                    state.stuckTicks = Math.max(0, state.stuckTicks - 2);
                }
            }
            state.lastX = origin.x;
            state.lastZ = origin.z;
            state.hasLastPos = true;

            if (state.stuckTicks >= STUCK_THRESHOLD_TICKS) {
                state.stuckTicks = 0;
                state.unstuckDir = findOpenWaterEscape(sl, origin, desiredNorm.scale(-1.0), submergedNav);
                state.unstuckTicks = UNSTUCK_DURATION_TICKS;
                return new ClearanceResult(state.unstuckDir.x, state.unstuckDir.z, true, false);
            }
            if (state.unstuckTicks > 0 && state.unstuckDir != null) {
                state.unstuckTicks--;
                if (probeWaterClearance(sl, origin, state.unstuckDir, submergedNav) == 0) {
                    state.unstuckDir = findOpenWaterEscape(sl, origin, state.unstuckDir.scale(-1.0), submergedNav);
                }
                return new ClearanceResult(state.unstuckDir.x, state.unstuckDir.z, false, false);
            }
        }

        int centerClear = probeWaterClearance(sl, origin, desiredNorm, submergedNav);
        if (centerClear >= 2) {
            return new ClearanceResult(desiredNorm.x, desiredNorm.z, false, false);
        }
        Vec3 left = desiredNorm.yRot(THREE_WAY_PROBE_ANGLE_RAD);
        Vec3 right = desiredNorm.yRot(-THREE_WAY_PROBE_ANGLE_RAD);
        int leftClear = probeWaterClearance(sl, origin, left, submergedNav);
        int rightClear = probeWaterClearance(sl, origin, right, submergedNav);
        if (leftClear > centerClear && leftClear >= rightClear) {
            return new ClearanceResult(left.x, left.z, false, false);
        }
        if (rightClear > centerClear) {
            return new ClearanceResult(right.x, right.z, true, false);
        }
        if (centerClear == 1) {
            return new ClearanceResult(desiredNorm.x, desiredNorm.z, false, false);
        }
        Vec3 escape = findOpenWaterEscape(sl, origin, desiredNorm.scale(-1.0), submergedNav);
        int escapeClear = probeWaterClearance(sl, origin, escape, submergedNav);
        if (escapeClear > 0) {
            return new ClearanceResult(escape.x, escape.z, true, false);
        }
        return new ClearanceResult(0.0, 0.0, true, true);
    }
}
