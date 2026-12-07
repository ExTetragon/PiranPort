package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 舰载机参数目录动态只读门面：内置四型舰载机供测试与登出兜底，运行期随装备数据包原子替换。
public final class AircraftCombatCatalog {
    private AircraftCombatCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final AircraftCombatSpec PHANTOM_FG1 = new AircraftCombatSpec(
            id("phantom_fg1"),
            EquipmentCategory.FIGHTER,
            AircraftRole.FIGHTER,
            AmmunitionType.ANTI_AIRCRAFT_SHELL,
            2, 6, 2,
            24.0F, 3,
            AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS,
            12.0, 96.0,
            1.45F, 1.95F,
            12.0F, 20.0F, 0.0F,
            30);

    public static final AircraftCombatSpec B25_DOOLITTLE = new AircraftCombatSpec(
            id("b25_doolittle"),
            EquipmentCategory.BOMBER,
            AircraftRole.BOMBER,
            AmmunitionType.HIGH_EXPLOSIVE_SHELL,
            1, 3, 1,
            24.0F, 3,
            AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS,
            9.0, 128.0,
            1.15F, 1.45F,
            15.0F, 0.0F, 1.8F,
            0);

    public static final AircraftCombatSpec TU91 = new AircraftCombatSpec(
            id("tu91"),
            EquipmentCategory.TORPEDO_BOMBER,
            AircraftRole.TORPEDO_BOMBER,
            AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
            1, 2, 1,
            22.0F, 3,
            AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS,
            4.5, 128.0,
            1.20F, 1.50F,
            28.0F, 0.0F, 0.0F,
            0);

    public static final AircraftCombatSpec C6N_SAIUN = new AircraftCombatSpec(
            id("c6n_saiun"),
            EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
            AircraftRole.RECONNAISSANCE,
            null,
            0, 0, 0,
            18.0F, 1,
            AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS,
            16.0, 128.0,
            1.35F, 1.65F,
            0.0F, 0.0F, 0.0F,
            0);

    public static final List<AircraftCombatSpec> BUILTINS = List.of(
            PHANTOM_FG1, B25_DOOLITTLE, TU91, C6N_SAIUN);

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
