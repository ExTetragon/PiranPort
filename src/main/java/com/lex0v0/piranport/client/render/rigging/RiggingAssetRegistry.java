package com.lex0v0.piranport.client.render.rigging;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.logging.ModLog;
import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 客户端舰装视觉资产注册表：支持 visuals.json 资源包覆写与 F3+T 热重载，按资源实际可用性逐级回退。
public final class RiggingAssetRegistry extends SimplePreparableReloadListener<RiggingAssetRegistry.VisualCatalog> {
    private static final Gson GSON = new Gson();
    private static final ResourceLocation VISUALS_FILE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging/visuals.json");

    public static final ResourceLocation DEFAULT_GEO = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/rigging/prototype_rigging.geo.json");
    public static final ResourceLocation DEFAULT_ANIM = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/rigging/prototype_rigging.animation.json");
    public static final ResourceLocation DEFAULT_TEX = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/rigging/prototype_rigging.png");

    private static final Map<Integer, String> DEFAULT_BONE_MAP = Map.of(
            0, "weapon_0", 1, "weapon_1", 2, "weapon_2",
            3, "weapon_3", 4, "weapon_4", 5, "weapon_5");

    private static final ResourceLocation WEAPON_MAIN_GUN = weaponId("main_gun_default");
    private static final ResourceLocation WEAPON_ITALIAN_381 = weaponId("italian_triple_381mm");
    private static final ResourceLocation WEAPON_TORPEDO = weaponId("torpedo_launcher_default");
    private static final ResourceLocation WEAPON_DEPTH_CHARGE = weaponId("depth_charge_projector_default");
    private static final ResourceLocation WEAPON_MISSILE = weaponId("missile_launcher_default");
    private static final ResourceLocation WEAPON_SECONDARY = weaponId("secondary_gun_default");
    private static final ResourceLocation WEAPON_AIRCRAFT = weaponId("aircraft_rack_default");

    private static final List<ResourceLocation> BUILTIN_WEAPON_MODELS = List.of(
            WEAPON_ITALIAN_381, WEAPON_MAIN_GUN, WEAPON_TORPEDO,
            WEAPON_DEPTH_CHARGE, WEAPON_MISSILE, WEAPON_SECONDARY, WEAPON_AIRCRAFT);

    // 必须位于所有默认常量之后初始化，避免 builtinDefaults() 读取到未初始化的 null 字段。
    public static final RiggingAssetRegistry INSTANCE = new RiggingAssetRegistry();

    private volatile VisualCatalog catalog = VisualCatalog.builtinDefaults();
    private final Set<ResourceLocation> warnedMissingAssets = ConcurrentHashMap.newKeySet();

    private RiggingAssetRegistry() {}

    public static List<ResourceLocation> defaultWeaponModels() {
        return BUILTIN_WEAPON_MODELS;
    }

    // 收集内置与当前资源包内 visuals.json 及 models/rigging/weapon/ 下声明的全部独立 3D 武器模型供烘焙注册。
    public Set<ResourceLocation> collectWeaponModelsForBaking(@Nullable ResourceManager resourceManager) {
        Set<ResourceLocation> ids = new LinkedHashSet<>(BUILTIN_WEAPON_MODELS);
        if (resourceManager != null) {
            VisualCatalog loaded = loadCatalog(resourceManager);
            ids.addAll(loaded.allWeaponModelIds());
            Map<ResourceLocation, Resource> discovered = resourceManager.listResources(
                    "models/rigging/weapon", loc -> loc.getPath().endsWith(".json"));
            for (ResourceLocation loc : discovered.keySet()) {
                String path = loc.getPath();
                if (path.startsWith("models/") && path.endsWith(".json")) {
                    String modelPath = path.substring("models/".length(), path.length() - ".json".length());
                    ids.add(ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), modelPath));
                }
            }
        }
        return ids;
    }

    public HullVisualDef resolveHull(@Nullable ResourceLocation shipId, @Nullable ShipType shipType, @Nullable ShipSize shipSize) {
        return resolveAvailableHull(shipId, shipType, shipSize, loc -> true);
    }

    // 按「舰名 -> 舰种 -> 船型 -> 内置通用」逐级校验几何模型实际可用性，单条资源包覆写错误不会导致整套舰装消失。
    public @Nullable HullVisualDef resolveAvailableHull(@Nullable ResourceLocation shipId,
                                                        @Nullable ShipType shipType,
                                                        @Nullable ShipSize shipSize,
                                                        Predicate<ResourceLocation> geoAvailable) {
        VisualCatalog current = this.catalog;
        ShipSize size = shipSize != null ? shipSize : (shipType != null ? shipType.size() : ShipSize.LARGE);
        List<HullVisualDef> candidates = new ArrayList<>(4);
        if (shipId != null) {
            HullVisualDef byShip = current.ships().get(shipId);
            if (byShip != null) candidates.add(byShip);
        }
        if (shipType != null) {
            HullVisualDef byType = current.shipTypes().get(shipType);
            if (byType != null) candidates.add(byType);
        }
        HullVisualDef bySize = current.shipSizes().get(size);
        if (bySize != null) candidates.add(bySize);
        candidates.add(HullVisualDef.defaultForSize(size));

        for (HullVisualDef def : candidates) {
            if (geoAvailable.test(def.geoModel())) {
                return def;
            }
            warnMissingAssetOnce(def.geoModel(), "geo model");
        }
        return null;
    }

    public @Nullable ModelResourceLocation resolveWeaponModel(@Nullable ResourceLocation equipmentModelId) {
        return resolveAvailableWeaponModel(equipmentModelId, mrl -> true);
    }

    // 按「具体型号 -> 装备类别」逐级校验烘焙模型可用性，型号覆写缺失时自动回退至类别默认模型。
    public @Nullable ModelResourceLocation resolveAvailableWeaponModel(@Nullable ResourceLocation equipmentModelId,
                                                                       Predicate<ModelResourceLocation> modelAvailable) {
        if (equipmentModelId == null) return null;
        VisualCatalog current = this.catalog;
        ResourceLocation direct = current.weaponModels().get(equipmentModelId);
        if (direct != null) {
            ModelResourceLocation directMrl = ModelResourceLocation.standalone(direct);
            if (modelAvailable.test(directMrl)) {
                return directMrl;
            }
            warnMissingAssetOnce(direct, "weapon model");
        }
        EquipmentDefinition def = EquipmentDefinitions.find(equipmentModelId).orElse(null);
        if (def == null) {
            return null;
        }
        ResourceLocation byCat = current.weaponCategories().get(def.category());
        if (byCat == null) {
            return null;
        }
        ModelResourceLocation catMrl = ModelResourceLocation.standalone(byCat);
        if (modelAvailable.test(catMrl)) {
            return catMrl;
        }
        warnMissingAssetOnce(byCat, "weapon model");
        return null;
    }

    public void warnMissingAssetOnce(ResourceLocation assetId, String kind) {
        if (warnedMissingAssets.add(assetId)) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER, "Missing rigging {} asset {}, skipping render safely", kind, assetId);
        }
    }

    @Override
    protected VisualCatalog prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return loadCatalog(resourceManager);
    }

    public VisualCatalog loadCatalog(ResourceManager resourceManager) {
        VisualCatalog defaults = VisualCatalog.builtinDefaults();
        List<Resource> resources = resourceManager.getResourceStack(VISUALS_FILE);
        if (resources.isEmpty()) {
            return defaults;
        }
        Map<ResourceLocation, HullVisualDef> ships = new HashMap<>(defaults.ships());
        Map<ShipType, HullVisualDef> shipTypes = new EnumMap<>(ShipType.class);
        shipTypes.putAll(defaults.shipTypes());
        Map<ShipSize, HullVisualDef> shipSizes = new EnumMap<>(ShipSize.class);
        shipSizes.putAll(defaults.shipSizes());
        Map<ResourceLocation, ResourceLocation> weaponModels = new HashMap<>(defaults.weaponModels());
        Map<EquipmentCategory, ResourceLocation> weaponCategories = new EnumMap<>(EquipmentCategory.class);
        weaponCategories.putAll(defaults.weaponCategories());

        for (Resource resource : resources) {
            try (BufferedReader reader = resource.openAsReader()) {
                JsonObject root = GsonHelper.fromJson(GSON, reader, JsonObject.class);
                if (root == null) continue;
                parseHulls(root, ships, shipTypes, shipSizes);
                parseWeapons(root, weaponModels, weaponCategories);
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.RIGGING_RENDER, "Failed to parse {}: {}", VISUALS_FILE, ex.getMessage());
            }
        }
        return new VisualCatalog(
                Map.copyOf(ships),
                Collections.unmodifiableMap(shipTypes),
                Collections.unmodifiableMap(shipSizes),
                Map.copyOf(weaponModels),
                Collections.unmodifiableMap(weaponCategories));
    }

    @Override
    protected void apply(VisualCatalog prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
        this.catalog = prepared;
        this.warnedMissingAssets.clear();
    }

    private static void parseHulls(JsonObject root,
                                   Map<ResourceLocation, HullVisualDef> ships,
                                   Map<ShipType, HullVisualDef> shipTypes,
                                   Map<ShipSize, HullVisualDef> shipSizes) {
        JsonObject hulls = GsonHelper.getAsJsonObject(root, "hulls", null);
        if (hulls == null) return;
        JsonObject sizeObj = GsonHelper.getAsJsonObject(hulls, "sizes", null);
        if (sizeObj != null) {
            for (var entry : sizeObj.entrySet()) {
                ShipSize size = parseEnum(ShipSize.class, entry.getKey());
                if (size != null && entry.getValue().isJsonObject()) {
                    shipSizes.put(size, parseHullDef(entry.getValue().getAsJsonObject(), HullVisualDef.defaultForSize(size)));
                }
            }
        }
        JsonObject typeObj = GsonHelper.getAsJsonObject(hulls, "types", null);
        if (typeObj != null) {
            for (var entry : typeObj.entrySet()) {
                ShipType type = parseEnum(ShipType.class, entry.getKey());
                if (type != null && entry.getValue().isJsonObject()) {
                    HullVisualDef fallback = shipSizes.getOrDefault(type.size(), HullVisualDef.defaultForSize(type.size()));
                    shipTypes.put(type, parseHullDef(entry.getValue().getAsJsonObject(), fallback));
                }
            }
        }
        JsonObject shipObj = GsonHelper.getAsJsonObject(hulls, "ships", null);
        if (shipObj != null) {
            for (var entry : shipObj.entrySet()) {
                ResourceLocation shipId = ResourceLocation.tryParse(entry.getKey());
                if (shipId != null && entry.getValue().isJsonObject()) {
                    ships.put(shipId, parseHullDef(entry.getValue().getAsJsonObject(), HullVisualDef.defaultForSize(ShipSize.LARGE)));
                }
            }
        }
    }

    private static HullVisualDef parseHullDef(JsonObject obj, HullVisualDef base) {
        ResourceLocation geo = parseLoc(obj, "geo", base.geoModel());
        ResourceLocation anim = parseLoc(obj, "animation", base.animation());
        ResourceLocation tex = parseLoc(obj, "texture", base.texture());
        float scale = GsonHelper.getAsFloat(obj, "scale", base.scale());
        float yawOffset = GsonHelper.getAsFloat(obj, "yawOffset", base.yawOffset());
        Map<Integer, String> boneMap = base.boneMap();
        if (obj.has("bones") && obj.get("bones").isJsonObject()) {
            Map<Integer, String> custom = new HashMap<>(base.boneMap());
            for (var e : obj.getAsJsonObject("bones").entrySet()) {
                try {
                    int idx = Integer.parseInt(e.getKey());
                    if (idx >= 0 && idx < 6 && e.getValue().isJsonPrimitive()) {
                        custom.put(idx, e.getValue().getAsString());
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            boneMap = Map.copyOf(custom);
        }
        return new HullVisualDef(geo, anim, tex, Math.clamp(scale, 0.25F, 2.5F), yawOffset, boneMap);
    }

    private static void parseWeapons(JsonObject root,
                                     Map<ResourceLocation, ResourceLocation> weaponModels,
                                     Map<EquipmentCategory, ResourceLocation> weaponCategories) {
        JsonObject weapons = GsonHelper.getAsJsonObject(root, "weapons", null);
        if (weapons == null) return;
        JsonObject catObj = GsonHelper.getAsJsonObject(weapons, "categories", null);
        if (catObj != null) {
            for (var entry : catObj.entrySet()) {
                EquipmentCategory cat = parseEnum(EquipmentCategory.class, entry.getKey());
                ResourceLocation model = parsePrimitiveLoc(entry.getValue());
                if (cat != null && model != null) {
                    weaponCategories.put(cat, model);
                }
            }
        }
        JsonObject modelObj = GsonHelper.getAsJsonObject(weapons, "models", null);
        if (modelObj != null) {
            for (var entry : modelObj.entrySet()) {
                ResourceLocation equipId = ResourceLocation.tryParse(entry.getKey());
                ResourceLocation model = parsePrimitiveLoc(entry.getValue());
                if (equipId != null && model != null) {
                    weaponModels.put(equipId, model);
                }
            }
        }
    }

    private static ResourceLocation parseLoc(JsonObject obj, String key, ResourceLocation fallback) {
        if (!obj.has(key)) return fallback;
        ResourceLocation parsed = parsePrimitiveLoc(obj.get(key));
        return parsed != null ? parsed : fallback;
    }

    private static @Nullable ResourceLocation parsePrimitiveLoc(JsonElement el) {
        if (el == null || !el.isJsonPrimitive()) return null;
        return ResourceLocation.tryParse(el.getAsString());
    }

    private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> type, String raw) {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static ResourceLocation weaponId(String name) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging/weapon/" + name);
    }

    public record HullVisualDef(
            ResourceLocation geoModel,
            ResourceLocation animation,
            ResourceLocation texture,
            float scale,
            float yawOffset,
            Map<Integer, String> boneMap) {

        public Map<String, Integer> reverseBoneMap() {
            Map<String, Integer> reverse = new HashMap<>(boneMap.size());
            for (var e : boneMap.entrySet()) {
                reverse.put(e.getValue(), e.getKey());
            }
            return reverse;
        }

        public static HullVisualDef defaultForSize(ShipSize size) {
            return new HullVisualDef(DEFAULT_GEO, DEFAULT_ANIM, DEFAULT_TEX,
                    RiggingMountLayout.defaultScale(size), 0.0F, DEFAULT_BONE_MAP);
        }
    }

    public record VisualCatalog(
            Map<ResourceLocation, HullVisualDef> ships,
            Map<ShipType, HullVisualDef> shipTypes,
            Map<ShipSize, HullVisualDef> shipSizes,
            Map<ResourceLocation, ResourceLocation> weaponModels,
            Map<EquipmentCategory, ResourceLocation> weaponCategories) {

        public static VisualCatalog builtinDefaults() {
            Map<ShipSize, HullVisualDef> sizes = new EnumMap<>(ShipSize.class);
            for (ShipSize size : ShipSize.values()) {
                sizes.put(size, HullVisualDef.defaultForSize(size));
            }
            Map<EquipmentCategory, ResourceLocation> cats = new EnumMap<>(EquipmentCategory.class);
            cats.put(EquipmentCategory.MAIN_GUN, WEAPON_MAIN_GUN);
            cats.put(EquipmentCategory.TORPEDO_LAUNCHER, WEAPON_TORPEDO);
            cats.put(EquipmentCategory.DEPTH_CHARGE_PROJECTOR, WEAPON_DEPTH_CHARGE);
            cats.put(EquipmentCategory.MISSILE_LAUNCHER, WEAPON_MISSILE);
            cats.put(EquipmentCategory.SECONDARY_GUN, WEAPON_SECONDARY);
            cats.put(EquipmentCategory.FIGHTER, WEAPON_AIRCRAFT);
            cats.put(EquipmentCategory.BOMBER, WEAPON_AIRCRAFT);
            cats.put(EquipmentCategory.TORPEDO_BOMBER, WEAPON_AIRCRAFT);
            cats.put(EquipmentCategory.RECONNAISSANCE_AIRCRAFT, WEAPON_AIRCRAFT);
            Map<ResourceLocation, ResourceLocation> models = Map.of(
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "italian_triple_381mm"), WEAPON_ITALIAN_381);
            return new VisualCatalog(Map.of(), Map.of(), Collections.unmodifiableMap(sizes), models, Collections.unmodifiableMap(cats));
        }

        public Set<ResourceLocation> allWeaponModelIds() {
            Set<ResourceLocation> all = new LinkedHashSet<>(BUILTIN_WEAPON_MODELS);
            all.addAll(weaponModels.values());
            all.addAll(weaponCategories.values());
            return all;
        }
    }
}
