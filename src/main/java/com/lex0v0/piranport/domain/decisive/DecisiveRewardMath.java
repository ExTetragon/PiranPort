package com.lex0v0.piranport.domain.decisive;

import net.minecraft.resources.ResourceLocation;

// 功勋与额外战利品结算，抽样值由调用方传入。
public final class DecisiveRewardMath {
    public static final int SUB_NODE_MERIT_MIN = 1;
    public static final int SUB_NODE_MERIT_MAX = 2;
    public static final double SUB_NODE_ARCHIVE_CHANCE = 0.25;
    public static final int FIRST_CLEAR_MERIT_MIN = 8;
    public static final int FIRST_CLEAR_MERIT_MAX = 12;
    public static final int REMATCH_MERIT_MIN = 9;
    public static final int REMATCH_MERIT_MAX = 12;
    public static final double UNWEAKENED_MERIT_MULTIPLIER = 1.5;
    public static final double LEGENDARY_CORE_CHANCE_WEAKENED = 0.12;
    public static final double LEGENDARY_CORE_CHANCE_UNWEAKENED = 0.20;
    public static final double COILGUN_CHANCE_WEAKENED = 0.15;
    public static final double COILGUN_CHANCE_UNWEAKENED = 0.25;
    public static final ResourceLocation MISSOURI_ID = ResourceLocation.fromNamespaceAndPath("piranport", "missouri");
    public static final ResourceLocation TAIHOU_ID = ResourceLocation.fromNamespaceAndPath("piranport", "taihou");
    public static final ResourceLocation LION_ID = ResourceLocation.fromNamespaceAndPath("piranport", "lion");
    public static final ResourceLocation EXPERIMENTAL_COILGUN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "experimental_coilgun");
    public static final ResourceLocation BRITISH_TRIPLE_16IN_MKIII_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "british_triple_16in_mkiii");
    public static final ResourceLocation B25_DOOLITTLE_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "b25_doolittle");
    public static final ResourceLocation TYPE93_MOD3_OXYGEN_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "type93_mod3_oxygen");
    public static final ResourceLocation TOMAHAWK_BOX_LAUNCHER_ID =
            ResourceLocation.fromNamespaceAndPath("piranport", "tomahawk_box_launcher");

    private DecisiveRewardMath() {}

    public static int rollSubNodeMerit(double unitRoll) {
        return rollMerit(SUB_NODE_MERIT_MIN, SUB_NODE_MERIT_MAX, unitRoll);
    }

    public static boolean rollSubNodeArchive(double unitRoll) {
        return unitRoll < SUB_NODE_ARCHIVE_CHANCE;
    }

    public static int computeMainVictoryMerit(boolean rematch, boolean unweakenedClear, double unitRoll) {
        // 复战区间已计入满配加成。
        if (rematch) return rollMerit(REMATCH_MERIT_MIN, REMATCH_MERIT_MAX, unitRoll);
        int baseMerit = rollMerit(FIRST_CLEAR_MERIT_MIN, FIRST_CLEAR_MERIT_MAX, unitRoll);
        return unweakenedClear ? (int) Math.ceil(baseMerit * UNWEAKENED_MERIT_MULTIPLIER) : baseMerit;
    }

    public static double legendaryCoreChance(boolean unweakenedClear) {
        return unweakenedClear ? LEGENDARY_CORE_CHANCE_UNWEAKENED : LEGENDARY_CORE_CHANCE_WEAKENED;
    }

    public static double bonusCoilgunChance(boolean unweakenedClear) {
        return unweakenedClear ? COILGUN_CHANCE_UNWEAKENED : COILGUN_CHANCE_WEAKENED;
    }

    public static double bonusWeaponChance(boolean unweakenedClear) {
        return bonusCoilgunChance(unweakenedClear);
    }

    public static ResourceLocation pickLegendaryShip(double unitRoll) {
        return unitRoll < 0.5 ? MISSOURI_ID : TAIHOU_ID;
    }

    public static ResourceLocation pickLegendaryShip(DecisiveBossVariant variant) {
        if (variant == null) return MISSOURI_ID;
        return switch (variant) {
            case PACHINA -> MISSOURI_ID;
            case SHINANO -> TAIHOU_ID;
            case ERIKA -> LION_ID;
        };
    }

    public static ResourceLocation pickBossWeaponReward(DecisiveBossVariant variant, double unitRoll) {
        if (variant == null) return EXPERIMENTAL_COILGUN_ID;
        return switch (variant) {
            case PACHINA -> unitRoll < 0.5 ? EXPERIMENTAL_COILGUN_ID : BRITISH_TRIPLE_16IN_MKIII_ID;
            case SHINANO -> unitRoll < 0.65 ? B25_DOOLITTLE_ID : EXPERIMENTAL_COILGUN_ID;
            case ERIKA -> unitRoll < 0.5 ? TYPE93_MOD3_OXYGEN_ID : TOMAHAWK_BOX_LAUNCHER_ID;
        };
    }

    // 与 RandomGenerator.nextDouble() 一致，抽样范围为 [0, 1)。
    private static int rollMerit(int min, int max, double unitRoll) {
        return min + (int) (unitRoll * (max - min + 1));
    }
}
