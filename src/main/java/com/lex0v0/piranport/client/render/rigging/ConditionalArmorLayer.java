package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.util.ModLog;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

// 零 Mixin 原版盔甲条件隐藏包装层：舰娘皮肤在 GUI 预览或配置启用隐藏盔甲时避免原版方甲遮挡舰娘造型。
public final class ConditionalArmorLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> delegate;

    private ConditionalArmorLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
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
        if (ShipgirlSkinResolver.shouldHideArmor(player)) {
            return;
        }
        delegate.render(poseStack, bufferSource, packedLight, player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, netHeadYaw, headPitch);
    }

    @SuppressWarnings("unchecked")
    public static void wrapPlayerArmorLayer(PlayerRenderer renderer) {
        try {
            Field layersField = LivingEntityRenderer.class.getDeclaredField("layers");
            layersField.setAccessible(true);
            List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers =
                    (List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>>) layersField.get(renderer);
            for (int i = 0; i < layers.size(); i++) {
                RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> layer = layers.get(i);
                if (layer instanceof HumanoidArmorLayer<?, ?, ?>) {
                    layers.set(i, new ConditionalArmorLayer(renderer, layer));
                }
            }
        } catch (ReflectiveOperationException ex) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "Unable to wrap player HumanoidArmorLayer: {}", ex.getMessage());
        }
    }
}
