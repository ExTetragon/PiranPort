package com.lex0v0.piranport.network;

import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.Nullable;

// 纯数据结构客户端海图快照缓存（位于 network 包，零客户端渲染依赖，严格遵守 ArchUnit R1-R3）。
public final class SeaChartClientState {
    private static volatile @Nullable SeaChartSyncPayload latest;
    private static final AtomicLong REVISION = new AtomicLong(0L);

    private SeaChartClientState() {}

    public static void update(SeaChartSyncPayload payload) {
        latest = payload;
        REVISION.incrementAndGet();
    }

    public static void clear() {
        latest = null;
        REVISION.incrementAndGet();
    }

    public static @Nullable SeaChartSyncPayload latestForDimension(String dimId) {
        SeaChartSyncPayload cur = latest;
        if (cur == null) return null;
        if (!cur.dimensionId().equals(dimId)) {
            clear();
            return null;
        }
        return cur;
    }

    public static @Nullable SeaChartSyncPayload latest() {
        return latest;
    }

    public static long revision() {
        return REVISION.get();
    }
}
