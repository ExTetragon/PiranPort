package com.lex0v0.piranport.content.item.blueprint;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;

// 以稳定 ID 定义具体许可，独立于译名和枚举顺序；舰船与装备许可分别引用共用舰种与装备类别。
public enum BlueprintType {
    BATTLESHIP(ShipType.BATTLESHIP),
    BATTLECRUISER(ShipType.BATTLECRUISER),
    AIRCRAFT_CARRIER(ShipType.AIRCRAFT_CARRIER),
    HEAVY_CRUISER(ShipType.HEAVY_CRUISER),
    LIGHT_AIRCRAFT_CARRIER(ShipType.LIGHT_AIRCRAFT_CARRIER),
    LIGHT_CRUISER(ShipType.LIGHT_CRUISER),
    MONITOR(ShipType.MONITOR),
    DESTROYER(ShipType.DESTROYER),
    SUBMARINE(ShipType.SUBMARINE),
    MAIN_GUN(EquipmentCategory.MAIN_GUN),
    TORPEDO_LAUNCHER(EquipmentCategory.TORPEDO_LAUNCHER),
    DEPTH_CHARGE_PROJECTOR(EquipmentCategory.DEPTH_CHARGE_PROJECTOR),
    MISSILE_LAUNCHER(EquipmentCategory.MISSILE_LAUNCHER),
    ARMOR(EquipmentCategory.ARMOR),
    PROPULSION_SYSTEM(EquipmentCategory.PROPULSION_SYSTEM),
    RADAR(EquipmentCategory.RADAR),
    SONAR(EquipmentCategory.SONAR),
    QUICK_REPAIR(EquipmentCategory.QUICK_REPAIR),
    DAMAGE_CONTROL(EquipmentCategory.DAMAGE_CONTROL),
    SECONDARY_GUN(EquipmentCategory.SECONDARY_GUN),
    FIGHTER(EquipmentCategory.FIGHTER),
    BOMBER(EquipmentCategory.BOMBER),
    TORPEDO_BOMBER(EquipmentCategory.TORPEDO_BOMBER),
    RECONNAISSANCE_AIRCRAFT(EquipmentCategory.RECONNAISSANCE_AIRCRAFT);

    private static final Map<ResourceLocation, BlueprintType> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(BlueprintType::id, Function.identity()));
    private final BlueprintSubclass subclass;
    private final ShipType shipType;
    private final EquipmentCategory category;

    BlueprintType(EquipmentCategory category) {
        this.subclass = BlueprintSubclass.forEquipmentGroup(category.group());
        this.shipType = null;
        this.category = category;
    }

    BlueprintType(ShipType type) {
        this.subclass = BlueprintSubclass.forShipSize(type.size());
        this.shipType = type;
        this.category = null;
    }

    public BlueprintSubclass subclass() { return subclass; }
    public BlueprintFamily family() { return subclass.family(); }
    public ResourceLocation id() { return shipType != null ? shipType.id() : ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, family().path() + "/" + category.path()); }
    public String translationKey() { return shipType != null ? shipType.translationKey() : category.translationKey(); }
    public static BlueprintType byId(ResourceLocation id) { return BY_ID.get(id); }
    public static BlueprintType forCategory(EquipmentCategory category) { return byId(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "equipment/" + category.path())); }
}
