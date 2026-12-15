package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.domain.combat.DeckLandingPose;
import com.lex0v0.piranport.domain.combat.DeckTakeoffPose;
import java.util.Locale;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海 7 套海兽悬浮背架轻量静态发射挂点表：按舰种 × 武器类别 × 侧序并乘以 renderScale 计算近似发射/起飞坐标，零服务端骨骼解析。
public final class AbyssalMountPoints {
    private static final double DEFAULT_DECK_ROLL = 1.35;

    // 局部坐标约定（单位：格，scale=1.0）：+leftX 为左舷，+upY 为离脚底高度，+forwardZ 为舰首正前方。
    public record LocalAnchor(double leftX, double upY, double forwardZ, double reach) {}

    private AbyssalMountPoints() {}

    // 决战三院长按原型舰种复用对应海兽背架轮廓（帕奇娜=主力、信浓=航母、埃里卡=潜艇）。
    public static AbyssalHullClass effectiveSilhouette(@Nullable AbyssalHullClass hullClass, @Nullable String specId) {
        if (hullClass == AbyssalHullClass.DECISIVE_BOSS && specId != null) {
            String low = specId.toLowerCase(Locale.ROOT);
            if (low.contains("shinano")) return AbyssalHullClass.CARRIER;
            if (low.contains("erika")) return AbyssalHullClass.SUBMARINE;
            return AbyssalHullClass.BATTLESHIP;
        }
        return hullClass == null ? AbyssalHullClass.HEAVY_CRUISER : hullClass;
    }

    public static LocalAnchor localAnchor(@Nullable AbyssalHullClass hullClass, @Nullable String specId,
                                          AbyssalWeaponAnchorKind kind, int sideIndex) {
        AbyssalHullClass sil = effectiveSilhouette(hullClass, specId);
        // sideSign: 偶数为左舷 (+1)，奇数为右舷 (-1)。
        double sideSign = (sideIndex & 1) == 0 ? 1.0 : -1.0;
        return switch (sil) {
            case FORTRESS_TURRET -> switch (kind) {
                case SECONDARY_AA, MISSILE -> new LocalAnchor(0.0, 1.85, 0.0, 0.0);
                default -> new LocalAnchor(0.0, 1.45, 0.0, 0.45);
            };
            case TARGET_DUMMY -> new LocalAnchor(0.0, 1.35, 0.0, 0.0);
            case BATTLESHIP, BATTLECRUISER, DECISIVE_BOSS -> switch (kind) {
                case MAIN_GUN -> new LocalAnchor(0.92 * sideSign, 1.56, 0.16, 0.52);
                case SECONDARY_AA -> new LocalAnchor(-0.78 * sideSign, 1.86, -0.18, 0.0);
                case TORPEDO -> new LocalAnchor(0.86 * sideSign, 0.68, -0.22, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.80 * sideSign, 1.14, -0.34, 0.0);
                case MISSILE -> new LocalAnchor(-0.84, 1.50, -0.44, 0.0);
                case AIRCRAFT_DECK -> new LocalAnchor(1.02 * sideSign, 1.88, -0.06, 1.35);
            };
            case HEAVY_CRUISER, LIGHT_CRUISER -> switch (kind) {
                case MAIN_GUN -> new LocalAnchor(0.82 * sideSign, 1.46, 0.14, 0.46);
                case SECONDARY_AA -> new LocalAnchor(-0.72 * sideSign, 1.70, -0.16, 0.0);
                case TORPEDO -> new LocalAnchor(0.86 * sideSign, 0.60, -0.16, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.76 * sideSign, 1.10, -0.28, 0.0);
                case MISSILE -> new LocalAnchor(-0.82, 1.24, -0.38, 0.0);
                case AIRCRAFT_DECK -> new LocalAnchor(0.88 * sideSign, 1.62, -0.10, 1.20);
            };
            case DESTROYER -> switch (kind) {
                case MAIN_GUN -> new LocalAnchor(0.68 * sideSign, 1.32, 0.12, 0.38);
                case SECONDARY_AA -> new LocalAnchor(-0.62 * sideSign, 1.50, -0.14, 0.0);
                case TORPEDO -> new LocalAnchor(0.76 * sideSign, 0.54, -0.12, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.72 * sideSign, 1.04, -0.26, 0.0);
                case MISSILE -> new LocalAnchor(-0.74, 1.12, -0.30, 0.0);
                case AIRCRAFT_DECK -> new LocalAnchor(0.72 * sideSign, 1.44, -0.08, 1.10);
            };
            case CARRIER -> switch (kind) {
                case MAIN_GUN, SECONDARY_AA -> new LocalAnchor(-0.86, 1.76, -0.12, 0.32);
                case TORPEDO -> new LocalAnchor(0.82 * sideSign, 0.66, -0.22, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.82 * sideSign, 1.14, -0.30, 0.0);
                case MISSILE -> new LocalAnchor(-0.90, 1.32, -0.46, 0.0);
                case AIRCRAFT_DECK -> (sideIndex & 1) == 0
                        ? new LocalAnchor(0.98, 1.52, 0.18, 1.45)
                        : new LocalAnchor(-0.86, 1.46, 0.14, 1.25);
            };
            case LIGHT_CARRIER -> switch (kind) {
                case MAIN_GUN, SECONDARY_AA -> new LocalAnchor(-0.74, 1.62, -0.12, 0.28);
                case TORPEDO -> new LocalAnchor(0.72 * sideSign, 0.62, -0.20, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.76 * sideSign, 1.08, -0.22, 0.0);
                case MISSILE -> new LocalAnchor(-0.78, 1.24, -0.38, 0.0);
                case AIRCRAFT_DECK -> (sideIndex & 1) == 0
                        ? new LocalAnchor(0.86, 1.44, 0.14, 1.25)
                        : new LocalAnchor(-0.78, 1.38, 0.10, 1.10);
            };
            case SUBMARINE -> switch (kind) {
                case MAIN_GUN, SECONDARY_AA -> new LocalAnchor(-0.66, 1.44, -0.12, 0.28);
                case TORPEDO -> (sideIndex & 1) == 0
                        ? new LocalAnchor(0.62, 0.84, 0.68, 0.0)
                        : new LocalAnchor(-0.56, 0.78, 0.42, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.62 * sideSign, 0.96, -0.24, 0.0);
                case MISSILE -> new LocalAnchor(-0.66, 1.38, -0.34, 0.0);
                case AIRCRAFT_DECK -> new LocalAnchor(-0.70, 1.50, -0.10, 1.15);
            };
            case SUPPLY_SHIP -> switch (kind) {
                case MAIN_GUN, SECONDARY_AA -> new LocalAnchor(0.72, 1.38, -0.26, 0.30);
                case TORPEDO -> new LocalAnchor(0.68 * sideSign, 0.56, -0.18, 0.0);
                case DEPTH_CHARGE -> new LocalAnchor(0.68 * sideSign, 1.02, -0.28, 0.0);
                case MISSILE -> new LocalAnchor(-0.72, 1.26, -0.32, 0.0);
                case AIRCRAFT_DECK -> new LocalAnchor(0.72 * sideSign, 1.46, -0.10, 1.10);
            };
        };
    }

    public static Vec3 resolveWorldPos(Vec3 entityPos, float bodyYawDeg, float renderScale,
                                       @Nullable AbyssalHullClass hullClass, @Nullable String specId,
                                       AbyssalWeaponAnchorKind kind, int sideIndex) {
        return resolveWorldPos(entityPos, bodyYawDeg, bodyYawDeg, renderScale, hullClass, specId, kind, sideIndex, false);
    }

    public static Vec3 resolveGunMuzzle(Vec3 entityPos, float bodyYawDeg, float turretYawDeg, float renderScale,
                                        @Nullable AbyssalHullClass hullClass, @Nullable String specId,
                                        boolean rightSide) {
        return resolveWorldPos(entityPos, bodyYawDeg, turretYawDeg, renderScale,
                hullClass, specId, AbyssalWeaponAnchorKind.MAIN_GUN, rightSide ? 1 : 0, true);
    }

    public static Vec3 resolveWorldPos(Vec3 entityPos, float bodyYawDeg, float turretYawDeg, float renderScale,
                                       @Nullable AbyssalHullClass hullClass, @Nullable String specId,
                                       AbyssalWeaponAnchorKind kind, int sideIndex, boolean applyTurretReach) {
        double scale = Float.isFinite(renderScale) && renderScale > 0.0F ? renderScale : 1.0;
        LocalAnchor local = localAnchor(hullClass, specId, kind, sideIndex);
        double bodyRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double sinB = Math.sin(bodyRad);
        double cosB = Math.cos(bodyRad);
        double dx = (local.leftX() * cosB - local.forwardZ() * sinB) * scale;
        double dy = local.upY() * scale;
        double dz = (local.leftX() * sinB + local.forwardZ() * cosB) * scale;
        if (applyTurretReach && local.reach() > 1.0E-4) {
            double turretRad = turretYawDeg * Mth.DEG_TO_RAD;
            dx += -Math.sin(turretRad) * local.reach() * scale;
            dz += Math.cos(turretRad) * local.reach() * scale;
        }
        return entityPos.add(dx, dy, dz);
    }

    public static DeckTakeoffPose resolveAircraftTakeoff(Vec3 entityPos, float bodyYawDeg, float takeoffYawDeg,
                                                         float renderScale, @Nullable AbyssalHullClass hullClass,
                                                         @Nullable String specId, int waveIndex) {
        double scale = Float.isFinite(renderScale) && renderScale > 0.0F ? renderScale : 1.0;
        LocalAnchor local = localAnchor(hullClass, specId, AbyssalWeaponAnchorKind.AIRCRAFT_DECK, waveIndex);
        Vec3 deckStart = resolveWorldPos(entityPos, bodyYawDeg, bodyYawDeg, renderScale,
                hullClass, specId, AbyssalWeaponAnchorKind.AIRCRAFT_DECK, waveIndex, false);
        double roll = (local.reach() > 0.1 ? local.reach() : DEFAULT_DECK_ROLL) * scale;
        return DeckTakeoffPose.fromDeckPoint(deckStart, takeoffYawDeg, roll, DeckTakeoffPose.DEFAULT_ABYSSAL_CLIMB_PITCH_DEG);
    }

    public static DeckLandingPose resolveAircraftLanding(Vec3 entityPos, float bodyYawDeg,
                                                         float renderScale, @Nullable AbyssalHullClass hullClass,
                                                         @Nullable String specId, int waveIndex) {
        double scale = Float.isFinite(renderScale) && renderScale > 0.0F ? renderScale : 1.0;
        Vec3 parkPos = resolveWorldPos(entityPos, bodyYawDeg, bodyYawDeg, renderScale,
                hullClass, specId, AbyssalWeaponAnchorKind.AIRCRAFT_DECK, waveIndex, false);
        double touchdownBack = DeckLandingPose.DEFAULT_TOUCHDOWN_BACK_OFFSET * scale;
        double approachDist = DeckLandingPose.DEFAULT_APPROACH_DISTANCE * scale;
        return DeckLandingPose.fromDeckPoint(
                parkPos, bodyYawDeg, touchdownBack, approachDist, DeckLandingPose.DEFAULT_ABYSSAL_GLIDE_PITCH_DEG);
    }
}
