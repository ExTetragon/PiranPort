package com.lex0v0.piranport.client;

import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.network.payload.RiggingFireEffectPayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

// 纯数据结构客户端缓存，不引用客户端渲染类，避免专服载荷注册加载客户端依赖。
public final class ClientRiggingCache {
    private static volatile PlayerRiggingSummary.SelfSummary self = PlayerRiggingSummary.SelfSummary.EMPTY;
    private static volatile byte lastMenuTab = 0;
    private static final Map<Integer, PlayerRiggingSummary.AppearanceSnapshot> APPEARANCES = new ConcurrentHashMap<>();
    private static volatile Consumer<RiggingFireEffectPayload> fireEffectHandler;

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

    public static void clear() {
        self = PlayerRiggingSummary.SelfSummary.EMPTY;
        lastMenuTab = 0;
        APPEARANCES.clear();
    }
}
