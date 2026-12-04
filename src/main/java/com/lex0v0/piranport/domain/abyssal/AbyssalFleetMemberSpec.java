package com.lex0v0.piranport.domain.abyssal;

import java.util.Locale;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 编队单成员双轨配置：固定 specId（适合试炼波次/Boss 卫队/指令召唤）或动态 hullClass + garrisonSite（沿用世界与局部难度加权奇遇池）。
public record AbyssalFleetMemberSpec(
        AbyssalFormationRole role,
        @Nullable ResourceLocation specId,
        @Nullable AbyssalHullClass hullClass,
        @Nullable AbyssalGarrisonSite garrisonSite,
        boolean flagshipCandidate,
        boolean required,
        int minDifficultyId
) {
    public static final int DIFFICULTY_EASY = 1;
    public static final int DIFFICULTY_NORMAL = 2;
    public static final int DIFFICULTY_HARD = 3;

    public AbyssalFleetMemberSpec {
        Objects.requireNonNull(role, "role");
        if (specId == null && hullClass == null) {
            throw new IllegalArgumentException("AbyssalFleetMemberSpec must specify either specId or hullClass");
        }
        if (hullClass == AbyssalHullClass.TARGET_DUMMY) {
            throw new IllegalArgumentException("TARGET_DUMMY cannot join an abyssal fleet");
        }
        minDifficultyId = Math.clamp(minDifficultyId, DIFFICULTY_EASY, DIFFICULTY_HARD);
    }

    public static AbyssalFleetMemberSpec fixed(
            AbyssalFormationRole role, ResourceLocation specId, boolean required, int minDifficultyId) {
        return new AbyssalFleetMemberSpec(
                role, Objects.requireNonNull(specId, "specId"), null, null,
                role == AbyssalFormationRole.FLAGSHIP, required, minDifficultyId);
    }

    public static AbyssalFleetMemberSpec dynamic(
            AbyssalFormationRole role, AbyssalHullClass hullClass, AbyssalGarrisonSite site,
            boolean flagshipCandidate, boolean required, int minDifficultyId) {
        return new AbyssalFleetMemberSpec(
                role, null, Objects.requireNonNull(hullClass, "hullClass"),
                Objects.requireNonNull(site, "site"), flagshipCandidate, required, minDifficultyId);
    }

    public boolean isFixedSpec() {
        return specId != null;
    }

    public boolean isDynamicHull() {
        return specId == null && hullClass != null;
    }

    public boolean matchesDifficultyId(int difficultyId) {
        return difficultyId > 0 && difficultyId >= minDifficultyId;
    }

    public static int parseMinDifficulty(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return DIFFICULTY_EASY;
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "NORMAL" -> DIFFICULTY_NORMAL;
            case "HARD" -> DIFFICULTY_HARD;
            default -> DIFFICULTY_EASY;
        };
    }
}
