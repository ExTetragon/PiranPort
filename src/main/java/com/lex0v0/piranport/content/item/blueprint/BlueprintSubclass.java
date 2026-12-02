package com.lex0v0.piranport.content.item.blueprint;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.ship.ShipSize;
import java.util.Arrays;
import java.util.List;

// 定义图纸子类、许可归属和对应显示名称；舰船子类对应船型，装备子类对应装备分组。
public enum BlueprintSubclass {
    LARGE(ShipSize.LARGE),
    MEDIUM(ShipSize.MEDIUM),
    SMALL(ShipSize.SMALL),
    WEAPON(EquipmentCategory.Group.WEAPON, "weapon"),
    DEVICE(EquipmentCategory.Group.DEVICE, "device"),
    AIRCRAFT(EquipmentCategory.Group.AIRCRAFT, "aircraft");

    private final BlueprintFamily family;
    private final String path;
    private final ShipSize shipSize;
    private final EquipmentCategory.Group group;

    BlueprintSubclass(EquipmentCategory.Group group, String path) {
        this.family = BlueprintFamily.EQUIPMENT;
        this.path = path;
        this.shipSize = null;
        this.group = group;
    }

    BlueprintSubclass(ShipSize size) {
        this.family = BlueprintFamily.SHIP;
        this.path = size.path();
        this.shipSize = size;
        this.group = null;
    }

    public BlueprintFamily family() { return family; }
    public String translationKey() { return shipSize != null ? shipSize.translationKey() : "blueprint_subclass.piranport." + family.path() + "." + path; }
    public static BlueprintSubclass forShipSize(ShipSize size) {
        return Arrays.stream(values()).filter(subclass -> subclass.shipSize == size).findFirst().orElseThrow();
    }
    public static BlueprintSubclass forEquipmentGroup(EquipmentCategory.Group group) {
        return Arrays.stream(values()).filter(subclass -> subclass.group == group).findFirst().orElseThrow();
    }
    public String itemNameKey() { return "item.piranport." + family.path() + "_blueprint." + path; }
    public List<BlueprintType> types() {
        return Arrays.stream(BlueprintType.values()).filter(type -> type.subclass() == this).toList();
    }
}
