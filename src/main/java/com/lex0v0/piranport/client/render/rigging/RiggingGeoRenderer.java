package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.RenderUtil;

// 舰装主体 GeckoLib 渲染器 + 原生 3D 武器模型挂接：先完整提交舰装骨架顶点并采样武器挂点矩阵，再统一绘制武器，杜绝单缓冲切换冲突。
public final class RiggingGeoRenderer extends GeoObjectRenderer<RiggingGeoAnimatable> {
    private static final Direction[] DIRECTIONS_WITH_NULL = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
    };

    private @Nullable RenderPassParams activePass;

    public RiggingGeoRenderer() {
        super(new RiggingGeoModel());
    }

    public void renderRigging(PoseStack poseStack,
                              RiggingGeoAnimatable animatable,
                              MultiBufferSource bufferSource,
                              int packedLight,
                              int packedOverlay,
                              float partialTick,
                              RiggingRenderState state,
                              RiggingAnimationState animState,
                              RiggingAssetRegistry.HullVisualDef visual,
                              float alpha,
                              @Nullable Matrix3f deckLeveling,
                              float swimAmount) {
        RenderPassParams previous = this.activePass;
        RenderPassParams pass = new RenderPassParams(
                state, animState, visual.reverseBoneMap(), alpha, packedLight, packedOverlay, partialTick,
                deckLeveling, swimAmount, new ArrayList<>(6));
        this.activePass = pass;
        try {
            RenderType renderType = alpha < 0.99F
                    ? RenderType.entityTranslucent(visual.texture())
                    : RenderType.entityCutoutNoCull(visual.texture());
            VertexConsumer buffer = bufferSource.getBuffer(renderType);
            // 直接走 GeoObjectRenderer#render，跳过外发光/轮廓缓冲避免 GUI 与 Iris 泄漏。
            render(poseStack, animatable, bufferSource, renderType, buffer, packedLight, partialTick);
            renderPendingWeapons(pass, bufferSource);
        } finally {
            this.activePass = previous;
        }
    }

    @Override
    public void preRender(PoseStack poseStack,
                          RiggingGeoAnimatable animatable,
                          BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource,
                          @Nullable VertexConsumer buffer,
                          boolean isReRender,
                          float partialTick,
                          int packedLight,
                          int packedOverlay,
                          int colour) {
        // 覆写以去除 GeoObjectRenderer 默认的 (0.5, 0.51, 0.5) 方块居中偏移，直接锚定在玩家背部原点。
        this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
        scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender, partialTick, packedLight, packedOverlay);
    }

    @Override
    public Color getRenderColor(RiggingGeoAnimatable animatable, float partialTick, int packedLight) {
        RenderPassParams pass = this.activePass;
        if (pass != null && pass.alpha < 0.99F) {
            return Color.ofRGBA(1.0F, 1.0F, 1.0F, pass.alpha);
        }
        return Color.WHITE;
    }

    @Override
    public void renderRecursively(PoseStack poseStack,
                                  RiggingGeoAnimatable animatable,
                                  GeoBone bone,
                                  RenderType renderType,
                                  MultiBufferSource bufferSource,
                                  VertexConsumer buffer,
                                  boolean isReRender,
                                  float partialTick,
                                  int packedLight,
                                  int packedOverlay,
                                  int colour) {
        RenderPassParams pass = this.activePass;
        if (!isReRender && pass != null) {
            Integer slotIndex = pass.boneToSlot.get(bone.getName());
            if (slotIndex != null && slotIndex >= 0 && slotIndex < pass.state.weaponModels().size()) {
                Optional<ResourceLocation> modelId = pass.state.weaponModels().get(slotIndex);
                if (modelId.isPresent()) {
                    // 采样挂点骨骼的枢轴矩阵（不含 translateAwayFromPivotPoint），武器底座将精确落在此枢轴上。
                    poseStack.pushPose();
                    RenderUtil.translateMatrixToBone(poseStack, bone);
                    RenderUtil.translateToPivotPoint(poseStack, bone);
                    RenderUtil.rotateMatrixAroundBone(poseStack, bone);
                    RenderUtil.scaleMatrixForBone(poseStack, bone);
                    Matrix4f poseCopy = new Matrix4f(poseStack.last().pose());
                    Matrix3f normalCopy = new Matrix3f(poseStack.last().normal());
                    pass.pendingWeapons.add(new PendingWeapon(slotIndex, modelId.get(), poseCopy, normalCopy));
                    poseStack.popPose();
                }
            }
        }
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, colour);
    }

    private static void renderPendingWeapons(RenderPassParams pass, MultiBufferSource bufferSource) {
        if (pass.pendingWeapons.isEmpty()) return;
        ModelManager modelManager = Minecraft.getInstance().getModelManager();
        BakedModel missing = modelManager.getMissingModel();
        RenderType weaponType = pass.alpha < 0.99F
                ? RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS)
                : RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer consumer = bufferSource.getBuffer(weaponType);
        RandomSource random = RandomSource.create();

        for (PendingWeapon pending : pass.pendingWeapons) {
            ModelResourceLocation mrl = RiggingAssetRegistry.INSTANCE.resolveAvailableWeaponModel(
                    pending.equipmentModelId, candidate -> modelManager.getModel(candidate) != missing);
            if (mrl == null) continue;
            BakedModel baked = modelManager.getModel(mrl);
            if (baked == missing) continue;
            PoseStack weaponPose = new PoseStack();
            weaponPose.last().pose().set(pending.pose);
            weaponPose.last().normal().set(pending.normal);

            if (!pass.state.guiPreview()) {
                boolean isAircraftRack = isAircraftEquipment(pending.equipmentModelId);
                if (isAircraftRack && pass.deckLeveling != null) {
                    RiggingDeckPose.apply(weaponPose.last().pose(), weaponPose.last().normal(), pass.deckLeveling);
                }
                float yaw = pass.animState.lerpYawDeg(pending.slotIndex, pass.partialTick);
                float pitch = pass.animState.lerpPitchDeg(pending.slotIndex, pass.partialTick);
                if (isAircraftRack) pitch *= 1.0F - pass.swimAmount;
                float recoil = pass.animState.recoilOffsetBlocks(pending.slotIndex, pass.partialTick);
                if (Math.abs(yaw) > 0.01F) {
                    weaponPose.mulPose(Axis.YP.rotationDegrees(yaw));
                }
                if (Math.abs(pitch) > 0.01F) {
                    weaponPose.mulPose(Axis.XP.rotationDegrees(-pitch));
                }
                if (recoil > 0.0005F) {
                    weaponPose.translate(0.0F, 0.0F, recoil);
                }
            }
            // 原生 3D 武器 JSON 约定底座枢轴位于 (8, 0, 8)、炮管朝 -Z。
            weaponPose.translate(-0.5F, 0.0F, -0.5F);
            emitBakedQuads(weaponPose.last(), consumer, baked, random, pass.alpha, pass.packedLight, pass.packedOverlay);
        }
    }

    private static void emitBakedQuads(PoseStack.Pose pose,
                                       VertexConsumer consumer,
                                       BakedModel baked,
                                       RandomSource random,
                                       float alpha,
                                       int packedLight,
                                       int packedOverlay) {
        for (Direction dir : DIRECTIONS_WITH_NULL) {
            random.setSeed(42L);
            List<BakedQuad> quads = baked.getQuads(null, dir, random, ModelData.EMPTY, null);
            for (BakedQuad quad : quads) {
                consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, alpha, packedLight, packedOverlay, true);
            }
        }
    }

    private static boolean isAircraftEquipment(ResourceLocation equipmentModelId) {
        return EquipmentDefinitions.find(equipmentModelId)
                .map(def -> def.category().group() == EquipmentCategory.Group.AIRCRAFT)
                .orElse(false);
    }

    private record PendingWeapon(int slotIndex, ResourceLocation equipmentModelId, Matrix4f pose, Matrix3f normal) {}

    private record RenderPassParams(
            RiggingRenderState state,
            RiggingAnimationState animState,
            Map<String, Integer> boneToSlot,
            float alpha,
            int packedLight,
            int packedOverlay,
            float partialTick,
            @Nullable Matrix3f deckLeveling,
            float swimAmount,
            List<PendingWeapon> pendingWeapons) {}
}
