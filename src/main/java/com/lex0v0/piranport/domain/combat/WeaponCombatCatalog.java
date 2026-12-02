package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import java.util.AbstractList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.RandomAccess;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 战斗武器参数目录动态只读门面：内置 15 项武器供测试与登出兜底，运行期随装备数据包原子替换。
public final class WeaponCombatCatalog {
    private WeaponCombatCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final List<WeaponCombatSpec> BUILTINS = List.of(
            // 小型主炮：零重力高速直瞄、短装填、轻快清杂。
            new WeaponCombatSpec(id("experimental_coilgun"), EquipmentCategory.MAIN_GUN,
                    1, 1, 24, 20, 9.0F, 9.0F, 4.2F, 0.000F, 24.0,
                    0.75F, 1.50F, 1.8F, 1.8F, 0.25F, 2.6F, 1, GuidanceKind.BALLISTIC, false),
            // 中型轻主炮：双联 6 寸高平速射，AA 近炸半径额外 +0.6 格。
            new WeaponCombatSpec(id("british_twin_mkn5_6in"), EquipmentCategory.MAIN_GUN,
                    2, 2, 42, 30, 16.0F, 16.0F, 3.0F, 0.035F, 36.0,
                    0.56F, 1.15F, 2.2F, 2.2F, 0.35F, 3.4F, 1, GuidanceKind.BALLISTIC, false),
            // 中型重主炮：三联 8 寸自动炮，最高持续 DPS 压制主力。
            new WeaponCombatSpec(id("us_triple_mk16_8in"), EquipmentCategory.MAIN_GUN,
                    3, 3, 56, 30, 23.0F, 23.0F, 2.8F, 0.040F, 44.0,
                    0.46F, 0.95F, 2.6F, 2.6F, 0.45F, 3.0F, 1, GuidanceKind.BALLISTIC, false),
            // 大型主炮：意大利三联 381mm，高初速低弹道高精度狙击。
            new WeaponCombatSpec(id("italian_triple_381mm"), EquipmentCategory.MAIN_GUN,
                    3, 3, 96, 50, 30.0F, 30.0F, 3.3F, 0.040F, 56.0,
                    0.36F, 0.75F, 3.0F, 3.0F, 0.55F, 3.2F, 1, GuidanceKind.BALLISTIC, false),
            // 大型主炮：美国三联 16 寸 MK6，最重单轮爆发（6 槽齐射 210 伤，重创凋灵不秒杀）。
            new WeaponCombatSpec(id("us_triple_mk6_16in"), EquipmentCategory.MAIN_GUN,
                    3, 3, 116, 50, 35.0F, 35.0F, 2.6F, 0.045F, 64.0,
                    0.31F, 0.65F, 3.2F, 3.2F, 0.55F, 3.2F, 1, GuidanceKind.BALLISTIC, false),
            // 设备栏副炮：双联 3 寸自动近防，弹药隔离仅耗 1 枚 AA 弹。
            new WeaponCombatSpec(id("us_twin_3in_secondary"), EquipmentCategory.SECONDARY_GUN,
                    2, 1, 22, 0, 6.0F, 6.0F, 3.6F, 0.015F, 20.0,
                    0.90F, 0.90F, 1.5F, 1.5F, 0.15F, 2.8F, 1, GuidanceKind.BALLISTIC, false),
            // 武器栏深弹投射器：刺猬弹，中近程抛物线入水起爆对水中目标高额特攻。
            new WeaponCombatSpec(id("hedgehog_projector"), EquipmentCategory.DEPTH_CHARGE_PROJECTOR,
                    1, 1, 40, 0, 10.0F, 28.0F, 1.2F, 0.050F, 20.0,
                    1.20F, 1.20F, 2.2F, 4.0F, 0.0F, 0.0F, 1, GuidanceKind.BALLISTIC, false),
            // 武器栏通用鱼雷：六联 610mm，3 枚极窄扇（-1.5°/0°/+1.5°）、实扣 3 枚、14s 装填、直航 28 / 制导 22。
            new WeaponCombatSpec(id("japanese_sextuple_610mm"), EquipmentCategory.TORPEDO_LAUNCHER,
                    3, 3, 280, 25, 28.0F, 22.0F, 0.85F, 0.045F, 80.0,
                    0.25F, 0.60F, TorpedoBallisticsMath.WATER_SPLASH_RADIUS, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    1, GuidanceKind.ACOUSTIC, false),
            // 武器栏潜用鱼雷：G7eT10 线导，单发精准点射、实扣 1 枚、5s 装填、直航 32 / 制导 26。
            new WeaponCombatSpec(id("g7e_t10_submarine"), EquipmentCategory.TORPEDO_LAUNCHER,
                    1, 1, 100, 20, 32.0F, 26.0F, 0.80F, 0.045F, 88.0,
                    0.20F, 0.50F, TorpedoBallisticsMath.WATER_SPLASH_RADIUS, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE, (float) TorpedoBallisticsMath.PROXIMITY_FUSE_RADIUS,
                    1, GuidanceKind.ACOUSTIC, false),
            // 武器栏反舰导弹：上游-1，严格锁定、1 枚反舰导弹、160t 装填、38 伤 + 35% 穿甲、0.8 格贴体近炸无隔墙溅射。
            new WeaponCombatSpec(id("sy1_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    1, 1, 160, 30, MissileBallisticsMath.SY1_BASE_DAMAGE, 0.0F,
                    MissileBallisticsMath.SY1_LAUNCH_SPEED, 0.0F, 128.0,
                    0.25F, 0.60F, 0.0F, 0.0F,
                    MissileBallisticsMath.SY1_ARMOR_IGNORE, MissileBallisticsMath.SY1_PROXIMITY_RADIUS,
                    1, GuidanceKind.GUIDED, true, Optional.of(MissileSpec.SURFACE_ANTI_SHIP)),
            // 武器栏防空导弹：MK-10，快速主动防空 + 默认关玩家级严限反导，1 枚防空导弹、100t 手动冷却、72 格上限、2.5 格近炸 24 伤。
            new WeaponCombatSpec(id("mk10_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    1, 1, 100, 0, MissileBallisticsMath.MK10_AIR_DAMAGE, 0.0F,
                    MissileBallisticsMath.MK10_LAUNCH_SPEED, 0.0F, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE,
                    0.20F, 0.50F, 0.0F, 0.0F,
                    0.0F, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                    1, GuidanceKind.GUIDED, false, Optional.of(MissileSpec.SURFACE_ANTI_AIR)),
            // 武器栏四型舰载机：100t 返航整备冷却（不适配 135t），具体飞行与载荷参数由 AircraftCombatCatalog 定义。
            new WeaponCombatSpec(id("phantom_fg1"), EquipmentCategory.FIGHTER,
                    3, 2, AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS, 0,
                    AircraftCombatCatalog.PHANTOM_FG1.primaryBaseDamage(),
                    AircraftCombatCatalog.PHANTOM_FG1.secondaryBaseDamage(),
                    AircraftCombatCatalog.PHANTOM_FG1.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.PHANTOM_FG1.maxOperatingRadius(),
                    0.30F, 0.60F, 0.0F, 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, false),
            new WeaponCombatSpec(id("b25_doolittle"), EquipmentCategory.BOMBER,
                    3, 1, AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS, 0,
                    AircraftCombatCatalog.B25_DOOLITTLE.primaryBaseDamage(), 0.0F,
                    AircraftCombatCatalog.B25_DOOLITTLE.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.B25_DOOLITTLE.maxOperatingRadius(),
                    0.35F, 0.70F, AircraftCombatCatalog.B25_DOOLITTLE.splashRadius(), 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, true),
            new WeaponCombatSpec(id("tu91"), EquipmentCategory.TORPEDO_BOMBER,
                    2, 1, AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS, 0,
                    AircraftCombatCatalog.TU91.primaryBaseDamage(), 0.0F,
                    AircraftCombatCatalog.TU91.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.TU91.maxOperatingRadius(),
                    0.30F, 0.60F, 0.0F, 0.0F, TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE, 0.0F,
                    1, GuidanceKind.GUIDED, true),
            new WeaponCombatSpec(id("c6n_saiun"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
                    1, 0, AircraftCombatSpec.DEFAULT_TURNAROUND_TICKS, 0,
                    0.0F, 0.0F,
                    AircraftCombatCatalog.C6N_SAIUN.cruiseSpeedBlocksPerTick(), 0.0F,
                    AircraftCombatCatalog.C6N_SAIUN.maxOperatingRadius(),
                    0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                    1, GuidanceKind.GUIDED, false)
    );

    private record Snapshot(List<WeaponCombatSpec> list, Map<ResourceLocation, WeaponCombatSpec> byId) {
        static Snapshot of(Collection<WeaponCombatSpec> entries) {
            LinkedHashMap<ResourceLocation, WeaponCombatSpec> map = new LinkedHashMap<>();
            if (entries != null) {
                for (WeaponCombatSpec spec : entries) {
                    if (spec != null && spec.equipmentId() != null) {
                        map.put(spec.equipmentId(), spec);
                    }
                }
            }
            return new Snapshot(List.copyOf(map.values()), Map.copyOf(map));
        }
    }

    private static final Snapshot BUILTIN_SNAPSHOT = Snapshot.of(BUILTINS);
    private static volatile Snapshot active = BUILTIN_SNAPSHOT;

    public static final List<WeaponCombatSpec> ALL = new DynamicList();

    private static final class DynamicList extends AbstractList<WeaponCombatSpec> implements RandomAccess {
        @Override
        public WeaponCombatSpec get(int index) {
            return active.list().get(index);
        }

        @Override
        public int size() {
            return active.list().size();
        }
    }

    public static List<WeaponCombatSpec> all() {
        return active.list();
    }

    public static List<WeaponCombatSpec> builtins() {
        return BUILTIN_SNAPSHOT.list();
    }

    public static Optional<WeaponCombatSpec> find(@Nullable ResourceLocation equipmentId) {
        return equipmentId == null ? Optional.empty() : Optional.ofNullable(active.byId().get(equipmentId));
    }

    public static boolean isActiveManualWeapon(@Nullable ResourceLocation equipmentId) {
        return find(equipmentId).map(spec -> spec.combatChannel().isActiveManualChannel()).orElse(false);
    }

    public static void replaceAll(@Nullable Collection<WeaponCombatSpec> entries) {
        Snapshot next = Snapshot.of(entries);
        active = next.list().isEmpty() ? BUILTIN_SNAPSHOT : next;
    }

    public static void resetToBuiltins() {
        active = BUILTIN_SNAPSHOT;
    }
}
