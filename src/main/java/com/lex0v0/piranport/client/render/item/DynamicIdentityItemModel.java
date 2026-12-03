package com.lex0v0.piranport.client.render.item;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.registry.ModItems;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.Nullable;

// 零 Mixin 动态物品图标路由器：基于运行期数据组件按命名空间查找独立烘焙子模型，彻底取代静态 overrides 数组。
public final class DynamicIdentityItemModel extends BakedModelWrapper<BakedModel> {
    private static final String RIGGING_CORE_PREFIX = "item/rigging_core/";
    private static final String EQUIPMENT_PREFIX = "item/equipment/";

    private final ItemOverrides dynamicOverrides;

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

    // 扫描所有命名空间资源包中的舰装核心与装备图标子模型，并补充内置兜底清单供 RegisterAdditional 烘焙。
    public static Set<ResourceLocation> collectItemModelsForBaking(@Nullable ResourceManager resourceManager) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (ShipDefinition ship : ShipDefinitions.BUILTINS) {
            ids.add(riggingCoreModelId(ship.id()));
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

    // 在模型烘焙结束后包装舰装核心与 13 类耐久装备根模型，使其按数据组件动态分发图标。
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
        Map<ResourceLocation, BakedModel> coreDirectCache = new HashMap<>();
        Map<ResourceLocation, BakedModel> equipDirectCache = new HashMap<>();

        ModelResourceLocation coreRootKey = ModelResourceLocation.inventory(ModItems.RIGGING_CORE.getId());
        BakedModel coreRoot = models.get(coreRootKey);
        if (coreRoot != null && coreRoot != missing) {
            models.put(coreRootKey, new DynamicIdentityItemModel(coreRoot, stack -> resolveRiggingCore(stack, coreLookup, coreDirectCache, missing)));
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
                                                           Map<ResourceLocation, BakedModel> cache, BakedModel missSentinel) {
        ShipDefinition ship = RiggingCoreRules.definition(stack).orElse(null);
        if (ship == null) {
            return null;
        }
        ResourceLocation id = ship.id();
        BakedModel cached = cache.get(id);
        if (cached != null) {
            return cached == missSentinel ? null : cached;
        }
        BakedModel resolved = lookup.get(riggingCoreModelId(id));
        cache.put(id, resolved != null ? resolved : missSentinel);
        return resolved;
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

    private static ResourceLocation equipmentCategoryModelId(ResourceLocation equipmentId, EquipmentCategory category) {
        return ResourceLocation.fromNamespaceAndPath(
                equipmentId.getNamespace(), EQUIPMENT_PREFIX + category.path() + "/" + equipmentId.getPath());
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
