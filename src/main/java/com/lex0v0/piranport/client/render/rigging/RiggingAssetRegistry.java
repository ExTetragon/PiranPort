package com.lex0v0.piranport.client.render.rigging;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.data.CodecDataLoader;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.render.abyssal.AbyssalShipEntityRenderer;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalMountPoints;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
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

// 客户端舰装视觉资产注册表：支持 visuals.json 资源包覆写（含背部偏移、第一人称配置与舰娘本体预留）与 F3+T 热重载。
public final class RiggingAssetRegistry extends SimplePreparableReloadListener<RiggingAssetRegistry.VisualCatalog> {
    private static final ResourceLocation VISUALS_FILE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging/visuals.json");

    public static final ResourceLocation DEFAULT_GEO = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/rigging/prototype_rigging.geo.json");
    public static final ResourceLocation DEFAULT_ANIM = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/rigging/prototype_rigging.animation.json");
    public static final ResourceLocation DEFAULT_TEX = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/rigging/prototype_rigging.png");
    public static final ResourceLocation DEFAULT_ABYSSAL_RIGGING_ANIM = ResourceLocation.fromNamespaceAndPath(
            PiranPort.MODID, "animations/rigging/abyssal_rigging_common.animation.json");
    public static final float DEFAULT_BACK_OFFSET_X = 0.0F;
    public static final float DEFAULT_BACK_OFFSET_Y = 0.36F;
    public static final float DEFAULT_BACK_OFFSET_Z = 0.24F;
    public static final String DEFAULT_RIGGING_ANCHOR_BONE = "rigging_anchor";

    private static final Set<String> DEFAULT_FP_HIDDEN_BONES = Set.of("hull_base", "stack", "radar_mast");
    private static final Map<Integer, String> DEFAULT_BONE_MAP = Map.of(
            0, "weapon_0", 1, "weapon_1", 2, "weapon_2",
            3, "weapon_3", 4, "weapon_4", 5, "weapon_5");
    private static final Map<String, Integer> DEFAULT_REVERSE_BONE_MAP = Map.of(
            "weapon_0", 0, "weapon_1", 1, "weapon_2", 2,
            "weapon_3", 3, "weapon_4", 4, "weapon_5", 5);
    private static final Map<Map<Integer, String>, Map<String, Integer>> REVERSE_BONE_CACHE = new ConcurrentHashMap<>();

    private static final ResourceLocation WEAPON_MAIN_GUN = weaponId("main_gun_default");
    private static final ResourceLocation WEAPON_MAIN_GUN_SINGLE = weaponId("main_gun_single");
    private static final ResourceLocation WEAPON_MAIN_GUN_TWIN = weaponId("main_gun_twin");
    private static final ResourceLocation WEAPON_MAIN_GUN_TRIPLE = weaponId("main_gun_triple");
    private static final ResourceLocation WEAPON_MAIN_GUN_QUAD = weaponId("main_gun_quad");
    private static final ResourceLocation WEAPON_ITALIAN_381 = weaponId("italian_triple_381mm");
    private static final ResourceLocation WEAPON_COILGUN = weaponId("experimental_coilgun");
    private static final ResourceLocation WEAPON_US_MK6 = weaponId("us_triple_mk6_16in");
    private static final ResourceLocation WEAPON_MK10_SAM = weaponId("mk10_launcher");
    private static final ResourceLocation WEAPON_IJN_610 = weaponId("japanese_sextuple_610mm");
    private static final ResourceLocation WEAPON_HEDGEHOG = weaponId("hedgehog_projector");
    private static final ResourceLocation WEAPON_TORPEDO = weaponId("torpedo_launcher_default");
    private static final ResourceLocation WEAPON_DEPTH_CHARGE = weaponId("depth_charge_projector_default");
    private static final ResourceLocation WEAPON_MISSILE = weaponId("missile_launcher_default");
    private static final ResourceLocation WEAPON_SECONDARY = weaponId("secondary_gun_default");
    private static final ResourceLocation WEAPON_AIRCRAFT = weaponId("aircraft_rack_default");

    private static final List<ResourceLocation> BUILTIN_WEAPON_MODELS = List.of(
            WEAPON_MAIN_GUN_SINGLE, WEAPON_MAIN_GUN_TWIN, WEAPON_MAIN_GUN_TRIPLE, WEAPON_MAIN_GUN_QUAD,
            WEAPON_MAIN_GUN, WEAPON_TORPEDO, WEAPON_DEPTH_CHARGE, WEAPON_MISSILE, WEAPON_SECONDARY, WEAPON_AIRCRAFT,
            WEAPON_ITALIAN_381, WEAPON_COILGUN, WEAPON_US_MK6, WEAPON_MK10_SAM, WEAPON_IJN_610, WEAPON_HEDGEHOG);
    private static final Map<ResourceLocation, ResourceLocation> BUILTIN_WEAPON_OVERRIDES = Map.of(
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "italian_triple_381mm"), WEAPON_ITALIAN_381,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "experimental_coilgun"), WEAPON_COILGUN,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "us_triple_mk6_16in"), WEAPON_US_MK6,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "mk10_launcher"), WEAPON_MK10_SAM,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "mk13_launcher"), WEAPON_MK10_SAM,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "japanese_sextuple_610mm"), WEAPON_IJN_610,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "type93_mod3_oxygen"), WEAPON_IJN_610,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "hedgehog_projector"), WEAPON_HEDGEHOG);
    private static final Map<Integer, ResourceLocation> BUILTIN_MAIN_GUN_BARRELS = Map.of(
            1, WEAPON_MAIN_GUN_SINGLE,
            2, WEAPON_MAIN_GUN_TWIN,
            3, WEAPON_MAIN_GUN_TRIPLE,
            4, WEAPON_MAIN_GUN_QUAD);
    private static final Map<EquipmentCategory, ResourceLocation> BUILTIN_WEAPON_CATEGORIES = Map.of(
            EquipmentCategory.MAIN_GUN, WEAPON_MAIN_GUN,
            EquipmentCategory.TORPEDO_LAUNCHER, WEAPON_TORPEDO,
            EquipmentCategory.DEPTH_CHARGE_PROJECTOR, WEAPON_DEPTH_CHARGE,
            EquipmentCategory.MISSILE_LAUNCHER, WEAPON_MISSILE,
            EquipmentCategory.SECONDARY_GUN, WEAPON_SECONDARY,
            EquipmentCategory.FIGHTER, WEAPON_AIRCRAFT,
            EquipmentCategory.BOMBER, WEAPON_AIRCRAFT,
            EquipmentCategory.TORPEDO_BOMBER, WEAPON_AIRCRAFT,
            EquipmentCategory.RECONNAISSANCE_AIRCRAFT, WEAPON_AIRCRAFT);

    // 必须位于所有默认常量之后初始化，避免 builtinDefaults() 读取到未初始化的 null 字段。
    public static final RiggingAssetRegistry INSTANCE = new RiggingAssetRegistry();

    private volatile VisualCatalog catalog = VisualCatalog.builtinDefaults();
    private final Set<ResourceLocation> warnedMissingAssets = ConcurrentHashMap.newKeySet();

    private RiggingAssetRegistry() {}

    // 收集内置与当前资源包内 visuals.json 及 models/rigging/weapon/ 下声明的全部独立 3D 武器模型供烘焙注册。
    public Set<ResourceLocation> collectWeaponModelsForBaking(@Nullable ResourceManager resourceManager) {
        Set<ResourceLocation> ids = new LinkedHashSet<>(BUILTIN_WEAPON_MODELS);
        if (resourceManager != null) {
            VisualCatalog loaded = loadCatalog(resourceManager);
            for (ResourceLocation id : loaded.allWeaponModelIds()) {
                if (resourceManager.getResource(id.withPath(path -> "models/" + path + ".json")).isPresent()) {
                    ids.add(id);
                }
            }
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

    // 先按舰名、舰种、船型选择配置，每级的国籍几何不可用时仍可使用该级通用几何。
    public @Nullable HullVisualDef resolveAvailableHull(@Nullable ResourceLocation shipId,
                                                        @Nullable ShipType shipType,
                                                        @Nullable ShipSize shipSize,
                                                        Predicate<ResourceLocation> geoAvailable) {
        return resolveAvailableHull(catalog, shipId, shipType, shipSize, geoAvailable);
    }

    @Nullable HullVisualDef resolveAvailableHull(VisualCatalog current, @Nullable ResourceLocation shipId,
                                                 @Nullable ShipType shipType, @Nullable ShipSize shipSize,
                                                 Predicate<ResourceLocation> geoAvailable) {
        ShipNationality nationality = nationalityOf(shipId);
        if (shipId != null) {
            HullVisualDef byShip = availableHull(current.ships().get(shipId), nationality, geoAvailable);
            if (byShip != null) return byShip;
        }
        if (shipType != null) {
            HullVisualDef byType = availableHull(current.shipTypes().get(shipType), nationality, geoAvailable);
            if (byType != null) return byType;
        }
        ShipSize size = shipSize != null ? shipSize : (shipType != null ? shipType.size() : ShipSize.LARGE);
        HullVisualDef bySize = availableHull(current.shipSizes().get(size), nationality, geoAvailable);
        return bySize != null ? bySize : availableHull(HullVisualDef.defaultForSize(size), nationality, geoAvailable);
    }

    private @Nullable HullVisualDef availableHull(@Nullable HullVisualDef def, @Nullable ShipNationality nationality,
                                                  Predicate<ResourceLocation> geoAvailable) {
        if (def == null) return null;
        ResourceLocation variant = nationality == null ? null : def.factionGeometries().get(nationality.path());
        if (variant != null) {
            if (geoAvailable.test(variant)) return def.withGeometry(variant);
            warnMissingAssetOnce(variant, "faction geo model");
        }
        if (geoAvailable.test(def.geoModel())) return def;
        warnMissingAssetOnce(def.geoModel(), "geo model");
        return null;
    }

    private static @Nullable ShipNationality nationalityOf(@Nullable ResourceLocation shipId) {
        ShipDefinition ship = shipId == null ? null : ShipDefinitions.byId(shipId);
        return ship == null ? null : ship.nationality();
    }

    // 贴图和几何各自回退，缺少其中一项不影响另一项。
    public ResourceLocation resolveHullTexture(HullVisualDef visual,
                                               @Nullable ResourceLocation shipId,
                                               Predicate<ResourceLocation> textureAvailable) {
        return visual == null ? DEFAULT_TEX : visual.resolveTexture(nationalityOf(shipId), textureAvailable);
    }

    // 解析深海 L2 通用背架（优先级：specs[specId] > classes[hullClass]；支持 Boss 按原型舰种复用对应背架）。
    public @Nullable AbyssalHullVisualDef resolveAvailableAbyssalHull(@Nullable ResourceLocation specId,
                                                                      @Nullable AbyssalHullClass hullClass,
                                                                      Predicate<ResourceLocation> geoAvailable) {
        return resolveAvailableAbyssalHull(this.catalog, specId, hullClass, geoAvailable);
    }

    public @Nullable AbyssalHullVisualDef resolveAvailableAbyssalHull(VisualCatalog catalog,
                                                                      @Nullable ResourceLocation specId,
                                                                      @Nullable AbyssalHullClass hullClass,
                                                                      Predicate<ResourceLocation> geoAvailable) {
        if (catalog == null) return null;
        List<AbyssalHullVisualDef> candidates = new ArrayList<>(3);
        if (specId != null) {
            AbyssalHullVisualDef bySpec = catalog.abyssalSpecs().get(specId);
            if (bySpec != null) candidates.add(bySpec);
        }
        if (hullClass != null) {
            AbyssalHullVisualDef byClass = catalog.abyssalClasses().get(hullClass);
            if (byClass != null) candidates.add(byClass);
            AbyssalHullClass sil = AbyssalMountPoints.effectiveSilhouette(hullClass, specId != null ? specId.getPath() : null);
            if (sil != hullClass) {
                AbyssalHullVisualDef bySil = catalog.abyssalClasses().get(sil);
                if (bySil != null) candidates.add(bySil);
            }
        }
        for (AbyssalHullVisualDef def : candidates) {
            if (geoAvailable.test(def.geoModel())) {
                return def;
            }
            warnMissingAssetOnce(def.geoModel(), "abyssal hull geo model");
        }
        return null;
    }

    public ResourceLocation resolveAbyssalHullTexture(AbyssalHullVisualDef def,
                                                      @Nullable AbyssalTier tier,
                                                      Predicate<ResourceLocation> textureAvailable) {
        return def.resolveTexture(tier, textureAvailable);
    }

    boolean hasCharacterVisuals() {
        return !this.catalog.characters().isEmpty();
    }

    public @Nullable CharacterVisualDef resolveCharacter(@Nullable ResourceLocation shipId) {
        if (shipId == null) return null;
        return this.catalog.characters().get(shipId);
    }

    // 解析在空舰载机外观：敌我隔离（敌对走 hostileModels -> hostileRoles -> 默认，友方走 models -> roles -> 默认）。
    public AircraftVisualDef resolveAircraft(@Nullable ResourceLocation equipmentId, AircraftRole role, boolean hostile) {
        return resolveAircraft(this.catalog, equipmentId, role, hostile);
    }

    public static AircraftVisualDef resolveAircraft(VisualCatalog catalog, @Nullable ResourceLocation equipmentId,
                                                    AircraftRole role, boolean hostile) {
        AircraftRole safeRole = role == null ? AircraftRole.FIGHTER : role;
        if (catalog != null) {
            if (hostile) {
                if (equipmentId != null) {
                    AircraftVisualDef byModel = catalog.hostileAircraftModels().get(equipmentId);
                    if (byModel != null) return byModel;
                }
                AircraftVisualDef byRole = catalog.hostileAircraftRoles().get(safeRole);
                if (byRole != null) return byRole;
            } else {
                if (equipmentId != null) {
                    AircraftVisualDef byModel = catalog.aircraftModels().get(equipmentId);
                    if (byModel != null) return byModel;
                }
                AircraftVisualDef byRole = catalog.aircraftRoles().get(safeRole);
                if (byRole != null) return byRole;
            }
        }
        return AircraftVisualDef.defaultFor(safeRole, hostile);
    }

    // Deck and tube renderers need the equipment-specific entry before their own slot fallback.
    @Nullable ResourceLocation equipmentModel(ResourceLocation equipmentId) {
        return catalog.weaponModels().get(equipmentId);
    }

    public @Nullable ModelResourceLocation resolveWeaponModel(@Nullable ResourceLocation equipmentModelId) {
        return resolveAvailableWeaponModel(equipmentModelId, mrl -> true);
    }

    // 按「具体型号 -> 主炮联装数（mainGunBarrels） -> 装备类别 -> 内置兜底」逐级校验烘焙模型可用性。
    public @Nullable ModelResourceLocation resolveAvailableWeaponModel(@Nullable ResourceLocation equipmentModelId,
                                                                       Predicate<ModelResourceLocation> modelAvailable) {
        return resolveAvailableWeaponModel(this.catalog, equipmentModelId, modelAvailable);
    }

    public @Nullable ModelResourceLocation resolveAvailableWeaponModel(VisualCatalog current,
                                                                       @Nullable ResourceLocation equipmentModelId,
                                                                       Predicate<ModelResourceLocation> modelAvailable) {
        if (equipmentModelId == null || current == null) return null;
        ResourceLocation direct = current.weaponModels().get(equipmentModelId);
        if (direct != null) {
            ModelResourceLocation directMrl = ModelResourceLocation.standalone(direct);
            if (modelAvailable.test(directMrl)) {
                return directMrl;
            }
            warnMissingAssetOnce(direct, "weapon model");
            ResourceLocation special = BUILTIN_WEAPON_OVERRIDES.get(equipmentModelId);
            if (special != null && !special.equals(direct)) {
                ModelResourceLocation fallback = ModelResourceLocation.standalone(special);
                if (modelAvailable.test(fallback)) return fallback;
            }
        }
        EquipmentDefinition def = EquipmentDefinitions.find(equipmentModelId).orElse(null);
        if (def == null) {
            return null;
        }
        if (def.category() == EquipmentCategory.MAIN_GUN && !current.mainGunBarrels().isEmpty()) {
            var specOpt = WeaponCombatCatalog.find(equipmentModelId);
            if (specOpt.isPresent()) {
                ResourceLocation byBarrel = current.mainGunBarrels().get(specOpt.get().barrels());
                if (byBarrel != null) {
                    ModelResourceLocation barrelMrl = ModelResourceLocation.standalone(byBarrel);
                    if (modelAvailable.test(barrelMrl)) return barrelMrl;
                    warnMissingAssetOnce(byBarrel, "weapon model");
                }
            }
        }
        ResourceLocation byCat = current.weaponCategories().get(def.category());
        if (byCat != null) {
            ModelResourceLocation catMrl = ModelResourceLocation.standalone(byCat);
            if (modelAvailable.test(catMrl)) return catMrl;
            warnMissingAssetOnce(byCat, "weapon model");
        }
        ResourceLocation builtin = BUILTIN_WEAPON_CATEGORIES.get(def.category());
        if (builtin == null || builtin.equals(byCat)) return null;
        ModelResourceLocation fallback = ModelResourceLocation.standalone(builtin);
        if (modelAvailable.test(fallback)) return fallback;
        warnMissingAssetOnce(builtin, "weapon model");
        return null;
    }

    public void warnMissingAssetOnce(ResourceLocation assetId, String kind) {
        if (warnedMissingAssets.add(assetId)) {
            ModLog.warn(ModLog.Event.RIGGING_RENDER,
                    "kind", kind, "asset", assetId, "reason", "Missing rigging asset, skipping render");
        }
    }

    @Override
    protected VisualCatalog prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return loadCatalog(resourceManager);
    }

    public VisualCatalog loadCatalog(ResourceManager resourceManager) {
        List<Resource> resources = resourceManager.getResourceStack(VISUALS_FILE);
        if (resources.isEmpty()) {
            return VisualCatalog.builtinDefaults();
        }
        List<JsonObject> roots = new ArrayList<>(resources.size());
        for (Resource resource : resources) {
            try (BufferedReader reader = resource.openAsReader()) {
                JsonObject root = GsonHelper.fromJson(CodecDataLoader.GSON, reader, JsonObject.class);
                if (root != null) roots.add(root);
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.RIGGING_RENDER, "file", VISUALS_FILE, "reason", ex.getMessage());
            }
        }
        return parseCatalogLayers(roots);
    }

    // 供零启动单元测试直接从 JSON 层解析 VisualCatalog（与资源包叠加语义完全一致）。
    public static VisualCatalog parseCatalogLayers(List<JsonObject> roots) {
        VisualCatalog defaults = VisualCatalog.builtinDefaults();
        if (roots == null || roots.isEmpty()) return defaults;
        Map<ResourceLocation, HullVisualDef> ships = new HashMap<>(defaults.ships());
        Map<ShipType, HullVisualDef> shipTypes = new EnumMap<>(ShipType.class);
        shipTypes.putAll(defaults.shipTypes());
        Map<ShipSize, HullVisualDef> shipSizes = new EnumMap<>(ShipSize.class);
        shipSizes.putAll(defaults.shipSizes());
        Map<ResourceLocation, ResourceLocation> weaponModels = new HashMap<>(defaults.weaponModels());
        Map<EquipmentCategory, ResourceLocation> weaponCategories = new EnumMap<>(EquipmentCategory.class);
        weaponCategories.putAll(defaults.weaponCategories());
        Map<Integer, ResourceLocation> mainGunBarrels = new HashMap<>(defaults.mainGunBarrels());
        Map<ResourceLocation, CharacterVisualDef> characters = new HashMap<>(defaults.characters());
        Map<ResourceLocation, AircraftVisualDef> aircraftModels = new HashMap<>(defaults.aircraftModels());
        Map<AircraftRole, AircraftVisualDef> aircraftRoles = new EnumMap<>(AircraftRole.class);
        aircraftRoles.putAll(defaults.aircraftRoles());
        Map<ResourceLocation, AircraftVisualDef> hostileAircraftModels = new HashMap<>(defaults.hostileAircraftModels());
        Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles = new EnumMap<>(AircraftRole.class);
        hostileAircraftRoles.putAll(defaults.hostileAircraftRoles());
        Map<AbyssalHullClass, AbyssalHullVisualDef> abyssalClasses = new EnumMap<>(AbyssalHullClass.class);
        abyssalClasses.putAll(defaults.abyssalClasses());
        Map<ResourceLocation, AbyssalHullVisualDef> abyssalSpecs = new HashMap<>(defaults.abyssalSpecs());

        List<JsonObject> hullLayers = new ArrayList<>();
        List<JsonObject> abyssalHullLayers = new ArrayList<>();
        for (JsonObject root : roots) {
            if (root == null) continue;
            JsonObject hulls = GsonHelper.getAsJsonObject(root, "hulls", null);
            if (hulls != null) hullLayers.add(hulls);
            JsonObject abHulls = GsonHelper.getAsJsonObject(root, "abyssalHulls", null);
            if (abHulls != null) abyssalHullLayers.add(abHulls);
            parseWeapons(root, weaponModels, weaponCategories, mainGunBarrels);
            parseCharacters(root, characters);
            parseAircraft(root, aircraftModels, aircraftRoles, hostileAircraftModels, hostileAircraftRoles);
        }
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "sizes", shipSizes,
                id -> parseEnum(ShipSize.class, id), HullVisualDef::defaultForSize, false);
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "types", shipTypes,
                id -> parseEnum(ShipType.class, id), type -> shipSizes.get(type.size()), false);
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "ships", ships,
                ResourceLocation::tryParse, id -> {
                    var ship = ShipDefinitions.byId(id);
                    return ship == null ? null : shipTypes.getOrDefault(ship.type(), shipSizes.get(ship.type().size()));
                }, true);
        for (JsonObject abHulls : abyssalHullLayers) parseAbyssalClasses(abHulls, abyssalClasses);
        for (JsonObject abHulls : abyssalHullLayers) parseAbyssalSpecs(abHulls, abyssalClasses, abyssalSpecs);
        return new VisualCatalog(
                Map.copyOf(ships),
                Collections.unmodifiableMap(shipTypes),
                Collections.unmodifiableMap(shipSizes),
                Map.copyOf(weaponModels),
                Collections.unmodifiableMap(weaponCategories),
                Map.copyOf(characters),
                Map.copyOf(aircraftModels),
                Collections.unmodifiableMap(aircraftRoles),
                Map.copyOf(hostileAircraftModels),
                Collections.unmodifiableMap(hostileAircraftRoles),
                Map.copyOf(mainGunBarrels),
                Collections.unmodifiableMap(abyssalClasses),
                Map.copyOf(abyssalSpecs));
    }

    @Override
    protected void apply(VisualCatalog prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
        this.catalog = prepared;
        this.warnedMissingAssets.clear();
        ShipgirlSkinResolver.clearCache();
        ShipgirlBodyRenderer.clearCache();
        AbyssalShipEntityRenderer.clearCache();
    }

    private static <K> void mergeHullSection(JsonObject hulls, String section, Map<K, HullVisualDef> target,
                                            java.util.function.Function<String, K> keyParser,
                                            java.util.function.Function<K, HullVisualDef> inherited,
                                            boolean isShipScope) {
        JsonElement entries = hulls.get(section);
        if (entries == null || !entries.isJsonObject()) return;
        for (var entry : entries.getAsJsonObject().entrySet()) {
            K key = keyParser.apply(entry.getKey());
            if (key == null || !entry.getValue().isJsonObject()) continue;
            HullVisualDef base = target.get(key);
            if (base == null) base = inherited.apply(key);
            if (base == null) continue;
            try {
                target.put(key, parseHullDef(entry.getValue().getAsJsonObject(), base, isShipScope));
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.RIGGING_RENDER,
                        "section", section, "hull", entry.getKey(), "reason", ex.getMessage());
            }
        }
    }

    private static Map<String, ResourceLocation> mergeFactionAssets(JsonElement assets,
                                                                      Map<String, ResourceLocation> base) {
        if (assets == null || !assets.isJsonObject()) return base;
        Map<String, ResourceLocation> merged = new HashMap<>(base);
        for (var entry : assets.getAsJsonObject().entrySet()) {
            String key = entry.getKey().trim().toLowerCase(Locale.ROOT);
            ResourceLocation asset = parsePrimitiveLoc(entry.getValue());
            if (!key.isEmpty() && asset != null) merged.put(key, asset);
        }
        return merged;
    }

    private static HullVisualDef parseHullDef(JsonObject obj, HullVisualDef base, boolean isShipScope) {
        ResourceLocation geo = parsePrimitiveLoc(obj.get("geo"));
        ResourceLocation anim = parseLoc(obj, "animation", base.animation());
        ResourceLocation tex = parsePrimitiveLoc(obj.get("texture"));
        // 显式替换舰体时不再套用下层模型的国籍变体。只改偏移或涂装则继承几何。
        var geometries = mergeFactionAssets(obj.get("factionGeometries"),
                geo == null ? base.factionGeometries() : Map.of());
        var textures = mergeFactionAssets(obj.get("factionTextures"),
                isShipScope && tex != null ? Map.of() : base.factionTextures());
        float scale = GsonHelper.getAsFloat(obj, "scale", base.scale());
        float yawOffset = GsonHelper.getAsFloat(obj, "yawOffset", base.yawOffset());
        float[] offset = parseVec3(obj, "offset", base.offsetX(), base.offsetY(), base.offsetZ());
        float[] anchorOffset = parseVec3(obj, "anchorOffset", base.anchorOffsetX(), base.anchorOffsetY(), base.anchorOffsetZ());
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
        Map<Integer, SlotMountDef> slots = base.slots();
        if (obj.has("slots") && obj.get("slots").isJsonObject()) {
            Map<Integer, SlotMountDef> mergedSlots = new HashMap<>(base.slots());
            for (var se : obj.getAsJsonObject("slots").entrySet()) {
                try {
                    int idx = Integer.parseInt(se.getKey());
                    if (idx >= 0 && idx < 6 && se.getValue().isJsonObject()) {
                        SlotMountDef prev = mergedSlots.getOrDefault(idx, SlotMountDef.DEFAULT);
                        mergedSlots.put(idx, parseSlotMountDef(se.getValue().getAsJsonObject(), prev));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            slots = Map.copyOf(mergedSlots);
        }
        FirstPersonVisualDef firstPerson = obj.has("firstPerson") && obj.get("firstPerson").isJsonObject()
                ? parseFirstPersonDef(obj.getAsJsonObject("firstPerson"), base.firstPerson())
                : base.firstPerson();
        return new HullVisualDef(geo != null ? geo : base.geoModel(), anim, tex != null ? tex : base.texture(),
                geometries, textures, Math.clamp(scale, 0.25F, 2.5F), yawOffset,
                offset[0], offset[1], offset[2], anchorOffset[0], anchorOffset[1], anchorOffset[2],
                boneMap, slots, firstPerson);
    }

    private static SlotMountDef parseSlotMountDef(JsonObject obj, SlotMountDef base) {
        SlotMountMode mode = obj.has("mode") ? parseEnum(SlotMountMode.class, GsonHelper.getAsString(obj, "mode")) : null;
        SlotMountMode resolvedMode = mode != null ? mode : base.mode();
        float scale = GsonHelper.getAsFloat(obj, "scale", base.scale());
        float yawOffset = GsonHelper.getAsFloat(obj, "yawOffset", base.yawOffset());
        float fallbackTurretScale = GsonHelper.getAsFloat(obj, "fallbackTurretScale", base.fallbackTurretScale());
        return new SlotMountDef(resolvedMode, scale, yawOffset, fallbackTurretScale);
    }

    private static void parseAbyssalClasses(JsonObject abHulls, Map<AbyssalHullClass, AbyssalHullVisualDef> target) {
        JsonObject classesObj = GsonHelper.getAsJsonObject(abHulls, "classes", null);
        if (classesObj == null) return;
        for (var entry : classesObj.entrySet()) {
            AbyssalHullClass hullClass = parseEnum(AbyssalHullClass.class, entry.getKey());
            if (hullClass == null || !entry.getValue().isJsonObject()) continue;
            AbyssalHullVisualDef parsed = parseAbyssalHullDef(entry.getValue().getAsJsonObject(), target.get(hullClass), false);
            if (parsed != null) target.put(hullClass, parsed);
        }
    }

    private static void parseAbyssalSpecs(JsonObject abHulls,
                                          Map<AbyssalHullClass, AbyssalHullVisualDef> classes,
                                          Map<ResourceLocation, AbyssalHullVisualDef> target) {
        JsonObject specsObj = GsonHelper.getAsJsonObject(abHulls, "specs", null);
        if (specsObj == null) return;
        for (var entry : specsObj.entrySet()) {
            ResourceLocation specId = ResourceLocation.tryParse(entry.getKey());
            if (specId == null || !entry.getValue().isJsonObject()) continue;
            AbyssalHullVisualDef base = target.get(specId);
            if (base == null) {
                AbyssalHullClass sil = AbyssalMountPoints.effectiveSilhouette(AbyssalHullClass.DECISIVE_BOSS, specId.getPath());
                base = classes.get(sil);
            }
            AbyssalHullVisualDef parsed = parseAbyssalHullDef(entry.getValue().getAsJsonObject(), base, true);
            if (parsed != null) target.put(specId, parsed);
        }
    }

    private static @Nullable AbyssalHullVisualDef parseAbyssalHullDef(JsonObject obj,
                                                                      @Nullable AbyssalHullVisualDef base,
                                                                      boolean isSpecScope) {
        ResourceLocation geo = base != null ? parseLoc(obj, "geo", base.geoModel()) : parsePrimitiveLoc(obj.get("geo"));
        ResourceLocation tex = base != null ? parseLoc(obj, "texture", base.texture()) : parsePrimitiveLoc(obj.get("texture"));
        if (geo == null || tex == null) return null;
        ResourceLocation anim = base != null
                ? parseLoc(obj, "animation", base.animation())
                : parseLoc(obj, "animation", DEFAULT_ABYSSAL_RIGGING_ANIM);
        boolean hasExplicitTex = obj.has("texture") && parsePrimitiveLoc(obj.get("texture")) != null;
        Map<AbyssalTier, ResourceLocation> tierTextures = (base == null || (isSpecScope && hasExplicitTex))
                ? Map.of() : base.tierTextures();
        if (obj.has("tierTextures") && obj.get("tierTextures").isJsonObject()) {
            Map<AbyssalTier, ResourceLocation> merged = new EnumMap<>(AbyssalTier.class);
            merged.putAll(tierTextures);
            for (var te : obj.getAsJsonObject("tierTextures").entrySet()) {
                AbyssalTier t = parseEnum(AbyssalTier.class, te.getKey());
                ResourceLocation tTex = parsePrimitiveLoc(te.getValue());
                if (t != null && tTex != null) merged.put(t, tTex);
            }
            tierTextures = Collections.unmodifiableMap(merged);
        }
        float scale = Math.clamp(GsonHelper.getAsFloat(obj, "scale", base != null ? base.scale() : 1.0F), 0.25F, 2.5F);
        float[] offset = parseVec3(obj, "offset",
                base != null ? base.offsetX() : 0.0F,
                base != null ? base.offsetY() : 0.0F,
                base != null ? base.offsetZ() : 0.0F);
        float[] anchorOffset = parseVec3(obj, "anchorOffset",
                base != null ? base.anchorOffsetX() : 0.0F,
                base != null ? base.anchorOffsetY() : 0.0F,
                base != null ? base.anchorOffsetZ() : 0.0F);
        List<String> deckBones = base != null ? base.deckParkBones() : List.of();
        if (obj.has("deckParkBones") && obj.get("deckParkBones").isJsonArray()) {
            List<String> parsed = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("deckParkBones")) {
                if (el.isJsonPrimitive()) {
                    String b = el.getAsString().trim();
                    if (!b.isEmpty()) parsed.add(b);
                }
            }
            deckBones = List.copyOf(parsed);
        }
        return new AbyssalHullVisualDef(geo, anim, tex, tierTextures, scale,
                offset[0], offset[1], offset[2], anchorOffset[0], anchorOffset[1], anchorOffset[2], deckBones);
    }

    private static FirstPersonVisualDef parseFirstPersonDef(JsonObject obj, FirstPersonVisualDef base) {
        boolean enabled = GsonHelper.getAsBoolean(obj, "enabled", base.enabled());
        float[] offset = parseVec3(obj, "offset", base.offsetX(), base.offsetY(), base.offsetZ());
        float scale = Math.clamp(GsonHelper.getAsFloat(obj, "scale", base.scale()), 0.25F, 2.0F);
        Set<String> hiddenBones = base.hiddenBones();
        if (obj.has("hiddenBones") && obj.get("hiddenBones").isJsonArray()) {
            Set<String> parsed = new LinkedHashSet<>();
            for (JsonElement el : obj.getAsJsonArray("hiddenBones")) {
                if (el.isJsonPrimitive()) {
                    String name = el.getAsString().trim();
                    if (!name.isEmpty()) parsed.add(name);
                }
            }
            hiddenBones = Set.copyOf(parsed);
        }
        Set<Integer> hiddenSlots = base.hiddenSlots();
        if (obj.has("hiddenSlots") && obj.get("hiddenSlots").isJsonArray()) {
            Set<Integer> parsed = new LinkedHashSet<>();
            for (JsonElement el : obj.getAsJsonArray("hiddenSlots")) {
                if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
                    int idx = el.getAsInt();
                    if (idx >= 0 && idx < 6) parsed.add(idx);
                }
            }
            hiddenSlots = Set.copyOf(parsed);
        }
        return new FirstPersonVisualDef(enabled, offset[0], offset[1], offset[2], scale, hiddenBones, hiddenSlots);
    }

    private static void parseWeapons(JsonObject root,
                                     Map<ResourceLocation, ResourceLocation> weaponModels,
                                     Map<EquipmentCategory, ResourceLocation> weaponCategories,
                                     Map<Integer, ResourceLocation> mainGunBarrels) {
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
        JsonObject barrelsObj = GsonHelper.getAsJsonObject(weapons, "mainGunBarrels", null);
        if (barrelsObj != null) {
            for (var entry : barrelsObj.entrySet()) {
                try {
                    int barrels = Integer.parseInt(entry.getKey().trim());
                    ResourceLocation model = parsePrimitiveLoc(entry.getValue());
                    if (barrels >= 1 && barrels <= 6 && model != null) {
                        mainGunBarrels.put(barrels, model);
                    }
                } catch (NumberFormatException ignored) {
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

    private static void parseCharacters(JsonObject root, Map<ResourceLocation, CharacterVisualDef> characters) {
        JsonObject chars = GsonHelper.getAsJsonObject(root, "characters", null);
        if (chars == null) return;
        JsonObject shipObj = GsonHelper.getAsJsonObject(chars, "ships", null);
        if (shipObj == null) return;
        for (var entry : shipObj.entrySet()) {
            ResourceLocation shipId = ResourceLocation.tryParse(entry.getKey());
            if (shipId == null || !entry.getValue().isJsonObject()) continue;
            JsonObject obj = entry.getValue().getAsJsonObject();
            ResourceLocation geo = parsePrimitiveLoc(obj.get("geo"));
            ResourceLocation tex = parsePrimitiveLoc(obj.get("texture"));
            if (geo == null || tex == null) continue;
            ResourceLocation anim = parsePrimitiveLoc(obj.get("animation"));
            float scale = Math.clamp(GsonHelper.getAsFloat(obj, "scale", 1.0F), 0.25F, 2.5F);
            String anchor = GsonHelper.getAsString(obj, "riggingAnchorBone", DEFAULT_RIGGING_ANCHOR_BONE);
            Map<String, ResourceLocation> variants = new HashMap<>();
            JsonObject varObj = GsonHelper.getAsJsonObject(obj, "variants", null);
            if (varObj != null) {
                for (var ve : varObj.entrySet()) {
                    String key = ve.getKey() == null ? "" : ve.getKey().trim();
                    ResourceLocation varTex = parsePrimitiveLoc(ve.getValue());
                    if (!key.isEmpty() && varTex != null) {
                        variants.put(key, varTex);
                    }
                }
            }
            float[] rigOff = parseVec3(obj, "riggingOffset", 0.0F, 0.0F, 0.0F);
            characters.put(shipId, new CharacterVisualDef(geo, anim, tex, scale, anchor, variants,
                    rigOff[0], rigOff[1], rigOff[2]));
        }
    }

    private static void parseAircraft(JsonObject root,
                                      Map<ResourceLocation, AircraftVisualDef> models,
                                      Map<AircraftRole, AircraftVisualDef> roles,
                                      Map<ResourceLocation, AircraftVisualDef> hostileModels,
                                      Map<AircraftRole, AircraftVisualDef> hostileRoles) {
        JsonObject aircraft = GsonHelper.getAsJsonObject(root, "aircraft", null);
        if (aircraft == null) return;
        mergeAircraftRoles(aircraft, "roles", roles, false);
        mergeAircraftRoles(aircraft, "hostileRoles", hostileRoles, true);
        mergeAircraftModels(aircraft, "models", models, roles, false);
        mergeAircraftModels(aircraft, "hostileModels", hostileModels, hostileRoles, true);
    }

    private static void mergeAircraftRoles(JsonObject parent, String section,
                                           Map<AircraftRole, AircraftVisualDef> target, boolean hostile) {
        JsonObject obj = GsonHelper.getAsJsonObject(parent, section, null);
        if (obj == null) return;
        for (var entry : obj.entrySet()) {
            AircraftRole role = parseEnum(AircraftRole.class, entry.getKey());
            if (role == null || !entry.getValue().isJsonObject()) continue;
            AircraftVisualDef base = target.getOrDefault(role, AircraftVisualDef.defaultFor(role, hostile));
            target.put(role, parseAircraftVisualDef(entry.getValue().getAsJsonObject(), base));
        }
    }

    private static void mergeAircraftModels(JsonObject parent, String section,
                                            Map<ResourceLocation, AircraftVisualDef> target,
                                            Map<AircraftRole, AircraftVisualDef> roleDefaults,
                                            boolean hostile) {
        JsonObject obj = GsonHelper.getAsJsonObject(parent, section, null);
        if (obj == null) return;
        for (var entry : obj.entrySet()) {
            ResourceLocation equipId = ResourceLocation.tryParse(entry.getKey());
            if (equipId == null || !entry.getValue().isJsonObject()) continue;
            JsonObject defObj = entry.getValue().getAsJsonObject();
            AircraftRole roleHint = defObj.has("role") ? parseEnum(AircraftRole.class, GsonHelper.getAsString(defObj, "role")) : null;
            if (roleHint == null) {
                roleHint = com.lex0v0.piranport.domain.combat.AircraftCombatCatalog.find(equipId)
                        .map(com.lex0v0.piranport.domain.combat.AircraftCombatSpec::role)
                        .orElse(AircraftRole.FIGHTER);
            }
            AircraftVisualDef base = target.getOrDefault(equipId,
                    roleDefaults.getOrDefault(roleHint, AircraftVisualDef.defaultFor(roleHint, hostile)));
            target.put(equipId, parseAircraftVisualDef(defObj, base));
        }
    }

    private static AircraftVisualDef parseAircraftVisualDef(JsonObject obj, AircraftVisualDef base) {
        float wingSpan = Math.clamp(GsonHelper.getAsFloat(obj, "wingSpan", base.wingSpan()), 0.35F, 3.0F);
        float bodyLength = Math.clamp(GsonHelper.getAsFloat(obj, "bodyLength", base.bodyLength()), 0.30F, 2.5F);
        int bodyColor = parseArgbColor(obj.get("bodyColor"), base.bodyColor());
        int wingColor = parseArgbColor(obj.get("wingColor"), base.wingColor());
        int accentColor = parseArgbColor(obj.get("accentColor"), base.accentColor());
        float[] wingmanOffset = parseVec3(obj, "wingmanOffset",
                base.wingmanOffsetX(), base.wingmanOffsetY(), base.wingmanOffsetZ());
        float wingmanScale = Math.clamp(GsonHelper.getAsFloat(obj, "wingmanScale", base.wingmanScale()), 0.35F, 1.5F);
        ResourceLocation model = obj.has("model") ? parsePrimitiveLoc(obj.get("model")) : base.model();
        return new AircraftVisualDef(wingSpan, bodyLength, bodyColor, wingColor, accentColor,
                wingmanOffset[0], wingmanOffset[1], wingmanOffset[2], wingmanScale, model);
    }

    private static int parseArgbColor(@Nullable JsonElement el, int fallback) {
        if (el == null || !el.isJsonPrimitive()) return fallback;
        var prim = el.getAsJsonPrimitive();
        if (prim.isNumber()) return prim.getAsInt();
        if (prim.isString()) {
            String raw = prim.getAsString().trim();
            if (raw.startsWith("#")) raw = raw.substring(1);
            else if (raw.startsWith("0x") || raw.startsWith("0X")) raw = raw.substring(2);
            try {
                if (raw.length() == 6) {
                    return 0xFF000000 | Integer.parseInt(raw, 16);
                }
                if (raw.length() == 8) {
                    return (int) Long.parseLong(raw, 16);
                }
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static float[] parseVec3(JsonObject obj, String key, float defX, float defY, float defZ) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return new float[] {defX, defY, defZ};
        }
        JsonArray arr = obj.getAsJsonArray(key);
        if (arr.size() < 3) {
            return new float[] {defX, defY, defZ};
        }
        try {
            float x = Math.clamp(arr.get(0).getAsFloat(), -4.0F, 4.0F);
            float y = Math.clamp(arr.get(1).getAsFloat(), -4.0F, 4.0F);
            float z = Math.clamp(arr.get(2).getAsFloat(), -4.0F, 4.0F);
            return new float[] {x, y, z};
        } catch (Exception ex) {
            return new float[] {defX, defY, defZ};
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

    public record FirstPersonVisualDef(
            boolean enabled,
            float offsetX,
            float offsetY,
            float offsetZ,
            float scale,
            Set<String> hiddenBones,
            Set<Integer> hiddenSlots) {

        public FirstPersonVisualDef {
            hiddenBones = hiddenBones == null || hiddenBones.isEmpty() ? Set.of() : Set.copyOf(hiddenBones);
            hiddenSlots = hiddenSlots == null || hiddenSlots.isEmpty() ? Set.of() : Set.copyOf(hiddenSlots);
        }

        public static FirstPersonVisualDef defaultForSize(ShipSize size) {
            return switch (size) {
                case LARGE -> new FirstPersonVisualDef(true, 0.0F, 0.25F, -0.12F, 0.85F, DEFAULT_FP_HIDDEN_BONES, Set.of(4, 5));
                case MEDIUM -> new FirstPersonVisualDef(true, 0.0F, 0.24F, -0.10F, 0.78F, DEFAULT_FP_HIDDEN_BONES, Set.of(4));
                case SMALL -> new FirstPersonVisualDef(true, 0.0F, 0.22F, -0.08F, 0.68F, DEFAULT_FP_HIDDEN_BONES, Set.of());
            };
        }
    }

    public enum SlotMountMode {
        TURRET,
        DECK_PARK,
        TUBE_FLUSH
    }

    public record SlotMountDef(
            SlotMountMode mode,
            float scale,
            float yawOffset,
            float fallbackTurretScale) {
        public static final SlotMountDef DEFAULT = new SlotMountDef(SlotMountMode.TURRET, 1.0F, 0.0F, 1.0F);

        public SlotMountDef {
            mode = mode == null ? SlotMountMode.TURRET : mode;
            scale = Float.isFinite(scale) ? Math.clamp(scale, 0.15F, 2.5F) : 1.0F;
            yawOffset = Float.isFinite(yawOffset) ? yawOffset : 0.0F;
            fallbackTurretScale = Float.isFinite(fallbackTurretScale) ? Math.clamp(fallbackTurretScale, 0.15F, 2.5F) : 1.0F;
        }
    }

    public record CharacterVisualDef(
            ResourceLocation geoModel,
            @Nullable ResourceLocation animation,
            ResourceLocation texture,
            float scale,
            String riggingAnchorBone,
            Map<String, ResourceLocation> variants,
            float riggingOffsetX,
            float riggingOffsetY,
            float riggingOffsetZ) {
        public CharacterVisualDef {
            variants = variants == null || variants.isEmpty() ? Map.of() : Map.copyOf(variants);
        }

        public CharacterVisualDef(ResourceLocation geoModel,
                                  @Nullable ResourceLocation animation,
                                  ResourceLocation texture,
                                  float scale,
                                  String riggingAnchorBone) {
            this(geoModel, animation, texture, scale, riggingAnchorBone, Map.of(), 0.0F, 0.0F, 0.0F);
        }

        public CharacterVisualDef(ResourceLocation geoModel,
                                  @Nullable ResourceLocation animation,
                                  ResourceLocation texture,
                                  float scale,
                                  String riggingAnchorBone,
                                  Map<String, ResourceLocation> variants) {
            this(geoModel, animation, texture, scale, riggingAnchorBone, variants, 0.0F, 0.0F, 0.0F);
        }
    }

    public record HullVisualDef(
            ResourceLocation geoModel,
            ResourceLocation animation,
            ResourceLocation texture,
            Map<String, ResourceLocation> factionGeometries,
            Map<String, ResourceLocation> factionTextures,
            float scale,
            float yawOffset,
            float offsetX,
            float offsetY,
            float offsetZ,
            float anchorOffsetX,
            float anchorOffsetY,
            float anchorOffsetZ,
            Map<Integer, String> boneMap,
            Map<Integer, SlotMountDef> slots,
            FirstPersonVisualDef firstPerson) {

        public HullVisualDef {
            factionGeometries = Map.copyOf(factionGeometries);
            factionTextures = factionTextures == null || factionTextures.isEmpty() ? Map.of() : Map.copyOf(factionTextures);
            slots = slots == null || slots.isEmpty() ? Map.of() : Map.copyOf(slots);
        }

        public HullVisualDef(ResourceLocation geoModel,
                             ResourceLocation animation,
                             ResourceLocation texture,
                             float scale,
                             float yawOffset,
                             float offsetX,
                             float offsetY,
                             float offsetZ,
                             Map<Integer, String> boneMap,
                             FirstPersonVisualDef firstPerson) {
            this(geoModel, animation, texture, Map.of(), Map.of(), scale, yawOffset,
                    offsetX, offsetY, offsetZ, 0.0F, 0.0F, 0.0F, boneMap, Map.of(), firstPerson);
        }

        private HullVisualDef withGeometry(ResourceLocation geo) {
            return new HullVisualDef(geo, animation, texture, factionGeometries, factionTextures, scale, yawOffset,
                    offsetX, offsetY, offsetZ, anchorOffsetX, anchorOffsetY, anchorOffsetZ, boneMap, slots, firstPerson);
        }

        public SlotMountDef slotDef(int slotIndex) {
            return slots.getOrDefault(slotIndex, SlotMountDef.DEFAULT);
        }

        public ResourceLocation resolveTexture(@Nullable ShipNationality nationality,
                                               Predicate<ResourceLocation> textureAvailable) {
            if (nationality != null && !factionTextures.isEmpty()) {
                ResourceLocation factionTex = factionTextures.get(nationality.path());
                if (factionTex != null && textureAvailable.test(factionTex)) {
                    return factionTex;
                }
            }
            return texture;
        }

        public Map<String, Integer> reverseBoneMap() {
            if (boneMap == DEFAULT_BONE_MAP) {
                return DEFAULT_REVERSE_BONE_MAP;
            }
            return REVERSE_BONE_CACHE.computeIfAbsent(boneMap, map -> {
                Map<String, Integer> reverse = new HashMap<>(map.size());
                for (var e : map.entrySet()) {
                    reverse.put(e.getValue(), e.getKey());
                }
                return Map.copyOf(reverse);
            });
        }

        public static HullVisualDef defaultForSize(ShipSize size) {
            return new HullVisualDef(DEFAULT_GEO, DEFAULT_ANIM, DEFAULT_TEX, Map.of(), Map.of(),
                    RiggingMountLayout.defaultScale(size), 0.0F,
                    DEFAULT_BACK_OFFSET_X, DEFAULT_BACK_OFFSET_Y, DEFAULT_BACK_OFFSET_Z,
                    0.0F, 0.0F, 0.0F,
                    DEFAULT_BONE_MAP, Map.of(), FirstPersonVisualDef.defaultForSize(size));
        }
    }

    public record AbyssalHullVisualDef(
            ResourceLocation geoModel,
            ResourceLocation animation,
            ResourceLocation texture,
            Map<AbyssalTier, ResourceLocation> tierTextures,
            float scale,
            float offsetX,
            float offsetY,
            float offsetZ,
            float anchorOffsetX,
            float anchorOffsetY,
            float anchorOffsetZ,
            List<String> deckParkBones) {

        public AbyssalHullVisualDef {
            tierTextures = tierTextures == null || tierTextures.isEmpty() ? Map.of() : Map.copyOf(tierTextures);
            deckParkBones = deckParkBones == null || deckParkBones.isEmpty() ? List.of() : List.copyOf(deckParkBones);
        }

        public ResourceLocation resolveTexture(@Nullable AbyssalTier tier, Predicate<ResourceLocation> textureAvailable) {
            if (tier != null && !tierTextures.isEmpty()) {
                ResourceLocation byTier = tierTextures.get(tier);
                if (byTier != null && textureAvailable.test(byTier)) {
                    return byTier;
                }
            }
            return texture;
        }
    }

    public record AircraftVisualDef(
            float wingSpan,
            float bodyLength,
            int bodyColor,
            int wingColor,
            int accentColor,
            float wingmanOffsetX,
            float wingmanOffsetY,
            float wingmanOffsetZ,
            float wingmanScale,
            @Nullable ResourceLocation model) {

        public static AircraftVisualDef defaultFor(AircraftRole role, boolean hostile) {
            AircraftRole safeRole = role == null ? AircraftRole.FIGHTER : role;
            float span = switch (safeRole) {
                case BOMBER -> 1.15F;
                case TORPEDO_BOMBER -> 0.98F;
                case RECONNAISSANCE -> 0.92F;
                case FIGHTER -> 0.82F;
            };
            float length = safeRole == AircraftRole.BOMBER ? 0.78F : 0.68F;
            int bodyColor = hostile
                    ? (safeRole == AircraftRole.FIGHTER ? 0xFF2E2738 : 0xFF3A1E2A)
                    : switch (safeRole) {
                        case FIGHTER -> 0xFF4C6886;
                        case BOMBER -> 0xFF566B53;
                        case TORPEDO_BOMBER -> 0xFF3E5F74;
                        case RECONNAISSANCE -> 0xFF456D65;
                    };
            int wingColor = hostile
                    ? (safeRole == AircraftRole.FIGHTER ? 0xFF4B375C : 0xFF5D2638)
                    : switch (safeRole) {
                        case FIGHTER -> 0xFF7B9AB8;
                        case BOMBER -> 0xFF798F73;
                        case TORPEDO_BOMBER -> 0xFF618AA4;
                        case RECONNAISSANCE -> 0xFF70A298;
                    };
            int accentColor = hostile ? 0xFFE6485A : switch (safeRole) {
                case FIGHTER -> 0xFF5CE1FF;
                case BOMBER -> 0xFFFFB64D;
                case TORPEDO_BOMBER -> 0xFF49E0B8;
                case RECONNAISSANCE -> 0xFF8CFF9E;
            };
            return new AircraftVisualDef(span, length, bodyColor, wingColor, accentColor,
                    1.35F, 0.12F, -1.15F, 0.88F, null);
        }
    }

    public record VisualCatalog(
            Map<ResourceLocation, HullVisualDef> ships,
            Map<ShipType, HullVisualDef> shipTypes,
            Map<ShipSize, HullVisualDef> shipSizes,
            Map<ResourceLocation, ResourceLocation> weaponModels,
            Map<EquipmentCategory, ResourceLocation> weaponCategories,
            Map<ResourceLocation, CharacterVisualDef> characters,
            Map<ResourceLocation, AircraftVisualDef> aircraftModels,
            Map<AircraftRole, AircraftVisualDef> aircraftRoles,
            Map<ResourceLocation, AircraftVisualDef> hostileAircraftModels,
            Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles,
            Map<Integer, ResourceLocation> mainGunBarrels,
            Map<AbyssalHullClass, AbyssalHullVisualDef> abyssalClasses,
            Map<ResourceLocation, AbyssalHullVisualDef> abyssalSpecs) {

        public VisualCatalog(
                Map<ResourceLocation, HullVisualDef> ships,
                Map<ShipType, HullVisualDef> shipTypes,
                Map<ShipSize, HullVisualDef> shipSizes,
                Map<ResourceLocation, ResourceLocation> weaponModels,
                Map<EquipmentCategory, ResourceLocation> weaponCategories,
                Map<ResourceLocation, CharacterVisualDef> characters,
                Map<ResourceLocation, AircraftVisualDef> aircraftModels,
                Map<AircraftRole, AircraftVisualDef> aircraftRoles,
                Map<ResourceLocation, AircraftVisualDef> hostileAircraftModels,
                Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles) {
            this(ships, shipTypes, shipSizes, weaponModels, weaponCategories, characters,
                    aircraftModels, aircraftRoles, hostileAircraftModels, hostileAircraftRoles,
                    Map.of(), Map.of(), Map.of());
        }

        public static VisualCatalog builtinDefaults() {
            Map<ShipSize, HullVisualDef> sizes = new EnumMap<>(ShipSize.class);
            for (ShipSize size : ShipSize.values()) {
                sizes.put(size, HullVisualDef.defaultForSize(size));
            }
            Map<AircraftRole, AircraftVisualDef> friendlyRoles = new EnumMap<>(AircraftRole.class);
            Map<AircraftRole, AircraftVisualDef> enemyRoles = new EnumMap<>(AircraftRole.class);
            for (AircraftRole role : AircraftRole.values()) {
                friendlyRoles.put(role, AircraftVisualDef.defaultFor(role, false));
                enemyRoles.put(role, AircraftVisualDef.defaultFor(role, true));
            }

            return new VisualCatalog(Map.of(), Map.of(), Collections.unmodifiableMap(sizes),
                    BUILTIN_WEAPON_OVERRIDES, BUILTIN_WEAPON_CATEGORIES, Map.of(),
                    Map.of(), Collections.unmodifiableMap(friendlyRoles),
                    Map.of(), Collections.unmodifiableMap(enemyRoles),
                    BUILTIN_MAIN_GUN_BARRELS, Map.of(), Map.of());
        }

        public Set<ResourceLocation> allWeaponModelIds() {
            Set<ResourceLocation> all = new LinkedHashSet<>(BUILTIN_WEAPON_MODELS);
            all.addAll(weaponModels.values());
            all.addAll(mainGunBarrels.values());
            all.addAll(weaponCategories.values());
            return all;
        }
    }
}
