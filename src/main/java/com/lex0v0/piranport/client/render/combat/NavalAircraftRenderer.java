package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.rigging.MountedWeaponMesh;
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

// 友方编队共用甲板机体，深海和缺件回退保留原阵营外观。编队数量与位置沿用战斗状态。
public final class NavalAircraftRenderer extends EntityRenderer<NavalAircraftEntity> {
    public NavalAircraftRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45F;
    }

    @Override
    public void render(NavalAircraftEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        try {
            float yaw = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
            float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
            poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees(entity.getBankRoll(partialTick)));

            int count = Math.clamp(entity.visualWingmenCount(), 1, 3);
            AircraftRole role = entity.role();
            boolean hostile = entity.isHostile();
            ResourceLocation id = entity.equipmentId();
            var visual = RiggingAssetRegistry.INSTANCE.resolveAircraft(id, role, hostile);
            var aircraft = hostile ? null : MountedWeaponMesh.aircraft(id, visual);
            float spin = MountedWeaponMesh.propellerAngle(partialTick);
            ResourceLocation tex = aircraft == null ? AircraftMeshSupport.resolveLiveTexture(role, hostile) : aircraft.texture();
            boolean textured = !RenderPrimitives.WHITE_TEX.equals(tex);
            VertexConsumer fallback = aircraft == null ? buffer.getBuffer(RenderType.entityCutoutNoCull(tex)) : null;
            for (int i = 0; i < count; i++) {
                poseStack.pushPose();
                try {
                    if (i > 0) {
                        float dx = Math.abs(visual.wingmanOffsetX());
                        poseStack.translate(i == 1 ? -dx : dx, visual.wingmanOffsetY(), visual.wingmanOffsetZ());
                        float scale = visual.wingmanScale();
                        poseStack.scale(scale, scale, scale);
                    }
                    if (aircraft != null) {
                        aircraft.inFlight(poseStack, buffer, visual.bodyLength(), packedLight, spin);
                    } else {
                        AircraftMeshSupport.drawSinglePlane(poseStack.last(), fallback, visual, role,
                                hostile, 1.0F, packedLight, textured, true);
                    }
                } finally {
                    poseStack.popPose();
                }
            }
        } finally {
            poseStack.popPose();
        }
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(NavalAircraftEntity entity) {
        if (!entity.isHostile()) {
            ResourceLocation id = entity.equipmentId();
            var visual = RiggingAssetRegistry.INSTANCE.resolveAircraft(id, entity.role(), false);
            var aircraft = MountedWeaponMesh.aircraft(id, visual);
            if (aircraft != null) return aircraft.texture();
        }
        return AircraftMeshSupport.resolveLiveTexture(entity.role(), entity.isHostile());
    }
}
