package com.lex0v0.piranport.client;

import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.network.payload.RiggingFireEffectPayload;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

// 纯数据结构客户端缓存，不引用客户端渲染类，避免专服载荷注册加载客户端依赖。
public final class ClientRiggingCache {
    private static volatile PlayerRiggingSummary.SelfSummary self = PlayerRiggingSummary.SelfSummary.EMPTY;
    private static volatile byte lastMenuTab = 0;
    private static volatile long serverClockOffset;
    private static volatile boolean hasClockOffset;
    private static final Map<Integer, PlayerRiggingSummary.AppearanceSnapshot> APPEARANCES = new ConcurrentHashMap<>();
    private static volatile Consumer<RiggingFireEffectPayload> fireEffectHandler;
    private static volatile Consumer<RiggingHitFeedbackPayload> hitFeedbackHandler;

    private ClientRiggingCache() {}

    public static PlayerRiggingSummary.SelfSummary self() {
        return self;
    }

    public static byte lastMenuTab() {
        return lastMenuTab;
    }

    public static void setLastMenuTab(byte tab) {
        lastMenuTab = tab == 1 ? (byte) 1 : (byte) 0;
    }

    public static PlayerRiggingSummary.AppearanceSnapshot appearance(int entityId) {
        return APPEARANCES.getOrDefault(entityId, PlayerRiggingSummary.AppearanceSnapshot.EMPTY);
    }

    public static int appearanceCount() {
        return APPEARANCES.size();
    }

    public static void updateSelf(PlayerRiggingSummary.SelfSummary summary) {
        self = summary == null ? PlayerRiggingSummary.SelfSummary.EMPTY : summary;
    }

    // 用服务端主世界权威刻与客户端当前维度刻计算偏差，确保跨下界/末地时冷却与装填条零漂移。
    public static void updateSelfWithLocalClock(PlayerRiggingSummary.SelfSummary summary, long localLevelTick) {
        updateSelf(summary);
        if (summary != null && summary.serverOverworldTick() > 0L) {
            serverClockOffset = summary.serverOverworldTick() - localLevelTick;
            hasClockOffset = true;
        }
    }

    public static long calibratedOverworldTick(long localLevelTick) {
        return hasClockOffset ? Math.max(0L, localLevelTick + serverClockOffset) : localLevelTick;
    }

    public static void updateAppearance(int entityId, PlayerRiggingSummary.AppearanceSnapshot snapshot) {
        if (snapshot == null || snapshot.isEmpty()) APPEARANCES.remove(entityId);
        else APPEARANCES.put(entityId, snapshot);
    }

    public static void removeAppearance(int entityId) {
        APPEARANCES.remove(entityId);
    }

    public static void clearAppearances() {
        APPEARANCES.clear();
    }

    public static void setFireEffectHandler(Consumer<RiggingFireEffectPayload> handler) {
        fireEffectHandler = handler;
    }

    public static void dispatchFireEffect(RiggingFireEffectPayload event) {
        Consumer<RiggingFireEffectPayload> handler = fireEffectHandler;
        if (handler != null && event != null) {
            handler.accept(event);
        }
    }

    public static void setHitFeedbackHandler(Consumer<RiggingHitFeedbackPayload> handler) {
        hitFeedbackHandler = handler;
    }

    public static void dispatchHitFeedback(RiggingHitFeedbackPayload event) {
        Consumer<RiggingHitFeedbackPayload> handler = hitFeedbackHandler;
        if (handler != null && event != null) {
            handler.accept(event);
        }
    }

    public static void clear() {
        self = PlayerRiggingSummary.SelfSummary.EMPTY;
        lastMenuTab = 0;
        serverClockOffset = 0L;
        hasClockOffset = false;
        APPEARANCES.clear();
    }
}
