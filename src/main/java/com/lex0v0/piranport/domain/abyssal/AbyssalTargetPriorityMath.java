package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import org.jetbrains.annotations.Nullable;

// M4 多目标舰种分化索敌与对空优先权重纯领域数学。
public final class AbyssalTargetPriorityMath {
    public static final double WEIGHT_CAPITAL_VS_LARGE = 1.45;
    public static final double WEIGHT_TORPEDO_FLANK = 1.30;
    public static final double WEIGHT_ASW_VS_SUB = 1.80;
    public static final double WEIGHT_CLAA_VS_CARRIER = 1.40;

    private AbyssalTargetPriorityMath() {}

    public static double targetPriorityWeight(
            AbyssalShipSpec selfSpec,
            @Nullable ShipSize targetSize,
            @Nullable ShipType targetType,
            boolean targetUnderWater,
            boolean shooterOnFlankOrRear) {
        if (selfSpec == null || targetSize == null) {
            return 1.0;
        }
        String path = selfSpec.id();
        AbyssalHullClass hull = selfSpec.hullClass();

        // BB/BC 及导弹驱逐(Β级/ASDG) 优先大型主力目标
        boolean isAsdg = hull == AbyssalHullClass.DESTROYER
                && selfSpec.weapons().missilePod() != null
                && selfSpec.weapons().missilePod().antiShip() != null;
        if ((hull == AbyssalHullClass.BATTLESHIP || hull == AbyssalHullClass.BATTLECRUISER || isAsdg)
                && targetSize == ShipSize.LARGE) {
            return WEIGHT_CAPITAL_VS_LARGE;
        }

        // 驱逐/Ζ级雷巡/潜艇 优先侧翼/背身中大型舰
        boolean isTorpHunter = hull == AbyssalHullClass.DESTROYER
                || path.startsWith("cl_zeta")
                || hull == AbyssalHullClass.SUBMARINE;
        if (isTorpHunter && shooterOnFlankOrRear
                && (targetSize == ShipSize.MEDIUM || targetSize == ShipSize.LARGE)) {
            return WEIGHT_TORPEDO_FLANK;
        }

        // Δ级反潜驱逐 / Ο级反潜轻母 优先水下潜艇
        boolean isAswSpecialist = (path.startsWith("dd_delta") || path.startsWith("cvl_omicron"))
                && selfSpec.weapons().hasSonar();
        if (isAswSpecialist && targetType == ShipType.SUBMARINE && targetUnderWater) {
            return WEIGHT_ASW_VS_SUB;
        }

        // Η级 CLAA 对海优先航母/轻母
        if (path.startsWith("cl_eta")
                && (targetType == ShipType.AIRCRAFT_CARRIER || targetType == ShipType.LIGHT_AIRCRAFT_CARRIER)) {
            return WEIGHT_CLAA_VS_CARRIER;
        }

        return 1.0;
    }

    // 数值越小优先级越高（用于 distanceSqr 乘法加权）。
    public static double airThreatDistanceFactor(AircraftRole role, boolean isClaa) {
        if (role == null) return 1.0;
        return switch (role) {
            case BOMBER, TORPEDO_BOMBER -> isClaa ? 0.50 : 0.68;
            case FIGHTER -> 1.00;
            case RECONNAISSANCE -> 1.25;
        };
    }
}
