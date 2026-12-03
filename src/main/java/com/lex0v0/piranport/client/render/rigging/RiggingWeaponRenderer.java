package com.lex0v0.piranport.client.render.rigging;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

// 单件武器渲染策略接口：默认走 MC 原生 3D BakedModel，为未来 GeckoLib 动态武器与航母飞机实体复用留出零侵入插槽。
public interface RiggingWeaponRenderer {
    boolean renderWeapon(ResourceLocation equipmentModelId,
                         PoseStack weaponPose,
                         MultiBufferSource bufferSource,
                         float alpha,
                         int packedLight,
                         int packedOverlay,
                         float partialTick);

    // 默认实现：将独立烘焙的原生 3D 方块/物品 JSON 模型输出至 BLOCK_ATLAS。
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
            ModelManager modelManager = Minecraft.getInstance().getModelManager();
            BakedModel missing = modelManager.getMissingModel();
            ModelResourceLocation mrl = RiggingAssetRegistry.INSTANCE.resolveAvailableWeaponModel(
                    equipmentModelId, candidate -> modelManager.getModel(candidate) != missing);
            if (mrl == null) return false;
            BakedModel baked = modelManager.getModel(mrl);

            RenderType weaponType = alpha < 0.99F
                    ? RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS)
                    : RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
            VertexConsumer consumer = bufferSource.getBuffer(weaponType);
            // 原生 3D 武器 JSON 约定底座枢轴位于 (8, 0, 8)、炮管朝 -Z。
            weaponPose.pushPose();
            try {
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
