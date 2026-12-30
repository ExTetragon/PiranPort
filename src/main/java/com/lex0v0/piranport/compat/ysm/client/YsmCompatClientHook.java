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
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.okitsu.ysmmapping.api.YsmMappingApi;
import net.okitsu.ysmmapping.api.YsmMethodSymbol;
import net.okitsu.ysmmapping.api.YsmSymbols;
import org.jetbrains.annotations.Nullable;

// Yes Steve Model (YSM) 软联动客户端挂接（严格隔离于 compat.ysm，受 ArchUnit R10 保护）：
// 1) 通过 ysm-mapping-api 探测玩家是否启用 YSM 模型；启用时自动礼让，禁止原生 3D 本体抢渲染；
// 2) 当 YSM 取消原版 PlayerRenderer（导致原版 RenderLayer 不触发）时，在 LOWEST 阶段兜底挂载背部舰装；
public final class YsmCompatClientHook {
    private static final float YSM_BACKPACK_FALLBACK_Y = 1.12F;
    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean MAPPING_WARNED = new AtomicBoolean();

    private YsmCompatClientHook() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ShipgirlBodyRenderer.registerExternalBodyCheck(YsmCompatClientHook::isYsmControllingPlayer);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, YsmCompatClientHook::onRenderPlayerPreLowest);
        ModLog.debug(ModLog.Event.RIGGING_RENDER, "ysmCompat", "registered_via_mapping_api");
    }

    public static boolean isYsmControllingPlayer(@Nullable AbstractClientPlayer player) {
        if (player == null || PlayerAccess.INSTANCE == null) return false;
        var access = PlayerAccess.INSTANCE;
        try {
            Object state = access.state.invoke(null, player);
            if (state == null || Boolean.TRUE.equals(access.disabled.invoke(state))) return false;
            Object id = access.modelId.invoke(state);
            return id != null && !id.toString().isBlank();
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Error error) throw error;
            if (ex.getCause() instanceof RuntimeException cause) throw cause;
            warnOnce("YSM getter failed: " + ex.getCause());
        } catch (IllegalAccessException | IllegalArgumentException | LinkageError ex) {
            warnOnce("YSM player state unavailable: " + ex);
        }
        return false;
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

    // 首次检查时一次解析所有符号，缺失或不兼容时回到原生渲染。
    private record PlayerAccess(Method state, Method disabled, Method modelId) {
        static final @Nullable PlayerAccess INSTANCE = resolve();

        private static @Nullable PlayerAccess resolve() {
            try {
                var mapping = YsmMappingApi.current();
                return new PlayerAccess(
                        resolveMethod(mapping.require(YsmSymbols.CUSTOM_PLAYER_ENTITY_GETTER)),
                        resolveMethod(mapping.require(YsmSymbols.PLAYER_STATE_MODEL_DISABLED_GETTER)),
                        resolveMethod(mapping.require(YsmSymbols.PLAYER_STATE_MODEL_ID_GETTER)));
            } catch (IOException | ReflectiveOperationException | IllegalStateException | SecurityException | LinkageError ex) {
                warnOnce("YSM mapping unavailable: " + ex);
                return null;
            }
        }

        private static Method resolveMethod(YsmMethodSymbol symbol) throws ReflectiveOperationException {
            Class<?> owner = Class.forName(symbol.binaryOwner(), false, YsmCompatClientHook.class.getClassLoader());
            for (Method method : owner.getDeclaredMethods()) {
                if (!method.getName().equals(symbol.name())) continue;
                var type = MethodType.methodType(method.getReturnType(), method.getParameterTypes());
                if (!type.descriptorString().equals(symbol.descriptor())) continue;
                if (!method.trySetAccessible()) throw new IllegalAccessException(method.toString());
                return method;
            }
            throw new NoSuchMethodException(symbol.toString());
        }
    }

    private static void warnOnce(String message) {
        if (MAPPING_WARNED.compareAndSet(false, true)) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "ysmCompatWarn", message);
        }
    }
}
