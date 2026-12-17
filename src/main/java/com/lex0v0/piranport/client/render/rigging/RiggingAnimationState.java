package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 客户端独立舰装动画状态机：维护每槽炮塔平滑转向、后坐力计时、炮焰计时与航行倾角，完全解耦渲染回调，可供纯 JUnit 单测。
public final class RiggingAnimationState {
    public static final RiggingAnimationState EMPTY = new RiggingAnimationState();
    public static final int SLOT_COUNT = PlayerRiggingSummary.MAX_VISIBLE_WEAPONS;
    public static final int MAX_RECOIL_TICKS = 8;
    public static final int MAX_MUZZLE_FLASH_TICKS = 3;
    public static final int MAX_DECK_TRANSITION_TICKS = 8;
    public static final float MAX_RECOIL_OFFSET_BLOCKS = 0.18F;
    private static final float AIM_STEP_DEG = 22.0F;
    private static final float RETURN_STEP_DEG = 14.0F;
    private static final float TILT_STEP_DEG = 1.6F;

    private final float[] prevYawDeg = new float[SLOT_COUNT];
    private final float[] yawDeg = new float[SLOT_COUNT];
    private final float[] prevPitchDeg = new float[SLOT_COUNT];
    private final float[] pitchDeg = new float[SLOT_COUNT];
    private final int[] prevRecoilTicks = new int[SLOT_COUNT];
    private final int[] recoilTicks = new int[SLOT_COUNT];
    private final int[] muzzleFlashTicks = new int[SLOT_COUNT];
    private final ResourceLocation[] lastWeaponModels = new ResourceLocation[SLOT_COUNT];
    private final boolean[] lastAirborne = new boolean[SLOT_COUNT];
    private final DeckTakeoffAnimator.DeckFlightPhase[] deckPhase = new DeckTakeoffAnimator.DeckFlightPhase[SLOT_COUNT];
    private final int[] prevDeckPhaseTicks = new int[SLOT_COUNT];
    private final int[] deckPhaseTicks = new int[SLOT_COUNT];
    private boolean deckStateInitialized;
    private final RiggingDeployment deployment = new RiggingDeployment();

    RiggingDeployment deployment() { return deployment; }
    private float prevTiltDeg;
    private float tiltDeg;

    public RiggingAnimationState() {
        Arrays.fill(deckPhase, DeckTakeoffAnimator.DeckFlightPhase.PARKED);
    }

    public void tick(RiggingRenderState state, float targetRelativeYawDeg, float targetPitchDeg) {
        CruiseGear gear = state == null ? CruiseGear.IDLE : state.cruiseGear();
        tick(state, targetRelativeYawDeg, targetPitchDeg, gear != CruiseGear.IDLE, gear == CruiseGear.SPRINT);
    }

    void tick(RiggingRenderState state, float targetRelativeYawDeg, float targetPitchDeg,
              boolean moving, boolean running) {
        if (state == null || !state.visible()) {
            reset();
            return;
        }
        deployment.tick(state, moving, running);
        float desiredTilt = switch (state.cruiseGear()) {
            case CRUISE -> 4.0F;
            case SPRINT -> 9.0F;
            case IDLE -> 0.0F;
        };
        this.prevTiltDeg = this.tiltDeg;
        this.tiltDeg = stepToward(this.tiltDeg, desiredTilt, TILT_STEP_DEG);

        var slots = RiggingMountLayout.slotsFor(state.shipId(), state.shipType(), state.shipSize());
        for (int i = 0; i < SLOT_COUNT; i++) {
            ResourceLocation currentModel = i < state.weaponModels().size() ? state.weaponModels().get(i).orElse(null) : null;
            boolean nowAirborne = !state.guiPreview() && state.isAircraftSlotAirborne(i);
            if (!Objects.equals(lastWeaponModels[i], currentModel)) {
                // 武器槽热换装或清空时立刻清零迟到后坐与炮焰，防止新换上的装备误播动画。
                lastWeaponModels[i] = currentModel;
                prevRecoilTicks[i] = 0;
                recoilTicks[i] = 0;
                muzzleFlashTicks[i] = 0;
                lastAirborne[i] = nowAirborne;
                deckPhase[i] = nowAirborne
                        ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE
                        : DeckTakeoffAnimator.DeckFlightPhase.PARKED;
                prevDeckPhaseTicks[i] = 0;
                deckPhaseTicks[i] = 0;
            } else {
                prevRecoilTicks[i] = recoilTicks[i];
                if (recoilTicks[i] > 0) recoilTicks[i]--;
                if (muzzleFlashTicks[i] > 0) muzzleFlashTicks[i]--;
                tickDeckFlightSlot(i, nowAirborne, state.guiPreview());
            }

            RiggingMountSlot mount = findSlot(slots, i);
            float neutralYaw = mount != null ? mount.neutralYawDeg() : 0.0F;
            float neutralPitch = mount != null ? mount.neutralPitchDeg() : 0.0F;
            float goalYaw = state.fireControlActive()
                    ? (mount != null ? mount.clampYaw(Mth.wrapDegrees(targetRelativeYawDeg)) : Mth.wrapDegrees(targetRelativeYawDeg))
                    : neutralYaw;
            float goalPitch = state.fireControlActive()
                    ? (mount != null ? mount.clampPitch(targetPitchDeg) : Mth.clamp(targetPitchDeg, -35.0F, 45.0F))
                    : neutralPitch;
            float step = state.fireControlActive() ? AIM_STEP_DEG : RETURN_STEP_DEG;

            prevYawDeg[i] = yawDeg[i];
            yawDeg[i] = stepToward(yawDeg[i], goalYaw, step);
            prevPitchDeg[i] = pitchDeg[i];
            pitchDeg[i] = stepToward(pitchDeg[i], goalPitch, step);
        }
        deckStateInitialized = true;
    }

    private void tickDeckFlightSlot(int slot, boolean nowAirborne, boolean guiPreview) {
        if (guiPreview || !deckStateInitialized) {
            lastAirborne[slot] = nowAirborne;
            deckPhase[slot] = nowAirborne
                    ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE
                    : DeckTakeoffAnimator.DeckFlightPhase.PARKED;
            prevDeckPhaseTicks[slot] = 0;
            deckPhaseTicks[slot] = 0;
            return;
        }
        boolean wasAirborne = lastAirborne[slot];
        lastAirborne[slot] = nowAirborne;
        if (!wasAirborne && nowAirborne) {
            if (deckPhase[slot] != DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING) {
                deckPhase[slot] = DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING;
                prevDeckPhaseTicks[slot] = MAX_DECK_TRANSITION_TICKS;
                deckPhaseTicks[slot] = MAX_DECK_TRANSITION_TICKS;
            } else {
                advanceDeckTransition(slot, nowAirborne);
            }
        } else if (wasAirborne && !nowAirborne) {
            if (deckPhase[slot] != DeckTakeoffAnimator.DeckFlightPhase.LANDING) {
                deckPhase[slot] = DeckTakeoffAnimator.DeckFlightPhase.LANDING;
                prevDeckPhaseTicks[slot] = MAX_DECK_TRANSITION_TICKS;
                deckPhaseTicks[slot] = MAX_DECK_TRANSITION_TICKS;
            } else {
                advanceDeckTransition(slot, nowAirborne);
            }
        } else {
            advanceDeckTransition(slot, nowAirborne);
        }
    }

    private void advanceDeckTransition(int slot, boolean nowAirborne) {
        prevDeckPhaseTicks[slot] = deckPhaseTicks[slot];
        if (deckPhaseTicks[slot] > 0) {
            deckPhaseTicks[slot]--;
            if (deckPhaseTicks[slot] == 0) {
                deckPhase[slot] = nowAirborne
                        ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE
                        : DeckTakeoffAnimator.DeckFlightPhase.PARKED;
            }
        } else {
            deckPhase[slot] = nowAirborne
                    ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE
                    : DeckTakeoffAnimator.DeckFlightPhase.PARKED;
        }
    }

    public void triggerDeckTakeoff(int weaponSlot) {
        if (weaponSlot < 0 || weaponSlot >= SLOT_COUNT) return;
        deckPhase[weaponSlot] = DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING;
        prevDeckPhaseTicks[weaponSlot] = MAX_DECK_TRANSITION_TICKS;
        deckPhaseTicks[weaponSlot] = MAX_DECK_TRANSITION_TICKS;
    }

    public void triggerDeckLanding(int weaponSlot) {
        if (weaponSlot < 0 || weaponSlot >= SLOT_COUNT) return;
        deckPhase[weaponSlot] = DeckTakeoffAnimator.DeckFlightPhase.LANDING;
        prevDeckPhaseTicks[weaponSlot] = MAX_DECK_TRANSITION_TICKS;
        deckPhaseTicks[weaponSlot] = MAX_DECK_TRANSITION_TICKS;
    }

    public DeckTakeoffAnimator.DeckFlightPhase deckPhase(int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) return DeckTakeoffAnimator.DeckFlightPhase.PARKED;
        return deckPhase[slot];
    }

    public float deckPhaseProgress(int slot, float partialTick) {
        if (slot < 0 || slot >= SLOT_COUNT) return 1.0F;
        var phase = deckPhase[slot];
        if (phase != DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING
                && phase != DeckTakeoffAnimator.DeckFlightPhase.LANDING) {
            return 1.0F;
        }
        float remaining = Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), prevDeckPhaseTicks[slot], deckPhaseTicks[slot]);
        return Mth.clamp(1.0F - remaining / MAX_DECK_TRANSITION_TICKS, 0.0F, 1.0F);
    }

    public void triggerRecoil(int weaponSlot) {
        if (weaponSlot < 0 || weaponSlot >= SLOT_COUNT) return;
        prevRecoilTicks[weaponSlot] = MAX_RECOIL_TICKS;
        recoilTicks[weaponSlot] = MAX_RECOIL_TICKS;
        muzzleFlashTicks[weaponSlot] = MAX_MUZZLE_FLASH_TICKS;
    }

    public float lerpYawDeg(int slot, float partialTick) {
        if (slot < 0 || slot >= SLOT_COUNT) return 0.0F;
        return Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), prevYawDeg[slot], yawDeg[slot]);
    }

    public float lerpPitchDeg(int slot, float partialTick) {
        if (slot < 0 || slot >= SLOT_COUNT) return 0.0F;
        return Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), prevPitchDeg[slot], pitchDeg[slot]);
    }

    // 快退慢回后坐力位移曲线（单位：格，正值表示沿炮管轴向后缩）。
    public float recoilOffsetBlocks(int slot, float partialTick) {
        if (slot < 0 || slot >= SLOT_COUNT) return 0.0F;
        float t = Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), prevRecoilTicks[slot], recoilTicks[slot]);
        if (t <= 0.0F) return 0.0F;
        float normalized = Mth.clamp(t / MAX_RECOIL_TICKS, 0.0F, 1.0F);
        return MAX_RECOIL_OFFSET_BLOCKS * normalized * normalized;
    }

    public int recoilTicks(int slot) {
        return slot >= 0 && slot < SLOT_COUNT ? recoilTicks[slot] : 0;
    }

    public int muzzleFlashTicks(int slot) {
        return slot >= 0 && slot < SLOT_COUNT ? muzzleFlashTicks[slot] : 0;
    }

    public float lerpTiltDeg(float partialTick) {
        return Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), prevTiltDeg, tiltDeg);
    }

    public void reset() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            prevYawDeg[i] = 0.0F;
            yawDeg[i] = 0.0F;
            prevPitchDeg[i] = 0.0F;
            pitchDeg[i] = 0.0F;
            prevRecoilTicks[i] = 0;
            recoilTicks[i] = 0;
            muzzleFlashTicks[i] = 0;
            lastWeaponModels[i] = null;
            lastAirborne[i] = false;
            deckPhase[i] = DeckTakeoffAnimator.DeckFlightPhase.PARKED;
            prevDeckPhaseTicks[i] = 0;
            deckPhaseTicks[i] = 0;
        }
        deckStateInitialized = false;
        deployment.reset();
        prevTiltDeg = 0.0F;
        tiltDeg = 0.0F;
    }

    private static float stepToward(float current, float target, float maxStep) {
        float diff = target - current;
        if (Math.abs(diff) <= maxStep) return target;
        return current + Math.copySign(maxStep, diff);
    }

    private static RiggingMountSlot findSlot(java.util.List<RiggingMountSlot> slots, int index) {
        for (RiggingMountSlot slot : slots) {
            if (slot.slotIndex() == index) return slot;
        }
        return null;
    }
}
