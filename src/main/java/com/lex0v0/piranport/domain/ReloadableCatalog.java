package com.lex0v0.piranport.domain;

import java.util.AbstractList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.RandomAccess;
import java.util.TreeMap;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

// 纯领域线程安全可热重载不可变目录：以单 volatile 快照原子发布 list/byId/revision，支持内置回退、合并覆盖与排序视图。
public final class ReloadableCatalog<K, T> {
    public record Snapshot<K, T>(List<T> list, Map<K, T> byId, long revision) {}

    private final @Nullable Function<T, K> keyExtractor;
    private final boolean fallbackOnEmpty;
    private final @Nullable Comparator<K> keyOrder;
    private final @Nullable Comparator<T> listOrder;
    private final Snapshot<K, T> builtinSnapshot;
    private volatile Snapshot<K, T> active;
    private final List<T> dynamicList = new DynamicList();

    private final class DynamicList extends AbstractList<T> implements RandomAccess {
        @Override public T get(int index) { return active.list().get(index); }
        @Override public int size() { return active.list().size(); }
    }

    private ReloadableCatalog(
            Map<K, T> builtins,
            @Nullable Function<T, K> keyExtractor,
            boolean fallbackOnEmpty,
            @Nullable Comparator<K> keyOrder,
            @Nullable Comparator<T> listOrder,
            long initialRevision) {
        this.keyExtractor = keyExtractor;
        this.fallbackOnEmpty = fallbackOnEmpty;
        this.keyOrder = keyOrder;
        this.listOrder = listOrder;
        this.builtinSnapshot = buildSnapshot(builtins, initialRevision);
        this.active = this.builtinSnapshot;
    }

    public static <K, T> ReloadableCatalog<K, T> withBuiltins(
            Collection<T> builtins, Function<T, K> keyFn, long initialRevision) {
        return new ReloadableCatalog<>(indexBy(builtins, keyFn), keyFn, true, null, null, initialRevision);
    }

    public static <K, T> ReloadableCatalog<K, T> withMapBuiltins(
            Map<K, T> builtins, boolean fallbackOnEmpty, @Nullable Comparator<K> keyOrder, long initialRevision) {
        return new ReloadableCatalog<>(builtins, null, fallbackOnEmpty, keyOrder, null, initialRevision);
    }

    public static <K, T> ReloadableCatalog<K, T> emptySorted(Comparator<T> listOrder) {
        return new ReloadableCatalog<>(Map.of(), null, false, null, listOrder, 0L);
    }

    public static <K, T> Map<K, T> indexBy(@Nullable Collection<T> entries, Function<T, K> keyFn) {
        Map<K, T> map = new LinkedHashMap<>();
        if (entries != null) {
            for (T item : entries) {
                if (item != null) {
                    K key = keyFn.apply(item);
                    if (key != null) map.put(key, item);
                }
            }
        }
        return map;
    }

    private Snapshot<K, T> buildSnapshot(@Nullable Map<K, T> source, long revision) {
        Map<K, T> ordered = keyOrder != null ? new TreeMap<>(keyOrder) : new LinkedHashMap<>();
        if (source != null) {
            for (var e : source.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) ordered.put(e.getKey(), e.getValue());
            }
        }
        List<T> list = listOrder == null
                ? List.copyOf(ordered.values())
                : ordered.values().stream().sorted(listOrder).toList();
        return new Snapshot<>(list, Collections.unmodifiableMap(ordered), revision);
    }

    public List<T> all() { return active.list(); }
    public Map<K, T> allMap() { return active.byId(); }
    public List<T> builtins() { return builtinSnapshot.list(); }
    public Map<K, T> builtinsMap() { return builtinSnapshot.byId(); }
    public List<T> dynamicList() { return dynamicList; }
    public long revision() { return active.revision(); }

    public @Nullable T get(@Nullable K key) {
        return key == null ? null : active.byId().get(key);
    }

    public Optional<T> find(@Nullable K key) {
        return Optional.ofNullable(get(key));
    }

    public boolean containsKey(@Nullable K key) {
        return key != null && active.byId().containsKey(key);
    }

    public synchronized void replaceAll(@Nullable Collection<T> entries) {
        if (keyExtractor == null) throw new IllegalStateException("Catalog has no keyExtractor");
        replaceAllMap(indexBy(entries, keyExtractor));
    }

    public synchronized void replaceAllMap(@Nullable Map<K, T> entries) {
        long nextRev = active.revision() + 1L;
        Snapshot<K, T> built = buildSnapshot(entries, nextRev);
        active = (fallbackOnEmpty && built.byId().isEmpty())
                ? new Snapshot<>(builtinSnapshot.list(), builtinSnapshot.byId(), nextRev)
                : built;
    }

    public synchronized void mergeWithBuiltins(@Nullable Map<K, T> overrides) {
        Map<K, T> merged = new LinkedHashMap<>(builtinSnapshot.byId());
        if (overrides != null) merged.putAll(overrides);
        active = buildSnapshot(merged, active.revision() + 1L);
    }

    public synchronized void resetToBuiltins() {
        active = new Snapshot<>(builtinSnapshot.list(), builtinSnapshot.byId(), active.revision() + 1L);
    }

    public void clear() {
        replaceAllMap(Map.of());
    }
}
