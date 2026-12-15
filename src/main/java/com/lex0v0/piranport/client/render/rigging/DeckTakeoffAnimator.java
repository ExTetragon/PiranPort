package com.lex0v0.piranport.client.render.rigging;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;

// 敌我航母甲板起降客户端动画接口：内置默认 DEFAULT_RUNWAY 提供 8 tick 弹射滑跑起飞与阻拦索着舰滑停；同时保留 NO_OP 供极简回退或单测。
@FunctionalInterface
public interface DeckTakeoffAnimator {
    enum DeckFlightPhase {
        PARKED,
        LAUNCHING,
        AIRBORNE,
        LANDING
    }

    // 纯数学采样结果（局部甲板坐标系：-Z 为舰首跑道前向，+Y 为垂直向上，+pitchUpDeg 为机首上仰）。
    record DeckMotionSample(float offsetY, float offsetZ, float pitchUpDeg, boolean visible) {}

    float LAUNCH_ROLL_DISTANCE = 1.25F;
    float LAUNCH_LIFTOFF_HEIGHT = 0.28F;
    float LAUNCH_CLIMB_PITCH_DEG = 14.0F;
    float LANDING_TOUCHDOWN_AFT_DISTANCE = 0.85F;
    float LANDING_ENTRY_HEIGHT = 0.22F;
    float LANDING_FLARE_PITCH_DEG = 8.0F;
    float LANDING_BRAKE_DIP_PITCH_DEG = -2.5F;

    DeckTakeoffAnimator NO_OP = (ownerKey, slotIndex, airborne, poseStack, partialTick) -> !airborne;

    DeckTakeoffAnimator DEFAULT_RUNWAY = new DeckTakeoffAnimator() {
        @Override
        public boolean applyDeckPose(Object ownerKey, int slotIndex, boolean airborne, PoseStack poseStack, float partialTick) {
            return !airborne;
        }

        @Override
        public boolean applyDeckPose(Object ownerKey, int slotIndex, DeckFlightPhase phase,
                                     float phaseProgress, PoseStack poseStack, float partialTick) {
            DeckMotionSample sample = sampleRunwayMotion(phase, phaseProgress);
            if (!sample.visible()) {
                return false;
            }
            if (Math.abs(sample.offsetY()) > 1.0E-4F || Math.abs(sample.offsetZ()) > 1.0E-4F) {
                poseStack.translate(0.0F, sample.offsetY(), sample.offsetZ());
            }
            if (Math.abs(sample.pitchUpDeg()) > 0.01F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(sample.pitchUpDeg()));
            }
            return true;
        }
    };

    // 纯数学采样默认 8 tick 甲板起降位移与俯仰曲线，便于无渲染环境精准单测。
    static DeckMotionSample sampleRunwayMotion(DeckFlightPhase phase, float phaseProgress) {
        DeckFlightPhase resolved = phase == null ? DeckFlightPhase.PARKED : phase;
        float t = Float.isFinite(phaseProgress) ? Mth.clamp(phaseProgress, 0.0F, 1.0F) : 1.0F;
        return switch (resolved) {
            case PARKED -> new DeckMotionSample(0.0F, 0.0F, 0.0F, true);
            case AIRBORNE -> new DeckMotionSample(0.0F, 0.0F, 0.0F, false);
            case LAUNCHING -> {
                if (t >= 0.99F) {
                    yield new DeckMotionSample(LAUNCH_LIFTOFF_HEIGHT, -LAUNCH_ROLL_DISTANCE, LAUNCH_CLIMB_PITCH_DEG, false);
                }
                // 二次加速滑跑（前 55% 贴甲板加速，后 45% 抬头拉起离舰对接实体攀升角）
                float accel = t * t;
                float z = -LAUNCH_ROLL_DISTANCE * accel;
                float lift = Mth.clamp((t - 0.55F) / 0.45F, 0.0F, 1.0F);
                float y = LAUNCH_LIFTOFF_HEIGHT * lift * lift;
                float pitchUp = LAUNCH_CLIMB_PITCH_DEG * lift;
                yield new DeckMotionSample(y, z, pitchUp, true);
            }
            case LANDING -> {
                // 二次减速阻拦滑停（从舰尾 +0.85 格高处拉平接地，前 30% 接地并微低头急刹，后 70% 回正归位）
                float inv = 1.0F - t;
                float decel = 1.0F - inv * inv;
                float z = LANDING_TOUCHDOWN_AFT_DISTANCE * (1.0F - decel);
                float settle = Mth.clamp(t / 0.30F, 0.0F, 1.0F);
                float y = LANDING_ENTRY_HEIGHT * (1.0F - settle) * (1.0F - settle);
                float pitchUp = t < 0.30F
                        ? Mth.lerp(settle, LANDING_FLARE_PITCH_DEG, LANDING_BRAKE_DIP_PITCH_DEG)
                        : Mth.lerp((t - 0.30F) / 0.70F, LANDING_BRAKE_DIP_PITCH_DEG, 0.0F);
                yield new DeckMotionSample(y, z, pitchUp, true);
            }
        };
    }

    boolean applyDeckPose(Object ownerKey, int slotIndex, boolean airborne, PoseStack poseStack, float partialTick);

    // 完整甲板起降四态入口：phaseProgress 在 LAUNCHING / LANDING 期间由 0 -> 1 平滑推进，默认委托双态签名保持向后兼容。
    default boolean applyDeckPose(Object ownerKey, int slotIndex, DeckFlightPhase phase,
                                  float phaseProgress, PoseStack poseStack, float partialTick) {
        DeckFlightPhase resolved = phase == null ? DeckFlightPhase.PARKED : phase;
        boolean airborne = resolved == DeckFlightPhase.AIRBORNE || resolved == DeckFlightPhase.LAUNCHING;
        return applyDeckPose(ownerKey, slotIndex, airborne, poseStack, partialTick);
    }

    // 客户端着舰接地瞬时回调：返航舰载机在母舰甲板完成回收离场时触发，供阻拦索/着舰烟雾/滑停动画衔接。
    default void onLandingTouchdown(Object ownerKey, int slotIndex, float landingYawDeg) {}
}
