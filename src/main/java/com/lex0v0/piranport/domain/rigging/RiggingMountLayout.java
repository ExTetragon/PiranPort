package com.lex0v0.piranport.domain.rigging;

import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 双端通用舰装逻辑挂点布局：支持「显式注册覆写 -> 数据包（单舰/舰种/船型） -> 内置默认」三级回退，零客户端依赖。
public final class RiggingMountLayout {
    // 躯干局部坐标系（单位：格）：+X 玩家左侧，+Y 向上（相对玩家脚底），+Z 玩家正前方（背挂为负 Z）。
    // 与外展版通用原型舰装 prototype_rigging.geo.json（缩放 1.00 / 0.88 / 0.76）的 weapon_0..5 骨骼枢轴严格对齐。
    public static final List<RiggingMountSlot> LARGE_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 1.00, 1.42, -0.40, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.65),
            new RiggingMountSlot(1, "weapon_1", -1.00, 1.42, -0.40, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.65),
            new RiggingMountSlot(2, "weapon_2", 1.22, 1.12, -0.49, 10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(3, "weapon_3", -1.22, 1.12, -0.49, -10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(4, "weapon_4", 0.94, 0.83, -0.55, 15.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.55),
            new RiggingMountSlot(5, "weapon_5", -0.94, 0.83, -0.55, -15.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.55)
    );

    public static final List<RiggingMountSlot> MEDIUM_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.88, 1.39, -0.38, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(1, "weapon_1", -0.88, 1.39, -0.38, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(2, "weapon_2", 1.07, 1.12, -0.46, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(3, "weapon_3", -1.07, 1.12, -0.46, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(4, "weapon_4", 0.83, 0.86, -0.52, 15.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50)
    );

    public static final List<RiggingMountSlot> SMALL_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.76, 1.35, -0.36, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.76, 1.35, -0.36, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(2, "weapon_2", 0.93, 1.13, -0.43, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -0.93, 1.13, -0.43, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44)
    );

    // 七套几何的全展挂点。按各舰种缩放绕 1.50 格躯干基准换算，收放和浮动只随客户端姿态变化。
    public static final List<RiggingMountSlot> CAPITAL_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.92, 0.99, 0.710625, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(1, "weapon_1", -0.919375, 1.105625, 0.676875, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(2, "weapon_2", 1.251875, 0.89, 0.134375, -10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(3, "weapon_3", -1.353125, 0.72125, 0.17625, 10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(4, "weapon_4", 1.0875, 1.26125, -0.818125, -12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56),
            new RiggingMountSlot(5, "weapon_5", -1.103125, 1.2775, -0.675, 12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56)
    );

    public static final List<RiggingMountSlot> BATTLECRUISER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.8832, 0.996, 0.6726, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(1, "weapon_1", -0.8826, 1.107, 0.6402, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(2, "weapon_2", 1.2018, 0.9, 0.1194, -10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(3, "weapon_3", -1.299, 0.738, 0.1596, 10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(4, "weapon_4", 1.044, 1.2564, -0.795, -12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56),
            new RiggingMountSlot(5, "weapon_5", -1.059, 1.272, -0.6576, 12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56)
    );

    public static final List<RiggingMountSlot> CRUISER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.691183, 0.986875, 0.565448, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(1, "weapon_1", -0.687433, 1.111875, 0.539198, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(2, "weapon_2", 1.13375, 0.949375, 0.119375, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(3, "weapon_3", -1.25, 0.686875, 0.172813, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(4, "weapon_4", 0.969932, 1.293125, -0.808261, -14.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50)
    );

    public static final List<RiggingMountSlot> LIGHT_CRUISER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.663535, 0.993, 0.53323, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(1, "weapon_1", -0.659935, 1.113, 0.50803, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(2, "weapon_2", 1.0884, 0.957, 0.105, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(3, "weapon_3", -1.2, 0.705, 0.1563, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(4, "weapon_4", 0.931135, 1.287, -0.78553, -14.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50)
    );

    public static final List<RiggingMountSlot> DESTROYER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.80125, 0.961875, 0.578125, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.800625, 1.0675, 0.544375, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(2, "weapon_2", 1.133125, 0.90375, 0.0775, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -1.234375, 0.79625, 0.119375, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44)
    );

    public static final List<RiggingMountSlot> MONITOR_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.8853, 1.02105, 0.61085, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.88465, 1.1413, 0.57575, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(2, "weapon_2", 1.23045, 0.88, 0.0902, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -1.33575, 0.7045, 0.13375, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44)
    );

    public static final List<RiggingMountSlot> CARRIER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.949375, 1.07125, 0.6975, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(1, "weapon_1", -0.94875, 1.1275, 0.66375, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.50),
            new RiggingMountSlot(2, "weapon_2", 1.28125, 0.90375, 0.0775, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50),
            new RiggingMountSlot(3, "weapon_3", -1.3825, 0.785, 0.119375, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.48),
            new RiggingMountSlot(4, "weapon_4", 1.116875, 1.275625, -0.818125, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.48),
            new RiggingMountSlot(5, "weapon_5", -1.075, 1.319375, -0.754375, 12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.46)
    );

    public static final List<RiggingMountSlot> LIGHT_CARRIER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.874375, 1.07125, 0.669375, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.46),
            new RiggingMountSlot(1, "weapon_1", -0.87375, 1.1275, 0.635625, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.46),
            new RiggingMountSlot(2, "weapon_2", 1.20625, 0.90375, 0.0775, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -1.3075, 0.785, 0.119375, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(4, "weapon_4", 1.041875, 1.275625, -0.818125, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.42)
    );

    public static final List<RiggingMountSlot> SUBMARINE_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.789375, 0.9025, 0.62, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.78875, 0.995, 0.58625, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.44),
            new RiggingMountSlot(2, "weapon_2", 1.12125, 0.87125, 0.0775, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.48),
            new RiggingMountSlot(3, "weapon_3", -1.2225, 0.824375, 0.119375, 8.0F, 0.0F, -95.0F, 95.0F, -30.0F, 35.0F, 0.42)
    );

    public record DataSnapshot(
            Map<ShipSize, List<RiggingMountSlot>> sizeLayouts,
            Map<ShipType, List<RiggingMountSlot>> typeLayouts,
            Map<ResourceLocation, List<RiggingMountSlot>> shipLayouts,
            Map<ShipSize, Float> sizeScales) {
        public static final DataSnapshot EMPTY = new DataSnapshot(Map.of(), Map.of(), Map.of(), Map.of());

        public DataSnapshot {
            sizeLayouts = sizeLayouts == null || sizeLayouts.isEmpty() ? Map.of() : copyMap(sizeLayouts);
            typeLayouts = typeLayouts == null || typeLayouts.isEmpty() ? Map.of() : copyMap(typeLayouts);
            shipLayouts = shipLayouts == null || shipLayouts.isEmpty() ? Map.of() : copyMap(shipLayouts);
            sizeScales = sizeScales == null || sizeScales.isEmpty() ? Map.of() : Map.copyOf(sizeScales);
        }

        private static <K> Map<K, List<RiggingMountSlot>> copyMap(Map<K, List<RiggingMountSlot>> source) {
            var copy = new java.util.LinkedHashMap<K, List<RiggingMountSlot>>();
            for (var e : source.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                    copy.put(e.getKey(), List.copyOf(e.getValue()));
                }
            }
            return Collections.unmodifiableMap(copy);
        }
    }

    private static final Map<ShipSize, List<RiggingMountSlot>> SIZE_DEFAULTS = new EnumMap<>(ShipSize.class);
    private static final Map<ShipType, List<RiggingMountSlot>> TYPE_DEFAULTS = new EnumMap<>(ShipType.class);
    private static final Map<ShipType, List<RiggingMountSlot>> TYPE_OVERRIDES = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, List<RiggingMountSlot>> SHIP_OVERRIDES = new ConcurrentHashMap<>();
    private static volatile DataSnapshot dataSnapshot = DataSnapshot.EMPTY;

    static {
        SIZE_DEFAULTS.put(ShipSize.LARGE, LARGE_DEFAULT);
        SIZE_DEFAULTS.put(ShipSize.MEDIUM, MEDIUM_DEFAULT);
        SIZE_DEFAULTS.put(ShipSize.SMALL, SMALL_DEFAULT);

        TYPE_DEFAULTS.put(ShipType.BATTLESHIP, CAPITAL_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.BATTLECRUISER, BATTLECRUISER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.HEAVY_CRUISER, CRUISER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.LIGHT_CRUISER, LIGHT_CRUISER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.DESTROYER, DESTROYER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.MONITOR, MONITOR_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.AIRCRAFT_CARRIER, CARRIER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.LIGHT_AIRCRAFT_CARRIER, LIGHT_CARRIER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.SUBMARINE, SUBMARINE_DEFAULT);
    }

    private RiggingMountLayout() {}

    public static void replaceDataLayouts(@Nullable DataSnapshot snapshot) {
        dataSnapshot = snapshot == null ? DataSnapshot.EMPTY : snapshot;
    }

    public static void resetDataLayouts() {
        dataSnapshot = DataSnapshot.EMPTY;
    }

    public static DataSnapshot activeDataSnapshot() {
        return dataSnapshot;
    }

    // 预留逐舰独立挂点覆写注册口，后续每艘船定制挂点时无需改动渲染或战斗逻辑。
    public static void registerShipOverride(ResourceLocation shipId, List<RiggingMountSlot> slots) {
        Objects.requireNonNull(shipId, "shipId");
        Objects.requireNonNull(slots, "slots");
        SHIP_OVERRIDES.put(shipId, List.copyOf(slots));
    }

    public static void clearShipOverride(ResourceLocation shipId) {
        if (shipId != null) SHIP_OVERRIDES.remove(shipId);
    }

    public static void registerTypeOverride(ShipType shipType, List<RiggingMountSlot> slots) {
        Objects.requireNonNull(shipType, "shipType");
        Objects.requireNonNull(slots, "slots");
        TYPE_OVERRIDES.put(shipType, List.copyOf(slots));
    }

    public static void clearTypeOverride(ShipType shipType) {
        if (shipType != null) TYPE_OVERRIDES.remove(shipType);
    }

    public static List<RiggingMountSlot> slotsFor(@Nullable ShipDefinition ship) {
        if (ship == null) return List.of();
        return slotsFor(ship.id(), ship.type(), ship.size());
    }

    public static List<RiggingMountSlot> slotsFor(@Nullable ResourceLocation shipId, @Nullable ShipType shipType, @Nullable ShipSize shipSize) {
        DataSnapshot data = dataSnapshot;
        if (shipId != null) {
            List<RiggingMountSlot> byShip = SHIP_OVERRIDES.get(shipId);
            if (byShip != null) return byShip;
            List<RiggingMountSlot> dataShip = data.shipLayouts().get(shipId);
            if (dataShip != null) return dataShip;
        }
        if (shipType != null) {
            List<RiggingMountSlot> byType = TYPE_OVERRIDES.get(shipType);
            if (byType != null) return byType;
            List<RiggingMountSlot> dataType = data.typeLayouts().get(shipType);
            if (dataType != null) return dataType;
        }
        if (shipSize != null) {
            List<RiggingMountSlot> dataSize = data.sizeLayouts().get(shipSize);
            if (dataSize != null) return dataSize;
        }
        if (shipType != null) {
            List<RiggingMountSlot> builtInType = TYPE_DEFAULTS.get(shipType);
            if (builtInType != null) return builtInType;
        }
        if (shipSize != null) {
            return SIZE_DEFAULTS.getOrDefault(shipSize, SMALL_DEFAULT);
        }
        return List.of();
    }

    public static Optional<RiggingMountSlot> slotFor(@Nullable ShipDefinition ship, int slotIndex) {
        if (ship == null || slotIndex < 0) return Optional.empty();
        return slotFor(ship.id(), ship.type(), ship.size(), slotIndex);
    }

    public static Optional<RiggingMountSlot> slotFor(@Nullable ResourceLocation shipId, @Nullable ShipType shipType,
                                                     @Nullable ShipSize shipSize, int slotIndex) {
        if (slotIndex < 0) return Optional.empty();
        for (RiggingMountSlot slot : slotsFor(shipId, shipType, shipSize)) {
            if (slot.slotIndex() == slotIndex) return Optional.of(slot);
        }
        return Optional.empty();
    }

    // 按船型提供默认背架缩放系数，供原型舰装在不同船型间区分体量；优先读取数据包覆写值。
    public static float defaultScale(@Nullable ShipSize size) {
        if (size == null) return 0.88F;
        Float custom = dataSnapshot.sizeScales().get(size);
        if (custom != null && Float.isFinite(custom) && custom > 0.0F) {
            return custom;
        }
        return switch (size) {
            case LARGE -> 1.00F;
            case MEDIUM -> 0.88F;
            case SMALL -> 0.76F;
        };
    }
}
