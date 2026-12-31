package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.content.block.CampaignCommandBuoyBlock;
import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignPhase;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 海域共鸣核心渲染器：星辉式悬空旋转多面棱晶（常驻可见）+ 按客户端配置绘制冲天光柱、72 格境界光柱与近距悬浮科目标签。
public final class CampaignCommandBuoyBlockEntityRenderer implements BlockEntityRenderer<CampaignCommandBuoyBlockEntity> {
    private static final double LABEL_MAX_DISTANCE_SQR = 56.0 * 56.0;
    private static final int IDLE_BEAM_HEIGHT = 36;
    private static final int ACTIVE_BEAM_HEIGHT = 128;
    private static final int BOUNDARY_BEAM_HEIGHT = 48;
    private static final int COOLDOWN_BEAM_HEIGHT = 6;

    private static final ResourceLocation TEX_IDLE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/campaign_command_buoy_idle.png");
    private static final ResourceLocation TEX_ACTIVE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/campaign_command_buoy_active.png");
    private static final ResourceLocation TEX_OMINOUS = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/campaign_command_buoy_active_ominous.png");
    private static final ResourceLocation TEX_COOLDOWN = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/campaign_command_buoy_cooldown.png");

    private final Font font;

    public CampaignCommandBuoyBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(CampaignCommandBuoyBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        float timeTicks = (float) (gameTime % 24000L) + partialTick;
        CampaignPhase effectivePhase = be.phase();
        if (effectivePhase == CampaignPhase.COOLDOWN && gameTime >= be.cooldownUntilGameTime()) {
            effectivePhase = CampaignPhase.IDLE;
        }
        boolean victoryHighlight = gameTime < be.lastVictoryHighlightUntil();
        BlockPos pos = be.getBlockPos();
        float phaseOffset = ((pos.getX() * 31 + pos.getZ() * 17) & 63) * 0.1F;

        // 0. 始终渲染星辉式悬空多面棱晶本体（不受光柱/标签开关影响）
        ResourceLocation crystalTex = switch (effectivePhase) {
            case ACTIVE -> TEX_ACTIVE;
            case ACTIVE_OMINOUS, EXTRA_WAVE_OFFERED -> TEX_OMINOUS;
            case COOLDOWN -> TEX_COOLDOWN;
            case IDLE -> TEX_IDLE;
        };
        FloatingCrystalRenderer.CrystalStyle style = buildStyle(effectivePhase, victoryHighlight, timeTicks, be.displayThemeColor());
        FloatingCrystalRenderer.renderFloatingCrystal(poseStack, buffer, crystalTex, timeTicks, phaseOffset, style);

        if (!ClientConfig.SHOW_TARGET_BEACON_VISUALS.get()) {
            return;
        }

        // 1. 中心垂直光柱（从晶心 y=0.5 处自然射出，避免与悬空水晶断层）
        if (effectivePhase == CampaignPhase.ACTIVE || effectivePhase == CampaignPhase.ACTIVE_OMINOUS) {
            boolean ominous = effectivePhase == CampaignPhase.ACTIVE_OMINOUS;
            int activeColor = ominous ? RenderPrimitives.pulseRgb(timeTicks, 0xD8, 0x4E, 0xFF, 0xFF, 0xC8, 0x45) : 0xFFFF3A4A;
            RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                    0.0, 0.5, 0.0, ACTIVE_BEAM_HEIGHT, activeColor, ominous ? 0.18F : 0.16F, ominous ? 0.25F : 0.22F);
            // 4 方位 72 格边界预警光柱（纯客户端渲染，零世界方块改写）。
            int boundaryColor = ominous ? 0xC0C850FF : 0xB0FF5566;
            int r = CampaignRewardMath.VISUAL_ARENA_RADIUS;
            for (int[] off : new int[][]{{r, 0}, {-r, 0}, {0, r}, {0, -r}}) {
                RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                        off[0], -2.0, off[1], BOUNDARY_BEAM_HEIGHT, boundaryColor, 0.10F, 0.15F);
            }
        } else if (effectivePhase == CampaignPhase.EXTRA_WAVE_OFFERED) {
            int pulseGold = RenderPrimitives.pulseRgb(timeTicks, 0xFF, 0xD8, 0x4A, 0xFF, 0x9C, 0x2A);
            RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                    0.0, 0.5, 0.0, IDLE_BEAM_HEIGHT + 16, pulseGold, 0.14F, 0.22F);
        } else if (effectivePhase == CampaignPhase.COOLDOWN) {
            RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                    0.0, 0.5, 0.0, victoryHighlight ? 28 : COOLDOWN_BEAM_HEIGHT,
                    victoryHighlight ? 0xFFFFD84A : 0xFF4A6680, 0.08F, 0.12F);
        } else {
            int color = victoryHighlight ? 0xFFFFD84A : (0xFF000000 | (be.displayThemeColor() & 0xFFFFFF));
            RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                    0.0, 0.5, 0.0, IDLE_BEAM_HEIGHT, color, 0.10F, 0.15F);
        }

        // 2. 近距面向相机两行悬浮科目/状态文字标签（<= 56 格可见，紧贴悬空晶尖上方）。
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 1.85, pos.getZ() + 0.5) > LABEL_MAX_DISTANCE_SQR) {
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
        } else if (effectivePhase == CampaignPhase.EXTRA_WAVE_OFFERED) {
            line2 = Component.translatable(be.remainingExtraWaveTicks(gameTime) > 0L
                    ? "label.piranport.campaign_buoy.pursue_ready" : "label.piranport.campaign_buoy.claim_ready");
            line2Color = 0xFFFFDF5A;
        } else if (victoryHighlight) {
            line2 = Component.translatable("label.piranport.campaign_buoy.claim_ready");
            line2Color = 0xFFFFDF5A;
        } else if (effectivePhase == CampaignPhase.COOLDOWN) {
            long remSec = Math.max(1L, (be.cooldownUntilGameTime() - gameTime + 19L) / 20L);
            line2 = Component.translatable("label.piranport.campaign_buoy.cooldown",
                    CampaignCommandBuoyBlock.formatMmSs(remSec));
            line2Color = 0xFF9AB4CC;
        } else {
            var player = mc.player;
            line2 = Component.translatable(player == null || CampaignCommandBuoyBlock.findCombatArchiveHand(player) == null
                    ? "label.piranport.campaign_buoy.idle_hint"
                    : player.getAbilities().instabuild ? "label.piranport.campaign_buoy.idle_ominous_free"
                    : "label.piranport.campaign_buoy.idle_ominous");
            line2Color = 0xFFDCEBF7;
        }

        int line1Color = 0xFF000000 | (be.displayThemeColor() & 0xFFFFFF);
        RenderPrimitives.renderTwoLineLabel(poseStack, buffer, font, mc, 1.85, line1, line1Color, line2, line2Color);
    }

    private static FloatingCrystalRenderer.CrystalStyle buildStyle(
            CampaignPhase phase, boolean victoryHighlight, float timeTicks, int themeRgb) {
        return switch (phase) {
            case ACTIVE -> new FloatingCrystalRenderer.CrystalStyle(
                    0.54F, 0.22F, 0.24F, 0.095F, 2.15F, 0.43F, 1, 2, 0.45F,
                    0xD0FFFFFF, 0xFFFFD8D0, 0xFFFF5A64);
            case ACTIVE_OMINOUS -> {
                int pulse = RenderPrimitives.pulseRgb(timeTicks, 0xD8, 0x4E, 0xFF, 0xFF, 0xC8, 0x45);
                yield new FloatingCrystalRenderer.CrystalStyle(
                        0.56F, 0.23F, 0.25F, 0.105F, 2.75F, 0.45F, 1, 2, 0.47F,
                        0xD4FFFFFF, 0xFFFFF0B8, pulse);
            }
            case COOLDOWN -> new FloatingCrystalRenderer.CrystalStyle(
                    0.50F, 0.20F, 0.22F, 0.055F, 0.55F, 0.39F, 1, 2, 0.41F,
                    0xC8FFFFFF, victoryHighlight ? 0xFFFFE88A : 0xFF9AC0D4,
                    victoryHighlight ? 0xFFFFD84A : 0xFF6B92A8);
            case EXTRA_WAVE_OFFERED -> {
                int goldPulse = RenderPrimitives.pulseRgb(timeTicks, 0xFF, 0xDF, 0x5A, 0xFF, 0x9E, 0x2B);
                yield new FloatingCrystalRenderer.CrystalStyle(
                        0.58F, 0.24F, 0.26F, 0.115F, 2.55F, 0.46F, 1, 2, 0.48F,
                        0xD8FFFFFF, 0xFFFFF4B8, goldPulse);
            }
            case IDLE -> {
                int ring = victoryHighlight ? 0xFFFFD84A : (0xFF000000 | (themeRgb & 0xFFFFFF));
                yield new FloatingCrystalRenderer.CrystalStyle(
                        0.54F, 0.22F, 0.24F, 0.085F, 0.95F, 0.42F, 1, 2, 0.44F,
                        0xD0FFFFFF, victoryHighlight ? 0xFFFFF0A8 : 0xFFDCF8FF, ring);
            }
        };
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
        return RenderPrimitives.isWithinHorizontalRange(blockEntity.getBlockPos(), cameraPos, getViewDistance());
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
