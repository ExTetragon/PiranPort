package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix3f;
import software.bernie.geckolib.cache.GeckoLibCache;

// 原版 PlayerRenderer 薄适配层：仅处理玩家姿态/可见性门禁与躯干坐标对齐，实际舰装渲染统一委托给 RiggingBodyRenderer。
public final class PlayerRiggingRenderLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float INVISIBLE_TEAMMATE_ALPHA = 0.15F;

    public PlayerRiggingRenderLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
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
        RiggingRenderState state;
        float alpha = 1.0F;
        if (preview != null) {
            state = preview;
            if (!state.visible()) return;
        } else {
            if (!player.isAlive() || player.isSpectator() || player.isFallFlying() || player.getPose() == Pose.SLEEPING) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            boolean isSelf = mc.player == player;
            if (!isSelf && !ClientConfig.RENDER_OTHER_PLAYERS_RIGGING.get()) return;
            state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
            if (!state.visible()) return;
            if (isSelf && !ClientConfig.RENDER_SELF_RIGGING.get().shouldRender(state.fireControlActive())) return;
            if (player.isInvisible()) {
                if (mc.player != null && player.isInvisibleTo(mc.player)) {
                    return;
                }
                alpha = INVISIBLE_TEAMMATE_ALPHA;
            }
        }

        RiggingAssetRegistry.HullVisualDef visual = RiggingAssetRegistry.INSTANCE.resolveAvailableHull(
                state.shipId(), state.shipType(), state.shipSize(),
                geoId -> GeckoLibCache.getBakedModels().containsKey(geoId));
        if (visual == null) {
            return;
        }

        RiggingAnimationState animState = state.guiPreview()
                ? RiggingAnimationState.EMPTY
                : RiggingAnimationManager.getOrEmpty(player.getId());

        RenderPassOptions options;
        var body = getParentModel().body;
        if (state.guiPreview()) {
            options = RenderPassOptions.GUI_PREVIEW;
        } else {
            float tiltDeg = animState.lerpTiltDeg(partialTick);
            if (Math.abs(tiltDeg) <= 0.01F) tiltDeg = 0.0F;
            float swimAmount = player.isFallFlying() ? 0.0F : player.getSwimAmount(partialTick);
            Matrix3f deckLeveling = null;
            if (swimAmount > 0.0F || Math.abs(body.xRot) > 0.005F || Math.abs(body.zRot) > 0.005F || Math.abs(tiltDeg) > 0.01F) {
                float swimPitch = 0.0F;
                if (swimAmount > 0.0F) {
                    // 与 PlayerRenderer.setupRotations 的游泳分支使用相同的流体判定与角度。
                    float targetDeg = player.isInWater() || player.isInFluidType((type, height) -> player.canSwimInFluidType(type))
                            ? -90.0F - player.getXRot()
                            : -90.0F;
                    swimPitch = Mth.lerp(swimAmount, 0.0F, targetDeg) * Mth.DEG_TO_RAD;
                }
                deckLeveling = RiggingDeckPose.levelingRotation(poseStack.last().pose(), swimPitch,
                        body.xRot, body.yRot, body.zRot, tiltDeg * Mth.DEG_TO_RAD);
            }
            options = RenderPassOptions.worldThirdPerson(alpha, deckLeveling, swimAmount);
        }

        poseStack.pushPose();
        try {
            body.translateAndRotate(poseStack);
            RiggingBodyRenderer.INSTANCE.renderAnchored(
                    poseStack, bufferSource, packedLight, partialTick,
                    player, state, animState, visual, options,
                    visual.offsetX(), visual.offsetY(), visual.offsetZ(), visual.scale());
        } finally {
            poseStack.popPose();
        }
    }
}
