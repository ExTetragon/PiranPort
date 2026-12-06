package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

// 按派遣提示顺序检查编队门槛。
public final class ExpeditionRequirementMath {
    private ExpeditionRequirementMath() {}

    public enum RejectReason {
        OK, EMPTY_FLEET, DUPLICATE_SHIP_ID, NEED_MORE_SHIPS, MISSING_SHIP_SIZE,
        MISSING_SHIP_TYPE, MISSING_WEAPONS, MISSING_ARMOR, NEED_ABYSSAL_WILL
    }

    public static RejectReason check(
            ExpeditionRouteDefinition route, List<ExpeditionMemberSnapshot> members, boolean visitedAbyssalWill) {
        if (members.isEmpty()) return RejectReason.EMPTY_FLEET;
        if (route.requireAbyssalWill() && !visitedAbyssalWill) return RejectReason.NEED_ABYSSAL_WILL;

        Set<ResourceLocation> shipIds = new HashSet<>();
        Set<ShipType> shipTypes = EnumSet.noneOf(ShipType.class);
        int small = 0;
        int medium = 0;
        int large = 0;
        int weapons = 0;
        int armor = 0;
        for (ExpeditionMemberSnapshot member : members) {
            if (!shipIds.add(member.shipId())) return RejectReason.DUPLICATE_SHIP_ID;
            shipTypes.add(member.shipType());
            switch (member.shipType().size()) {
                case SMALL -> small++;
                case MEDIUM -> medium++;
                case LARGE -> large++;
            }
            weapons += member.weaponCount();
            armor += member.armorCount();
        }

        ExpeditionRouteDefinition.Requirements requirements = route.requirements();
        if (members.size() < requirements.minShips()) return RejectReason.NEED_MORE_SHIPS;
        if (small < requirements.minSmall() || medium < requirements.minMedium()
                || large < requirements.minLarge() || medium + large < requirements.minMediumOrLarge()) {
            return RejectReason.MISSING_SHIP_SIZE;
        }
        for (Set<ShipType> anyOf : requirements.requiredAnyOfTypes()) {
            if (Collections.disjoint(shipTypes, anyOf)) return RejectReason.MISSING_SHIP_TYPE;
        }
        if (weapons < requirements.minWeapons()) return RejectReason.MISSING_WEAPONS;
        if (armor < requirements.minArmor()) return RejectReason.MISSING_ARMOR;
        return RejectReason.OK;
    }
}
