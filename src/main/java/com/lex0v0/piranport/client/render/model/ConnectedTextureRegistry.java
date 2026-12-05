package com.lex0v0.piranport.client.render.model;

import com.lex0v0.piranport.PiranPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

// 客户端连接材质注册总表：集中声明深海等建筑模块的 CTM-1/2/3 绑定。
// 矿物存储块（steel/aluminum/bauxite/saltpeter_block）按规范 v3.4 故意不注册内置 CTM，与原版矿块保持一致并对外部 CTM 友好适配。
public final class ConnectedTextureRegistry {
    public static final TagKey<Block> CTM_ABYSSAL_STEEL_TAG = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "ctm/abyssal_steel"));

    private static final List<ConnectedTextureSpec> BUILTINS = List.of(
            // CTM-2 · 2D 四象限 47 全连通（紧凑 64×32 五态图集，16 px/格）
            new ConnectedTextureSpec(
                    id("polished_abyssal_stone"),
                    ConnectedTextureMath.Mode.COMPACT_47,
                    id("block/ctm/polished_abyssal_stone"),
                    null,
                    ConnectedTextureSpec.sameBlock()),
            new ConnectedTextureSpec(
                    id("abyssal_hull_plate"),
                    ConnectedTextureMath.Mode.COMPACT_47,
                    id("block/ctm/abyssal_hull_plate"),
                    null,
                    ConnectedTextureSpec.sameBlock()),
            new ConnectedTextureSpec(
                    id("abyssal_steel_grate"),
                    ConnectedTextureMath.Mode.COMPACT_47,
                    id("block/ctm/abyssal_steel_grate"),
                    null,
                    ConnectedTextureSpec.sameBlock()),
            new ConnectedTextureSpec(
                    id("abyssal_portal"),
                    ConnectedTextureMath.Mode.COMPACT_47,
                    id("block/ctm/abyssal_portal"),
                    null,
                    ConnectedTextureSpec.sameHorizontalAxis()),
            new ConnectedTextureSpec(
                    id("abyssal_concrete"),
                    ConnectedTextureMath.Mode.COMPACT_47,
                    id("block/ctm/abyssal_concrete"),
                    null,
                    ConnectedTextureSpec.sameBlock()),

            // CTM-1 · 1D 轴向柱连引擎（ConnectedTextureMath.Mode.VERTICAL_1D）保留供后续整块圆柱/立柱复用；
            // abyssal_stone_pillar 已升级为三维瘦身石柱 AbyssalStonePillarBlock（四态 PART 几何与碰撞体精确一致）。

            // CTM-3 · 2×2 世界坐标大纹理平铺（32×32，16 px/格）
            new ConnectedTextureSpec(
                    id("abyssal_steel_deck"),
                    ConnectedTextureMath.Mode.REPEAT_2X2,
                    id("block/ctm/abyssal_steel_deck"),
                    null,
                    ConnectedTextureSpec.sameBlockOrTag(CTM_ABYSSAL_STEEL_TAG))
    );

    private ConnectedTextureRegistry() {}

    /** 在 ModelEvent.ModifyBakingResult 中包装全部已登记方块的方块状态烘焙模型（保留物品栏模型不动）。 */
    public static void wrapBakedModels(Map<ModelResourceLocation, BakedModel> models) {
        Map<ResourceLocation, ConnectedTextureSpec> byBlock = new LinkedHashMap<>();
        for (ConnectedTextureSpec spec : BUILTINS) {
            byBlock.put(spec.blockId(), spec);
        }
        BakedModel missing = models.get(ModelBakery.MISSING_MODEL_VARIANT);
        for (var entry : models.entrySet()) {
            ModelResourceLocation key = entry.getKey();
            String variant = key.variant();
            if ("inventory".equals(variant) || ModelResourceLocation.STANDALONE_VARIANT.equals(variant)) {
                continue;
            }
            ConnectedTextureSpec spec = byBlock.get(key.id());
            if (spec == null) {
                continue;
            }
            BakedModel baked = entry.getValue();
            if (baked == null || baked == missing || baked instanceof ConnectedTextureModel) {
                continue;
            }
            entry.setValue(new ConnectedTextureModel(baked, spec));
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }
}
