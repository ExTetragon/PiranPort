package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.render.geo.SimpleGeoModel;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.RenderUtil;

// 舰装主体 GeckoLib 渲染器 + 策略化武器挂接：支持零污染局部隐骨留子骨，先提交骨架顶点再统一绘制武器杜绝缓冲切换冲突。
public final class RiggingGeoRenderer extends SimpleGeoModel.OriginRenderer<RiggingGeoAnimatable> {
    private final List<RiggingWeaponRenderer> weaponRenderers;
    private @Nullable RenderPassParams activePass;

    public RiggingGeoRenderer() {
        this(List.of(RiggingWeaponRenderer.BakedModelWeaponRenderer.INSTANCE));
    }

    public RiggingGeoRenderer(List<RiggingWeaponRenderer> weaponRenderers) {
        super(new SimpleGeoModel<>() {
            private long renderSequence;
            @Override
            public void handleAnimations(RiggingGeoAnimatable animatable, long instanceId,
                                         AnimationState<RiggingGeoAnimatable> state, float partialTick) {
                // 两个渲染通道共享烘焙骨骼；每次重绘重放姿态，动画管理器仍由实例独占。
                super.handleAnimations(animatable, ++renderSequence, state, partialTick);
            }
        });
        this.weaponRenderers = List.copyOf(weaponRenderers);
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
                              RenderPassOptions options) {
        RenderPassParams previous = this.activePass;
        RenderPassParams pass = new RenderPassParams(
                state, animState, visual.reverseBoneMap(), options, packedLight, packedOverlay, partialTick, new ArrayList<>(6));
        this.activePass = pass;
        try {
            RenderType renderType = options.alpha() < 0.99F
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
    public Color getRenderColor(RiggingGeoAnimatable animatable, float partialTick, int packedLight) {
        RenderPassParams pass = this.activePass;
        if (pass != null && pass.options.alpha() < 0.99F) {
            return Color.ofRGBA(1.0F, 1.0F, 1.0F, pass.options.alpha());
        }
        return Color.WHITE;
    }

    @Override
    public void renderCubesOfBone(PoseStack poseStack,
                                  GeoBone bone,
                                  VertexConsumer buffer,
                                  int packedLight,
                                  int packedOverlay,
                                  int colour) {
        // 零污染局部隐骨：仅跳过命中骨骼自身方块，完整保留全部子骨骼与武器挂点递归，严禁修改共享 GeoBone.setHidden。
        RenderPassParams pass = this.activePass;
        if (pass != null && pass.options.hiddenBoneCubes().contains(bone.getName())) {
            return;
        }
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);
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
        if (pass != null && pass.options.hiddenSubtrees().contains(bone.getName())) return;
        if (!isReRender && pass != null) {
            Integer slotIndex = pass.boneToSlot.get(bone.getName());
            if (slotIndex != null
                    && !pass.options.hiddenWeaponSlots().contains(slotIndex)
                    && slotIndex >= 0
                    && slotIndex < pass.state.weaponModels().size()) {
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

    private void renderPendingWeapons(RenderPassParams pass, MultiBufferSource bufferSource) {
        if (pass.pendingWeapons.isEmpty()) return;
        RenderPassOptions opts = pass.options;

        for (PendingWeapon pending : pass.pendingWeapons) {
            PoseStack weaponPose = new PoseStack();
            weaponPose.last().pose().set(pending.pose);
            weaponPose.last().normal().set(pending.normal);

            if (!pass.state.guiPreview()) {
                boolean isAircraftRack = isAircraftEquipment(pending.equipmentModelId);
                if (isAircraftRack && opts.deckLeveling() != null) {
                    RiggingDeckPose.apply(weaponPose.last().pose(), weaponPose.last().normal(), opts.deckLeveling());
                }
                float yaw = pass.animState.lerpYawDeg(pending.slotIndex, pass.partialTick);
                // 航空甲板/舰载机挂架在任意姿态与射控模式下始终保持水平，不随准星俯仰倾斜。
                float pitch = isAircraftRack ? 0.0F : pass.animState.lerpPitchDeg(pending.slotIndex, pass.partialTick);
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

            for (RiggingWeaponRenderer strategy : this.weaponRenderers) {
                if (strategy.renderWeapon(pending.equipmentModelId, weaponPose, bufferSource,
                        opts.alpha(), pass.packedLight, pass.packedOverlay, pass.partialTick)) {
                    break;
                }
            }
            // 0.5.2-A：盘活 muzzleFlashTicks，在多联炮口锚点同 tick 多瓣齐亮（不做错峰闪断与震屏）。
            if (!pass.state.guiPreview()) {
                int flashTicks = pass.animState.muzzleFlashTicks(pending.slotIndex);
                if (flashTicks > 0) {
                    renderMuzzleFlashLobes(pending.equipmentModelId, weaponPose, bufferSource,
                            flashTicks, pass.partialTick, opts.alpha());
                }
            }
        }
    }

    private static void renderMuzzleFlashLobes(ResourceLocation equipmentModelId, PoseStack weaponPose,
                                               MultiBufferSource bufferSource, int flashTicks,
                                               float partialTick, float layerAlpha) {
        var specOpt = com.lex0v0.piranport.domain.combat.WeaponCombatCatalog.find(equipmentModelId);
        if (specOpt.isEmpty()) return;
        var spec = specOpt.get();
        if (!spec.isMainGun() && !spec.isSecondary()) return;
        float progress = Math.clamp((flashTicks - partialTick * 0.65F) / RiggingAnimationState.MAX_MUZZLE_FLASH_TICKS, 0.0F, 1.0F);
        if (progress <= 0.05F) return;
        int alpha = Math.clamp(Math.round(progress * layerAlpha * 235.0F), 0, 255);
        int rgb = spec.gravity() <= 1.0E-5F ? 0x9BE8FF : 0xFFE39E;
        int argb = (alpha << 24) | rgb;
        int barrels = Math.clamp(spec.barrels(), 1, 4);
        float radius = (spec.baseDamage() >= 28.0F ? 0.16F : 0.12F) * (0.65F + 0.55F * progress);
        var vc = bufferSource.getBuffer(RenderType.entityTranslucent(
                com.lex0v0.piranport.client.render.combat.ProjectileModelSupport.MUZZLE_FLASH_TEX));
        PoseStack.Pose pose = weaponPose.last();
        for (int i = 0; i < barrels; i++) {
            float xOff = (float) com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.barrelLateralOffset(i, barrels);
            com.lex0v0.piranport.client.render.combat.ProjectileModelSupport.drawMuzzleStar(
                    pose, vc, xOff, 0.02F, -0.42F, radius, argb, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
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
            RenderPassOptions options,
            int packedLight,
            int packedOverlay,
            float partialTick,
            List<PendingWeapon> pendingWeapons) {}
}
