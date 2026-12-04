package com.lex0v0.piranport.domain.abyssal;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域深海具体型号身份元数据：舰种骨架归属、型号代码、阶位、译名键、经验/成长档位、掉落覆写与功能标签。
public record AbyssalShipIdentity(
        AbyssalHullClass hullClass,
        String modelCode,
        AbyssalTier tier,
        String displayNameKey,
        int xpReward,
        AbyssalKillRewardTier killRewardTier,
        @Nullable ResourceLocation lootTableOverride,
        List<String> tags) {

    public AbyssalShipIdentity {
        if (hullClass == null) {
            throw new IllegalArgumentException("AbyssalShipIdentity hullClass must not be null");
        }
        modelCode = modelCode == null ? "" : modelCode.trim();
        tier = tier == null ? AbyssalTier.TIER_1 : tier;
        displayNameKey = displayNameKey == null ? "" : displayNameKey.trim();
        if (xpReward < 0) {
            throw new IllegalArgumentException("AbyssalShipIdentity xpReward must be >= 0");
        }
        killRewardTier = killRewardTier == null ? AbyssalKillRewardTier.defaultForHull(hullClass) : killRewardTier;
        tags = tags == null || tags.isEmpty() ? List.of() : List.copyOf(tags);
    }

    public boolean hasTag(String tag) {
        return tag != null && tags.contains(tag);
    }

    public static AbyssalShipIdentity defaultFor(AbyssalHullClass hullClass, String modelCode, int xpReward) {
        return new AbyssalShipIdentity(
                hullClass,
                modelCode,
                AbyssalTier.TIER_1,
                "",
                xpReward,
                AbyssalKillRewardTier.defaultForHull(hullClass),
                null,
                List.of());
    }
}
