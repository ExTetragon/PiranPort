package com.lex0v0.piranport.client.render.rigging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

// 校验 RiggingBodyRenderer 在跨舰换核切换 geoModel / animation 时重建动画实例，消除过渡残留；仅换贴图时保持复用。
final class RiggingBodyRendererTest {
    private static final ResourceLocation SHIP_A = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "vittorio_veneto");
    private static final ResourceLocation GEO_A = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/rigging/ship_a.geo.json");
    private static final ResourceLocation GEO_B = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/rigging/ship_b.geo.json");
    private static final ResourceLocation ANIM_A = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/rigging/ship_a.animation.json");
    private static final ResourceLocation ANIM_B = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/rigging/ship_b.animation.json");
    private static final ResourceLocation TEX_A = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/rigging/ship_a.png");
    private static final ResourceLocation TEX_B = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/rigging/ship_b.png");

    @Test
    void resolveAnimatableRebuildsWhenGeoOrAnimationChangesAndReusesWhenOnlyTextureChanges() {
        RiggingBodyRenderer renderer = new RiggingBodyRenderer();
        Object playerKey = new Object();
        RiggingRenderState worldState = new RiggingRenderState(
                true, SHIP_A, ShipType.BATTLESHIP, ShipSize.LARGE, List.of(), false, CruiseGear.IDLE, false);

        var visualA = visual(GEO_A, ANIM_A, TEX_A);
        var visualSameGeoNewTex = visual(GEO_A, ANIM_A, TEX_B);
        var visualNewGeo = visual(GEO_B, ANIM_A, TEX_A);
        var visualNewAnim = visual(GEO_B, ANIM_B, TEX_A);

        RiggingGeoAnimatable first = renderer.resolveAnimatable(playerKey, worldState, visualA);
        RiggingGeoAnimatable reused = renderer.resolveAnimatable(playerKey, worldState, visualSameGeoNewTex);
        assertSame(first, reused);
        assertSame(visualSameGeoNewTex, reused.visual());

        RiggingGeoAnimatable rebuiltOnGeo = renderer.resolveAnimatable(playerKey, worldState, visualNewGeo);
        assertNotSame(first, rebuiltOnGeo);
        assertSame(visualNewGeo, rebuiltOnGeo.visual());

        RiggingGeoAnimatable rebuiltOnAnim = renderer.resolveAnimatable(playerKey, worldState, visualNewAnim);
        assertNotSame(rebuiltOnGeo, rebuiltOnAnim);
        assertSame(visualNewAnim, rebuiltOnAnim.visual());
    }

    @Test
    void resourceReloadRebuildsWorldAndPreviewEvenWithTheSameIds() {
        var renderer = new RiggingBodyRenderer();
        Object player = new Object();
        var world = new RiggingRenderState(
                true, SHIP_A, ShipType.BATTLESHIP, ShipSize.LARGE, List.of(), false, CruiseGear.IDLE, false);
        var preview = new RiggingRenderState(
                true, SHIP_A, ShipType.BATTLESHIP, ShipSize.LARGE, List.of(), false, CruiseGear.IDLE, true);
        var visual = visual(GEO_A, ANIM_A, TEX_A);
        var models = Map.of(GEO_A, new Object());
        var animations = Map.of(ANIM_A, new Object());
        renderer.refreshBakedResources(models, animations);
        var worldBefore = renderer.resolveAnimatable(player, world, visual);
        var previewBefore = renderer.resolveAnimatable(player, preview, visual);
        assertNotSame(worldBefore, previewBefore);
        renderer.refreshBakedResources(models, animations);
        assertSame(worldBefore, renderer.resolveAnimatable(player, world, visual));
        assertSame(previewBefore, renderer.resolveAnimatable(player, preview, visual));

        renderer.refreshBakedResources(models, new java.util.HashMap<>(animations));
        assertNotSame(worldBefore, renderer.resolveAnimatable(player, world, visual));
        assertNotSame(previewBefore, renderer.resolveAnimatable(player, preview, visual));
    }

    @Test
    void wallProbeMatchesTheBakedLeftWingAfterBodyAndVisualYaw() {
        for (float bodyYaw : new float[] {0, 90, 180, -90}) {
            for (float visualYaw : new float[] {0, 30, -45}) {
                var expected = new org.joml.Matrix3f().rotationY((float) Math.toRadians(180 - bodyYaw))
                        .scale(-1, -1, 1).scale(1, -1, 1).rotateY((float) Math.toRadians(visualYaw))
                        .transform(new org.joml.Vector3f(-1, 0, 0));
                var probe = RiggingFirstPersonRenderer.leftProbeDirection(bodyYaw, visualYaw);
                assertEquals(expected.x, probe.x, 2e-4);
                assertEquals(expected.y, probe.y, 2e-4);
                assertEquals(expected.z, probe.z, 2e-4);

                var expectedFwd = new org.joml.Matrix3f().rotationY((float) Math.toRadians(180 - bodyYaw))
                        .scale(-1, -1, 1).scale(1, -1, 1).rotateY((float) Math.toRadians(visualYaw))
                        .transform(new org.joml.Vector3f(0, 0, -1));
                var fwd = RiggingFirstPersonRenderer.forwardProbeDirection(bodyYaw, visualYaw);
                assertEquals(expectedFwd.x, fwd.x, 2e-4);
                assertEquals(expectedFwd.y, fwd.y, 2e-4);
                assertEquals(expectedFwd.z, fwd.z, 2e-4);
            }
        }
    }

    private static RiggingAssetRegistry.HullVisualDef visual(ResourceLocation geo, ResourceLocation anim, ResourceLocation tex) {
        return new RiggingAssetRegistry.HullVisualDef(
                geo, anim, tex, 1.0F, 0.0F, 0.0F, 0.36F, 0.24F,
                Map.of(0, "weapon_0"),
                RiggingAssetRegistry.FirstPersonVisualDef.defaultForSize(ShipSize.LARGE));
    }
}
