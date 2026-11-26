package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 0.2.5 首批 5 型主炮、1 型副炮与 1 型深弹投射器的战斗参数目录（与设计方案第 4 节严格对齐）。
public final class WeaponCombatCatalog {
    private WeaponCombatCatalog() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("piranport", path);
    }

    public static final List<WeaponCombatSpec> ALL = List.of(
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
                    1.20F, 1.20F, 2.2F, 4.0F, 0.0F, 0.0F, 1, GuidanceKind.BALLISTIC, false)
    );

    private static final Map<ResourceLocation, WeaponCombatSpec> BY_ID = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(WeaponCombatSpec::equipmentId, Function.identity()));

    public static Optional<WeaponCombatSpec> find(@Nullable ResourceLocation equipmentId) {
        return equipmentId == null ? Optional.empty() : Optional.ofNullable(BY_ID.get(equipmentId));
    }

    public static boolean isActiveManualWeapon(@Nullable ResourceLocation equipmentId) {
        return find(equipmentId).map(spec -> spec.isMainGun() || spec.isDepthCharge()).orElse(false);
    }
}
