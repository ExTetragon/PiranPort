package com.lex0v0.piranport.domain.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

// 0.2.8 纯领域单元测试（ES01）：护甲抗冲击与 AP 耦合、快修阈值、航速硬顶、雷达/声呐递减曲线、全舰种适配矩阵与维修计价。
final class EquipmentSurvivalUnitTest {
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private static EquipmentDefinition eq(String path) {
        return EquipmentDefinitions.find(id(path)).orElseThrow();
    }

    private static ShipDefinition dummyShip(String path, ShipType type) {
        return new ShipDefinition(id(path), type, ShipNationality.UNITED_KINGDOM, List.of(path), new ShipStats(20, 4, 6.0));
    }

    @Test
    void navalMitigationFollowsHyperbolicCurveCapFloorAndApCoupling() {
        assertEquals(0.0, EquipmentSurvivalMath.navalMitigation(0.0, 0.0F), 1.0E-6);
        // 单件大甲 P=6 -> 6/26 ≈ 23.077%
        assertEquals(6.0 / 26.0, EquipmentSurvivalMath.navalMitigation(6.0, 0.0F), 1.0E-6);
        // 4 件大甲 P=24 -> 24/44 = 54.5% 触发 50% 硬封顶
        assertEquals(0.50, EquipmentSurvivalMath.navalMitigation(24.0, 0.0F), 1.0E-6);
        // AP armorIgnore=0.5 穿透 P=20 -> P_eff=10 -> 10/30 = 33.33%
        assertEquals(10.0 / 30.0, EquipmentSurvivalMath.navalMitigation(20.0, 0.5F), 1.0E-6);
        // 保底不低于 1.0F，且不抬高本来就 < 1.0F 的伤害
        assertEquals(1.0F, EquipmentSurvivalMath.applyNavalMitigation(1.5F, 24.0, 0.0F), 1.0E-5F);
        assertEquals(0.5F, EquipmentSurvivalMath.applyNavalMitigation(0.5F, 24.0, 0.0F), 1.0E-5F);
        assertEquals(4.0, EquipmentSurvivalMath.armorToughnessBonus(ArmorClass.LARGE), 1.0E-6);
    }

    @Test
    void quickRepairThresholdAndCappedWaterSpeedRespectBounds() {
        // 大型船 58 HP：<= 50 HP 触发
        assertFalse(EquipmentSurvivalMath.shouldAutoQuickRepair(58.0F, 58.0F));
        assertFalse(EquipmentSurvivalMath.shouldAutoQuickRepair(51.0F, 58.0F));
        assertTrue(EquipmentSurvivalMath.shouldAutoQuickRepair(50.0F, 58.0F));
        // 低血上限 12 HP：max(12-8=4, 12*0.5=6) = 6 HP 触发
        assertFalse(EquipmentSurvivalMath.shouldAutoQuickRepair(7.0F, 12.0F));
        assertTrue(EquipmentSurvivalMath.shouldAutoQuickRepair(6.0F, 12.0F));

        // 航速硬上限：巡航 <= 13.0，冲刺 <= 16.5，超重倍率生效
        assertEquals(13.0, EquipmentSurvivalMath.cappedWaterSpeed(20.0, 1.0, 1.0), 1.0E-6);
        assertEquals(16.5, EquipmentSurvivalMath.cappedWaterSpeed(20.0, 1.3, 1.0), 1.0E-6);
        assertEquals(13.0 * 0.85, EquipmentSurvivalMath.cappedWaterSpeed(20.0, 1.0, 0.85), 1.0E-6);

        // 0.2.13 变身 10s 截断血量存返预算：未截断/满血退态享受全额增量，残血退态 0 预算，半血严格以截断值封顶
        assertEquals(38.0F, EquipmentSurvivalMath.computeTransformRegenBudget(38.0F, -1.0F), 1.0E-6F);
        assertEquals(0.0F, EquipmentSurvivalMath.computeTransformRegenBudget(38.0F, 0.0F), 1.0E-6F);
        assertEquals(15.0F, EquipmentSurvivalMath.computeTransformRegenBudget(38.0F, 15.0F), 1.0E-6F);
        assertEquals(10.0F, EquipmentSurvivalMath.computeTransformRegenBudget(10.0F, 38.0F), 1.0E-6F);
        assertEquals(0.0F, EquipmentSurvivalMath.computeTransformRegenBudget(0.0F, -1.0F), 1.0E-6F);
    }

    @Test
    void radarAndSonarDiminishingCurveMatchesSpecSequence() {
        assertEquals(0.0, EquipmentSurvivalMath.diminishingEffectiveCount(0), 1.0E-6);
        assertEquals(1.0, EquipmentSurvivalMath.diminishingEffectiveCount(1), 1.0E-6);
        assertEquals(1.5, EquipmentSurvivalMath.diminishingEffectiveCount(2), 1.0E-6);
        assertEquals(1.75, EquipmentSurvivalMath.diminishingEffectiveCount(3), 1.0E-6);
        assertEquals(1.875, EquipmentSurvivalMath.diminishingEffectiveCount(4), 1.0E-6);

        LockSensorProfile none = EquipmentSurvivalMath.sensorProfile(0, 0);
        assertEquals(48.0, none.maxLockRange(), 1.0E-6);
        assertEquals(1.0F, none.convergeSpeedMultiplier(), 1.0E-6F);
        assertFalse(none.canTrackUnderwater());
        assertEquals(20.0, none.secondaryRange(), 1.0E-6);

        LockSensorProfile r1 = EquipmentSurvivalMath.sensorProfile(1, 0);
        assertEquals(96.0, r1.maxLockRange(), 1.0E-6);
        assertEquals(3.0F, r1.convergeSpeedMultiplier(), 1.0E-6F);
        assertEquals(26.0, r1.secondaryRange(), 1.0E-6);

        LockSensorProfile r3s2 = EquipmentSurvivalMath.sensorProfile(3, 2);
        assertEquals(128.0, r3s2.maxLockRange(), 1.0E-6);
        assertEquals(4.5F, r3s2.convergeSpeedMultiplier(), 1.0E-6F);
        assertTrue(r3s2.canTrackUnderwater());
        assertEquals(48.0, r3s2.maxUnderwaterLockRange(), 1.0E-6);
        assertEquals(48.0, r3s2.effectiveRange(true), 1.0E-6);
        assertEquals(128.0, r3s2.effectiveRange(false), 1.0E-6);
    }

    @Test
    void shipClassFitMatrixAndMonitorExemptionFollowSpec() {
        // 战列舰：主炮向下兼容（小/中/大均合法），允许彩云侦察机，禁战斗机，鱼雷 > 1 标不适配
        var bb = ShipDefinitions.byId(id("vittorio_veneto"));
        var bbReport = RiggingFitEvaluator.evaluate(bb, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("experimental_coilgun")),
                new RiggingFitEvaluator.SlotEntry(1, eq("us_triple_mk6_16in")),
                new RiggingFitEvaluator.SlotEntry(2, eq("c6n_saiun")),
                new RiggingFitEvaluator.SlotEntry(3, eq("phantom_fg1")),
                new RiggingFitEvaluator.SlotEntry(4, eq("japanese_sextuple_610mm")),
                new RiggingFitEvaluator.SlotEntry(5, eq("japanese_sextuple_610mm"))
        ), List.of(new RiggingFitEvaluator.SlotEntry(0, eq("additional_armor_large"))));
        assertFalse(bbReport.isWeaponUnfit(0));
        assertFalse(bbReport.isWeaponUnfit(1));
        assertFalse(bbReport.isWeaponUnfit(2));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.COMBAT_AIRCRAFT_FORBIDDEN, bbReport.weaponUnfitReason(3));
        assertFalse(bbReport.isWeaponUnfit(4));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.TORPEDO_LIMIT_EXCEEDED, bbReport.weaponUnfitReason(5));
        assertEquals(RiggingFitEvaluator.OverweightLevel.NONE, bbReport.overweightLevel());

        // 航母：限 <= 1 门中轻/小主炮，第 2 门或大口径标不适配；全飞机适配
        var cv = ShipDefinitions.byId(id("lexington_cv2"));
        var cvReport = RiggingFitEvaluator.evaluate(cv, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("british_twin_mkn5_6in")),
                new RiggingFitEvaluator.SlotEntry(1, eq("experimental_coilgun")),
                new RiggingFitEvaluator.SlotEntry(2, eq("us_triple_mk6_16in")),
                new RiggingFitEvaluator.SlotEntry(3, eq("phantom_fg1"))
        ), List.of());
        assertFalse(cvReport.isWeaponUnfit(0));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.MAIN_GUN_LIMIT_EXCEEDED, cvReport.weaponUnfitReason(1));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.MAIN_GUN_CALIBER, cvReport.weaponUnfitReason(2));
        assertFalse(cvReport.isWeaponUnfit(3));

        // 重炮（BM）：无限门数大型主炮，且大型主炮同时豁免不适配与船体超重；但装大甲仍按小型船判重度超重
        var bm = dummyShip("test_monitor", ShipType.MONITOR);
        var bmGunsOnly = RiggingFitEvaluator.evaluate(bm, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("us_triple_mk6_16in")),
                new RiggingFitEvaluator.SlotEntry(1, eq("italian_triple_381mm"))
        ), List.of(new RiggingFitEvaluator.SlotEntry(0, eq("additional_armor_small"))));
        assertTrue(bmGunsOnly.unfitWeapons().isEmpty());
        assertEquals(RiggingFitEvaluator.OverweightLevel.NONE, bmGunsOnly.overweightLevel());

        var bmWithLargeArmor = RiggingFitEvaluator.evaluate(bm, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("us_triple_mk6_16in"))
        ), List.of(new RiggingFitEvaluator.SlotEntry(0, eq("additional_armor_large"))));
        assertEquals(RiggingFitEvaluator.OverweightLevel.HEAVY, bmWithLargeArmor.overweightLevel());

        // 驱逐：仅适配小炮、禁全部飞机（含侦察机）；装大炮既不适配又触发重度超重
        var dd = ShipDefinitions.byId(id("changchun"));
        var ddReport = RiggingFitEvaluator.evaluate(dd, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("experimental_coilgun")),
                new RiggingFitEvaluator.SlotEntry(1, eq("us_triple_mk6_16in")),
                new RiggingFitEvaluator.SlotEntry(2, eq("c6n_saiun"))
        ), List.of());
        assertFalse(ddReport.isWeaponUnfit(0));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.MAIN_GUN_CALIBER, ddReport.weaponUnfitReason(1));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.AIRCRAFT_FORBIDDEN, ddReport.weaponUnfitReason(2));
        assertEquals(RiggingFitEvaluator.OverweightLevel.HEAVY, ddReport.overweightLevel());
        assertEquals(1.35 * 1.15, ddReport.weaponReloadMultiplier(1), 1.0E-6);
        assertEquals(1.50F, ddReport.weaponDispersionMultiplier(1), 1.0E-6F);

        // 潜艇：仅适配潜用鱼雷与常规设备，禁主炮/通用鱼雷/深弹
        var ss = ShipDefinitions.byId(id("u47"));
        var ssReport = RiggingFitEvaluator.evaluate(ss, List.of(
                new RiggingFitEvaluator.SlotEntry(0, eq("g7e_t10_submarine")),
                new RiggingFitEvaluator.SlotEntry(1, eq("japanese_sextuple_610mm")),
                new RiggingFitEvaluator.SlotEntry(2, eq("experimental_coilgun")),
                new RiggingFitEvaluator.SlotEntry(3, eq("hedgehog_projector"))
        ), List.of());
        assertFalse(ssReport.isWeaponUnfit(0));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.TORPEDO_SUBMARINE_ONLY, ssReport.weaponUnfitReason(1));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.MAIN_GUN_FORBIDDEN, ssReport.weaponUnfitReason(2));
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.DEPTH_CHARGE_FORBIDDEN, ssReport.weaponUnfitReason(3));

        // 单型号例外表优先于舰种规则
        var overridden = RiggingFitEvaluator.evaluate(dd,
                List.of(new RiggingFitEvaluator.SlotEntry(0, eq("british_twin_mkn5_6in"))),
                List.of(),
                (shipType, equipId) -> equipId.equals(id("british_twin_mkn5_6in"))
                        ? RiggingFitEvaluator.ModelException.ALLOW : RiggingFitEvaluator.ModelException.NONE);
        assertFalse(overridden.isWeaponUnfit(0));
    }

    @Test
    void repairCostPrecisionHandlesMinorAndFullDamage() {
        // 掉 1 点耐久也按最低底价 50 mB / 1 粒钢 / 1 粒铝计费，不乱扣整锭
        var tiny = EquipmentSurvivalMath.computeRepairCost(1, 2000, 400, 10, 4);
        assertEquals(50, tiny.fuelMb());
        assertEquals(1, tiny.steelNuggets());
        assertEquals(1, tiny.aluminumNuggets());

        // 满损耗：配方 50% 折算精确到粒
        var full = EquipmentSurvivalMath.computeRepairCost(1800, 1800, 300, 4, 2);
        assertEquals(150, full.fuelMb());
        assertEquals(18, full.steelNuggets());
        assertEquals(9, full.aluminumNuggets());
    }
}
