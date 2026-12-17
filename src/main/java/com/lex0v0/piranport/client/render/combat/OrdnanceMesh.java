package com.lex0v0.piranport.client.render.combat;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.geo.SimpleGeoAnimatable;
import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

/** Shared +Z projectile meshes. All movement is local to the current pose stack. */
public enum OrdnanceMesh {
    HE("high_explosive_shell"),
    AP("armor_piercing_shell"),
    AA("anti_aircraft_shell"),
    DEPTH_CHARGE("depth_charge"),
    STRAIGHT("straight_running_torpedo"),
    GUIDED("guided_torpedo"),
    ANTI_SHIP("anti_ship_missile"),
    ANTI_AIR("anti_aircraft_missile"),
    BOMB("aerial_bomb");

    static final float AIR_DROP_SCALE = 0.64F;
    private static final ResourceLocation FRIENDLY = ProjectileModelSupport.combatTex("ordnance.png");
    private static final ResourceLocation ABYSSAL = ProjectileModelSupport.combatTex("ordnance_abyssal.png");
    private static final SimpleGeoModel.OriginRenderer<SimpleGeoAnimatable> RENDERER =
            new SimpleGeoModel.OriginRenderer<>(new SimpleGeoModel<>());

    // Check the two atlases once per reload. Resolve geometry from the current GeckoLib cache.
    private static boolean friendlyReady;
    private static boolean abyssalReady;
    public static final ResourceManagerReloadListener RELOAD = resources -> {
        friendlyReady = resources.getResource(FRIENDLY).isPresent();
        abyssalReady = resources.getResource(ABYSSAL).isPresent();
    };

    private final ResourceLocation geometry;

    OrdnanceMesh(String name) {
        geometry = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/combat/" + name + ".geo.json");
    }

    static OrdnanceMesh shell(ShellType type) {
        return switch (type) {
            case HE -> HE;
            case AP -> AP;
            case AA -> AA;
        };
    }

    private @Nullable BakedGeoModel resolve(boolean hostile) {
        if (!(hostile ? abyssalReady : friendlyReady)) return null;
        var mesh = GeckoLibCache.getBakedModels().get(geometry);
        return mesh == null || mesh.topLevelBones().isEmpty() ? null : mesh;
    }

    ResourceLocation texture(boolean hostile, ResourceLocation fallback) {
        if (resolve(hostile) == null) return fallback;
        return hostile ? ABYSSAL : FRIENDLY;
    }

    boolean draw(boolean hostile, PoseStack pose, MultiBufferSource buffers, int light, float spinDegrees) {
        var mesh = resolve(hostile);
        if (mesh == null) return false;
        VertexConsumer vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(hostile ? ABYSSAL : FRIENDLY));
        for (GeoBone bone : mesh.topLevelBones()) drawBone(bone, pose, vertices, light, spinDegrees);
        return true;
    }

    private static void drawBone(GeoBone bone, PoseStack pose, VertexConsumer vertices, int light, float spinDegrees) {
        pose.pushPose();
        try {
            RenderUtil.prepMatrixForBone(pose, bone);
            if (spinDegrees != 0) {
                float degrees = switch (bone.getName()) {
                    case "propeller_front" -> spinDegrees;
                    case "propeller_rear" -> -spinDegrees;
                    default -> 0;
                };
                if (degrees != 0) {
                    RenderUtil.translateToPivotPoint(pose, bone);
                    pose.mulPose(Axis.ZP.rotationDegrees(degrees));
                    RenderUtil.translateAwayFromPivotPoint(pose, bone);
                }
            }
            RENDERER.renderCubesOfBone(pose, bone, vertices, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            for (GeoBone child : bone.getChildBones()) drawBone(child, pose, vertices, light, spinDegrees);
        } finally {
            pose.popPose();
        }
    }
}
