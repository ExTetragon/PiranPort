package com.lex0v0.piranport.client.render.rigging;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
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
    private static final Gson GSON = new Gson();
    private static final ResourceLocation VISUALS_FILE = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging/visuals.json");

    public static final ResourceLocation DEFAULT_GEO = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/rigging/prototype_rigging.geo.json");
    public static final ResourceLocation DEFAULT_ANIM = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/rigging/prototype_rigging.animation.json");
    public static final ResourceLocation DEFAULT_TEX = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/rigging/prototype_rigging.png");
    public static final float DEFAULT_BACK_OFFSET_X = 0.0F;
    public static final float DEFAULT_BACK_OFFSET_Y = 0.36F;
    public static final float DEFAULT_BACK_OFFSET_Z = 0.24F;
    public static final String DEFAULT_RIGGING_ANCHOR_BONE = "rigging_anchor";

    private static final Set<String> DEFAULT_FP_HIDDEN_BONES = Set.of("hull_base", "stack", "radar_mast");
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

    public static List<ResourceLocation> defaultWeaponModels() {
        return BUILTIN_WEAPON_MODELS;
    }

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
        Map<ResourceLocation, CharacterVisualDef> characters = new HashMap<>(defaults.characters());
        Map<ResourceLocation, AircraftVisualDef> aircraftModels = new HashMap<>(defaults.aircraftModels());
        Map<AircraftRole, AircraftVisualDef> aircraftRoles = new EnumMap<>(AircraftRole.class);
        aircraftRoles.putAll(defaults.aircraftRoles());
        Map<ResourceLocation, AircraftVisualDef> hostileAircraftModels = new HashMap<>(defaults.hostileAircraftModels());
        Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles = new EnumMap<>(AircraftRole.class);
        hostileAircraftRoles.putAll(defaults.hostileAircraftRoles());

        List<JsonObject> hullLayers = new ArrayList<>();
        for (Resource resource : resources) {
            try (BufferedReader reader = resource.openAsReader()) {
                JsonObject root = GsonHelper.fromJson(GSON, reader, JsonObject.class);
                if (root == null) continue;
                JsonObject hulls = GsonHelper.getAsJsonObject(root, "hulls", null);
                if (hulls != null) hullLayers.add(hulls);
                parseWeapons(root, weaponModels, weaponCategories);
                parseCharacters(root, characters);
                parseAircraft(root, aircraftModels, aircraftRoles, hostileAircraftModels, hostileAircraftRoles);
            } catch (Exception ex) {
                ModLog.warn(ModLog.Event.RIGGING_RENDER, "Failed to parse {}: {}", VISUALS_FILE, ex.getMessage());
            }
        }
        // 先合成下层默认值，再叠加舰种、舰名；同层始终按资源包优先级覆盖。
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "sizes", shipSizes,
                id -> parseEnum(ShipSize.class, id), HullVisualDef::defaultForSize);
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "types", shipTypes,
                id -> parseEnum(ShipType.class, id), type -> shipSizes.get(type.size()));
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "ships", ships,
                ResourceLocation::tryParse, id -> {
                    var ship = ShipDefinitions.byId(id);
                    return ship == null ? null : shipTypes.getOrDefault(ship.type(), shipSizes.get(ship.type().size()));
                });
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
                Collections.unmodifiableMap(hostileAircraftRoles));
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
        Map<ResourceLocation, CharacterVisualDef> characters = new HashMap<>(defaults.characters());
        Map<ResourceLocation, AircraftVisualDef> aircraftModels = new HashMap<>(defaults.aircraftModels());
        Map<AircraftRole, AircraftVisualDef> aircraftRoles = new EnumMap<>(AircraftRole.class);
        aircraftRoles.putAll(defaults.aircraftRoles());
        Map<ResourceLocation, AircraftVisualDef> hostileAircraftModels = new HashMap<>(defaults.hostileAircraftModels());
        Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles = new EnumMap<>(AircraftRole.class);
        hostileAircraftRoles.putAll(defaults.hostileAircraftRoles());

        List<JsonObject> hullLayers = new ArrayList<>();
        for (JsonObject root : roots) {
            if (root == null) continue;
            JsonObject hulls = GsonHelper.getAsJsonObject(root, "hulls", null);
            if (hulls != null) hullLayers.add(hulls);
            parseWeapons(root, weaponModels, weaponCategories);
            parseCharacters(root, characters);
            parseAircraft(root, aircraftModels, aircraftRoles, hostileAircraftModels, hostileAircraftRoles);
        }
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "sizes", shipSizes,
                id -> parseEnum(ShipSize.class, id), HullVisualDef::defaultForSize);
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "types", shipTypes,
                id -> parseEnum(ShipType.class, id), type -> shipSizes.get(type.size()));
        for (JsonObject hulls : hullLayers) mergeHullSection(hulls, "ships", ships,
                ResourceLocation::tryParse, id -> {
                    var ship = ShipDefinitions.byId(id);
                    return ship == null ? null : shipTypes.getOrDefault(ship.type(), shipSizes.get(ship.type().size()));
                });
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
                Collections.unmodifiableMap(hostileAircraftRoles));
    }

    @Override
    protected void apply(VisualCatalog prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
        this.catalog = prepared;
        this.warnedMissingAssets.clear();
    }

    private static <K> void mergeHullSection(JsonObject hulls, String section, Map<K, HullVisualDef> target,
                                            java.util.function.Function<String, K> keyParser,
                                            java.util.function.Function<K, HullVisualDef> inherited) {
        JsonElement entries = hulls.get(section);
        if (entries == null || !entries.isJsonObject()) return;
        for (var entry : entries.getAsJsonObject().entrySet()) {
            K key = keyParser.apply(entry.getKey());
            if (key == null || !entry.getValue().isJsonObject()) continue;
            HullVisualDef base = target.get(key);
            if (base == null) base = inherited.apply(key);
            if (base == null) continue;
            try {
                target.put(key, parseHullDef(entry.getValue().getAsJsonObject(), base));
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.RIGGING_RENDER, "Failed to parse {} hull {}: {}", section, entry.getKey(), ex.getMessage());
            }
        }
    }

    private static HullVisualDef parseHullDef(JsonObject obj, HullVisualDef base) {
        ResourceLocation geo = parseLoc(obj, "geo", base.geoModel());
        ResourceLocation anim = parseLoc(obj, "animation", base.animation());
        ResourceLocation tex = parseLoc(obj, "texture", base.texture());
        float scale = GsonHelper.getAsFloat(obj, "scale", base.scale());
        float yawOffset = GsonHelper.getAsFloat(obj, "yawOffset", base.yawOffset());
        float[] offset = parseVec3(obj, "offset", base.offsetX(), base.offsetY(), base.offsetZ());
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
        FirstPersonVisualDef firstPerson = obj.has("firstPerson") && obj.get("firstPerson").isJsonObject()
                ? parseFirstPersonDef(obj.getAsJsonObject("firstPerson"), base.firstPerson())
                : base.firstPerson();
        return new HullVisualDef(geo, anim, tex, Math.clamp(scale, 0.25F, 2.5F), yawOffset,
                offset[0], offset[1], offset[2], boneMap, firstPerson);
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
            characters.put(shipId, new CharacterVisualDef(geo, anim, tex, scale, anchor));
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
                case LARGE -> new FirstPersonVisualDef(true, 0.0F, 0.45F, -0.12F, 0.85F, DEFAULT_FP_HIDDEN_BONES, Set.of(4, 5));
                case MEDIUM -> new FirstPersonVisualDef(true, 0.0F, 0.44F, -0.10F, 0.78F, DEFAULT_FP_HIDDEN_BONES, Set.of(4));
                case SMALL -> new FirstPersonVisualDef(true, 0.0F, 0.42F, -0.08F, 0.68F, DEFAULT_FP_HIDDEN_BONES, Set.of());
            };
        }
    }

    public record CharacterVisualDef(
            ResourceLocation geoModel,
            @Nullable ResourceLocation animation,
            ResourceLocation texture,
            float scale,
            String riggingAnchorBone) {}

    public record HullVisualDef(
            ResourceLocation geoModel,
            ResourceLocation animation,
            ResourceLocation texture,
            float scale,
            float yawOffset,
            float offsetX,
            float offsetY,
            float offsetZ,
            Map<Integer, String> boneMap,
            FirstPersonVisualDef firstPerson) {

        public Map<String, Integer> reverseBoneMap() {
            Map<String, Integer> reverse = new HashMap<>(boneMap.size());
            for (var e : boneMap.entrySet()) {
                reverse.put(e.getValue(), e.getKey());
            }
            return reverse;
        }

        public static HullVisualDef defaultForSize(ShipSize size) {
            return new HullVisualDef(DEFAULT_GEO, DEFAULT_ANIM, DEFAULT_TEX,
                    RiggingMountLayout.defaultScale(size), 0.0F,
                    DEFAULT_BACK_OFFSET_X, DEFAULT_BACK_OFFSET_Y, DEFAULT_BACK_OFFSET_Z,
                    DEFAULT_BONE_MAP, FirstPersonVisualDef.defaultForSize(size));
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
            Map<AircraftRole, AircraftVisualDef> hostileAircraftRoles) {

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

            Map<ResourceLocation, ResourceLocation> models = Map.of(
                    ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "italian_triple_381mm"), WEAPON_ITALIAN_381);
            return new VisualCatalog(Map.of(), Map.of(), Collections.unmodifiableMap(sizes),
                    models, BUILTIN_WEAPON_CATEGORIES, Map.of(),
                    Map.of(), Collections.unmodifiableMap(friendlyRoles),
                    Map.of(), Collections.unmodifiableMap(enemyRoles));
        }

        public Set<ResourceLocation> allWeaponModelIds() {
            Set<ResourceLocation> all = new LinkedHashSet<>(BUILTIN_WEAPON_MODELS);
            all.addAll(weaponModels.values());
            all.addAll(weaponCategories.values());
            return all;
        }
    }
}
