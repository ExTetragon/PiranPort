
package com.lex0v0.piranport.domain.npc;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 港区基建参数、放置互斥与重叠区域的归属判定。
public final class HarborInfrastructureMath {
    public static final int MIN_LEVEL = 0;
    public static final int MAX_LEVEL = 3;
    public static final int DEFAULT_RADIUS = 12;
    public static final int MAX_NAME_LENGTH = 24;
    public static final int MAX_BOUND_CANTEENS = 5;
    public static final int DEFAULT_MAX_ADMIRALTIES_PER_PLAYER = 1;

    private static final int[] CONTAINER_LIMITS = {8, 12, 16, 24};
    private static final int[] EXPEDITION_LIMITS = {2, 3, 4, 6};
    private static final List<List<UpgradeCostItem>> UPGRADE_COSTS = List.of(
            List.of(cost("piranport:steel_block", 4), cost("piranport:aluminum_block", 2),
                    cost("minecraft:copper_block", 4), cost("minecraft:redstone_block", 2)),
            List.of(cost("piranport:steel_block", 12), cost("piranport:aluminum_block", 8),
                    cost("minecraft:copper_block", 8), cost("minecraft:redstone_block", 4),
                    cost("piranport:abyssal_stone_bricks", 32)),
            List.of(cost("piranport:steel_block", 32), cost("piranport:aluminum_block", 24),
                    cost("minecraft:copper_block", 16), cost("minecraft:gold_block", 8),
                    cost("minecraft:redstone_block", 8), cost("piranport:abyssal_resonance_core", 1)));

    private HarborInfrastructureMath() {}

    public record UpgradeCostItem(ResourceLocation itemId, int count) {}

    public record HarborCandidate(UUID harborId, @Nullable UUID ownerUuid, int x, int y, int z, int activeRadius) {}

    public static int clampLevel(int level) {
        return Math.clamp(level, MIN_LEVEL, MAX_LEVEL);
    }

    public static int maxRadiusForLevel(int level) {
        return DEFAULT_RADIUS + 4 * clampLevel(level);
    }

    public static int maxBoundContainersForLevel(int level) {
        return CONTAINER_LIMITS[clampLevel(level)];
    }

    public static int maxActiveExpeditionsForLevel(int level) {
        return EXPEDITION_LIMITS[clampLevel(level)];
    }

    public static int clampActiveRadius(int level, int requested) {
        return Math.clamp(requested, DEFAULT_RADIUS, maxRadiusForLevel(level));
    }

    public static String sanitizeHarborName(@Nullable String raw) {
        return sanitizeBoundedText(raw, MAX_NAME_LENGTH);
    }

    // 通用玩家文本幂等清洗：先过滤 § / ISO 控制符 / Character.FORMAT，再 strip -> 按码点截断 -> 再次 strip。
    public static String sanitizeBoundedText(@Nullable String raw, int maxCodePoints) {
        if (raw == null || maxCodePoints <= 0) return "";
        StringBuilder filtered = new StringBuilder();
        raw.codePoints()
                .filter(cp -> cp != '\u00A7' && !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
                .forEach(filtered::appendCodePoint);
        String name = filtered.toString().strip();
        int length = Math.min(maxCodePoints, name.codePointCount(0, name.length()));
        return name.substring(0, name.offsetByCodePoints(0, length)).strip();
    }

    public static List<UpgradeCostItem> upgradeCostsForNextLevel(int currentLevel) {
        return currentLevel >= MIN_LEVEL && currentLevel < MAX_LEVEL ? UPGRADE_COSTS.get(currentLevel) : List.of();
    }

    private static UpgradeCostItem cost(String id, int count) {
        return new UpgradeCostItem(ResourceLocation.parse(id), count);
    }

    public static boolean isWithinBounds(int ax, int ay, int az, int bx, int by, int bz, int radius) {
        int limit = Math.max(0, radius);
        return Math.abs((long) ax - bx) <= limit
                && Math.abs((long) ay - by) <= limit
                && Math.abs((long) az - bz) <= limit;
    }

    public static boolean isPlacementBlocked(int newX, int newY, int newZ, Iterable<HarborCandidate> existing) {
        for (HarborCandidate candidate : existing) {
            if (covers(candidate, newX, newY, newZ)) return true;
        }
        return false;
    }

    public static @Nullable UUID resolveHarborForPlacement(
            int x, int y, int z, @Nullable UUID placerUuid, Iterable<HarborCandidate> candidates) {
        Comparator<HarborCandidate> order = Comparator
                .comparing((HarborCandidate candidate) -> placerUuid == null || !placerUuid.equals(candidate.ownerUuid()))
                .thenComparing((a, b) -> Long.compareUnsigned(distanceSquared(a, x, y, z), distanceSquared(b, x, y, z)))
                .thenComparingInt(HarborCandidate::x)
                .thenComparingInt(HarborCandidate::y)
                .thenComparingInt(HarborCandidate::z);
        HarborCandidate best = null;
        for (HarborCandidate candidate : candidates) {
            if (covers(candidate, x, y, z) && (best == null || order.compare(candidate, best) < 0)) {
                best = candidate;
            }
        }
        return best == null ? null : best.harborId();
    }

    public static @Nullable UUID resolveHarborForUnowned(int x, int y, int z, Iterable<HarborCandidate> candidates) {
        return resolveHarborForPlacement(x, y, z, null, candidates);
    }

    private static boolean covers(HarborCandidate candidate, int x, int y, int z) {
        return isWithinBounds(candidate.x(), candidate.y(), candidate.z(), x, y, z, candidate.activeRadius());
    }

    // 已覆盖点的每轴差值至多为 int 上限，三轴平方和可用无符号 long 精确比较。
    private static long distanceSquared(HarborCandidate candidate, int x, int y, int z) {
        long dx = (long) candidate.x() - x;
        long dy = (long) candidate.y() - y;
        long dz = (long) candidate.z() - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
