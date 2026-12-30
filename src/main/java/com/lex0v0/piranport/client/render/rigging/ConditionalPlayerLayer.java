package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

// 零 Mixin 原版玩家 RenderLayer 统一条件隐藏包装器：替代原盔甲/披风/手持物三份重复反射包装层。
public final class ConditionalPlayerLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static Field layersField;
    private final RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> delegate;
    private final Predicate<AbstractClientPlayer> shouldHide;

    private ConditionalPlayerLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                                   RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> delegate,
                                   Predicate<AbstractClientPlayer> shouldHide) {
        super(parent);
        this.delegate = delegate;
        this.shouldHide = shouldHide;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (shouldHide.test(player)) return;
        delegate.render(poseStack, bufferSource, packedLight, player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, netHeadYaw, headPitch);
    }

    public static void wrapDefaults(PlayerRenderer renderer) {
        wrap(renderer, HumanoidArmorLayer.class, true, ShipgirlSkinResolver::shouldHideArmor);
        wrap(renderer, CapeLayer.class, false, ConditionalPlayerLayer::shouldHideCape);
        wrap(renderer, ItemInHandLayer.class, false, ConditionalPlayerLayer::shouldHideHeldItem);
    }

    @SuppressWarnings("unchecked")
    public static void wrap(PlayerRenderer renderer, Class<?> targetType, boolean wrapAll,
                            Predicate<AbstractClientPlayer> shouldHide) {
        try {
            if (layersField == null) {
                Field f = LivingEntityRenderer.class.getDeclaredField("layers");
                f.setAccessible(true);
                layersField = f;
            }
            List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers =
                    (List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>>) layersField.get(renderer);
            for (int i = 0; i < layers.size(); i++) {
                RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> layer = layers.get(i);
                if (targetType.isInstance(layer)) {
                    layers.set(i, new ConditionalPlayerLayer(renderer, layer, shouldHide));
                    if (!wrapAll) return;
                }
            }
        } catch (ReflectiveOperationException ex) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER,
                    "playerLayer", targetType.getSimpleName(), "reason", ex.getMessage());
        }
    }

    private static boolean shouldHideCape(AbstractClientPlayer player) {
        RiggingRenderState preview = RiggingPreviewContext.current();
        if (preview != null) {
            return preview.visible() && ShipgirlSkinResolver.resolveShipSkin(preview.shipId()) != null;
        }
        return ClientConfig.HIDE_CAPE_WHILE_TRANSFORMED.get()
                && RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId())).visible();
    }

    private static boolean shouldHideHeldItem(AbstractClientPlayer player) {
        if (RiggingPreviewContext.current() != null) return false;
        Minecraft mc = Minecraft.getInstance();
        return (mc.player == player && ClientRiggingCache.self().fireControlActive())
                || ClientRiggingCache.appearance(player.getId()).fireControlActive();
    }
}
