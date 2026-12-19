package com.lex0v0.piranport.compat.ysm.client;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.render.rigging.RenderPassOptions;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationManager;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationState;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.client.render.rigging.RiggingBodyRenderer;
import com.lex0v0.piranport.client.render.rigging.RiggingPreviewContext;
import com.lex0v0.piranport.client.render.rigging.RiggingRenderState;
import com.lex0v0.piranport.client.render.rigging.ShipgirlBodyRenderer;
import com.lex0v0.piranport.compat.ysm.YsmTransformGuard;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.okitsu.ysmmapping.api.MappingSnapshot;
import net.okitsu.ysmmapping.api.YsmMappingApi;
import net.okitsu.ysmmapping.api.YsmMethodSymbol;
import net.okitsu.ysmmapping.api.YsmSymbols;
import org.jetbrains.annotations.Nullable;

// Yes Steve Model (YSM) 软联动客户端挂接（严格隔离于 compat.ysm，受 ArchUnit R10 保护）：
// 1) 通过 ysm-mapping-api 探测玩家是否启用 YSM 模型；启用时自动礼让，禁止原生 3D 本体抢渲染；
// 2) 当 YSM 取消原版 PlayerRenderer（导致原版 RenderLayer 不触发）时，在 LOWEST 阶段兜底挂载背部舰装；
// 3) 变身状态进出维护 YsmTransformGuard 快照，退出变身时安全清理追踪状态。
public final class YsmCompatClientHook {
    private static final float YSM_BACKPACK_FALLBACK_Y = 1.12F;
    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean MAPPING_INIT_ATTEMPTED = new AtomicBoolean(false);
    private static final AtomicBoolean MAPPING_WARNED = new AtomicBoolean(false);
    private static final YsmTransformGuard TRANSFORM_GUARD = new YsmTransformGuard();
    private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();

    private static volatile @Nullable MappingSnapshot snapshot;
    private static boolean lastLocalTransformed;

    private YsmCompatClientHook() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ShipgirlBodyRenderer.registerExternalBodyCheck(YsmCompatClientHook::isYsmControllingPlayer);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, YsmCompatClientHook::onRenderPlayerPreLowest);
        NeoForge.EVENT_BUS.addListener(YsmCompatClientHook::onLocalPlayerTick);
        NeoForge.EVENT_BUS.addListener(YsmCompatClientHook::onClientLogout);
        ModLog.debug(ModLog.Event.RIGGING_RENDER, "ysmCompat", "registered_via_mapping_api");
    }

    public static boolean isYsmControllingPlayer(@Nullable AbstractClientPlayer player) {
        if (player == null) return false;
        MappingSnapshot snap = resolveSnapshot();
        if (snap == null) return false;
        try {
            Object state = invoke(snap, YsmSymbols.CUSTOM_PLAYER_ENTITY_GETTER, null, player);
            if (state == null) return false;
            Boolean disabled = invokeTyped(snap, YsmSymbols.PLAYER_STATE_MODEL_DISABLED_GETTER, Boolean.class, state);
            if (Boolean.TRUE.equals(disabled)) return false;
            Object modelId = invoke(snap, YsmSymbols.PLAYER_STATE_MODEL_ID_GETTER, state);
            return modelId != null && !modelId.toString().isBlank();
        } catch (Throwable ex) {
            warnOnce("YSM player state inspection failed cleanly: " + ex.getMessage());
            return false;
        }
    }

    private static void onRenderPlayerPreLowest(RenderPlayerEvent.Pre event) {
        // 仅兜底「已被 YSM 取消原版 PlayerRenderer，且未由原生 ShipgirlBodyRenderer 处理」的渲染通道，绝不双绘。
        if (!event.isCanceled()) return;
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
        if (ShipgirlBodyRenderer.wasNativeBodyRendered(player.getId())) return;
        if (!isYsmControllingPlayer(player)) return;
        if (RiggingPreviewContext.current() != null) return;
        if (!player.isAlive() || player.isSpectator() || player.isFallFlying() || player.getPose() == Pose.SLEEPING) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean isSelf = mc.player == player;
        if (!isSelf && !ClientConfig.RENDER_OTHER_PLAYERS_RIGGING.get()) return;

        RiggingRenderState state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
        if (!state.visible()) return;
        if (isSelf && !ClientConfig.RENDER_SELF_RIGGING.get().shouldRender(state.fireControlActive())) return;
        if (player.isInvisible() && mc.player != null && player.isInvisibleTo(mc.player)) {
            return;
        }

        // RiggingBodyRenderer 内部使用 GeckoLib 并对外暴露纯 MC/领域签名的 renderAnchored（满足 R7 + R10 双向隔离）。
        RiggingAssetRegistry.HullVisualDef visual = RiggingAssetRegistry.INSTANCE.resolveAvailableHull(
                state.shipId(), state.shipType(), state.shipSize(), geoId -> true);
        if (visual == null) return;

        float partialTick = event.getPartialTick();
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        RiggingAnimationState animState = RiggingAnimationManager.getOrEmpty(player.getId());
        RenderPassOptions options = RenderPassOptions.worldThirdPerson(
                player.isInvisible() ? 0.15F : 1.0F, null, player.getSwimAmount(partialTick));

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            poseStack.translate(0.0F, YSM_BACKPACK_FALLBACK_Y, 0.0F);
            poseStack.scale(1.0F, -1.0F, 1.0F);
            RiggingBodyRenderer.INSTANCE.renderAnchored(
                    poseStack, event.getMultiBufferSource(), event.getPackedLight(), partialTick,
                    player, state, animState, visual, options,
                    visual.offsetX(), 0.0F, visual.offsetZ(), visual.scale());
        } finally {
            poseStack.popPose();
        }
    }

    private static void onLocalPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || !player.level().isClientSide) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player) return;
        var self = ClientRiggingCache.self();
        boolean transformed = self.transformed() && self.shipId().isPresent();
        if (transformed == lastLocalTransformed) return;
        lastLocalTransformed = transformed;

        String currentYsmId = readPlayerModelId(player);
        boolean currentDisabled = isPlayerModelDisabled(player);
        if (transformed) {
            ResourceLocation shipId = self.shipId().get();
            String mapped = YsmTransformGuard.defaultYsmIdForShip(shipId);
            TRANSFORM_GUARD.onTransformEnter(player.getUUID(), currentYsmId, currentDisabled, mapped);
        } else {
            TRANSFORM_GUARD.onTransformExit(player.getUUID(), currentYsmId);
        }
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        lastLocalTransformed = false;
        TRANSFORM_GUARD.clearAll();
    }

    private static @Nullable String readPlayerModelId(AbstractClientPlayer player) {
        MappingSnapshot snap = resolveSnapshot();
        if (snap == null) return null;
        try {
            Object state = invoke(snap, YsmSymbols.CUSTOM_PLAYER_ENTITY_GETTER, null, player);
            if (state == null) return null;
            Object id = invoke(snap, YsmSymbols.PLAYER_STATE_MODEL_ID_GETTER, state);
            return id == null ? null : id.toString();
        } catch (Throwable ex) {
            return null;
        }
    }

    private static boolean isPlayerModelDisabled(AbstractClientPlayer player) {
        MappingSnapshot snap = resolveSnapshot();
        if (snap == null) return true;
        try {
            Object state = invoke(snap, YsmSymbols.CUSTOM_PLAYER_ENTITY_GETTER, null, player);
            if (state == null) return true;
            Boolean disabled = invokeTyped(snap, YsmSymbols.PLAYER_STATE_MODEL_DISABLED_GETTER, Boolean.class, state);
            return Boolean.TRUE.equals(disabled);
        } catch (Throwable ex) {
            return true;
        }
    }

    private static @Nullable MappingSnapshot resolveSnapshot() {
        if (MAPPING_INIT_ATTEMPTED.compareAndSet(false, true)) {
            try {
                snapshot = YsmMappingApi.current();
            } catch (Throwable ex) {
                warnOnce("YSM mapping snapshot unavailable: " + ex.getMessage());
                snapshot = null;
            }
        }
        return snapshot;
    }

    private static @Nullable Object invoke(MappingSnapshot snap,
                                           net.okitsu.ysmmapping.api.YsmSymbolKey<YsmMethodSymbol> key,
                                           @Nullable Object target,
                                           Object... args) throws ReflectiveOperationException {
        var entryOpt = snap.entry(key);
        if (entryOpt.isEmpty() || !(entryOpt.get().resolved() instanceof YsmMethodSymbol sym)) {
            return null;
        }
        String cacheKey = sym.binaryOwner() + "#" + sym.name() + sym.descriptor();
        Method method = METHOD_CACHE.get(cacheKey);
        if (method == null) {
            Class<?> owner = Class.forName(sym.binaryOwner());
            for (Method candidate : owner.getDeclaredMethods()) {
                if (candidate.getName().equals(sym.name()) && candidate.getParameterCount() == args.length) {
                    candidate.setAccessible(true);
                    method = candidate;
                    METHOD_CACHE.put(cacheKey, method);
                    break;
                }
            }
        }
        return method != null ? method.invoke(target, args) : null;
    }

    private static @Nullable <T> T invokeTyped(MappingSnapshot snap,
                                               net.okitsu.ysmmapping.api.YsmSymbolKey<YsmMethodSymbol> key,
                                               Class<T> type,
                                               @Nullable Object target,
                                               Object... args) throws ReflectiveOperationException {
        Object res = invoke(snap, key, target, args);
        return type.isInstance(res) ? type.cast(res) : null;
    }

    private static void warnOnce(String message) {
        if (MAPPING_WARNED.compareAndSet(false, true)) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "ysmCompatWarn", message);
        }
    }
}
