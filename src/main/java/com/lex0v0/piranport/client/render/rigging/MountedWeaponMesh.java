package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

/** Shared equipment meshes. Apply per-instance state to the pose stack, never to a cached bone. */
public final class MountedWeaponMesh extends SimpleGeoModel.OriginRenderer<RiggingGeoAnimatable> {
    static final MountedWeaponMesh INSTANCE = new MountedWeaponMesh();
    static final ResourceLocation DECK = id("rigging/weapon/deck_plane");
    static final ResourceLocation TUBE = id("rigging/weapon/flush_cover");
    private static final ResourceLocation EQUIPMENT_ATLAS = id("textures/rigging/weapon/c01.png");
    private static final ResourceLocation PARTS = id("textures/rigging/weapon_parts.png");
    private static final ResourceLocation DECK_MATERIAL = id("textures/rigging/carrier_u.png");
    private static final Map<ResourceLocation, ResourceLocation> MATERIALS = Map.of(
            DECK, DECK_MATERIAL, TUBE, DECK_MATERIAL,
            id("rigging/weapon/main_gun_triple"), id("textures/rigging/weapon/main_gun_triple.png"),
            id("rigging/weapon/main_gun_twin"), id("textures/rigging/weapon/main_gun_twin.png"),
            id("rigging/weapon/torpedo_launcher_default"), id("textures/rigging/weapon/torpedo_launcher_default.png"));

    private MountedWeaponMesh() {
        super(new SimpleGeoModel<>());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private static ResourceLocation geometry(ResourceLocation model) {
        return model.withPath("geo/" + model.getPath() + ".geo.json");
    }

    private static ResourceLocation material(ResourceLocation model) {
        if (!PiranPort.MODID.equals(model.getNamespace())) {
            return model.withPath("textures/" + model.getPath() + ".png");
        }
        if (model.getPath().startsWith("rigging/weapon/equipment/")) return EQUIPMENT_ATLAS;
        return MATERIALS.getOrDefault(model, PARTS);
    }

    static boolean available(ResourceLocation model) {
        return model.getPath().startsWith("rigging/weapon/")
                && GeckoLibCache.getBakedModels().containsKey(geometry(model))
                && Minecraft.getInstance().getResourceManager().getResource(material(model)).isPresent();
    }

    boolean draw(ResourceLocation model, PoseStack pose, MultiBufferSource buffers, float scale,
                 float alpha, int light, int overlay, int indicator) {
        if (!model.getPath().startsWith("rigging/weapon/")) return false;
        var mesh = GeckoLibCache.getBakedModels().get(geometry(model));
        if (mesh == null) return false;
        var texture = material(model);
        if (Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty()) return false;
        drawBaked(mesh, texture, pose, buffers, scale, alpha, light, overlay, indicator, false, 0);
        return true;
    }

    // The same airframe is used on the deck, by the flight leader and by both wingmen.
    public static @Nullable Airframe aircraft(ResourceLocation equipmentId, RiggingAssetRegistry.AircraftVisualDef visual) {
        ResourceLocation model = visual.model() != null ? visual.model()
                : RiggingAssetRegistry.INSTANCE.equipmentModel(equipmentId);
        if (model == null || !model.getPath().startsWith("rigging/weapon/")) return null;
        var baked = GeckoLibCache.getBakedModels().get(geometry(model));
        if (baked == null) return null;
        var texture = material(model);
        if (Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty()) return null;
        return new Airframe(baked, texture);
    }

    public record Airframe(BakedGeoModel mesh, ResourceLocation texture) {
        void onDeck(PoseStack pose, MultiBufferSource buffers, float scale, float alpha, int light,
                    int overlay, float spin) {
            INSTANCE.drawBaked(mesh, texture, pose, buffers, scale, alpha, light, overlay, -1, false, spin);
        }

        public void inFlight(PoseStack pose, MultiBufferSource buffers, float halfLength, int light, float spin) {
            // Flight points to +Z, whereas deck models face -Z and are centred on the landing gear.
            float scale = halfLength * 32.0F / 10.0F;
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.translate(0, -1.32F * scale / 16.0F, 0);
                INSTANCE.drawBaked(mesh, texture, pose, buffers, scale, 1, light, OverlayTexture.NO_OVERLAY,
                        -1, true, spin);
            } finally {
                pose.popPose();
            }
        }
    }

    public static float propellerAngle(float partialTick) {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : ((level.getGameTime() & 3L) + partialTick) * (Mth.TWO_PI / 4.0F);
    }

    private void drawBaked(BakedGeoModel mesh, ResourceLocation texture, PoseStack pose, MultiBufferSource buffers,
                           float scale, float alpha, int light, int overlay, int indicator, boolean flying, float spin) {
        RenderType type = alpha < .99F ? RenderType.entityTranslucent(texture) : RenderType.entityCutoutNoCull(texture);
        VertexConsumer consumer = buffers.getBuffer(type);
        int colour = Math.clamp(Math.round(alpha * 255), 0, 255) << 24 | 0xFFFFFF;
        pose.pushPose();
        try {
            pose.scale(scale, scale, scale);
            for (GeoBone bone : mesh.topLevelBones()) {
                drawBone(bone, pose, consumer, light, overlay, colour, indicator, flying, spin);
            }
        } finally {
            pose.popPose();
        }
    }

    private void drawBone(GeoBone bone, PoseStack pose, VertexConsumer consumer, int light,
                          int overlay, int colour, int indicator, boolean flying, float spin) {
        String name = bone.getName();
        if (flying && "landing_gear".equals(name)) return;
        pose.pushPose();
        try {
            RenderUtil.prepMatrixForBone(pose, bone);
            if (spin != 0 && name.startsWith("propeller_")) {
                RenderUtil.translateToPivotPoint(pose, bone);
                pose.mulPose(Axis.ZP.rotation(name.endsWith("_1") ? -spin : spin));
                RenderUtil.translateAwayFromPivotPoint(pose, bone);
            }
            int tint = "indicator".equals(name) ? (colour & 0xFF000000) | (indicator & 0xFFFFFF) : colour;
            renderCubesOfBone(pose, bone, consumer, light, overlay, tint);
            for (GeoBone child : bone.getChildBones()) {
                drawBone(child, pose, consumer, light, overlay, colour, indicator, flying, spin);
            }
        } finally {
            pose.popPose();
        }
    }
}
