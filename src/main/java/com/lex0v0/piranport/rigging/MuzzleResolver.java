package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.combat.DeckLandingPose;
import com.lex0v0.piranport.domain.combat.DeckTakeoffPose;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 双端共享纯数学炮口坐标解析器：基于玩家位置、躯干朝向、挂点机械限位与视线方向计算世界炮口；导弹独立解析挂点直接出筒姿态，豁免炮座偏航裁剪。
public final class MuzzleResolver {
    private static final double CROUCH_Y_OFFSET = -0.25;
    private static final double MISSILE_MOUNT_VERTICAL_LIFT = 0.25;
    private static final double AIRCRAFT_DECK_LIFT = 0.14;
    private static final double AIRCRAFT_DECK_ROLL_DISTANCE = 1.25;

    public record MuzzlePose(Vec3 worldPos, Vec3 aimDirection, boolean withinTraverseLimits) {}
    public record MissileLaunchPose(Vec3 launchOrigin, Vec3 launchDirection) {}

    private MuzzleResolver() {}

    public static MuzzlePose resolve(Player player, @Nullable ShipDefinition ship, int weaponSlot, float partialTick) {
        float clampedTick = Mth.clamp(partialTick, 0.0F, 1.0F);
        Vec3 aim = player.getViewVector(clampedTick).normalize();
        Vec3 basePos = player.getPosition(clampedTick);
        float bodyYawDeg = Mth.rotLerp(clampedTick, player.yBodyRotO, player.yBodyRot);
        var slotOpt = RiggingMountLayout.slotFor(ship, weaponSlot);
        if (slotOpt.isEmpty()) {
            Vec3 fallbackOrigin = player.getEyePosition(clampedTick).add(aim.scale(0.5));
            return new MuzzlePose(fallbackOrigin, aim, true);
        }
        return resolveFromValues(basePos, bodyYawDeg, player.isCrouching(), aim, slotOpt.get());
    }

    // 纯数值重载：按挂点机械偏航/俯仰限位钳制炮口朝向，确保服务端炮口与客户端视觉炮塔指向严格一致。
    public static MuzzlePose resolveFromValues(Vec3 playerPos, float bodyYawDeg, boolean crouching,
                                               Vec3 aimDirection, RiggingMountSlot slot) {
        Vec3 aim = aimDirection.lengthSqr() > 1.0E-8 ? aimDirection.normalize() : new Vec3(0.0, 0.0, 1.0);
        // Minecraft 实体 yaw=0 面朝 +Z，向左旋转角度减小：forward=(-sin, 0, cos)，left=(cos, 0, sin)。
        float worldAimYaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
        float worldAimPitch = (float) Math.toDegrees(-Math.asin(Mth.clamp(aim.y, -1.0, 1.0)));
        float relYaw = Mth.wrapDegrees(worldAimYaw - bodyYawDeg);
        float clampedRelYaw = slot.clampYaw(relYaw);
        float clampedPitch = slot.clampPitch(worldAimPitch);
        boolean withinLimits = Math.abs(clampedRelYaw - relYaw) <= 1.0E-3F
                && Math.abs(clampedPitch - worldAimPitch) <= 1.0E-3F;

        float effectiveYawRad = (bodyYawDeg + clampedRelYaw) * Mth.DEG_TO_RAD;
        float effectivePitchRad = clampedPitch * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(effectivePitchRad);
        Vec3 effectiveDir = new Vec3(
                -Math.sin(effectiveYawRad) * cosPitch,
                -Math.sin(effectivePitchRad),
                Math.cos(effectiveYawRad) * cosPitch).normalize();

        double bodyRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double sin = Math.sin(bodyRad);
        double cos = Math.cos(bodyRad);
        double worldDx = slot.offsetX() * cos - slot.offsetZ() * sin;
        double worldDz = slot.offsetX() * sin + slot.offsetZ() * cos;
        double worldDy = slot.offsetY() + (crouching ? CROUCH_Y_OFFSET : 0.0);
        Vec3 mountPos = playerPos.add(worldDx, worldDy, worldDz);
        Vec3 muzzlePos = mountPos.add(effectiveDir.scale(slot.barrelLength()));
        return new MuzzlePose(muzzlePos, effectiveDir, withinLimits);
    }

    // 导弹发射架独立姿态：从挂点直接以固定斜上仰角出筒，绝不沿机械限幅炮管外推、不受水平偏航 ±115° 限制。
    public static MissileLaunchPose resolveMissileLaunchPose(Player player, @Nullable ShipDefinition ship, int weaponSlot,
                                                             @Nullable Vec3 towardWorldPos, float partialTick) {
        float clampedTick = Mth.clamp(partialTick, 0.0F, 1.0F);
        Vec3 basePos = player.getPosition(clampedTick);
        float bodyYawDeg = Mth.rotLerp(clampedTick, player.yBodyRotO, player.yBodyRot);
        var slotOpt = RiggingMountLayout.slotFor(ship, weaponSlot);
        Vec3 horizAim;
        if (towardWorldPos != null) {
            Vec3 d = towardWorldPos.subtract(basePos);
            horizAim = new Vec3(d.x, 0.0, d.z);
        } else {
            Vec3 v = player.getViewVector(clampedTick);
            horizAim = new Vec3(v.x, 0.0, v.z);
        }
        float launchYawDeg = horizAim.lengthSqr() > 1.0E-6
                ? (float) Math.toDegrees(Math.atan2(-horizAim.x, horizAim.z))
                : bodyYawDeg;
        if (slotOpt.isEmpty()) {
            Vec3 fallbackOrigin = player.getEyePosition(clampedTick).add(0.0, MISSILE_MOUNT_VERTICAL_LIFT, 0.0);
            Vec3 dir = MissileBallisticsMath.missileLaunchDirection(launchYawDeg, MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
            return new MissileLaunchPose(fallbackOrigin, dir);
        }
        return resolveMissileLaunchPoseFromValues(basePos, bodyYawDeg, player.isCrouching(), launchYawDeg, slotOpt.get());
    }

    public static MissileLaunchPose resolveMissileLaunchPoseFromValues(Vec3 playerPos, float bodyYawDeg, boolean crouching,
                                                                       float launchYawDeg, RiggingMountSlot slot) {
        double bodyRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double sin = Math.sin(bodyRad);
        double cos = Math.cos(bodyRad);
        double worldDx = slot.offsetX() * cos - slot.offsetZ() * sin;
        double worldDz = slot.offsetX() * sin + slot.offsetZ() * cos;
        double worldDy = slot.offsetY() + MISSILE_MOUNT_VERTICAL_LIFT + (crouching ? CROUCH_Y_OFFSET : 0.0);
        Vec3 mountPos = playerPos.add(worldDx, worldDy, worldDz);
        Vec3 launchDir = MissileBallisticsMath.missileLaunchDirection(launchYawDeg, MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
        return new MissileLaunchPose(mountPos, launchDir);
    }

    // 航母甲板起飞衔接：以槽位局部挂点为起滑点、沿舰体跑道航向滑跑至离舰点，对接客户端 DeckTakeoffAnimator 留口。
    public static DeckTakeoffPose resolveAircraftTakeoff(Player player, @Nullable ShipDefinition ship,
                                                         int weaponSlot, float partialTick) {
        float clampedTick = Mth.clamp(partialTick, 0.0F, 1.0F);
        Vec3 basePos = player.getPosition(clampedTick);
        float bodyYawDeg = Mth.rotLerp(clampedTick, player.yBodyRotO, player.yBodyRot);
        var slotOpt = RiggingMountLayout.slotFor(ship, weaponSlot);
        if (slotOpt.isEmpty()) {
            Vec3 view = player.getViewVector(clampedTick);
            Vec3 horiz = new Vec3(view.x, 0.0, view.z);
            float yaw = horiz.lengthSqr() > 1.0E-4
                    ? (float) Math.toDegrees(Math.atan2(-horiz.x, horiz.z))
                    : bodyYawDeg;
            return DeckTakeoffPose.fromDeckPoint(
                    basePos.add(0.0, 2.2, 0.0), yaw, 1.8, DeckTakeoffPose.DEFAULT_FRIENDLY_CLIMB_PITCH_DEG);
        }
        return resolveAircraftTakeoffFromValues(basePos, bodyYawDeg, player.isCrouching(), slotOpt.get());
    }

    public static DeckTakeoffPose resolveAircraftTakeoffFromValues(Vec3 playerPos, float bodyYawDeg,
                                                                   boolean crouching, RiggingMountSlot slot) {
        Vec3 deckStart = computeDeckParkPos(playerPos, bodyYawDeg, crouching, slot);
        return DeckTakeoffPose.fromDeckPoint(
                deckStart, bodyYawDeg, AIRCRAFT_DECK_ROLL_DISTANCE, DeckTakeoffPose.DEFAULT_FRIENDLY_CLIMB_PITCH_DEG);
    }

    // 航母甲板着舰衔接：沿舰体跑道航向由舰尾下滑道切入至阻拦索接地点，与停机槽位及客户端 DeckTakeoffAnimator 对齐。
    public static DeckLandingPose resolveAircraftLanding(Player player, @Nullable ShipDefinition ship,
                                                         int weaponSlot, float partialTick) {
        float clampedTick = Mth.clamp(partialTick, 0.0F, 1.0F);
        Vec3 basePos = player.getPosition(clampedTick);
        float bodyYawDeg = Mth.rotLerp(clampedTick, player.yBodyRotO, player.yBodyRot);
        var slotOpt = RiggingMountLayout.slotFor(ship, weaponSlot);
        if (slotOpt.isEmpty()) {
            return DeckLandingPose.fromDeckPoint(
                    basePos.add(0.0, 1.5, 0.0), bodyYawDeg,
                    DeckLandingPose.DEFAULT_TOUCHDOWN_BACK_OFFSET,
                    DeckLandingPose.DEFAULT_APPROACH_DISTANCE,
                    DeckLandingPose.DEFAULT_FRIENDLY_GLIDE_PITCH_DEG);
        }
        return resolveAircraftLandingFromValues(basePos, bodyYawDeg, player.isCrouching(), slotOpt.get());
    }

    public static DeckLandingPose resolveAircraftLandingFromValues(Vec3 playerPos, float bodyYawDeg,
                                                                   boolean crouching, RiggingMountSlot slot) {
        Vec3 parkPos = computeDeckParkPos(playerPos, bodyYawDeg, crouching, slot);
        return DeckLandingPose.fromDeckPoint(
                parkPos, bodyYawDeg,
                DeckLandingPose.DEFAULT_TOUCHDOWN_BACK_OFFSET,
                DeckLandingPose.DEFAULT_APPROACH_DISTANCE,
                DeckLandingPose.DEFAULT_FRIENDLY_GLIDE_PITCH_DEG);
    }

    private static Vec3 computeDeckParkPos(Vec3 playerPos, float bodyYawDeg, boolean crouching, RiggingMountSlot slot) {
        double bodyRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double sin = Math.sin(bodyRad);
        double cos = Math.cos(bodyRad);
        double worldDx = slot.offsetX() * cos - slot.offsetZ() * sin;
        double worldDz = slot.offsetX() * sin + slot.offsetZ() * cos;
        double worldDy = slot.offsetY() + AIRCRAFT_DECK_LIFT + (crouching ? CROUCH_Y_OFFSET : 0.0);
        return playerPos.add(worldDx, worldDy, worldDz);
    }
}
