package com.lex0v0.piranport.client.render.item;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

// 零 Mixin 动态物品图标路由器：支持舰装核心四层解耦运行时动态合模（底盘 + 逐舰头像 + 稀有度染色外框 + 舰种角标）与装备图标动态路由。
public final class DynamicIdentityItemModel extends BakedModelWrapper<BakedModel> {
    private static final String RIGGING_CORE_PREFIX = "item/rigging_core/";
    private static final String RIGGING_CORE_TEMPLATE_PREFIX = "item/rigging_core/template/";
    private static final String RIGGING_CORE_BADGE_PREFIX = "item/rigging_core/badge/";
    private static final String EQUIPMENT_PREFIX = "item/equipment/";

    private static final ResourceLocation FRAME_BG_ID = coreTemplateId("frame_bg");
    private static final ResourceLocation FRAME_RIM_TINT_ID = coreTemplateId("frame_rim_tint");
    private static final ResourceLocation FRAME_RIM_SPEC_ID = coreTemplateId("frame_rim_spec");
    private static final ResourceLocation FRAME_T4_ACCENT_ID = coreTemplateId("frame_t4_accent");
    private static final ResourceLocation DORMANT_EMBLEM_ID = coreTemplateId("dormant_emblem");

    // 对称 Z 轴微膨层序（围绕 z = 0.5 中心面双向外扩，彻底消除正背面及 3D 掉落物共面 Z-fighting）。
    private static final float Z_EXPAND_BG = 0.000F;
    private static final float Z_EXPAND_PORTRAIT = 0.002F;
    private static final float Z_EXPAND_RIM_TINT = 0.004F;
    private static final float Z_EXPAND_RIM_SPEC = 0.005F;
    private static final float Z_EXPAND_T4_ACCENT = 0.0065F;
    private static final float Z_EXPAND_BADGE = 0.008F;

    // 专用稀有度外框染色索引（避开原版 item/generated layer0 默认 tintIndex=0，防止异常回退裸头像时把边框色染到立绘上）。
    public static final int FRAME_RIM_TINT_INDEX = 1;

    private static final int TINT_DORMANT = 0xFF7E8FA6;
    private static final int TINT_T1 = 0xFF6CC8FF;
    private static final int TINT_T2 = 0xFFD494FF;
    private static final int TINT_T3 = 0xFFFFD44A;
    private static final int TINT_T4 = 0xFFFF72B0;

    private final ItemOverrides dynamicOverrides;

    private record CoreCompositeKey(ResourceLocation shipId, ShipType type, NavalTier tier) {}

    private record CoreTemplates(
            @Nullable BakedModel bg,
            @Nullable BakedModel rimTint,
            @Nullable BakedModel rimSpec,
            @Nullable BakedModel t4Accent,
            @Nullable BakedModel dormantEmblem) {
        boolean ready() {
            return bg != null && rimTint != null && rimSpec != null;
        }
    }

    private DynamicIdentityItemModel(BakedModel originalModel, Function<ItemStack, @Nullable BakedModel> resolver) {
        super(originalModel);
        this.dynamicOverrides = new ItemOverrides() {
            @Override
            public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level,
                                      @Nullable LivingEntity entity, int seed) {
                BakedModel resolved = resolver.apply(stack);
                return resolved != null ? resolved : originalModel;
            }
        };
    }

    @Override
    public ItemOverrides getOverrides() {
        return dynamicOverrides;
    }

    // 扫描所有命名空间资源包中的舰装核心头像/公共外框模板/舰种角标与装备图标子模型，并补充内置兜底清单供 RegisterAdditional 烘焙。
    public static Set<ResourceLocation> collectItemModelsForBaking(@Nullable ResourceManager resourceManager) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (ShipDefinition ship : ShipDefinitions.BUILTINS) {
            ids.add(riggingCoreModelId(ship.id()));
        }
        ids.add(FRAME_BG_ID);
        ids.add(FRAME_RIM_TINT_ID);
        ids.add(FRAME_RIM_SPEC_ID);
        ids.add(FRAME_T4_ACCENT_ID);
        ids.add(DORMANT_EMBLEM_ID);
        for (ShipType type : ShipType.values()) {
            ids.add(coreBadgeId(type));
        }
        for (EquipmentDefinition def : EquipmentDefinitions.BUILTINS) {
            ids.add(equipmentCategoryModelId(def.id(), def.category()));
        }
        if (resourceManager != null) {
            collectJsonModels(resourceManager, "models/item/rigging_core", ids);
            collectJsonModels(resourceManager, "models/item/equipment", ids);
        }
        return ids;
    }

    // 返回舰装核心灰度金属外框的运行期 ARGB 乘法染色值（与 ItemColor 联动；未初始化返回休眠冷钢灰）。
    public static int riggingCoreFrameTintColor(@Nullable NavalTier tier) {
        if (tier == null) {
            return TINT_DORMANT;
        }
        return switch (tier) {
            case COMMON_1 -> 0xFF000000 | tier.colorRgb();
            case UNCOMMON_2 -> 0xFF000000 | tier.colorRgb();
            case T1 -> TINT_T1;
            case T2 -> TINT_T2;
            case T3 -> TINT_T3;
            case T4 -> TINT_T4;
        };
    }

    // 在模型烘焙结束后包装舰装核心与 13 类耐久装备根模型，使其按数据组件动态分发与拼装图标。
    public static void wrapBakedModels(Map<ModelResourceLocation, BakedModel> models) {
        BakedModel missing = models.get(ModelBakery.MISSING_MODEL_VARIANT);
        Map<ResourceLocation, BakedModel> coreSubModels = new HashMap<>();
        Map<ResourceLocation, BakedModel> equipmentSubModels = new HashMap<>();

        for (var entry : models.entrySet()) {
            ModelResourceLocation key = entry.getKey();
            BakedModel baked = entry.getValue();
            if (baked == null || baked == missing) continue;
            if (!ModelResourceLocation.STANDALONE_VARIANT.equals(key.variant())) continue;
            String path = key.id().getPath();
            if (path.startsWith(RIGGING_CORE_PREFIX)) {
                coreSubModels.put(key.id(), baked);
            } else if (path.startsWith(EQUIPMENT_PREFIX)) {
                equipmentSubModels.put(key.id(), baked);
            }
        }

        Map<ResourceLocation, BakedModel> coreLookup = Map.copyOf(coreSubModels);
        Map<ResourceLocation, BakedModel> equipLookup = Map.copyOf(equipmentSubModels);
        CoreTemplates templates = new CoreTemplates(
                coreLookup.get(FRAME_BG_ID),
                coreLookup.get(FRAME_RIM_TINT_ID),
                coreLookup.get(FRAME_RIM_SPEC_ID),
                coreLookup.get(FRAME_T4_ACCENT_ID),
                coreLookup.get(DORMANT_EMBLEM_ID));
        Map<CoreCompositeKey, BakedModel> coreCompositeCache = new ConcurrentHashMap<>();
        Map<ResourceLocation, BakedModel> equipDirectCache = new HashMap<>();

        ModelResourceLocation coreRootKey = ModelResourceLocation.inventory(ModItems.RIGGING_CORE.getId());
        BakedModel coreRoot = models.get(coreRootKey);
        if (coreRoot != null && coreRoot != missing) {
            BakedModel dormantFallback = buildDormantCoreComposite(coreRoot, templates);
            models.put(coreRootKey, new DynamicIdentityItemModel(dormantFallback,
                    stack -> resolveRiggingCore(stack, coreLookup, templates, coreCompositeCache, missing)));
        }

        for (EquipmentCategory category : EquipmentCategory.values()) {
            if (category == EquipmentCategory.QUICK_REPAIR || category == EquipmentCategory.DAMAGE_CONTROL) {
                continue;
            }
            ModelResourceLocation rootKey = ModelResourceLocation.inventory(
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, category.path()));
            BakedModel root = models.get(rootKey);
            if (root != null && root != missing) {
                models.put(rootKey, new DynamicIdentityItemModel(root, stack -> resolveEquipment(stack, equipLookup, equipDirectCache, missing)));
            }
        }
    }

    private static @Nullable BakedModel resolveRiggingCore(ItemStack stack, Map<ResourceLocation, BakedModel> lookup,
                                                           CoreTemplates templates, Map<CoreCompositeKey, BakedModel> cache,
                                                           BakedModel missSentinel) {
        ShipDefinition ship = RiggingCoreRules.definition(stack).orElse(null);
        if (ship == null) {
            return null;
        }
        CoreCompositeKey key = new CoreCompositeKey(ship.id(), ship.type(), ship.tier());
        BakedModel cached = cache.get(key);
        if (cached != null) {
            return cached == missSentinel ? null : cached;
        }
        BakedModel portrait = lookup.get(riggingCoreModelId(ship.id()));
        if (portrait == null) {
            cache.put(key, missSentinel);
            return null;
        }
        BakedModel resolved = buildShipCoreComposite(portrait, ship.type(), ship.tier(), lookup, templates);
        cache.put(key, resolved);
        return resolved;
    }

    private static BakedModel buildDormantCoreComposite(BakedModel fallbackBase, CoreTemplates templates) {
        if (!templates.ready() || templates.dormantEmblem() == null) {
            return fallbackBase;
        }
        CompositeBuilder builder = new CompositeBuilder();
        builder.addLayer(templates.bg(), -1, Z_EXPAND_BG);
        builder.addLayer(templates.dormantEmblem(), -1, Z_EXPAND_PORTRAIT);
        builder.addLayer(templates.rimTint(), FRAME_RIM_TINT_INDEX, Z_EXPAND_RIM_TINT);
        builder.addLayer(templates.rimSpec(), -1, Z_EXPAND_RIM_SPEC);
        return builder.build(fallbackBase);
    }

    private static BakedModel buildShipCoreComposite(BakedModel portrait, ShipType type, NavalTier tier,
                                                     Map<ResourceLocation, BakedModel> lookup, CoreTemplates templates) {
        if (!templates.ready()) {
            return portrait;
        }
        CompositeBuilder builder = new CompositeBuilder();
        builder.addLayer(templates.bg(), -1, Z_EXPAND_BG);
        builder.addLayer(portrait, -1, Z_EXPAND_PORTRAIT);
        builder.addLayer(templates.rimTint(), FRAME_RIM_TINT_INDEX, Z_EXPAND_RIM_TINT);
        builder.addLayer(templates.rimSpec(), -1, Z_EXPAND_RIM_SPEC);
        if (tier == NavalTier.T4 && templates.t4Accent() != null) {
            builder.addLayer(templates.t4Accent(), -1, Z_EXPAND_T4_ACCENT);
        }
        BakedModel badge = lookup.get(coreBadgeId(type));
        if (badge != null) {
            builder.addLayer(badge, -1, Z_EXPAND_BADGE);
        }
        return builder.build(portrait);
    }

    private static @Nullable BakedModel resolveEquipment(ItemStack stack, Map<ResourceLocation, BakedModel> lookup,
                                                         Map<ResourceLocation, BakedModel> cache, BakedModel missSentinel) {
        EquipmentDefinition def = EquipmentRules.definition(stack).orElse(null);
        if (def == null) {
            return null;
        }
        ResourceLocation id = def.id();
        BakedModel cached = cache.get(id);
        if (cached != null) {
            return cached == missSentinel ? null : cached;
        }
        BakedModel resolved = lookup.get(equipmentCategoryModelId(id, def.category()));
        if (resolved == null) {
            resolved = lookup.get(ResourceLocation.fromNamespaceAndPath(
                    id.getNamespace(), EQUIPMENT_PREFIX + id.getPath()));
        }
        if (resolved == null) {
            resolved = lookup.get(def.texture());
        }
        cache.put(id, resolved != null ? resolved : missSentinel);
        return resolved;
    }

    private static ResourceLocation riggingCoreModelId(ResourceLocation shipId) {
        return ResourceLocation.fromNamespaceAndPath(shipId.getNamespace(), RIGGING_CORE_PREFIX + shipId.getPath());
    }

    private static ResourceLocation coreTemplateId(String name) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, RIGGING_CORE_TEMPLATE_PREFIX + name);
    }

    private static ResourceLocation coreBadgeId(ShipType type) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, RIGGING_CORE_BADGE_PREFIX + type.path());
    }

    private static ResourceLocation equipmentCategoryModelId(ResourceLocation equipmentId, EquipmentCategory category) {
        return ResourceLocation.fromNamespaceAndPath(
                equipmentId.getNamespace(), EQUIPMENT_PREFIX + category.path() + "/" + equipmentId.getPath());
    }

    // 对齐 BLOCK 顶点格式，将图层四顶点的 Z 坐标围绕中心面 z=0.5 对称外扩，保持前后两面及侧边水密且零 Z-fighting。
    public static int[] expandQuadVerticesZ(int[] src, float halfExpandZ) {
        int[] dst = src.clone();
        if (halfExpandZ == 0.0F) {
            return dst;
        }
        int stride = IQuadTransformer.STRIDE;
        int zOffset = IQuadTransformer.POSITION + 2;
        for (int v = 0; v < 4; v++) {
            int idx = v * stride + zOffset;
            float z = Float.intBitsToFloat(dst[idx]);
            float shifted = z < 0.5F ? (z - halfExpandZ) : (z + halfExpandZ);
            dst[idx] = Float.floatToRawIntBits(shifted);
        }
        return dst;
    }

    private static final class CompositeBuilder {
        private static final RandomSource FIXED_RANDOM = RandomSource.create(42L);
        private final List<BakedQuad> unculled = new ArrayList<>();
        private final EnumMap<Direction, List<BakedQuad>> sided = new EnumMap<>(Direction.class);

        void addLayer(@Nullable BakedModel model, int tintIndex, float halfExpandZ) {
            if (model == null) return;
            for (BakedQuad q : model.getQuads(null, null, FIXED_RANDOM, ModelData.EMPTY, null)) {
                unculled.add(cloneQuad(q, tintIndex, halfExpandZ));
            }
            for (Direction dir : Direction.values()) {
                List<BakedQuad> dirQuads = model.getQuads(null, dir, FIXED_RANDOM, ModelData.EMPTY, null);
                if (!dirQuads.isEmpty()) {
                    List<BakedQuad> target = sided.computeIfAbsent(dir, k -> new ArrayList<>());
                    for (BakedQuad q : dirQuads) {
                        target.add(cloneQuad(q, tintIndex, halfExpandZ));
                    }
                }
            }
        }

        BakedModel build(BakedModel delegate) {
            Map<Direction, List<BakedQuad>> frozenSided = new EnumMap<>(Direction.class);
            for (var e : sided.entrySet()) {
                frozenSided.put(e.getKey(), List.copyOf(e.getValue()));
            }
            return new CompositeRiggingCoreModel(delegate, List.copyOf(unculled), frozenSided);
        }

        private static BakedQuad cloneQuad(BakedQuad quad, int tintIndex, float halfExpandZ) {
            int[] verts = expandQuadVerticesZ(quad.getVertices(), halfExpandZ);
            return new BakedQuad(verts, tintIndex, quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
        }
    }

    private static final class CompositeRiggingCoreModel extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> unculledQuads;
        private final Map<Direction, List<BakedQuad>> sidedQuads;

        CompositeRiggingCoreModel(BakedModel delegate, List<BakedQuad> unculledQuads,
                                  Map<Direction, List<BakedQuad>> sidedQuads) {
            super(delegate);
            this.unculledQuads = unculledQuads;
            this.sidedQuads = sidedQuads;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return side == null ? unculledQuads : sidedQuads.getOrDefault(side, List.of());
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData extraData, @Nullable RenderType renderType) {
            return side == null ? unculledQuads : sidedQuads.getOrDefault(side, List.of());
        }

        // 必须重写 applyTransform 与 getRenderPasses 返回自身，否则 NeoForge BakedModelWrapper 会委托给 originalModel（裸头像）直接剥壳丢弃所有合成图层。
        @Override
        public BakedModel applyTransform(ItemDisplayContext cameraTransformType, PoseStack poseStack, boolean applyLeftHandTransform) {
            this.originalModel.getTransforms().getTransform(cameraTransformType).apply(applyLeftHandTransform, poseStack);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
            return List.of(this);
        }
    }

    private static void collectJsonModels(ResourceManager resourceManager, String directory, Set<ResourceLocation> target) {
        Map<ResourceLocation, Resource> discovered = resourceManager.listResources(
                directory, loc -> loc.getPath().endsWith(".json"));
        for (ResourceLocation loc : discovered.keySet()) {
            String path = loc.getPath();
            if (path.startsWith("models/") && path.endsWith(".json")) {
                String modelPath = path.substring("models/".length(), path.length() - ".json".length());
                target.add(ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), modelPath));
            }
        }
    }
}
