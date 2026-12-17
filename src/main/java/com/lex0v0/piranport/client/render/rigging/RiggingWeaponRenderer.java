package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.client.render.combat.AircraftMeshSupport;
import com.lex0v0.piranport.client.render.combat.ProjectileModelSupport;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.data.ModelData;

// 各挂载方式优先使用独立 GeckoLib 几何，缺件时继续使用原有资源包和烘焙模型。
public interface RiggingWeaponRenderer {
    record WeaponRenderContext(
            Object ownerKey,
            int slotIndex,
            RiggingAssetRegistry.SlotMountDef slotDef,
            boolean airborne,
            boolean guidedTorpedoSelected,
            DeckTakeoffAnimator takeoffAnimator,
            DeckTakeoffAnimator.DeckFlightPhase deckPhase,
            float deckPhaseProgress) {
        public static final WeaponRenderContext DEFAULT = new WeaponRenderContext(
                "default", 0, RiggingAssetRegistry.SlotMountDef.DEFAULT, false, false, DeckTakeoffAnimator.NO_OP);

        public WeaponRenderContext(Object ownerKey,
                                   int slotIndex,
                                   RiggingAssetRegistry.SlotMountDef slotDef,
                                   boolean airborne,
                                   boolean guidedTorpedoSelected,
                                   DeckTakeoffAnimator takeoffAnimator) {
            this(ownerKey, slotIndex, slotDef, airborne, guidedTorpedoSelected, takeoffAnimator,
                    airborne ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE : DeckTakeoffAnimator.DeckFlightPhase.PARKED,
                    1.0F);
        }

        public WeaponRenderContext {
            deckPhase = deckPhase != null
                    ? deckPhase
                    : (airborne ? DeckTakeoffAnimator.DeckFlightPhase.AIRBORNE : DeckTakeoffAnimator.DeckFlightPhase.PARKED);
            deckPhaseProgress = Float.isFinite(deckPhaseProgress) ? Math.clamp(deckPhaseProgress, 0.0F, 1.0F) : 1.0F;
        }
    }

    boolean renderWeapon(ResourceLocation equipmentModelId,
                         PoseStack weaponPose,
                         MultiBufferSource bufferSource,
                         float alpha,
                         int packedLight,
                         int packedOverlay,
                         float partialTick);

    default boolean renderWeapon(ResourceLocation equipmentModelId,
                                 PoseStack weaponPose,
                                 MultiBufferSource bufferSource,
                                 float alpha,
                                 int packedLight,
                                 int packedOverlay,
                                 float partialTick,
                                 WeaponRenderContext ctx) {
        return renderWeapon(equipmentModelId, weaponPose, bufferSource, alpha, packedLight, packedOverlay, partialTick);
    }

    // 甲板按型号选机，沿用机位角度和起降位移。缺件时使用通用停机模型。
    final class AircraftDeckWeaponRenderer implements RiggingWeaponRenderer {
        public static final AircraftDeckWeaponRenderer INSTANCE = new AircraftDeckWeaponRenderer();
        private static final float DEFAULT_DECK_PLANE_SCALE = 0.35F;

        private AircraftDeckWeaponRenderer() {}

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId, PoseStack weaponPose, MultiBufferSource bufferSource,
                                    float alpha, int packedLight, int packedOverlay, float partialTick) {
            return renderWeapon(equipmentModelId, weaponPose, bufferSource, alpha, packedLight, packedOverlay, partialTick,
                    WeaponRenderContext.DEFAULT);
        }

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId, PoseStack weaponPose, MultiBufferSource bufferSource,
                                    float alpha, int packedLight, int packedOverlay, float partialTick,
                                    WeaponRenderContext ctx) {
            if (ctx.slotDef().mode() != RiggingAssetRegistry.SlotMountMode.DECK_PARK) return false;
            var defOpt = EquipmentDefinitions.find(equipmentModelId);
            if (defOpt.isEmpty() || defOpt.get().category().group() != EquipmentCategory.Group.AIRCRAFT) {
                return false;
            }
            AircraftRole role = AircraftCombatCatalog.find(equipmentModelId)
                    .map(AircraftCombatSpec::role)
                    .orElseGet(() -> roleFromCategory(defOpt.get().category()));
            var visual = RiggingAssetRegistry.INSTANCE.resolveAircraft(equipmentModelId, role, false);

            weaponPose.pushPose();
            try {
                if (Math.abs(ctx.slotDef().yawOffset()) > 0.01F) {
                    weaponPose.mulPose(Axis.YP.rotationDegrees(ctx.slotDef().yawOffset()));
                }
                DeckTakeoffAnimator animator = ctx.takeoffAnimator() != null ? ctx.takeoffAnimator() : DeckTakeoffAnimator.DEFAULT_RUNWAY;
                if (!animator.applyDeckPose(ctx.ownerKey(), ctx.slotIndex(), ctx.deckPhase(), ctx.deckPhaseProgress(), weaponPose, partialTick)) {
                    return true;
                }
                float deckScale = ctx.slotDef().scale() >= 0.99F ? DEFAULT_DECK_PLANE_SCALE : ctx.slotDef().scale();
                boolean spinningProp = ctx.deckPhase() == DeckTakeoffAnimator.DeckFlightPhase.LAUNCHING
                        || ctx.deckPhase() == DeckTakeoffAnimator.DeckFlightPhase.LANDING;
                var aircraft = MountedWeaponMesh.aircraft(equipmentModelId, visual);
                if (aircraft != null) {
                    aircraft.onDeck(weaponPose, bufferSource, deckScale, alpha, packedLight, packedOverlay,
                            spinningProp ? MountedWeaponMesh.propellerAngle(partialTick) : 0);
                    return true;
                }
                if (MountedWeaponMesh.INSTANCE.draw(MountedWeaponMesh.DECK, weaponPose, bufferSource,
                        deckScale, alpha, packedLight, packedOverlay, -1)) return true;
                // AircraftMeshSupport 机首朝 +Z，甲板跑道前向为 -Z，水平转向 180° 并微抬贴合甲板面。
                weaponPose.translate(0.0F, 0.06F, 0.0F);
                weaponPose.mulPose(Axis.YP.rotationDegrees(180.0F));
                AircraftMeshSupport.renderSinglePlane(
                        weaponPose, bufferSource, visual, role, false, alpha, packedLight, deckScale, spinningProp);
            } finally {
                weaponPose.popPose();
            }
            return true;
        }

        private static AircraftRole roleFromCategory(EquipmentCategory cat) {
            return switch (cat) {
                case BOMBER -> AircraftRole.BOMBER;
                case TORPEDO_BOMBER -> AircraftRole.TORPEDO_BOMBER;
                case RECONNAISSANCE_AIRCRAFT -> AircraftRole.RECONNAISSANCE;
                default -> AircraftRole.FIGHTER;
            };
        }
    }

    // 策略 2：潜艇 TUBE_FLUSH 半埋鱼雷口渲染（带独立铆钉贴图；按直航银蓝 / 声导翠绿切换弹头色环；超配火炮自动交回炮塔策略）。
    final class SubmarineTubeWeaponRenderer implements RiggingWeaponRenderer {
        public static final SubmarineTubeWeaponRenderer INSTANCE = new SubmarineTubeWeaponRenderer();
        public static final ResourceLocation TUBE_TEX =
                ResourceLocation.fromNamespaceAndPath("piranport", "textures/rigging/submarine_tube_flush.png");
        private static final int TUBE_STEEL_ARGB = 0xFF475563;
        private static final int STRAIGHT_WARHEAD_ARGB = 0xFF8CC4F0;
        private static final int GUIDED_WARHEAD_ARGB = 0xFF3CE08A;

        private SubmarineTubeWeaponRenderer() {}

        public static int warheadRingColor(boolean guidedSelected) {
            return guidedSelected ? GUIDED_WARHEAD_ARGB : STRAIGHT_WARHEAD_ARGB;
        }

        private static ResourceLocation resolveLiveTexture() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null && mc.getResourceManager().getResource(TUBE_TEX).isPresent()) {
                return TUBE_TEX;
            }
            return RenderPrimitives.WHITE_TEX;
        }

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId, PoseStack weaponPose, MultiBufferSource bufferSource,
                                    float alpha, int packedLight, int packedOverlay, float partialTick) {
            return renderWeapon(equipmentModelId, weaponPose, bufferSource, alpha, packedLight, packedOverlay, partialTick,
                    WeaponRenderContext.DEFAULT);
        }

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId, PoseStack weaponPose, MultiBufferSource bufferSource,
                                    float alpha, int packedLight, int packedOverlay, float partialTick,
                                    WeaponRenderContext ctx) {
            if (ctx.slotDef().mode() != RiggingAssetRegistry.SlotMountMode.TUBE_FLUSH) return false;
            var defOpt = EquipmentDefinitions.find(equipmentModelId);
            if (defOpt.isEmpty() || defOpt.get().category() != EquipmentCategory.TORPEDO_LAUNCHER) {
                return false;
            }
            ResourceLocation tex = resolveLiveTexture();
            boolean textured = !RenderPrimitives.WHITE_TEX.equals(tex);
            RenderType rt = alpha < 0.99F
                    ? RenderType.entityTranslucent(tex)
                    : RenderType.entityCutoutNoCull(tex);
            int ringArgb = applyAlpha(warheadRingColor(ctx.guidedTorpedoSelected()), alpha);
            int steelArgb = applyAlpha(textured ? 0xFFFFFFFF : TUBE_STEEL_ARGB, alpha);

            weaponPose.pushPose();
            try {
                if (Math.abs(ctx.slotDef().yawOffset()) > 0.01F) {
                    weaponPose.mulPose(Axis.YP.rotationDegrees(ctx.slotDef().yawOffset()));
                }
                float s = ctx.slotDef().scale();
                ResourceLocation model = RiggingAssetRegistry.INSTANCE.equipmentModel(equipmentModelId);
                if (model != null && MountedWeaponMesh.INSTANCE.draw(model.withSuffix("_flush"),
                        weaponPose, bufferSource, s, alpha, packedLight, packedOverlay, ringArgb)) return true;
                if (MountedWeaponMesh.INSTANCE.draw(MountedWeaponMesh.TUBE, weaponPose, bufferSource, s, alpha,
                        packedLight, packedOverlay, ringArgb)) return true;
                VertexConsumer vc = bufferSource.getBuffer(rt);
                if (Math.abs(s - 1.0F) > 1.0E-3F) {
                    weaponPose.scale(s, s, s);
                }
                PoseStack.Pose pose = weaponPose.last();
                // 半埋装甲发射口外环（朝 -Z 艇首，采样贴图左半区铆钉钢环）
                ProjectileModelSupport.drawBoxUv(pose, vc,
                        -0.085F, -0.085F, -0.16F, 0.085F, 0.085F, 0.06F,
                        0.0F, 0.0F, 0.5F, 1.0F, steelArgb, packedLight);
                // 弹头识别色环与微露弹尖（采样贴图右半区亮白金属弹头并按直航/声导染色）
                ProjectileModelSupport.drawZFrustum(pose, vc,
                        0.056F, 0.056F, -0.15F,
                        0.032F, 0.032F, -0.27F,
                        0.5F, 0.0F, 1.0F, 1.0F, 0.5F, 0.0F, 1.0F, 1.0F, ringArgb, packedLight);
            } finally {
                weaponPose.popPose();
            }
            return true;
        }

        private static int applyAlpha(int argb, float alpha) {
            int a = Math.clamp(Math.round(((argb >>> 24) & 0xFF) * Math.clamp(alpha, 0.0F, 1.0F)), 0, 255);
            return (a << 24) | (argb & 0x00FFFFFF);
        }
    }

    // 优先绘制挂载的 GeckoLib 几何，保留原生 3D 模型供资源包回退。
    final class BakedModelWeaponRenderer implements RiggingWeaponRenderer {
        public static final BakedModelWeaponRenderer INSTANCE = new BakedModelWeaponRenderer();
        private static final Direction[] DIRECTIONS_WITH_NULL = {
                Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
        };
        private static final RandomSource QUAD_RANDOM = RandomSource.create(42L);

        private BakedModelWeaponRenderer() {}

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId,
                                    PoseStack weaponPose,
                                    MultiBufferSource bufferSource,
                                    float alpha,
                                    int packedLight,
                                    int packedOverlay,
                                    float partialTick) {
            return renderWeapon(equipmentModelId, weaponPose, bufferSource, alpha, packedLight, packedOverlay, partialTick,
                    WeaponRenderContext.DEFAULT);
        }

        @Override
        public boolean renderWeapon(ResourceLocation equipmentModelId,
                                    PoseStack weaponPose,
                                    MultiBufferSource bufferSource,
                                    float alpha,
                                    int packedLight,
                                    int packedOverlay,
                                    float partialTick,
                                    WeaponRenderContext ctx) {
            ModelManager modelManager = Minecraft.getInstance().getModelManager();
            BakedModel missing = modelManager.getMissingModel();
            ModelResourceLocation mrl = RiggingAssetRegistry.INSTANCE.resolveAvailableWeaponModel(
                    equipmentModelId, candidate -> MountedWeaponMesh.available(candidate.id())
                            || modelManager.getModel(candidate) != missing);
            if (mrl == null) return false;
            weaponPose.pushPose();
            try {
                if (Math.abs(ctx.slotDef().yawOffset()) > 0.01F) {
                    weaponPose.mulPose(Axis.YP.rotationDegrees(ctx.slotDef().yawOffset()));
                }
                float effScale = ctx.slotDef().mode() == RiggingAssetRegistry.SlotMountMode.TURRET
                        ? ctx.slotDef().scale()
                        : ctx.slotDef().fallbackTurretScale();
                if (MountedWeaponMesh.INSTANCE.draw(mrl.id(), weaponPose, bufferSource, effScale, alpha,
                        packedLight, packedOverlay, -1)) return true;
                BakedModel baked = modelManager.getModel(mrl);
                if (baked == missing) return false;
                RenderType weaponType = alpha < 0.99F
                        ? RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS)
                        : RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
                // 原生 3D 武器 JSON 约定底座枢轴位于 (8, 0, 8)、炮管朝 -Z。
                VertexConsumer consumer = bufferSource.getBuffer(weaponType);
                if (Math.abs(effScale - 1.0F) > 1.0E-3F) {
                    weaponPose.scale(effScale, effScale, effScale);
                }
                weaponPose.translate(-0.5F, 0.0F, -0.5F);
                PoseStack.Pose pose = weaponPose.last();
                for (Direction dir : DIRECTIONS_WITH_NULL) {
                    QUAD_RANDOM.setSeed(42L);
                    List<BakedQuad> quads = baked.getQuads(null, dir, QUAD_RANDOM, ModelData.EMPTY, null);
                    for (BakedQuad quad : quads) {
                        consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, alpha, packedLight, packedOverlay, true);
                    }
                }
            } finally {
                weaponPose.popPose();
            }
            return true;
        }
    }
}
