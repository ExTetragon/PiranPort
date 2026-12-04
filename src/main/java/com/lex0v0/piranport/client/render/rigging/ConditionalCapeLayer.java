package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

// 零 Mixin 披风条件隐藏包装层：仅在非 GUI 预览、配置开启且玩家处于变身态时抑制原版披风渲染。
public final class ConditionalCapeLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final CapeLayer delegate;

    private ConditionalCapeLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, CapeLayer delegate) {
        super(parent);
        this.delegate = delegate;
    }

    @Override
    public void render(PoseStack poseStack,
                       MultiBufferSource bufferSource,
                       int packedLight,
                       AbstractClientPlayer player,
                       float limbSwing,
                       float limbSwingAmount,
                       float partialTick,
                       float ageInTicks,
                       float netHeadYaw,
                       float headPitch) {
        RiggingRenderState preview = RiggingPreviewContext.current();
        if (preview != null) {
            if (preview.visible() && ShipgirlSkinResolver.resolveShipSkin(preview.shipId()) != null) {
                return;
            }
        } else if (ClientConfig.HIDE_CAPE_WHILE_TRANSFORMED.get()
                && RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId())).visible()) {
            return;
        }
        delegate.render(poseStack, bufferSource, packedLight, player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, netHeadYaw, headPitch);
    }

    @SuppressWarnings("unchecked")
    public static void wrapPlayerCapeLayer(PlayerRenderer renderer) {
        try {
            Field layersField = LivingEntityRenderer.class.getDeclaredField("layers");
            layersField.setAccessible(true);
            List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers =
                    (List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>>) layersField.get(renderer);
            for (int i = 0; i < layers.size(); i++) {
                RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> layer = layers.get(i);
                if (layer instanceof CapeLayer capeLayer) {
                    layers.set(i, new ConditionalCapeLayer(renderer, capeLayer));
                    return;
                }
            }
        } catch (ReflectiveOperationException ex) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "Unable to wrap player CapeLayer: {}", ex.getMessage());
        }
    }
}
