package com.lex0v0.piranport.rigging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.MuzzleResolver;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.client.render.rigging.RiggingAnimationState;
import com.lex0v0.piranport.client.render.rigging.RiggingAssetRegistry;
import com.lex0v0.piranport.client.render.rigging.RiggingPreviewContext;
import com.lex0v0.piranport.client.render.rigging.RiggingRenderState;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

// 模块 4 纯逻辑单元测试：覆盖三级挂点回退、炮口数学解算、动画状态机与 GUI 预览上下文隔离。
final class RiggingRenderArchitectureUnitTest {
    private static final ResourceLocation SHIP_BISMARCK = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "vittorio_veneto");
    private static final ResourceLocation GUN_ITALIAN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "italian_triple_381mm");
    private static final ResourceLocation GUN_US = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "us_triple_mk16_8in");

    @Test
    void mountLayoutSupportsThreeTierFallbackAndOverrides() {
        assertEquals(6, RiggingMountLayout.slotsFor(null, null, ShipSize.LARGE).size());
        assertEquals(5, RiggingMountLayout.slotsFor(null, null, ShipSize.MEDIUM).size());
        assertEquals(4, RiggingMountLayout.slotsFor(null, null, ShipSize.SMALL).size());

        RiggingMountSlot typeSlot = new RiggingMountSlot(0, "custom_type_0", 1.0, 1.5, -0.4, 0, 0, -90, 90, -20, 30, 0.7);
        RiggingMountSlot shipSlot = new RiggingMountSlot(0, "custom_ship_0", 1.2, 1.6, -0.5, 0, 0, -80, 80, -15, 25, 0.8);
        try {
            RiggingMountLayout.registerTypeOverride(ShipType.BATTLESHIP, List.of(typeSlot));
            assertEquals("custom_type_0", RiggingMountLayout.slotFor(SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, 0).orElseThrow().boneName());

            RiggingMountLayout.registerShipOverride(SHIP_BISMARCK, List.of(shipSlot));
            assertEquals("custom_ship_0", RiggingMountLayout.slotFor(SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, 0).orElseThrow().boneName());
        } finally {
            RiggingMountLayout.clearShipOverride(SHIP_BISMARCK);
            RiggingMountLayout.clearTypeOverride(ShipType.BATTLESHIP);
        }
        assertEquals("weapon_0", RiggingMountLayout.slotFor(SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, 0).orElseThrow().boneName());
    }

    @Test
    void muzzleResolverComputesConsistentWorldPositionAndDirection() {
        RiggingMountSlot slot = RiggingMountLayout.slotFor(SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, 0).orElseThrow();
        // 玩家面朝正南（yaw=0 -> 前方 +Z，左侧 +X），平视（pitch=0），站立无潜行。
        MuzzleResolver.MuzzlePose pose = MuzzleResolver.resolveFromValues(
                new Vec3(10.0, 64.0, 20.0), 0.0F, false, new Vec3(0.0, 0.0, 1.0), slot);
        assertEquals(1.0, pose.aimDirection().length(), 1e-5);
        assertEquals(1.0, pose.aimDirection().z, 1e-5);
        assertEquals(10.0 + slot.offsetX(), pose.worldPos().x, 1e-4);
        assertEquals(64.0 + slot.offsetY(), pose.worldPos().y, 1e-4);
        assertEquals(20.0 + slot.offsetZ() + slot.barrelLength(), pose.worldPos().z, 1e-4);

        // 潜行时高度下降，且方向仍保持单位向量。
        MuzzleResolver.MuzzlePose crouching = MuzzleResolver.resolveFromValues(
                new Vec3(10.0, 64.0, 20.0), 0.0F, true, new Vec3(0.0, 0.0, 1.0), slot);
        assertTrue(crouching.worldPos().y < pose.worldPos().y);
        assertEquals(1.0, crouching.aimDirection().length(), 1e-5);
        assertTrue(pose.withinTraverseLimits());

        // 超出机械偏航限位（朝正后方 -Z 瞄准，相对偏航 180° > 110°）时，炮口应钳制到限位角并标记超限。
        MuzzleResolver.MuzzlePose clamped = MuzzleResolver.resolveFromValues(
                new Vec3(10.0, 64.0, 20.0), 0.0F, false, new Vec3(0.0, 0.0, -1.0), slot);
        assertFalse(clamped.withinTraverseLimits());
        assertEquals(1.0, clamped.aimDirection().length(), 1e-5);
        assertTrue(Math.abs(clamped.aimDirection().x) > 0.8);
    }

    @Test
    void assetRegistryInitializesCleanlyAndFallsBackOnMissingResources() {
        // 验证静态初始化顺序不触发 NPE/ExceptionInInitializerError，内置 visuals.json 重载不触发空 EnumMap 异常。
        RiggingAssetRegistry registry = RiggingAssetRegistry.INSTANCE;
        assertNotNull(registry.resolveHull(SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE));
        var italianModel = registry.resolveWeaponModel(GUN_ITALIAN);
        assertNotNull(italianModel);
        assertEquals("rigging/weapon/italian_triple_381mm", italianModel.id().getPath());

        // 若单型号特化模型烘焙缺失，应自动逐级回退至类别默认主炮模型而非直接消失。
        var fallbackGun = registry.resolveAvailableWeaponModel(GUN_ITALIAN,
                mrl -> mrl.id().getPath().equals("rigging/weapon/main_gun_default"));
        assertNotNull(fallbackGun);
        assertEquals("rigging/weapon/main_gun_default", fallbackGun.id().getPath());

        // 模拟解析真实 visuals.json（含空 types/ships 表），确保 loadCatalog 对空 EnumMap 安全。
        String sampleJson = "{\"hulls\":{\"sizes\":{\"MEDIUM\":{\"scale\":0.88}},\"types\":{},\"ships\":{}},\"weapons\":{\"categories\":{},\"models\":{}}}";
        Resource fakeRes = new Resource(null, () -> new ByteArrayInputStream(sampleJson.getBytes(StandardCharsets.UTF_8)));
        ResourceManager fakeManager = new ResourceManager() {
            @Override public java.util.Set<String> getNamespaces() { return java.util.Set.of(PiranPort.MODID); }
            @Override public List<Resource> getResourceStack(ResourceLocation loc) { return List.of(fakeRes); }
            @Override public java.util.Map<ResourceLocation, Resource> listResources(String path, java.util.function.Predicate<ResourceLocation> filter) { return java.util.Map.of(); }
            @Override public java.util.Map<ResourceLocation, List<Resource>> listResourceStacks(String path, java.util.function.Predicate<ResourceLocation> filter) { return java.util.Map.of(); }
            @Override public java.util.stream.Stream<net.minecraft.server.packs.PackResources> listPacks() { return java.util.stream.Stream.empty(); }
            @Override public Optional<Resource> getResource(ResourceLocation loc) { return Optional.of(fakeRes); }
        };
        var catalog = registry.loadCatalog(fakeManager);
        assertEquals(0.88F, catalog.shipSizes().get(ShipSize.MEDIUM).scale(), 1e-5F);
        assertTrue(catalog.shipTypes().isEmpty());
    }

    @Test
    void animationStateTracksAimClampRecoilSwapResetAndCruiseTilt() {
        RiggingAnimationState anim = new RiggingAnimationState();
        List<Optional<ResourceLocation>> weapons = List.of(
                Optional.of(GUN_ITALIAN), Optional.empty(), Optional.of(GUN_US),
                Optional.empty(), Optional.empty(), Optional.empty());
        RiggingRenderState fireSprint = new RiggingRenderState(
                true, SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, weapons, true, CruiseGear.SPRINT, false);

        for (int i = 0; i < 12; i++) {
            anim.tick(fireSprint, 170.0F, -80.0F);
        }
        // 大型船 0 号槽 yaw 限位 [-110, 110]，pitch 限位 [-35, 45]。
        assertEquals(110.0F, anim.lerpYawDeg(0, 1.0F), 0.01F);
        assertEquals(-35.0F, anim.lerpPitchDeg(0, 1.0F), 0.01F);
        assertEquals(9.0F, anim.lerpTiltDeg(1.0F), 0.01F);

        // 触发 0 号槽后坐力后立刻产生正向轴向退缩；热换装后必须立刻清零后坐与炮焰。
        anim.triggerRecoil(0);
        assertTrue(anim.recoilOffsetBlocks(0, 0.0F) > 0.10F);
        assertTrue(anim.muzzleFlashTicks(0) > 0);

        List<Optional<ResourceLocation>> swapped = List.of(
                Optional.of(GUN_US), Optional.empty(), Optional.of(GUN_US),
                Optional.empty(), Optional.empty(), Optional.empty());
        RiggingRenderState swappedState = new RiggingRenderState(
                true, SHIP_BISMARCK, ShipType.BATTLESHIP, ShipSize.LARGE, swapped, false, CruiseGear.IDLE, false);
        anim.tick(swappedState, 0.0F, 0.0F);
        assertEquals(0, anim.recoilTicks(0));
        assertEquals(0, anim.muzzleFlashTicks(0));
        assertEquals(0.0F, anim.recoilOffsetBlocks(0, 1.0F), 1e-5F);
    }

    @Test
    void previewContextIsolatesAndRestoresNestedState() {
        assertFalse(RiggingPreviewContext.isGuiPreviewActive());
        var ship = ShipDefinitions.byId(SHIP_BISMARCK);
        assertNotNull(ship);
        RiggingRenderState preview = RiggingRenderState.forShipyardPreview(ship);
        assertTrue(preview.visible());
        assertTrue(preview.guiPreview());

        RiggingPreviewContext.withPreview(preview, () -> {
            assertTrue(RiggingPreviewContext.isGuiPreviewActive());
            assertEquals(SHIP_BISMARCK, RiggingPreviewContext.current().shipId());
            RiggingPreviewContext.withPreview(RiggingRenderState.HIDDEN, () -> {
                assertFalse(RiggingPreviewContext.isGuiPreviewActive());
                assertFalse(RiggingPreviewContext.current().visible());
            });
            assertTrue(RiggingPreviewContext.isGuiPreviewActive());
        });
        assertFalse(RiggingPreviewContext.isGuiPreviewActive());

        // 稀疏武器列表在 AppearanceSnapshot 中不发生槽位压缩。
        var sparse = List.of(
                Optional.<ResourceLocation>empty(),
                Optional.of(GUN_ITALIAN),
                Optional.<ResourceLocation>empty(),
                Optional.of(GUN_US),
                Optional.<ResourceLocation>empty(),
                Optional.<ResourceLocation>empty());
        var snap = new PlayerRiggingSummary.AppearanceSnapshot(true, Optional.of(SHIP_BISMARCK), sparse, true, CruiseGear.CRUISE);
        RiggingRenderState fromSnap = RiggingRenderState.fromAppearance(snap);
        assertTrue(fromSnap.weaponModels().get(0).isEmpty());
        assertEquals(Optional.of(GUN_ITALIAN), fromSnap.weaponModels().get(1));
        assertTrue(fromSnap.weaponModels().get(2).isEmpty());
        assertEquals(Optional.of(GUN_US), fromSnap.weaponModels().get(3));
    }
}
