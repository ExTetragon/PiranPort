package com.lex0v0.piranport.compat.ysm;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// YSM 模型变身切换与退出自动恢复纯逻辑保护守卫：不覆写玩家中途主动切走的 YSM 模型，零重入覆盖。
public final class YsmTransformGuard {
    public record Snapshot(String previousModelId, boolean wasDisabled, String mappedShipYsmId) {}

    public sealed interface Action permits Action.KeepCurrent, Action.SwitchTo, Action.RestorePrevious {
        record KeepCurrent() implements Action {}
        record SwitchTo(String targetModelId) implements Action {}
        record RestorePrevious(String previousModelId, boolean wasDisabled) implements Action {}
    }

    private final Map<UUID, Snapshot> activeSnapshots = new ConcurrentHashMap<>();

    public static String defaultYsmIdForShip(ResourceLocation shipId) {
        return shipId == null ? "" : shipId.getNamespace() + ":" + shipId.getPath();
    }

    public Action onTransformEnter(UUID playerId,
                                   @Nullable String currentYsmModelId,
                                   boolean currentDisabled,
                                   @Nullable String mappedTargetYsmId) {
        if (playerId == null || mappedTargetYsmId == null || mappedTargetYsmId.isBlank()) {
            return new Action.KeepCurrent();
        }
        String normalizedCurrent = currentYsmModelId == null ? "" : currentYsmModelId;
        if (!activeSnapshots.containsKey(playerId)) {
            activeSnapshots.put(playerId, new Snapshot(normalizedCurrent, currentDisabled, mappedTargetYsmId));
        }
        if (normalizedCurrent.equals(mappedTargetYsmId) && !currentDisabled) {
            return new Action.KeepCurrent();
        }
        return new Action.SwitchTo(mappedTargetYsmId);
    }

    public Action onTransformExit(UUID playerId, @Nullable String currentYsmModelId) {
        if (playerId == null) {
            return new Action.KeepCurrent();
        }
        Snapshot snapshot = activeSnapshots.remove(playerId);
        if (snapshot == null) {
            return new Action.KeepCurrent();
        }
        String normalizedCurrent = currentYsmModelId == null ? "" : currentYsmModelId;
        // 仅当玩家当前仍处于变身自动切入的 YSM 模型时才恢复原样；若玩家在变身期间主动切换过其它模型，尊重其选择。
        if (!Objects.equals(normalizedCurrent, snapshot.mappedShipYsmId())) {
            return new Action.KeepCurrent();
        }
        return new Action.RestorePrevious(snapshot.previousModelId(), snapshot.wasDisabled());
    }

    public @Nullable Snapshot snapshot(UUID playerId) {
        return playerId == null ? null : activeSnapshots.get(playerId);
    }

    public void clear(UUID playerId) {
        if (playerId != null) {
            activeSnapshots.remove(playerId);
        }
    }

    public void clearAll() {
        activeSnapshots.clear();
    }
}
