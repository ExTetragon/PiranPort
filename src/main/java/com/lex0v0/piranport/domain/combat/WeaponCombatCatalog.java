package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 战斗武器参数目录动态只读门面：内置 15 项武器供测试与登出兜底，运行期随装备数据包原子替换。
public final class WeaponCombatCatalog {
    private WeaponCombatCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final List<WeaponCombatSpec> BUILTINS = List.of(
            // 小型主炮（T4 独占）：零重力高速直瞄、高穿甲高精度。
            new WeaponCombatSpec(id("experimental_coilgun"), EquipmentCategory.MAIN_GUN,
                    1, 1, 26, 20, 13.0F, 13.0F, 4.2F, 0.000F, 42.0,
                    0.35F, 0.70F, 1.8F, 1.8F, 0.50F, 2.6F, 1, GuidanceKind.BALLISTIC, false),
            // 中型轻主炮（T2）：双联 6 寸高平速射，AA 近炸半径额外 +0.6 格。
            new WeaponCombatSpec(id("british_twin_mkn5_6in"), EquipmentCategory.MAIN_GUN,
                    2, 2, 42, 30, 15.0F, 15.0F, 3.0F, 0.035F, 37.0,
                    0.54F, 1.08F, 2.2F, 2.2F, 0.34F, 3.4F, 1, GuidanceKind.BALLISTIC, false),
            // 中型重主炮（T3）：三联 8 寸自动炮，持续 DPS 压制主力。
            new WeaponCombatSpec(id("us_triple_mk16_8in"), EquipmentCategory.MAIN_GUN,
                    3, 3, 62, 30, 23.2F, 23.2F, 2.8F, 0.040F, 47.0,
                    0.44F, 0.90F, 2.6F, 2.6F, 0.46F, 3.0F, 1, GuidanceKind.BALLISTIC, false),
            // 大型主炮（T3）：意大利三联 381mm，高初速低弹道高精度狙击。
            new WeaponCombatSpec(id("italian_triple_381mm"), EquipmentCategory.MAIN_GUN,
                    3, 3, 94, 50, 37.5F, 37.5F, 3.3F, 0.040F, 60.0,
                    0.37F, 0.75F, 3.0F, 3.0F, 0.58F, 3.2F, 1, GuidanceKind.BALLISTIC, false),
            // 大型主炮（T3）：美国三联 16 寸 MK6，重型 AP 爆发。
            new WeaponCombatSpec(id("us_triple_mk6_16in"), EquipmentCategory.MAIN_GUN,
                    3, 3, 110, 50, 43.5F, 43.5F, 2.6F, 0.045F, 65.0,
                    0.32F, 0.65F, 3.2F, 3.2F, 0.62F, 3.2F, 1, GuidanceKind.BALLISTIC, false),
            // 设备栏副炮（T2）：双联 3 寸自动近防，弹药隔离仅耗 1 枚 AA 弹。
            new WeaponCombatSpec(id("us_twin_3in_secondary"), EquipmentCategory.SECONDARY_GUN,
                    2, 1, 22, 0, 5.2F, 5.8F, 3.6F, 0.015F, 22.0,
                    0.90F, 0.90F, 1.5F, 1.5F, 0.15F, 2.9F, 1, GuidanceKind.BALLISTIC, false),
            // 武器栏深弹投射器（T3）：刺猬弹，中近程抛物线入水起爆对水中目标高额特攻。
            new WeaponCombatSpec(id("hedgehog_projector"), EquipmentCategory.DEPTH_CHARGE_PROJECTOR,
                    1, 1, 34, 0, 10.0F, 34.0F, 1.2F, 0.050F, 28.0,
                    1.20F, 1.20F, 2.2F, 5.0F, 0.0F, 0.0F, 1, GuidanceKind.BALLISTIC, false),
            // 武器栏通用鱼雷（T3）：六联 610mm，3 枚极窄扇、实扣 3 枚、13s 装填、直航 31.5 / 制导 24.5、进水 ×1.25。
            new WeaponCombatSpec(id("japanese_sextuple_610mm"), EquipmentCategory.TORPEDO_LAUNCHER,
                    3, 3, 260, 25, 31.5F, 24.5F, 0.84F, 0.045F, 84.0,
                    0.25F, 0.60F, TorpedoBallisticsMath.WATER_SPLASH_RADIUS, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    0.55F, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    1, GuidanceKind.ACOUSTIC, false, Optional.empty(), 0.0F, 0, 1.25),
            // 武器栏潜用鱼雷（T3）：G7eT10 线导，单发精准点射、实扣 1 枚、4.8s 装填、直航 33.5 / 制导 28.5、进水 ×1.25。
            new WeaponCombatSpec(id("g7e_t10_submarine"), EquipmentCategory.TORPEDO_LAUNCHER,
                    1, 1, 96, 20, 33.5F, 28.5F, 0.84F, 0.045F, 92.0,
                    0.20F, 0.50F, TorpedoBallisticsMath.WATER_SPLASH_RADIUS, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    0.56F, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    1, GuidanceKind.ACOUSTIC, false, Optional.empty(), 0.0F, 0, 1.25),
            // 武器栏反舰导弹（T2）：上游-1，严格锁定、160t 装填、38 伤 + 36% 穿甲、118m 射程。
            new WeaponCombatSpec(id("sy1_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    1, 1, 160, 30, MissileBallisticsMath.SY1_BASE_DAMAGE, 0.0F,
                    MissileBallisticsMath.SY1_LAUNCH_SPEED, 0.0F, 118.0,
                    0.25F, 0.60F, 0.0F, 0.0F,
                    0.36F, MissileBallisticsMath.SY1_PROXIMITY_RADIUS,
                    1, GuidanceKind.GUIDED, true, Optional.of(MissileSpec.SURFACE_ANTI_SHIP)),
            // 武器栏防空导弹（T2）：MK-10，100t 手动冷却、72 格上限、2.5 格近炸 25 伤。
            new WeaponCombatSpec(id("mk10_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    1, 1, 100, 0, 25.0F, 0.0F,
                    MissileBallisticsMath.MK10_LAUNCH_SPEED, 0.0F, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE,
                    0.20F, 0.50F, 0.0F, 0.0F,
                    0.0F, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                    1, GuidanceKind.GUIDED, false, Optional.of(MissileSpec.SURFACE_ANTI_AIR)),
            // 武器栏四型舰载机（0.5.2 档位 2）。
            new WeaponCombatSpec(id("phantom_fg1"), EquipmentCategory.FIGHTER,
                    3, 1, AircraftCombatCatalog.PHANTOM_FG1.turnAroundCooldownTicks(), 0,
                    AircraftCombatCatalog.PHANTOM_FG1.primaryBaseDamage(),
                    AircraftCombatCatalog.PHANTOM_FG1.secondaryBaseDamage(),
                    AircraftCombatCatalog.PHANTOM_FG1.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.PHANTOM_FG1.maxOperatingRadius(),
                    0.30F, 0.60F, 0.0F, 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, false),
            new WeaponCombatSpec(id("b25_doolittle"), EquipmentCategory.BOMBER,
                    3, 1, AircraftCombatCatalog.B25_DOOLITTLE.turnAroundCooldownTicks(), 0,
                    AircraftCombatCatalog.B25_DOOLITTLE.primaryBaseDamage(), 0.0F,
                    AircraftCombatCatalog.B25_DOOLITTLE.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.B25_DOOLITTLE.maxOperatingRadius(),
                    0.35F, 0.70F, AircraftCombatCatalog.B25_DOOLITTLE.splashRadius(), 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, true),
            new WeaponCombatSpec(id("tu91"), EquipmentCategory.TORPEDO_BOMBER,
                    2, 1, AircraftCombatCatalog.TU91.turnAroundCooldownTicks(), 0,
                    AircraftCombatCatalog.TU91.primaryBaseDamage(), 0.0F,
                    AircraftCombatCatalog.TU91.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.TU91.maxOperatingRadius(),
                    0.30F, 0.60F, 0.0F, 0.0F, TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE, 0.0F,
                    1, GuidanceKind.GUIDED, true),
            new WeaponCombatSpec(id("c6n_saiun"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
                    1, 0, AircraftCombatCatalog.C6N_SAIUN.turnAroundCooldownTicks(), 0,
                    0.0F, 0.0F,
                    AircraftCombatCatalog.C6N_SAIUN.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.C6N_SAIUN.maxOperatingRadius(),
                    0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, false)
    );

    private static final ReloadableCatalog<ResourceLocation, WeaponCombatSpec> CATALOG =
            ReloadableCatalog.withBuiltins(BUILTINS, WeaponCombatSpec::equipmentId, 1L);

    public static final List<WeaponCombatSpec> ALL = CATALOG.dynamicList();

    public static List<WeaponCombatSpec> all() { return CATALOG.all(); }
    public static List<WeaponCombatSpec> builtins() { return CATALOG.builtins(); }
    public static Optional<WeaponCombatSpec> find(@Nullable ResourceLocation equipmentId) { return CATALOG.find(equipmentId); }

    public static boolean isActiveManualWeapon(@Nullable ResourceLocation equipmentId) {
        return find(equipmentId).map(spec -> spec.combatChannel().isActiveManualChannel()).orElse(false);
    }

    public static void replaceAll(@Nullable Collection<WeaponCombatSpec> entries) { CATALOG.replaceAll(entries); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
}
