package com.lex0v0.piranport.domain.rigging;

// 原版 MC 1.21 固定经验点数（XP Points）精确换算纯领域工具：确保 15 级与 80 级玩家扣除完全相同的固定点数，规避 totalExperience 漂移与级差惩罚。
public final class ExperienceMath {
    private ExperienceMath() {}

    public record LevelProgress(int level, int pointsInLevel, float progress) {}

    public static int xpNeededForNextLevel(int level) {
        int lv = Math.max(0, level);
        if (lv >= 30) {
            return 112 + (lv - 30) * 9;
        }
        if (lv >= 15) {
            return 37 + (lv - 15) * 5;
        }
        return 7 + lv * 2;
    }

    public static int totalXpForLevel(int level) {
        int lv = Math.max(0, level);
        if (lv <= 16) {
            return lv * lv + 6 * lv;
        }
        if (lv <= 31) {
            return (int) Math.round(2.5 * lv * lv - 40.5 * lv + 360.0);
        }
        return (int) Math.round(4.5 * lv * lv - 162.5 * lv + 2220.0);
    }

    public static int currentTotalXp(int level, float progress) {
        int lv = Math.max(0, level);
        float p = Float.isFinite(progress) ? Math.clamp(progress, 0.0F, 1.0F) : 0.0F;
        int needed = xpNeededForNextLevel(lv);
        int inLevel = Math.clamp(Math.round(p * needed), 0, Math.max(0, needed - 1));
        return totalXpForLevel(lv) + inLevel;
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
