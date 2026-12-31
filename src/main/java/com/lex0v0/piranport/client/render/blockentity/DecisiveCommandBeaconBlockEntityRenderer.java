package com.lex0v0.piranport.client.render.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.content.block.DecisiveCommandBeaconBlock;
import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.decisive.DecisiveBeaconState;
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

// 深渊共鸣核心渲染器：宏伟双星环悬空主棱晶（常驻可见）+ 按客户端配置绘制冲天光柱与近距悬浮标签。
public final class DecisiveCommandBeaconBlockEntityRenderer implements BlockEntityRenderer<DecisiveCommandBeaconBlockEntity> {
    private static final double LABEL_MAX_DISTANCE_SQR = 64.0 * 64.0;
    private static final int IDLE_BEAM_HEIGHT = 64;
    private static final int ACTIVE_BEAM_HEIGHT = 128;

    private static final ResourceLocation TEX_IDLE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/decisive_command_beacon_idle.png");
    private static final ResourceLocation TEX_ACTIVE = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/decisive_command_beacon_active.png");
    private static final ResourceLocation TEX_REMATCH = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/decisive_command_beacon_active_rematch.png");
    private static final ResourceLocation TEX_CONQUERED = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "textures/block/decisive_command_beacon_conquered.png");

    private final Font font;

    public DecisiveCommandBeaconBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(DecisiveCommandBeaconBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        float timeTicks = (float) (gameTime % 24000L) + partialTick;
        DecisiveBeaconState st = be.beaconState();
        boolean victoryHighlight = gameTime < be.lastVictoryHighlightUntil();
        BlockPos pos = be.getBlockPos();
        float phaseOffset = ((pos.getX() * 29 + pos.getZ() * 43) & 63) * 0.1F;

        // 0. 始终渲染星辉式双环深渊悬空主晶（不受光柱/标签开关影响）
        ResourceLocation crystalTex = switch (st) {
            case IDLE -> TEX_IDLE;
            case ACTIVE -> TEX_ACTIVE;
            case ACTIVE_REMATCH -> TEX_REMATCH;
            case CONQUERED -> TEX_CONQUERED;
        };
        FloatingCrystalRenderer.CrystalStyle style = buildStyle(st, victoryHighlight, timeTicks);
        FloatingCrystalRenderer.renderFloatingCrystal(poseStack, buffer, crystalTex, timeTicks, phaseOffset, style);

        if (!ClientConfig.SHOW_TARGET_BEACON_VISUALS.get()) {
            return;
        }

        int beamHeight = st.isActive() ? ACTIVE_BEAM_HEIGHT : IDLE_BEAM_HEIGHT;
        var variant = be.clientDisplayVariant();
        int beamColor = switch (st) {
            case IDLE -> variant == com.lex0v0.piranport.domain.decisive.DecisiveBossVariant.PACHINA
                    ? 0xFFB068FF : variant.beamColorArgb();
            case ACTIVE -> variant.beamColorArgb();
            case ACTIVE_REMATCH -> RenderPrimitives.pulseRgb(timeTicks, 0xD8, 0x4E, 0xFF, 0xFF, 0xD0, 0x48);
            case CONQUERED -> victoryHighlight ? 0xFFFFD84A : 0xFF42E6B5;
        };
        RenderPrimitives.renderBeaconBeam(poseStack, buffer, partialTick, gameTime,
                0.0, 0.5, 0.0, beamHeight, beamColor, st.isActive() ? 0.20F : 0.13F, st.isActive() ? 0.28F : 0.19F);

        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        if (camPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 2.05, pos.getZ() + 0.5) > LABEL_MAX_DISTANCE_SQR) {
            return;
        }
        Component line1 = Component.translatable("label.piranport.decisive_beacon.title")
                .append(Component.literal(" · "))
                .append(Component.translatable(variant.titleKey()));
        Component line2 = switch (st) {
            case IDLE -> Component.translatable("label.piranport.decisive_beacon.idle");
            case ACTIVE -> Component.translatable("label.piranport.decisive_beacon.active");
            case ACTIVE_REMATCH -> Component.translatable("label.piranport.decisive_beacon.rematch");
            case CONQUERED -> {
                var player = mc.player;
                yield Component.translatable(player == null || DecisiveCommandBeaconBlock.findCombatArchiveHand(player) == null
                        ? "label.piranport.decisive_beacon.conquered"
                        : player.getAbilities().instabuild ? "label.piranport.decisive_beacon.rematch_free"
                        : "label.piranport.decisive_beacon.rematch_ready");
            }
        };
        RenderPrimitives.renderTwoLineLabel(poseStack, buffer, font, mc, 2.05, line1, 0xFFFF9AD5, line2, beamColor);
    }

    private static FloatingCrystalRenderer.CrystalStyle buildStyle(
            DecisiveBeaconState st, boolean victoryHighlight, float timeTicks) {
        return switch (st) {
            case IDLE -> new FloatingCrystalRenderer.CrystalStyle(
                    0.68F, 0.28F, 0.30F, 0.105F, 0.90F, 0.55F, 2, 4, 0.56F,
                    0xD4FFFFFF, 0xFFEDD6FF, 0xFFB068FF);
            case ACTIVE -> new FloatingCrystalRenderer.CrystalStyle(
                    0.70F, 0.29F, 0.31F, 0.12F, 2.35F, 0.58F, 2, 4, 0.59F,
                    0xD8FFFFFF, 0xFFFFCED8, 0xFFFF2A55);
            case ACTIVE_REMATCH -> {
                int pulse = RenderPrimitives.pulseRgb(timeTicks, 0xD8, 0x4E, 0xFF, 0xFF, 0xD0, 0x48);
                yield new FloatingCrystalRenderer.CrystalStyle(
                        0.72F, 0.30F, 0.32F, 0.125F, 2.95F, 0.60F, 2, 4, 0.61F,
                        0xDCFFFFFF, 0xFFFFF2B8, pulse);
            }
            case CONQUERED -> new FloatingCrystalRenderer.CrystalStyle(
                    0.64F, 0.26F, 0.28F, 0.08F, 0.65F, 0.52F, 2, 4, 0.54F,
                    0xCCFFFFFF, victoryHighlight ? 0xFFFFEE96 : 0xFFC4FFEE,
                    victoryHighlight ? 0xFFFFD84A : 0xFF42E6B5);
        };
    }

    @Override
    public boolean shouldRenderOffScreen(DecisiveCommandBeaconBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(DecisiveCommandBeaconBlockEntity blockEntity, Vec3 cameraPos) {
        return RenderPrimitives.isWithinHorizontalRange(blockEntity.getBlockPos(), cameraPos, getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(DecisiveCommandBeaconBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        return new AABB(
                pos.getX() - 4, pos.getY() - 2, pos.getZ() - 4,
                pos.getX() + 5, pos.getY() + ACTIVE_BEAM_HEIGHT + 2, pos.getZ() + 5);
    }
}
