package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.domain.equipment.ArmorClass;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.GunClass;
import com.lex0v0.piranport.domain.equipment.TorpedoUse;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import java.util.Comparator;
import java.util.List;

// 创造栏「舰娘与武装」排序规则：舰娘按舰型注册顺序→星级降序；装备按物品注册大类→子类型→星级降序；同键保留目录稳定顺序。
public final class ArmamentCreativeOrder {
    public static final Comparator<ShipDefinition> SHIP_COMPARATOR = Comparator
            .comparingInt((ShipDefinition ship) -> ship.type().ordinal())
            .thenComparing(Comparator.comparingInt((ShipDefinition ship) -> ship.tier().stars()).reversed());

    public static final Comparator<EquipmentDefinition> EQUIPMENT_COMPARATOR = Comparator
            .comparingInt((EquipmentDefinition model) -> categoryRank(model.category()))
            .thenComparingInt(ArmamentCreativeOrder::subtypeRank)
            .thenComparing(Comparator.comparingInt((EquipmentDefinition model) -> model.tier().stars()).reversed());

    private ArmamentCreativeOrder() {}

    public static List<ShipDefinition> sortShips(List<ShipDefinition> ships) {
        return ships.stream().sorted(SHIP_COMPARATOR).toList();
    }

    public static List<EquipmentDefinition> sortEquipment(List<EquipmentDefinition> equipment) {
        return equipment.stream().sorted(EQUIPMENT_COMPARATOR).toList();
    }

    public static int categoryRank(EquipmentCategory category) {
        return switch (category) {
            case MAIN_GUN -> 0;
            case TORPEDO_LAUNCHER -> 1;
            case DEPTH_CHARGE_PROJECTOR -> 2;
            case MISSILE_LAUNCHER -> 3;
            case FIGHTER -> 4;
            case BOMBER -> 5;
            case TORPEDO_BOMBER -> 6;
            case RECONNAISSANCE_AIRCRAFT -> 7;
            case ARMOR -> 8;
            case PROPULSION_SYSTEM -> 9;
            case RADAR -> 10;
            case SONAR -> 11;
            case SECONDARY_GUN -> 12;
            case QUICK_REPAIR -> 13;
            case DAMAGE_CONTROL -> 14;
        };
    }

    public static int subtypeRank(EquipmentDefinition model) {
        return switch (model.category()) {
            case MAIN_GUN -> model.gunClass().map(ArmamentCreativeOrder::gunClassRank).orElse(Integer.MAX_VALUE);
            case TORPEDO_LAUNCHER -> model.torpedoUse().map(ArmamentCreativeOrder::torpedoUseRank).orElse(Integer.MAX_VALUE);
            case MISSILE_LAUNCHER -> model.missileSpec().map(spec -> switch (spec.role()) {
                case ANTI_SHIP -> spec.submarineCapable() ? 1 : 0;
                case ANTI_AIR -> spec.submarineCapable() ? 3 : 2;
            }).orElse(Integer.MAX_VALUE);
            case ARMOR -> model.armorClass().map(ArmamentCreativeOrder::armorClassRank).orElse(Integer.MAX_VALUE);
            default -> 0;
        };
    }

    private static int gunClassRank(GunClass gunClass) {
        return switch (gunClass) {
            case LARGE -> 0;
            case MEDIUM_HEAVY -> 1;
            case MEDIUM_LIGHT -> 2;
            case SMALL -> 3;
        };
    }

    private static int torpedoUseRank(TorpedoUse torpedoUse) {
        return switch (torpedoUse) {
            case GENERAL -> 0;
            case SUBMARINE -> 1;
        };
    }

    private static int armorClassRank(ArmorClass armorClass) {
        return switch (armorClass) {
            case LARGE -> 0;
            case MEDIUM -> 1;
            case SMALL -> 2;
        };
    }
}
