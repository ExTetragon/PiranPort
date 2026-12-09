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
            1, 6, 1,
            99.0F, 3,
            AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS,
            12.0, 110.0,
            1.50F, 1.95F,
            13.0F, 21.5F, 0.0F,
            30,
            33.0F, 3, 1, 2, 3,
            AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS,
            AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER,
            AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS,
            1.0F);

    public static final AircraftCombatSpec B25_DOOLITTLE = new AircraftCombatSpec(
            id("b25_doolittle"),
            EquipmentCategory.BOMBER,
            AircraftRole.BOMBER,
            AmmunitionType.HIGH_EXPLOSIVE_SHELL,
            1, 9, 1,
            114.0F, 3,
            98,
            9.0, 146.0,
            1.38F, 1.65F,
            10.5F, 0.0F, 2.4F,
            0,
            38.0F, 3, 3, 3, 1,
            AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS,
            AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER,
            AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS,
            1.0F);

    public static final AircraftCombatSpec TU91 = new AircraftCombatSpec(
            id("tu91"),
            EquipmentCategory.TORPEDO_BOMBER,
            AircraftRole.TORPEDO_BOMBER,
            AmmunitionType.STRAIGHT_RUNNING_TORPEDO,
            1, 6, 1,
            96.0F, 3,
            102,
            4.5, 134.0,
            1.28F, 1.56F,
            15.5F, 0.0F, 0.0F,
            0,
            32.0F, 3, 2, 4, 1,
            AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS,
            AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER,
            AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS,
            1.0F);

    public static final AircraftCombatSpec C6N_SAIUN = new AircraftCombatSpec(
            id("c6n_saiun"),
            EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
            AircraftRole.RECONNAISSANCE,
            null,
            0, 0, 0,
            30.0F, 1,
            90,
            16.0, 152.0,
            1.52F, 1.80F,
            0.0F, 0.0F, 0.0F,
            0,
            30.0F, 0, 0, 0, 1,
            AircraftSortieStateMath.DEFAULT_REGROUP_ORBIT_TICKS,
            AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER,
            0.0,
            1.0F);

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
