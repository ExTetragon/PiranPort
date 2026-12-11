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
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

// 零 Mixin 动态物品图标路由器：支持舰装核心与耐久装备的运行时动态合模（仅 GUI 态垫底共享 64×64 D1 稀有度斜光底板，耐久装备另附 S1 零贴图偏移柔影；非 GUI 维持纯八角勋章/纯 32×32 裸装备）。
public final class DynamicIdentityItemModel extends BakedModelWrapper<BakedModel> {
    private static final String RIGGING_CORE_PREFIX = "item/rigging_core/";
    private static final String RIGGING_CORE_TEMPLATE_PREFIX = "item/rigging_core/template/";
    private static final String RIGGING_CORE_BADGE_PREFIX = "item/rigging_core/badge/";
    private static final String EQUIPMENT_PREFIX = "item/equipment/";
    private static final String RARITY_BG_PREFIX = "item/rarity/";

    private static final ResourceLocation FRAME_BG_ID = coreTemplateId("frame_bg");
    private static final ResourceLocation FRAME_RIM_TINT_ID = coreTemplateId("frame_rim_tint");
    private static final ResourceLocation FRAME_RIM_SPEC_ID = coreTemplateId("frame_rim_spec");
    private static final ResourceLocation FRAME_T4_ACCENT_ID = coreTemplateId("frame_t4_accent");
    private static final ResourceLocation DORMANT_EMBLEM_ID = coreTemplateId("dormant_emblem");

    // 对称 Z 轴微膨层序（围绕 z = 0.5 中心面双向外扩，彻底消除正背面及 3D 掉落物共面 Z-fighting）。
    private static final float Z_EXPAND_SLOT_BG = 0.000F;
    private static final float Z_EXPAND_BG = 0.0015F;
    private static final float Z_EXPAND_PORTRAIT = 0.003F;
    private static final float Z_EXPAND_RIM_TINT = 0.005F;
    private static final float Z_EXPAND_RIM_SPEC = 0.006F;
    private static final float Z_EXPAND_T4_ACCENT = 0.0075F;
    private static final float Z_EXPAND_BADGE = 0.009F;

    // 严格白名单槽位底板作用域：仅在容器 Slot、快捷栏、JEI 与显式包裹的自绘槽位渲染期间开启星级底板与 S1 柔影；光标抓取浮空件、创造栏标签页与指南图标自动回退裸图。
    private static final ThreadLocal<int[]> SLOT_BACKDROP_DEPTH = ThreadLocal.withInitial(() -> new int[1]);
    private static final SlotBackdropScope SLOT_BACKDROP_SCOPE = DynamicIdentityItemModel::exitSlotBackdrop;

    @FunctionalInterface
    public interface SlotBackdropScope extends AutoCloseable {
        @Override
        void close();
    }

    public static SlotBackdropScope withSlotBackdrop() {
        SLOT_BACKDROP_DEPTH.get()[0]++;
        return SLOT_BACKDROP_SCOPE;
    }

    public static boolean isSlotBackdropEnabled() {
        return SLOT_BACKDROP_DEPTH.get()[0] > 0;
    }

    private static void exitSlotBackdrop() {
        int[] depth = SLOT_BACKDROP_DEPTH.get();
        if (depth[0] > 0) {
            depth[0]--;
        }
    }

    // S1 装备 GUI 零贴图偏移柔影参数（64×64 格向右/下偏移 1px = 32×32 的 +0.5 格，冷暗蓝 #101624 @ 36% 不透明度，裁切于满铺底板 [0, 1] 内）。
    static final float EQUIPMENT_SHADOW_SHIFT_X = 1.0F / 64.0F;
    static final float EQUIPMENT_SHADOW_SHIFT_Y = -1.0F / 64.0F;
    static final float SLOT_PLATE_MIN = 0.0F;
    static final float SLOT_PLATE_MAX = 1.0F;
    static final int EQUIPMENT_SHADOW_ABGR = FastColor.ABGR32.color(0x5C, 0x24, 0x16, 0x10);

    // 专用稀有度外框染色索引（避开原版 item/generated layer0 默认 tintIndex=0，防止异常回退裸头像时把边框色染到立绘上）。
    public static final int FRAME_RIM_TINT_INDEX = 1;

    private static final int TINT_DORMANT = 0xFF7E8FA6;
    private static final int TINT_T1 = 0xFF6CC8FF;
    private static final int TINT_T2 = 0xFFD494FF;
    private static final int TINT_T3 = 0xFFFFD44A;
    private static final int TINT_T4 = 0xFFFF72B0;

    private final ItemOverrides dynamicOverrides;

    private record CoreCompositeKey(ResourceLocation shipId, ShipType type, NavalTier tier) {}

    private record EquipmentCompositeKey(ResourceLocation equipmentId, NavalTier tier) {}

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
        for (NavalTier tier : NavalTier.values()) {
            ids.add(raritySlotBackgroundId(tier));
        }
        for (EquipmentDefinition def : EquipmentDefinitions.BUILTINS) {
            ids.add(equipmentCategoryModelId(def.id(), def.category()));
        }
        if (resourceManager != null) {
            collectJsonModels(resourceManager, "models/item/rigging_core", ids);
            collectJsonModels(resourceManager, "models/item/equipment", ids);
            collectJsonModels(resourceManager, "models/item/rarity", ids);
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
        Map<ResourceLocation, BakedModel> rarityBgSubModels = new HashMap<>();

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
            } else if (path.startsWith(RARITY_BG_PREFIX)) {
                rarityBgSubModels.put(key.id(), baked);
            }
        }

        Map<ResourceLocation, BakedModel> coreLookup = Map.copyOf(coreSubModels);
        Map<ResourceLocation, BakedModel> equipLookup = Map.copyOf(equipmentSubModels);
        Map<ResourceLocation, BakedModel> rarityBgLookup = Map.copyOf(rarityBgSubModels);
        CoreTemplates templates = new CoreTemplates(
                coreLookup.get(FRAME_BG_ID),
                coreLookup.get(FRAME_RIM_TINT_ID),
                coreLookup.get(FRAME_RIM_SPEC_ID),
                coreLookup.get(FRAME_T4_ACCENT_ID),
                coreLookup.get(DORMANT_EMBLEM_ID));
        Map<CoreCompositeKey, BakedModel> coreCompositeCache = new ConcurrentHashMap<>();
        Map<EquipmentCompositeKey, BakedModel> equipCompositeCache = new ConcurrentHashMap<>();

        ModelResourceLocation coreRootKey = ModelResourceLocation.inventory(ModItems.RIGGING_CORE.getId());
        BakedModel coreRoot = models.get(coreRootKey);
        if (coreRoot != null && coreRoot != missing) {
            BakedModel dormantFallback = buildDormantCoreComposite(coreRoot, templates);
            models.put(coreRootKey, new DynamicIdentityItemModel(dormantFallback,
                    stack -> resolveRiggingCore(stack, coreLookup, rarityBgLookup, templates, coreCompositeCache, missing)));
        }

        for (EquipmentCategory category : EquipmentCategory.values()) {
            if (category == EquipmentCategory.QUICK_REPAIR || category == EquipmentCategory.DAMAGE_CONTROL) {
                continue;
            }
            ModelResourceLocation rootKey = ModelResourceLocation.inventory(
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, category.path()));
            BakedModel root = models.get(rootKey);
            if (root != null && root != missing) {
                models.put(rootKey, new DynamicIdentityItemModel(root,
                        stack -> resolveEquipment(stack, equipLookup, rarityBgLookup, equipCompositeCache, missing)));
            }
        }
    }

    private static @Nullable BakedModel resolveRiggingCore(ItemStack stack, Map<ResourceLocation, BakedModel> lookup,
                                                           Map<ResourceLocation, BakedModel> rarityBgLookup,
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
        BakedModel resolved = buildShipCoreComposite(portrait, ship.type(), ship.tier(), lookup, rarityBgLookup, templates);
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
        return builder.build(fallbackBase, null);
    }

    private static void addShipCoreMedallionLayers(CompositeBuilder builder, BakedModel portrait, ShipType type,
                                                   NavalTier tier, Map<ResourceLocation, BakedModel> lookup,
                                                   CoreTemplates templates) {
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
    }

    private static BakedModel buildShipCoreComposite(BakedModel portrait, ShipType type, NavalTier tier,
                                                     Map<ResourceLocation, BakedModel> lookup,
                                                     Map<ResourceLocation, BakedModel> rarityBgLookup,
                                                     CoreTemplates templates) {
        if (!templates.ready()) {
            return portrait;
        }
        CompositeBuilder worldBuilder = new CompositeBuilder();
        addShipCoreMedallionLayers(worldBuilder, portrait, type, tier, lookup, templates);
        BakedModel worldModel = worldBuilder.build(portrait, null);
        BakedModel slotBg = rarityBgLookup.get(raritySlotBackgroundId(tier));
        if (slotBg == null) {
            return worldModel;
        }
        CompositeBuilder guiBuilder = new CompositeBuilder();
        guiBuilder.addLayer(slotBg, -1, Z_EXPAND_SLOT_BG);
        addShipCoreMedallionLayers(guiBuilder, portrait, type, tier, lookup, templates);
        return guiBuilder.build(portrait, worldModel);
    }

    private static BakedModel buildEquipmentComposite(BakedModel icon, NavalTier tier,
                                                      Map<ResourceLocation, BakedModel> rarityBgLookup) {
        BakedModel slotBg = rarityBgLookup.get(raritySlotBackgroundId(tier));
        if (slotBg == null) {
            return icon;
        }
        CompositeBuilder guiBuilder = new CompositeBuilder();
        guiBuilder.addLayer(slotBg, -1, Z_EXPAND_SLOT_BG);
        guiBuilder.addLayer(icon, -1, Z_EXPAND_PORTRAIT);
        return guiBuilder.build(icon, icon, buildEquipmentShadowPass(icon));
    }

    private static @Nullable BakedModel buildEquipmentShadowPass(BakedModel icon) {
        List<BakedQuad> unculled = new ArrayList<>();
        collectShadowQuads(icon.getQuads(null, null, CompositeBuilder.FIXED_RANDOM, ModelData.EMPTY, null), unculled);
        List<BakedQuad> south = new ArrayList<>();
        collectShadowQuads(icon.getQuads(null, Direction.SOUTH, CompositeBuilder.FIXED_RANDOM, ModelData.EMPTY, null), south);
        if (unculled.isEmpty() && south.isEmpty()) {
            return null;
        }
        Map<Direction, List<BakedQuad>> sided = south.isEmpty() ? Map.of() : Map.of(Direction.SOUTH, List.copyOf(south));
        return new ShadowPassModel(icon, List.copyOf(unculled), sided);
    }

    private static void collectShadowQuads(List<BakedQuad> source, List<BakedQuad> target) {
        for (BakedQuad quad : source) {
            if (quad.getDirection() != Direction.SOUTH) {
                continue;
            }
            int[] shifted = buildEquipmentShadowQuadVertices(
                    quad.getVertices(), EQUIPMENT_SHADOW_SHIFT_X, EQUIPMENT_SHADOW_SHIFT_Y,
                    SLOT_PLATE_MIN, SLOT_PLATE_MAX, Z_EXPAND_BG, EQUIPMENT_SHADOW_ABGR);
            if (shifted != null) {
                target.add(new BakedQuad(shifted, -1, Direction.SOUTH, quad.getSprite(), false));
            }
        }
    }

    private static @Nullable BakedModel resolveEquipment(ItemStack stack, Map<ResourceLocation, BakedModel> lookup,
                                                         Map<ResourceLocation, BakedModel> rarityBgLookup,
                                                         Map<EquipmentCompositeKey, BakedModel> cache,
                                                         BakedModel missSentinel) {
        EquipmentDefinition def = EquipmentRules.definition(stack).orElse(null);
        if (def == null) {
            return null;
        }
        ResourceLocation id = def.id();
        EquipmentCompositeKey key = new EquipmentCompositeKey(id, def.tier());
        BakedModel cached = cache.get(key);
        if (cached != null) {
            return cached == missSentinel ? null : cached;
        }
        BakedModel icon = lookup.get(equipmentCategoryModelId(id, def.category()));
        if (icon == null) {
            icon = lookup.get(ResourceLocation.fromNamespaceAndPath(
                    id.getNamespace(), EQUIPMENT_PREFIX + id.getPath()));
        }
        if (icon == null) {
            icon = lookup.get(def.texture());
        }
        if (icon == null) {
            cache.put(key, missSentinel);
            return null;
        }
        BakedModel resolved = buildEquipmentComposite(icon, def.tier(), rarityBgLookup);
        cache.put(key, resolved);
        return resolved;
    }

    public static ResourceLocation raritySlotBackgroundId(NavalTier tier) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, RARITY_BG_PREFIX + "slot_bg_" + tier.stars());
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

    // 将正面轴对齐物品图层 Quad 平移并按比例 UV 裁切至有效稀有度底板范围内，同时写入 ABGR 半透暗影顶点色与微膨 Z 值；非正面或完全裁空返回 null。
    public static int @Nullable [] buildEquipmentShadowQuadVertices(int[] src, float shiftX, float shiftY,
                                                                    float minBound, float maxBound,
                                                                    float halfExpandZ, int abgrColor) {
        int stride = IQuadTransformer.STRIDE;
        int posOff = IQuadTransformer.POSITION;
        int colOff = IQuadTransformer.COLOR;
        int uvOff = IQuadTransformer.UV0;
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (int v = 0; v < 4; v++) {
            int base = v * stride;
            float x = Float.intBitsToFloat(src[base + posOff]);
            float y = Float.intBitsToFloat(src[base + posOff + 1]);
            float z = Float.intBitsToFloat(src[base + posOff + 2]);
            if (z <= 0.5F) {
                return null;
            }
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
        }
        float spanX = maxX - minX;
        float spanY = maxY - minY;
        if (spanX <= 1.0E-6F || spanY <= 1.0E-6F) {
            return null;
        }
        float uMin = 0.0F;
        float uMax = 0.0F;
        float vMin = 0.0F;
        float vMax = 0.0F;
        int cMinX = 0;
        int cMaxX = 0;
        int cMinY = 0;
        int cMaxY = 0;
        for (int v = 0; v < 4; v++) {
            int base = v * stride;
            float x = Float.intBitsToFloat(src[base + posOff]);
            float y = Float.intBitsToFloat(src[base + posOff + 1]);
            float u = Float.intBitsToFloat(src[base + uvOff]);
            float texV = Float.intBitsToFloat(src[base + uvOff + 1]);
            if (Math.abs(x - minX) <= 1.0E-5F) { uMin += u; cMinX++; }
            if (Math.abs(x - maxX) <= 1.0E-5F) { uMax += u; cMaxX++; }
            if (Math.abs(y - minY) <= 1.0E-5F) { vMin += texV; cMinY++; }
            if (Math.abs(y - maxY) <= 1.0E-5F) { vMax += texV; cMaxY++; }
        }
        if (cMinX != 2 || cMaxX != 2 || cMinY != 2 || cMaxY != 2) {
            return null;
        }
        uMin *= 0.5F;
        uMax *= 0.5F;
        vMin *= 0.5F;
        vMax *= 0.5F;

        float outMinX = Math.clamp(minX + shiftX, minBound, maxBound);
        float outMaxX = Math.clamp(maxX + shiftX, minBound, maxBound);
        float outMinY = Math.clamp(minY + shiftY, minBound, maxBound);
        float outMaxY = Math.clamp(maxY + shiftY, minBound, maxBound);
        if (outMaxX - outMinX <= 1.0E-6F || outMaxY - outMinY <= 1.0E-6F) {
            return null;
        }

        int[] dst = src.clone();
        for (int v = 0; v < 4; v++) {
            int base = v * stride;
            float x = Float.intBitsToFloat(src[base + posOff]);
            float y = Float.intBitsToFloat(src[base + posOff + 1]);
            float z = Float.intBitsToFloat(src[base + posOff + 2]);
            float cx = Math.clamp(x + shiftX, minBound, maxBound);
            float cy = Math.clamp(y + shiftY, minBound, maxBound);
            float tx = (cx - shiftX - minX) / spanX;
            float ty = (cy - shiftY - minY) / spanY;
            dst[base + posOff] = Float.floatToRawIntBits(cx);
            dst[base + posOff + 1] = Float.floatToRawIntBits(cy);
            dst[base + posOff + 2] = Float.floatToRawIntBits(z + halfExpandZ);
            dst[base + colOff] = abgrColor;
            dst[base + uvOff] = Float.floatToRawIntBits(uMin + tx * (uMax - uMin));
            dst[base + uvOff + 1] = Float.floatToRawIntBits(vMin + ty * (vMax - vMin));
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

        BakedModel build(BakedModel delegate, @Nullable BakedModel nonGuiDelegate) {
            return build(delegate, nonGuiDelegate, null);
        }

        BakedModel build(BakedModel delegate, @Nullable BakedModel nonGuiDelegate, @Nullable BakedModel extraGuiPass) {
            Map<Direction, List<BakedQuad>> frozenSided = new EnumMap<>(Direction.class);
            for (var e : sided.entrySet()) {
                frozenSided.put(e.getKey(), List.copyOf(e.getValue()));
            }
            return new CompositeRiggingCoreModel(delegate, List.copyOf(unculled), frozenSided, nonGuiDelegate, extraGuiPass);
        }

        private static BakedQuad cloneQuad(BakedQuad quad, int tintIndex, float halfExpandZ) {
            int[] verts = expandQuadVerticesZ(quad.getVertices(), halfExpandZ);
            return new BakedQuad(verts, tintIndex, quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
        }
    }

    private static final class CompositeRiggingCoreModel extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> unculledQuads;
        private final Map<Direction, List<BakedQuad>> sidedQuads;
        private final @Nullable BakedModel nonGuiDelegate;
        private final @Nullable BakedModel extraGuiPass;

        CompositeRiggingCoreModel(BakedModel delegate, List<BakedQuad> unculledQuads,
                                  Map<Direction, List<BakedQuad>> sidedQuads,
                                  @Nullable BakedModel nonGuiDelegate) {
            this(delegate, unculledQuads, sidedQuads, nonGuiDelegate, null);
        }

        CompositeRiggingCoreModel(BakedModel delegate, List<BakedQuad> unculledQuads,
                                  Map<Direction, List<BakedQuad>> sidedQuads,
                                  @Nullable BakedModel nonGuiDelegate,
                                  @Nullable BakedModel extraGuiPass) {
            super(delegate);
            this.unculledQuads = unculledQuads;
            this.sidedQuads = sidedQuads;
            this.nonGuiDelegate = nonGuiDelegate;
            this.extraGuiPass = extraGuiPass;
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

        // 必须重写 applyTransform 与 getRenderPasses 防止 BakedModelWrapper 剥壳；仅在 GUI 且处于槽位白名单作用域内时保留底板与装备偏移暗影，光标浮空抓取物与非 GUI 切回裸图。
        @Override
        public BakedModel applyTransform(ItemDisplayContext cameraTransformType, PoseStack poseStack, boolean applyLeftHandTransform) {
            this.originalModel.getTransforms().getTransform(cameraTransformType).apply(applyLeftHandTransform, poseStack);
            boolean showBackdrop = cameraTransformType == ItemDisplayContext.GUI && isSlotBackdropEnabled();
            return (!showBackdrop && nonGuiDelegate != null) ? nonGuiDelegate : this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
            return extraGuiPass != null ? List.of(this, extraGuiPass) : List.of(this);
        }
    }

    private static final class ShadowPassModel extends BakedModelWrapper<BakedModel> {
        private static final List<RenderType> SHADOW_RENDER_TYPES = List.of(Sheets.translucentItemSheet());
        private final List<BakedQuad> unculledQuads;
        private final Map<Direction, List<BakedQuad>> sidedQuads;

        ShadowPassModel(BakedModel delegate, List<BakedQuad> unculledQuads, Map<Direction, List<BakedQuad>> sidedQuads) {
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

        @Override
        public List<RenderType> getRenderTypes(ItemStack itemStack, boolean fabulous) {
            return SHADOW_RENDER_TYPES;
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
