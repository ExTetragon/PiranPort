package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 舰载机参数目录动态只读门面：由 sync_builtins.py 按 equipment/*.json 生成（16 型舰载机），运行期随装备数据包原子替换。
public final class AircraftCombatCatalog {
    private AircraftCombatCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final AircraftCombatSpec PHANTOM_FG1 =
            new AircraftCombatSpec(id("phantom_fg1"), EquipmentCategory.FIGHTER, AircraftRole.FIGHTER, AmmunitionType.ANTI_AIRCRAFT_SHELL,
                    1, 6, 1, 99.0F, 3, 100,
                    12.0, 110.0, 1.5F, 1.95F,
                    13.0F, 21.5F, 0.0F, 30,
                    33.0F, 3, 1, 2, 3,
                    45, 0.4F, 32.0, 1.0F);

    public static final AircraftCombatSpec B25_DOOLITTLE =
            new AircraftCombatSpec(id("b25_doolittle"), EquipmentCategory.BOMBER, AircraftRole.BOMBER, AmmunitionType.HIGH_EXPLOSIVE_SHELL,
                    1, 9, 1, 114.0F, 3, 98,
                    9.0, 146.0, 1.38F, 1.65F,
                    10.5F, 0.0F, 2.4F, 0,
                    38.0F, 3, 3, 3, 1,
                    45, 0.4F, 32.0, 1.0F);

    public static final AircraftCombatSpec TU91 =
            new AircraftCombatSpec(id("tu91"), EquipmentCategory.TORPEDO_BOMBER, AircraftRole.TORPEDO_BOMBER, AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
                    1, 6, 1, 96.0F, 3, 102,
                    4.5, 134.0, 1.28F, 1.56F,
                    15.5F, 0.0F, 0.0F, 0,
                    32.0F, 3, 2, 4, 1,
                    45, 0.4F, 32.0, 1.0F);

    public static final AircraftCombatSpec C6N_SAIUN =
            new AircraftCombatSpec(id("c6n_saiun"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT, AircraftRole.RECONNAISSANCE, null,
                    0, 0, 0, 30.0F, 1, 90,
                    16.0, 152.0, 1.52F, 1.8F,
                    0.0F, 0.0F, 0.0F, 0,
                    30.0F, 0, 0, 0, 1,
                    45, 0.4F, 0.0, 1.0F);

    public static final List<AircraftCombatSpec> BUILTINS = List.of(
            new AircraftCombatSpec(id("f4f_wildcat"), EquipmentCategory.FIGHTER, AircraftRole.FIGHTER, AmmunitionType.ANTI_AIRCRAFT_SHELL,
                    1, 4, 1, 60.0F, 3, 116,
                    11.0, 84.0, 1.22F, 1.58F,
                    8.5F, 13.0F, 0.0F, 34,
                    20.0F, 2, 1, 2, 3,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("a6m5_zero"), EquipmentCategory.FIGHTER, AircraftRole.FIGHTER, AmmunitionType.ANTI_AIRCRAFT_SHELL,
                    1, 5, 1, 66.0F, 3, 96,
                    11.5, 98.0, 1.38F, 1.78F,
                    10.0F, 16.5F, 0.0F, 30,
                    22.0F, 2, 1, 2, 3,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("f6f_hellcat"), EquipmentCategory.FIGHTER, AircraftRole.FIGHTER, AmmunitionType.ANTI_AIRCRAFT_SHELL,
                    1, 5, 1, 84.0F, 3, 110,
                    11.5, 94.0, 1.3F, 1.68F,
                    11.0F, 15.5F, 0.0F, 32,
                    28.0F, 2, 1, 2, 3,
                    45, 0.4F, 32.0, 1.0F),
            PHANTOM_FG1,
            new AircraftCombatSpec(id("sbd_dauntless"), EquipmentCategory.BOMBER, AircraftRole.BOMBER, AmmunitionType.HIGH_EXPLOSIVE_SHELL,
                    1, 4, 1, 60.0F, 3, 116,
                    8.5, 104.0, 1.05F, 1.36F,
                    7.5F, 0.0F, 2.0F, 0,
                    20.0F, 2, 2, 3, 1,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("d4y_suisei"), EquipmentCategory.BOMBER, AircraftRole.BOMBER, AmmunitionType.HIGH_EXPLOSIVE_SHELL,
                    1, 6, 1, 72.0F, 3, 96,
                    9.0, 118.0, 1.22F, 1.56F,
                    8.0F, 0.0F, 2.2F, 0,
                    24.0F, 2, 3, 3, 1,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("gannet_as1"), EquipmentCategory.BOMBER, AircraftRole.BOMBER, AmmunitionType.HIGH_EXPLOSIVE_SHELL,
                    1, 6, 1, 78.0F, 3, 104,
                    8.0, 116.0, 1.1F, 1.4F,
                    6.5F, 0.0F, 2.3F, 0,
                    26.0F, 2, 3, 3, 1,
                    45, 0.4F, 32.0, 1.8F),
            new AircraftCombatSpec(id("us_a4_skyhawk"), EquipmentCategory.BOMBER, AircraftRole.BOMBER, AmmunitionType.HIGH_EXPLOSIVE_SHELL,
                    1, 9, 1, 96.0F, 3, 96,
                    10.0, 132.0, 1.4F, 1.75F,
                    8.5F, 0.0F, 2.4F, 0,
                    32.0F, 3, 3, 3, 1,
                    45, 0.4F, 32.0, 1.0F),
            B25_DOOLITTLE,
            new AircraftCombatSpec(id("swordfish"), EquipmentCategory.TORPEDO_BOMBER, AircraftRole.TORPEDO_BOMBER, AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
                    1, 4, 1, 66.0F, 3, 110,
                    4.5, 102.0, 0.98F, 1.24F,
                    11.5F, 0.0F, 0.0F, 0,
                    22.0F, 2, 2, 4, 1,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("b6n_tenzan"), EquipmentCategory.TORPEDO_BOMBER, AircraftRole.TORPEDO_BOMBER, AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
                    1, 4, 1, 75.0F, 3, 114,
                    4.5, 118.0, 1.12F, 1.4F,
                    15.0F, 0.0F, 0.0F, 0,
                    25.0F, 2, 2, 4, 1,
                    45, 0.4F, 32.0, 1.0F),
            new AircraftCombatSpec(id("b7a_ryusei"), EquipmentCategory.TORPEDO_BOMBER, AircraftRole.TORPEDO_BOMBER, AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
                    1, 4, 1, 72.0F, 3, 98,
                    4.5, 122.0, 1.24F, 1.54F,
                    14.0F, 0.0F, 0.0F, 0,
                    24.0F, 2, 2, 4, 1,
                    45, 0.4F, 32.0, 1.0F),
            TU91,
            new AircraftCombatSpec(id("e13a_jake"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT, AircraftRole.RECONNAISSANCE, null,
                    0, 0, 0, 18.0F, 1, 110,
                    14.0, 104.0, 1.15F, 1.4F,
                    0.0F, 0.0F, 0.0F, 0,
                    18.0F, 0, 0, 0, 1,
                    45, 0.4F, 0.0, 1.0F),
            new AircraftCombatSpec(id("soc_seagull"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT, AircraftRole.RECONNAISSANCE, null,
                    0, 0, 0, 24.0F, 1, 100,
                    15.0, 126.0, 1.3F, 1.56F,
                    0.0F, 0.0F, 0.0F, 0,
                    24.0F, 0, 0, 0, 1,
                    45, 0.4F, 0.0, 1.0F),
            C6N_SAIUN
    );

    private static final ReloadableCatalog<ResourceLocation, AircraftCombatSpec> CATALOG =
            ReloadableCatalog.withBuiltins(BUILTINS, AircraftCombatSpec::equipmentId, 1L);

    public static final List<AircraftCombatSpec> ALL = CATALOG.dynamicList();

    public static List<AircraftCombatSpec> all() { return CATALOG.all(); }
    public static List<AircraftCombatSpec> builtins() { return CATALOG.builtins(); }
    public static Optional<AircraftCombatSpec> find(@Nullable ResourceLocation equipmentId) { return CATALOG.find(equipmentId); }
    public static boolean isAircraft(@Nullable ResourceLocation equipmentId) { return CATALOG.containsKey(equipmentId); }
    public static void replaceAll(@Nullable Collection<AircraftCombatSpec> entries) { CATALOG.replaceAll(entries); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
}
