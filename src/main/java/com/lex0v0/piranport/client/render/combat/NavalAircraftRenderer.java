package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 舰载机程序化几何渲染器（零 GeckoLib）：区分玩家四型机与深海机配色/翼型，并按战斗血量分段绘 1–3 架 V 字编队视觉僚机。
public final class NavalAircraftRenderer extends EntityRenderer<NavalAircraftEntity> {
    public NavalAircraftRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    @Override
    public void render(NavalAircraftEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        float yaw = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float roll = entity.getBankRoll(partialTick);
        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));

        int wingmen = Math.clamp(entity.visualWingmenCount(), 1, 3);
        AircraftRole role = entity.role();
        boolean hostile = entity.isHostile();
        RiggingAssetRegistry.AircraftVisualDef visual =
                RiggingAssetRegistry.INSTANCE.resolveAircraft(entity.equipmentId(), role, hostile);

        ResourceLocation tex = AircraftMeshSupport.resolveLiveTexture(role, hostile);
        boolean textured = !RenderPrimitives.WHITE_TEX.equals(tex);
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(tex));
        AircraftMeshSupport.drawSinglePlane(poseStack.last(), vc, visual, role, hostile, 1.0F, packedLight, textured, true);

        float ox = Math.abs(visual.wingmanOffsetX());
        float oy = visual.wingmanOffsetY();
        float oz = visual.wingmanOffsetZ();
        float ws = visual.wingmanScale();
        if (wingmen >= 2) {
            poseStack.pushPose();
            poseStack.translate(-ox, oy, oz);
            poseStack.scale(ws, ws, ws);
            AircraftMeshSupport.drawSinglePlane(poseStack.last(), vc, visual, role, hostile, 1.0F, packedLight, textured, true);
            poseStack.popPose();
        }
        if (wingmen >= 3) {
            poseStack.pushPose();
            poseStack.translate(ox, oy, oz);
            poseStack.scale(ws, ws, ws);
            AircraftMeshSupport.drawSinglePlane(poseStack.last(), vc, visual, role, hostile, 1.0F, packedLight, textured, true);
            poseStack.popPose();
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalAircraftEntity entity) {
        return AircraftMeshSupport.resolveLiveTexture(entity.role(), entity.isHostile());
    }
}
