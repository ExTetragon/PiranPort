package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.content.block.CampaignCommandBuoyBlock;
import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignPhase;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

// 海上指挥浮标光柱与面向相机悬浮标签渲染器：待命渲染主题色光柱+科目状态字，开战渲染 128 格主柱与 4 方位 72 格境界光柱。
public final class CampaignCommandBuoyBlockEntityRenderer implements BlockEntityRenderer<CampaignCommandBuoyBlockEntity> {
    private static final double LABEL_MAX_DISTANCE_SQR = 56.0 * 56.0;
    private static final int IDLE_BEAM_HEIGHT = 36;
    private static final int ACTIVE_BEAM_HEIGHT = 128;
    private static final int BOUNDARY_BEAM_HEIGHT = 48;
    private static final int COOLDOWN_BEAM_HEIGHT = 6;
    private static final int LABEL_BG_COLOR = 0xB0081628;

    private final Font font;

    public CampaignCommandBuoyBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(CampaignCommandBuoyBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!ClientConfig.SHOW_TARGET_BEACON_VISUALS.get()) {
            return;
        }
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        CampaignPhase effectivePhase = be.phase();
        if (effectivePhase == CampaignPhase.COOLDOWN && gameTime >= be.cooldownUntilGameTime()) {
            effectivePhase = CampaignPhase.IDLE;
        }
        boolean victoryHighlight = gameTime < be.lastVictoryHighlightUntil();

        // 1. 中心垂直光柱
        if (effectivePhase == CampaignPhase.ACTIVE || effectivePhase == CampaignPhase.ACTIVE_OMINOUS) {
            int activeColor = effectivePhase == CampaignPhase.ACTIVE_OMINOUS
                    ? pulseOminousColor(gameTime + partialTick)
                    : 0xFFFF3A4A;
            float inner = effectivePhase == CampaignPhase.ACTIVE_OMINOUS ? 0.20F : 0.18F;
            float outer = effectivePhase == CampaignPhase.ACTIVE_OMINOUS ? 0.28F : 0.25F;
            BeaconRenderer.renderBeaconBeam(
                    poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                    1.0F, gameTime, 1, ACTIVE_BEAM_HEIGHT, activeColor, inner, outer);

            // 4 方位 72 格边界预警光柱（纯客户端渲染，零世界方块改写）。
            int boundaryColor = effectivePhase == CampaignPhase.ACTIVE_OMINOUS ? 0xC0C850FF : 0xB0FF5566;
            int r = CampaignRewardMath.VISUAL_ARENA_RADIUS;
            int[][] offsets = {{r, 0}, {-r, 0}, {0, r}, {0, -r}};
            for (int[] off : offsets) {
                poseStack.pushPose();
                poseStack.translate(off[0], -1.0, off[1]);
                BeaconRenderer.renderBeaconBeam(
                        poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                        1.0F, gameTime, 0, BOUNDARY_BEAM_HEIGHT, boundaryColor, 0.10F, 0.15F);
                poseStack.popPose();
            }
        } else if (effectivePhase == CampaignPhase.COOLDOWN) {
            int color = victoryHighlight ? 0xFFFFD84A : 0xFF4A6680;
            int height = victoryHighlight ? 28 : COOLDOWN_BEAM_HEIGHT;
            BeaconRenderer.renderBeaconBeam(
                    poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                    1.0F, gameTime, 1, height, color, 0.09F, 0.13F);
        } else {
            int color = victoryHighlight ? 0xFFFFD84A : (0xFF000000 | (be.displayThemeColor() & 0xFFFFFF));
            BeaconRenderer.renderBeaconBeam(
                    poseStack, buffer, BeaconRenderer.BEAM_LOCATION, partialTick,
                    1.0F, gameTime, 1, IDLE_BEAM_HEIGHT, color, 0.12F, 0.17F);
        }

        // 2. 近距面向相机两行悬浮科目/状态文字标签（<= 56 格可见，无需玩家死记光柱颜色）。
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        BlockPos pos = be.getBlockPos();
        if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 2.6, pos.getZ() + 0.5) > LABEL_MAX_DISTANCE_SQR) {
            return;
        }

        Component line1 = Component.translatable("label.piranport.campaign_buoy.subject",
                Component.translatable(be.displayTitleKey()));
        Component line2;
        int line2Color;
        if (effectivePhase == CampaignPhase.ACTIVE_OMINOUS) {
            line2 = Component.translatable("label.piranport.campaign_buoy.active_ominous");
            line2Color = 0xFFE680FF;
        } else if (effectivePhase == CampaignPhase.ACTIVE) {
            line2 = Component.translatable("label.piranport.campaign_buoy.active");
            line2Color = 0xFFFF7A7A;
        } else if (victoryHighlight) {
            line2 = Component.translatable("label.piranport.campaign_buoy.claim_ready");
            line2Color = 0xFFFFDF5A;
        } else if (effectivePhase == CampaignPhase.COOLDOWN) {
            long remSec = Math.max(1L, (be.cooldownUntilGameTime() - gameTime + 19L) / 20L);
            line2 = Component.translatable("label.piranport.campaign_buoy.cooldown",
                    CampaignCommandBuoyBlock.formatMmSs(remSec));
            line2Color = 0xFF9AB4CC;
        } else {
            line2 = Component.translatable("label.piranport.campaign_buoy.idle_hint");
            line2Color = 0xFFDCEBF7;
        }

        int line1Color = 0xFF000000 | (be.displayThemeColor() & 0xFFFFFF);
        renderFloatingLabel(poseStack, buffer, mc, line1, line1Color, line2, line2Color);
    }

    private void renderFloatingLabel(PoseStack poseStack, MultiBufferSource buffer, Minecraft mc,
                                     Component line1, int color1, Component line2, int color2) {
        poseStack.pushPose();
        poseStack.translate(0.5, 2.65, 0.5);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        float scale = 0.028F;
        poseStack.scale(scale, -scale, scale);

        Matrix4f mat = poseStack.last().pose();
        float w1 = -font.width(line1) * 0.5F;
        float w2 = -font.width(line2) * 0.5F;
        font.drawInBatch(line1, w1, -11.0F, color1, false, mat, buffer,
                Font.DisplayMode.NORMAL, LABEL_BG_COLOR, LightTexture.FULL_BRIGHT);
        font.drawInBatch(line2, w2, 1.0F, color2, false, mat, buffer,
                Font.DisplayMode.NORMAL, LABEL_BG_COLOR, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static int pulseOminousColor(float ticks) {
        float t = 0.5F + 0.5F * Mth.sin(ticks * 0.14F);
        int r = (int) Mth.lerp(t, 0xD8, 0xFF);
        int g = (int) Mth.lerp(t, 0x4E, 0xC8);
        int b = (int) Mth.lerp(t, 0xFF, 0x45);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean shouldRenderOffScreen(CampaignCommandBuoyBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(CampaignCommandBuoyBlockEntity blockEntity, Vec3 cameraPos) {
        return Vec3.atCenterOf(blockEntity.getBlockPos()).multiply(1.0, 0.0, 1.0)
                .closerThan(cameraPos.multiply(1.0, 0.0, 1.0), getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(CampaignCommandBuoyBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        int pad = blockEntity.phase().isActive() ? (CampaignRewardMath.VISUAL_ARENA_RADIUS + 2) : 4;
        return new AABB(
                pos.getX() - pad, pos.getY() - 2, pos.getZ() - pad,
                pos.getX() + 1 + pad, pos.getY() + ACTIVE_BEAM_HEIGHT + 2, pos.getZ() + 1 + pad);
    }
}
