package com.lex0v0.piranport.domain.abyssal;

// 五大阵型纯数学几何排布、轮型/复纵护卫卡位向量与行为修饰参数求解器（纯领域，零 MC 实体依赖）。
public final class AbyssalFormationGeometry {
    public record Offset2D(double x, double z) {
        public static final Offset2D ZERO = new Offset2D(0.0, 0.0);

        public double length() {
            return Math.hypot(x, z);
        }
    }

    // 阵型局部坐标：+forward 沿参考航向指向目标，+right 指向右舷。
    public record LocalSlot(double forward, double right) {
        public static final LocalSlot ZERO = new LocalSlot(0.0, 0.0);
    }

    // 阵型行为与协同修饰（影响战术动作与空间职责，而非生硬纯数值贴片）。
    public record FormationBehaviorProfile(
            double baseFormationWeight,
            double screenInterceptTriggerRange,
            double screenInterceptStandOff,
            int maxInterceptingEscorts,
            double flankBias,
            int mainSalvoSyncDelayTicks,
            boolean aggressiveSonarSpread
    ) {}

    public static final double SLOT_DEADZONE_RADIUS = 3.0;
    public static final double SEPARATION_RADIUS = 4.5;

    private static final FormationBehaviorProfile LINE_AHEAD_PROFILE =
            new FormationBehaviorProfile(0.50, 0.0, 9.0, 0, 0.0, 12, false);
    private static final FormationBehaviorProfile DOUBLE_LINE_PROFILE =
            new FormationBehaviorProfile(0.46, 18.0, 9.0, 1, 0.05, 16, false);
    private static final FormationBehaviorProfile DIAMOND_PROFILE =
            new FormationBehaviorProfile(0.52, 22.0, 9.0, 2, 0.0, 16, false);
    private static final FormationBehaviorProfile ECHELON_PROFILE =
            new FormationBehaviorProfile(0.40, 0.0, 9.0, 0, 0.35, 14, false);
    private static final FormationBehaviorProfile LINE_ABREAST_PROFILE =
            new FormationBehaviorProfile(0.48, 16.0, 8.5, 1, 0.0, 15, true);

    private AbyssalFormationGeometry() {}

    public static FormationBehaviorProfile behaviorProfile(AbyssalFormationType formation) {
        if (formation == null) return DOUBLE_LINE_PROFILE;
        return switch (formation) {
            case LINE_AHEAD -> LINE_AHEAD_PROFILE;
            case DOUBLE_LINE -> DOUBLE_LINE_PROFILE;
            case DIAMOND -> DIAMOND_PROFILE;
            case ECHELON -> ECHELON_PROFILE;
            case LINE_ABREAST -> LINE_ABREAST_PROFILE;
        };
    }

    public static LocalSlot computeLocalSlot(
            AbyssalFormationType formation, AbyssalFormationRole role, int roleIndex, int roleCount) {
        if (role == null || role == AbyssalFormationRole.FLAGSHIP) {
            return LocalSlot.ZERO;
        }
        int idx = Math.max(0, roleIndex);
        int count = Math.max(1, roleCount);
        if (role == AbyssalFormationRole.SUB_FLANK) {
            double side = (idx % 2 == 0) ? 1.0 : -1.0;
            int rank = idx / 2;
            return new LocalSlot(4.0 - rank * 4.5, side * (14.0 + rank * 6.0));
        }

        AbyssalFormationType resolved = formation == null ? AbyssalFormationType.DOUBLE_LINE : formation;
        return switch (resolved) {
            case LINE_AHEAD -> computeLineAhead(role, idx);
            case DOUBLE_LINE -> computeDoubleLine(role, idx);
            case DIAMOND -> computeDiamond(role, idx, count);
            case ECHELON -> computeEchelon(role, idx);
            case LINE_ABREAST -> computeLineAbreast(role, idx, count);
        };
    }

    private static LocalSlot computeLineAhead(AbyssalFormationRole role, int idx) {
        double alt = (idx % 2 == 0) ? 1.0 : -1.0;
        return switch (role) {
            case VANGUARD -> new LocalSlot(8.0 * (idx + 1), alt * 1.5);
            case MAIN_LINE -> new LocalSlot(-8.0 * (idx + 1), 0.0);
            case CARRIER -> new LocalSlot(-14.0 - 7.5 * idx, alt * 2.5);
            case SUPPORT -> new LocalSlot(-16.0 - 6.0 * idx, alt * 2.0);
            case SCREEN -> new LocalSlot(-4.0 - 7.0 * (idx / 2), alt * 6.0);
            default -> LocalSlot.ZERO;
        };
    }

    private static LocalSlot computeDoubleLine(AbyssalFormationRole role, int idx) {
        double side = (idx % 2 == 0) ? 1.0 : -1.0;
        int row = idx / 2;
        return switch (role) {
            case VANGUARD -> new LocalSlot(8.5 - row * 6.5, side * 6.5);
            case SCREEN -> new LocalSlot(4.5 - row * 7.0, side * 7.5);
            case MAIN_LINE -> new LocalSlot(-7.5 - row * 7.5, side * 6.0);
            case CARRIER -> new LocalSlot(-11.0 - row * 7.0, side * 5.0);
            case SUPPORT -> new LocalSlot(-13.0 - row * 6.0, side * 3.5);
            default -> LocalSlot.ZERO;
        };
    }

    private static LocalSlot computeDiamond(AbyssalFormationRole role, int idx, int count) {
        double side = (idx % 2 == 0) ? 1.0 : -1.0;
        return switch (role) {
            case CARRIER -> new LocalSlot(-5.5 - (idx / 2) * 5.0, count == 1 ? 0.0 : side * 4.0);
            case SUPPORT -> new LocalSlot(-8.0 - (idx / 2) * 4.5, count == 1 ? 0.0 : side * 3.5);
            case MAIN_LINE -> new LocalSlot(-2.0 - (idx / 2) * 5.5, side * 7.5);
            case SCREEN, VANGUARD -> {
                // 环形均匀护卫半径 12.5 格：首舰在正前/斜前象限，形成清晰轮型盾环。
                double baseAngle = role == AbyssalFormationRole.VANGUARD ? 0.0 : (Math.PI / Math.max(2, count));
                double angle = baseAngle + (Math.PI * 2.0 * idx) / count;
                double radius = role == AbyssalFormationRole.VANGUARD ? 13.5 : 12.0;
                yield new LocalSlot(Math.cos(angle) * radius, Math.sin(angle) * radius);
            }
            default -> LocalSlot.ZERO;
        };
    }

    private static LocalSlot computeEchelon(AbyssalFormationRole role, int idx) {
        double side = (idx % 2 == 0) ? 1.0 : -1.0;
        int step = (idx / 2) + 1;
        return switch (role) {
            case VANGUARD -> new LocalSlot(3.5 - (step - 1) * 4.5, side * (8.5 + (step - 1) * 5.5));
            case MAIN_LINE -> new LocalSlot(-5.0 * step, side * (7.5 * step));
            case SCREEN -> new LocalSlot(-2.0 - 4.5 * step, side * (6.5 + 5.0 * step));
            case CARRIER -> new LocalSlot(-8.5 - 4.5 * (step - 1), side * (5.0 + 4.0 * (step - 1)));
            case SUPPORT -> new LocalSlot(-11.0 - 4.0 * (step - 1), side * (3.5 + 3.5 * (step - 1)));
            default -> LocalSlot.ZERO;
        };
    }

    private static LocalSlot computeLineAbreast(AbyssalFormationRole role, int idx, int count) {
        double lateral = centeredLateral(idx, count, 8.0);
        return switch (role) {
            case VANGUARD, SCREEN -> new LocalSlot(5.5, lateral);
            case MAIN_LINE -> new LocalSlot(-5.5, centeredLateral(idx, count, 7.5));
            case CARRIER -> new LocalSlot(-9.5, centeredLateral(idx, count, 7.0));
            case SUPPORT -> new LocalSlot(-12.5, centeredLateral(idx, count, 6.0));
            default -> LocalSlot.ZERO;
        };
    }

    private static double centeredLateral(int idx, int count, double spacing) {
        if (count <= 1) return 0.0;
        double centered = idx - (count - 1) * 0.5;
        // 避免单横阵中间成员直接重叠在旗舰轴线上：若成员为奇数且刚好落 0，轻度推开至右舷一侧或保持前后纵距已隔离。
        return centered * spacing;
    }

    // 将阵型局部坐标 (forward, right) 转换为世界水平偏移 (dx, dz)；右舷单位向量为 (-fwdZ, fwdX)。
    public static Offset2D toWorldOffset(LocalSlot slot, double fwdX, double fwdZ) {
        double len = Math.hypot(fwdX, fwdZ);
        double ux = len > 1.0E-5 ? fwdX / len : 0.0;
        double uz = len > 1.0E-5 ? fwdZ / len : 1.0;
        double rx = -uz;
        double rz = ux;
        return new Offset2D(
                ux * slot.forward() + rx * slot.right(),
                uz * slot.forward() + rz * slot.right());
    }

    // 护卫卡位目标点：位于核心舰指向威胁方向 standOff 格处；双护卫同时卡位时沿垂线对称展开 ±3.5 格。
    public static Offset2D computeScreenInterceptTarget(
            double coreX, double coreZ, double threatX, double threatZ,
            double standOff, int escortRank, int totalIntercepting) {
        double dx = threatX - coreX;
        double dz = threatZ - coreZ;
        double dist = Math.hypot(dx, dz);
        if (dist < 1.0E-4) {
            return new Offset2D(coreX, coreZ);
        }
        double ux = dx / dist;
        double uz = dz / dist;
        double rx = -uz;
        double rz = ux;
        double clampedStandOff = Math.min(standOff, Math.max(4.0, dist * 0.55));
        double lateral = totalIntercepting <= 1 ? 0.0 : centeredLateral(escortRank, totalIntercepting, 7.0);
        return new Offset2D(
                coreX + ux * clampedStandOff + rx * lateral,
                coreZ + uz * clampedStandOff + rz * lateral);
    }

    // 槽位柔和衰减权重：距槽位 <= SLOT_DEADZONE_RADIUS 返回 0，超过后平滑爬升至 1。
    public static double slotPullFactor(double distanceToSlot) {
        if (distanceToSlot <= SLOT_DEADZONE_RADIUS) return 0.0;
        return Math.min(1.0, (distanceToSlot - SLOT_DEADZONE_RADIUS) / 6.0);
    }
}
