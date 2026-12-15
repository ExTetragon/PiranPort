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

    // 0.6.6 六套舰种通用悬浮背架逻辑挂点（与 rigging_capital/cruiser/destroyer/carrier/light_carrier/submarine 实装枢轴精确对齐，误差 <= 0.01 格）。
    public static final List<RiggingMountSlot> CAPITAL_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.825, 1.025, 0.137, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(1, "weapon_1", -0.850, 1.113, 0.012, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.66),
            new RiggingMountSlot(2, "weapon_2", 1.263, 1.012, -0.312, -10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(3, "weapon_3", -1.300, 1.075, -0.413, 10.0F, 0.0F, -115.0F, 115.0F, -35.0F, 45.0F, 0.60),
            new RiggingMountSlot(4, "weapon_4", 0.787, 1.350, -0.688, -12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56),
            new RiggingMountSlot(5, "weapon_5", -1.363, 0.600, -0.800, 12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.56)
    );

    public static final List<RiggingMountSlot> CRUISER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.750, 0.988, 0.062, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(1, "weapon_1", -0.750, 1.113, -0.087, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.58),
            new RiggingMountSlot(2, "weapon_2", 1.087, 0.950, -0.338, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(3, "weapon_3", -1.212, 0.688, -0.113, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(4, "weapon_4", 0.662, 1.294, -0.600, -14.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50)
    );

    public static final List<RiggingMountSlot> DESTROYER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.612, 0.988, -0.312, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.613, 1.025, -0.188, 0.0F, 0.0F, -110.0F, 110.0F, -35.0F, 45.0F, 0.48),
            new RiggingMountSlot(2, "weapon_2", 0.688, 0.863, 0.025, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -0.975, 0.662, -0.038, 10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44)
    );

    public static final List<RiggingMountSlot> CARRIER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.863, 1.018, 0.400, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.52),
            new RiggingMountSlot(1, "weapon_1", -0.819, 1.093, 0.069, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.50),
            new RiggingMountSlot(2, "weapon_2", 0.863, 1.018, -0.112, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.50),
            new RiggingMountSlot(3, "weapon_3", -0.819, 1.093, -0.381, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.48),
            new RiggingMountSlot(4, "weapon_4", 0.863, 1.018, -0.600, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.48),
            new RiggingMountSlot(5, "weapon_5", -0.925, 0.760, -0.837, 12.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.46)
    );

    public static final List<RiggingMountSlot> LIGHT_CARRIER_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.738, 1.018, 0.162, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.46),
            new RiggingMountSlot(1, "weapon_1", -0.713, 0.930, -0.025, 0.0F, 0.0F, -110.0F, 110.0F, -30.0F, 40.0F, 0.46),
            new RiggingMountSlot(2, "weapon_2", 0.738, 1.018, -0.350, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(3, "weapon_3", -0.713, 0.930, -0.412, 0.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.44),
            new RiggingMountSlot(4, "weapon_4", 0.812, 0.708, -0.938, -10.0F, 0.0F, -115.0F, 115.0F, -30.0F, 40.0F, 0.42)
    );

    public static final List<RiggingMountSlot> SUBMARINE_DEFAULT = List.of(
            new RiggingMountSlot(0, "weapon_0", 0.562, 0.812, 0.594, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.48),
            new RiggingMountSlot(1, "weapon_1", -0.550, 0.950, 0.181, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.44),
            new RiggingMountSlot(2, "weapon_2", 0.562, 0.694, 0.594, 0.0F, 0.0F, -90.0F, 90.0F, -35.0F, 35.0F, 0.48),
            new RiggingMountSlot(3, "weapon_3", -0.713, 0.537, 0.319, 8.0F, 0.0F, -95.0F, 95.0F, -30.0F, 35.0F, 0.42)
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
        TYPE_DEFAULTS.put(ShipType.BATTLECRUISER, CAPITAL_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.HEAVY_CRUISER, CRUISER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.LIGHT_CRUISER, CRUISER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.DESTROYER, DESTROYER_DEFAULT);
        TYPE_DEFAULTS.put(ShipType.MONITOR, DESTROYER_DEFAULT);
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
