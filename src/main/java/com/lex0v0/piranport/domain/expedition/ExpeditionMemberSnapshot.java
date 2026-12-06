package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// 远征读取的单舰身份、熟练度和已装配装备与战术。
public record ExpeditionMemberSnapshot(ResourceLocation shipId, ShipType shipType, int proficiency,
                                       int weaponCount, int armorCount, int sonarCount, int radarCount,
                                       int propulsionCount, Map<ResourceLocation, Integer> equippedTacticLevels) {
    public ExpeditionMemberSnapshot {
        equippedTacticLevels = Map.copyOf(equippedTacticLevels);
    }

    public static boolean isEscortWeapon(EquipmentCategory category) {
        return switch (category) {
            case MAIN_GUN, TORPEDO_LAUNCHER, MISSILE_LAUNCHER, FIGHTER, BOMBER,
                    TORPEDO_BOMBER, RECONNAISSANCE_AIRCRAFT -> true;
            default -> false;
        };
    }
}
