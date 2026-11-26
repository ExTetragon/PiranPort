package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix3f;
import software.bernie.geckolib.cache.GeckoLibCache;

// 玩家第三人称及 GUI 预览共用舰装渲染层：挂接在 PlayerModel.body 后背，不替换原版玩家身体与皮肤。
public final class PlayerRiggingRenderLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float BACK_Y_OFFSET = 0.36F;
    private static final float BACK_Z_OFFSET = 0.24F;
    private static final float BREATH_AMPLITUDE = 0.016F;
    private static final float INVISIBLE_TEAMMATE_ALPHA = 0.15F;

    private final RiggingGeoRenderer worldRenderer = new RiggingGeoRenderer();
    private final RiggingGeoRenderer previewRenderer = new RiggingGeoRenderer();
    private final Map<AbstractClientPlayer, RiggingGeoAnimatable> worldAnimatables = new WeakHashMap<>();
    private final Map<ResourceLocation, RiggingGeoAnimatable> previewAnimatables = new ConcurrentHashMap<>();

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
            if (isSelf && !ClientConfig.RENDER_SELF_RIGGING.get()) return;
            if (!isSelf && !ClientConfig.RENDER_OTHER_PLAYERS_RIGGING.get()) return;
            state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
            if (!state.visible()) return;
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

        RiggingGeoAnimatable animatable = resolveAnimatable(player, state, visual);
        RiggingAnimationState animState = state.guiPreview()
                ? RiggingAnimationState.EMPTY
                : RiggingAnimationManager.getOrEmpty(player.getId());
        RiggingGeoRenderer activeRenderer = state.guiPreview() ? previewRenderer : worldRenderer;

        float tiltDeg = state.guiPreview() ? 0.0F : animState.lerpTiltDeg(partialTick);
        if (Math.abs(tiltDeg) <= 0.01F) tiltDeg = 0.0F;
        float swimAmount = state.guiPreview() || player.isFallFlying() ? 0.0F : player.getSwimAmount(partialTick);
        var body = getParentModel().body;
        Matrix3f deckLeveling = null;
        if (swimAmount > 0.0F) {
            // 与 PlayerRenderer.setupRotations 的游泳分支使用相同的流体判定与角度。
            float targetDeg = player.isInWater() || player.isInFluidType((type, height) -> player.canSwimInFluidType(type))
                    ? -90.0F - player.getXRot()
                    : -90.0F;
            float swimPitch = Mth.lerp(swimAmount, 0.0F, targetDeg) * Mth.DEG_TO_RAD;
            deckLeveling = RiggingDeckPose.levelingRotation(poseStack.last().pose(), swimPitch, swimAmount,
                    body.xRot, body.yRot, body.zRot, tiltDeg * Mth.DEG_TO_RAD);
        }

        poseStack.pushPose();
        try {
            body.translateAndRotate(poseStack);
            // 统一外层施加轻微待机呼吸漂浮，避免与 GeckoLib 动画或武器挂点偏移叠加失调。
            float phase = (Util.getMillis() % 3200L) / 3200.0F * Mth.TWO_PI;
            float breathY = -Mth.sin(phase) * BREATH_AMPLITUDE;
            poseStack.translate(0.0F, BACK_Y_OFFSET + breathY, BACK_Z_OFFSET);
            if (tiltDeg != 0.0F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(tiltDeg));
            }
            // 从 PlayerModel (+Y 向下, -Z 朝前) 翻转到 GeckoLib (+Y 向上, -Z 朝前)。
            poseStack.scale(1.0F, -1.0F, 1.0F);
            if (Math.abs(visual.yawOffset()) > 0.01F) {
                poseStack.mulPose(Axis.YP.rotationDegrees(visual.yawOffset()));
            }
            float scale = visual.scale();
            poseStack.scale(scale, scale, scale);

            activeRenderer.renderRigging(poseStack, animatable, bufferSource, packedLight, OverlayTexture.NO_OVERLAY,
                    partialTick, state, animState, visual, alpha, deckLeveling, swimAmount);
        } finally {
            poseStack.popPose();
        }
    }

    private RiggingGeoAnimatable resolveAnimatable(AbstractClientPlayer player,
                                                   RiggingRenderState state,
                                                   RiggingAssetRegistry.HullVisualDef visual) {
        if (state.guiPreview()) {
            ResourceLocation key = state.shipId() != null ? state.shipId() : visual.geoModel();
            RiggingGeoAnimatable anim = previewAnimatables.computeIfAbsent(key, ignored -> new RiggingGeoAnimatable(visual));
            anim.updateVisual(visual);
            return anim;
        }
        RiggingGeoAnimatable anim = worldAnimatables.computeIfAbsent(player, ignored -> new RiggingGeoAnimatable(visual));
        anim.updateVisual(visual);
        return anim;
    }
}
