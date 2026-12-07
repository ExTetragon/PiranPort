package com.lex0v0.piranport.domain.rigging;

// 原版 MC 1.21 固定经验点数（XP Points）精确换算纯领域工具：确保 15 级与 80 级玩家扣除完全相同的固定点数，规避 totalExperience 漂移与级差惩罚。
public final class ExperienceMath {
    private ExperienceMath() {}

    public record LevelProgress(int level, int pointsInLevel, float progress) {}

    public static int xpNeededForNextLevel(int level) {
        long lv = Math.max(0, level);
        if (lv >= 30) {
            return (int) Math.min(Integer.MAX_VALUE, 112L + (lv - 30L) * 9L);
        }
        if (lv >= 15) {
            return (int) (37L + (lv - 15L) * 5L);
        }
        return (int) (7L + lv * 2L);
    }

    public static int totalXpForLevel(int level) {
        long lv = Math.max(0, level);
        if (lv <= 16) {
            return (int) (lv * lv + 6L * lv);
        }
        if (lv <= 31) {
            return (int) ((5L * lv * lv - 81L * lv + 720L) / 2L);
        }
        if (lv >= 21_864L) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.min(Integer.MAX_VALUE, (9L * lv * lv - 325L * lv + 4440L) / 2L);
    }

    public static int currentTotalXp(int level, float progress) {
        int lv = Math.max(0, level);
        float p = Float.isFinite(progress) ? Math.clamp(progress, 0.0F, 1.0F) : 0.0F;
        int needed = xpNeededForNextLevel(lv);
        int inLevel = Math.clamp(Math.round(p * needed), 0, Math.max(0, needed - 1));
        return (int) Math.min(Integer.MAX_VALUE, (long) totalXpForLevel(lv) + inLevel);
    }

    public static boolean canAffordXp(int level, float progress, int costPoints) {
        return costPoints <= 0 || currentTotalXp(level, progress) >= costPoints;
    }

    public static LevelProgress fromTotalXp(int totalXp) {
        int clamped = Math.max(0, totalXp);
        if (clamped == 0) {
            return new LevelProgress(0, 0, 0.0F);
        }
        int lv = 0;
        int remaining = clamped;
        while (true) {
            int needed = xpNeededForNextLevel(lv);
            if (remaining < needed) {
                return new LevelProgress(lv, remaining, needed > 0 ? (float) remaining / (float) needed : 0.0F);
            }
            remaining -= needed;
            lv++;
        }
    }

    public static LevelProgress deductPoints(int level, float progress, int costPoints) {
        int current = currentTotalXp(level, progress);
        int next = Math.max(0, current - Math.max(0, costPoints));
        return fromTotalXp(next);
    }
}
