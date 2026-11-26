package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.GeckoLibCache;

// 未来舰娘本体 3D 模型替换扩展入口：严格执行 LOWEST 优先级礼让 YSM 等模组、延迟取消与无资产静默回退原版契约。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class ShipgirlBodyReplacementHook {
    private ShipgirlBodyReplacementHook() {}

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (event.isCanceled() || !ClientConfig.ENABLE_SHIPGIRL_BODY_MODEL.get()
                || !RiggingAssetRegistry.INSTANCE.hasCharacterVisuals()) return;
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
        if (!player.isAlive() || player.isSpectator()) return;

        RiggingRenderState preview = RiggingPreviewContext.current();
        RiggingRenderState state = preview != null
                ? preview
                : RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
        RiggingAssetRegistry.CharacterVisualDef character = resolveReadyCharacter(
                false,
                true,
                state,
                geoId -> GeckoLibCache.getBakedModels().containsKey(geoId));
        if (character == null) {
            return;
        }

        // 延迟移交：仅在确认舰娘本体模型实际完成绘制后才取消原版玩家渲染，杜绝因资产未就绪导致隐身。
        boolean rendered = tryRenderShipgirlBody(event, player, state, character, ClientConfig.HIDE_ARMOR_ON_SHIPGIRL_BODY.get());
        if (rendered) {
            event.setCanceled(true);
        }
    }

    // 纯逻辑前置判定：按「事件已取消礼让 -> 客户端开关 -> 变身可见 -> 角色资产就绪」顺序裁决，便于单测直接验证契约。
    public static @Nullable RiggingAssetRegistry.CharacterVisualDef resolveReadyCharacter(
            boolean alreadyCanceled,
            boolean featureEnabled,
            RiggingRenderState state,
            java.util.function.Predicate<net.minecraft.resources.ResourceLocation> geoAvailable) {
        if (alreadyCanceled || !featureEnabled || state == null || !state.visible() || state.shipId() == null) {
            return null;
        }
        RiggingAssetRegistry.CharacterVisualDef character = RiggingAssetRegistry.INSTANCE.resolveCharacter(state.shipId());
        if (character == null) {
            return null;
        }
        if (!geoAvailable.test(character.geoModel())) {
            RiggingAssetRegistry.INSTANCE.warnMissingAssetOnce(character.geoModel(), "character geo model");
            return null;
        }
        return character;
    }

    // 未来接入舰娘 3D 本体渲染器时替换此处实现：先绘制舰娘模型，再把 PoseStack 定位至 character.riggingAnchorBone() 调用 RiggingBodyRenderer。
    private static boolean tryRenderShipgirlBody(RenderPlayerEvent.Pre event,
                                                 AbstractClientPlayer player,
                                                 RiggingRenderState state,
                                                 RiggingAssetRegistry.CharacterVisualDef character,
                                                 boolean hideVanillaArmor) {
        return false;
    }
}
