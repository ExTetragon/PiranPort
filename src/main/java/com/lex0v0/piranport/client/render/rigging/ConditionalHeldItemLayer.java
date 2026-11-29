package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.logging.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

// 零 Mixin 第三人称手持物条件隐藏包装层：射控态屏蔽原版左右键交互时同步隐藏玩家主副手持物。
public final class ConditionalHeldItemLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> delegate;

    private ConditionalHeldItemLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                                     RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> delegate) {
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
        if (RiggingPreviewContext.current() == null && isFireControlActive(player)) {
            return;
        }
        delegate.render(poseStack, bufferSource, packedLight, player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, netHeadYaw, headPitch);
    }

    private static boolean isFireControlActive(AbstractClientPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && ClientRiggingCache.self().fireControlActive()) {
            return true;
        }
        return ClientRiggingCache.appearance(player.getId()).fireControlActive();
    }

    @SuppressWarnings("unchecked")
    public static void wrapPlayerItemInHandLayer(PlayerRenderer renderer) {
        try {
            Field layersField = LivingEntityRenderer.class.getDeclaredField("layers");
            layersField.setAccessible(true);
            List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers =
                    (List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>>) layersField.get(renderer);
            for (int i = 0; i < layers.size(); i++) {
                RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> layer = layers.get(i);
                if (layer instanceof ItemInHandLayer<?, ?>) {
                    layers.set(i, new ConditionalHeldItemLayer(renderer, layer));
                    return;
                }
            }
        } catch (ReflectiveOperationException ex) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "Unable to wrap player ItemInHandLayer: {}", ex.getMessage());
        }
    }
}
