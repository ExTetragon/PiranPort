package com.lex0v0.piranport.domain.abyssal;

import java.util.function.BooleanSupplier;

// 演习靶场信标域别/护甲纯领域配置与客户端视觉发光无耦合回调钩子（严禁引用 client 包）。
public final class TargetBeaconConfig {
    private TargetBeaconConfig() {}

    public static final double SUBMERGED_DEPTH = 4.0;
    public static final double AERIAL_ALTITUDE = 16.0;

    public enum Domain {
        SURFACE,
        SUBMERGED,
        AERIAL;

        public static Domain fromOrdinal(int ordinal) {
            Domain[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : SURFACE;
        }
    }

    public enum ArmorTier {
        NONE(0.0, 0.0),
        LIGHT(10.0, 2.0),
        HEAVY(20.0, 4.0);

        private final double armor;
        private final double toughness;

        ArmorTier(double armor, double toughness) {
            this.armor = armor;
            this.toughness = toughness;
        }

        public double armor() { return armor; }
        public double toughness() { return toughness; }

        public static ArmorTier fromOrdinal(int ordinal) {
            ArmorTier[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NONE;
        }
    }

    // 映射为现有水面/水下靶体预设（供 NavalTargetDummyEntity 复用导航与护甲机制）。
    public static TargetDummyPreset toNavalPreset(Domain domain, boolean cruising, ArmorTier armorTier) {
        if (domain == Domain.SUBMERGED) {
            return cruising ? TargetDummyPreset.CRUISE_SUBMERGED : TargetDummyPreset.STATIC_SUBMERGED;
        }
        if (cruising) {
            return armorTier == ArmorTier.HEAVY ? TargetDummyPreset.CRUISE_HEAVY : TargetDummyPreset.CRUISE_MEDIUM;
        }
        return armorTier == ArmorTier.HEAVY ? TargetDummyPreset.STATIC_HEAVY : TargetDummyPreset.STATIC_UNARMORED;
    }

    private static volatile BooleanSupplier glowingSupplier = () -> false;

    public static void setClientGlowingSupplier(BooleanSupplier supplier) {
        glowingSupplier = supplier != null ? supplier : () -> false;
    }

    public static boolean isClientTargetGlowingEnabled() {
        return glowingSupplier.getAsBoolean();
    }
}
