package com.lex0v0.piranport.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.GuidanceKind;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.domain.equipment.MissileSpec;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.ModelException;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.SlotEntry;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator.SlotUnfitReason;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// MS01: 纯领域 MissileSpec、分用途导弹槽位限额、固定槽序与 ALLOW 占名额、WeaponCombatCatalog 与弹道预测单元测试（零游戏启动）。
class MissileAndAirspaceUnitTest {

    private static EquipmentDefinition def(String path) {
        return EquipmentDefinitions.find(ResourceLocation.fromNamespaceAndPath("piranport", path)).orElseThrow();
    }

    @Test
    void missileSpecRequiredForLaunchersAndRolesMatchSpec() {
        EquipmentDefinition sy1 = def("sy1_launcher");
        EquipmentDefinition mk10 = def("mk10_launcher");

        assertNotNull(sy1);
        assertNotNull(mk10);
        assertEquals(EquipmentCategory.MISSILE_LAUNCHER, sy1.category());
        assertEquals(EquipmentCategory.MISSILE_LAUNCHER, mk10.category());
        assertEquals(Optional.of(MissileSpec.SURFACE_ANTI_SHIP), sy1.missileSpec());
        assertEquals(Optional.of(MissileSpec.SURFACE_ANTI_AIR), mk10.missileSpec());

        assertThrows(IllegalArgumentException.class, () -> new EquipmentDefinition(
                ResourceLocation.fromNamespaceAndPath("piranport", "bad_launcher"),
                EquipmentCategory.MISSILE_LAUNCHER, List.of("bad"), 100, ShipStats.ZERO, 0,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));

        assertThrows(IllegalArgumentException.class, () -> new WeaponCombatSpec(
                ResourceLocation.fromNamespaceAndPath("piranport", "bad_spec"),
                EquipmentCategory.MISSILE_LAUNCHER, 1, 1, 100, 0, 10F, 0F, 1F, 0F, 64.0,
                0.2F, 0.5F, 0F, 0F, 0F, 1F, 1, GuidanceKind.GUIDED, true, Optional.empty()));
    }

    @Test
    void carrierSplitMissileQuotasFollowFixedSlotOrderAndAllowStillConsumesQuota() {
        ShipDefinition cv = ShipDefinitions.byId(ResourceLocation.fromNamespaceAndPath("piranport", "lexington_cv2"));
        ShipDefinition cvl = new ShipDefinition(
                ResourceLocation.fromNamespaceAndPath("piranport", "test_cvl"),
                ShipType.LIGHT_AIRCRAFT_CARRIER, ShipNationality.UNITED_KINGDOM, List.of("Test CVL"), ShipStats.ZERO);
        EquipmentDefinition sy1 = def("sy1_launcher");
        EquipmentDefinition mk10 = def("mk10_launcher");

        // 航母/轻母同装 1 SY-1 + 1 MK-10 均完全适配，互不挤占名额。
        for (ShipDefinition ship : List.of(cv, cvl)) {
            var clean = RiggingFitEvaluator.evaluate(ship, List.of(
                    new SlotEntry(0, sy1),
                    new SlotEntry(1, mk10)), List.of());
            assertFalse(clean.isWeaponUnfit(0));
            assertFalse(clean.isWeaponUnfit(1));
        }

        // 输入故意乱序 [slot 3, slot 0]，评估仍按固定槽序 0..5 使高槽位 slot 3 触发超限。
        var unsortedSecond = RiggingFitEvaluator.evaluate(cv, List.of(
                new SlotEntry(3, sy1),
                new SlotEntry(1, mk10),
                new SlotEntry(0, sy1)), List.of());
        assertFalse(unsortedSecond.isWeaponUnfit(0));
        assertFalse(unsortedSecond.isWeaponUnfit(1));
        assertEquals(SlotUnfitReason.MISSILE_LIMIT_EXCEEDED, unsortedSecond.weaponUnfitReason(3));
        assertEquals(1.35, unsortedSecond.weaponReloadMultiplier(3, false), 1.0E-5);
        assertEquals(1.50F, unsortedSecond.weaponDispersionMultiplier(3), 1.0E-5F);

        // ModelException.ALLOW 免除首槽惩罚但仍占用本用途名额；ModelException.FORBID 不占名额且判 FORBIDDEN。
        RiggingFitEvaluator.ModelExceptionPolicy allowSlot0 = (type, eqId) ->
                type == ShipType.AIRCRAFT_CARRIER && eqId.equals(sy1.id()) ? ModelException.ALLOW : ModelException.NONE;
        var allowReport = RiggingFitEvaluator.evaluate(cv, List.of(
                new SlotEntry(0, sy1),
                new SlotEntry(2, sy1)), List.of(), allowSlot0);
        assertFalse(allowReport.isWeaponUnfit(0));
        assertFalse(allowReport.isWeaponUnfit(2));

        EquipmentDefinition customSy1Sub = new EquipmentDefinition(
                ResourceLocation.fromNamespaceAndPath("piranport", "test_sub_asm"),
                EquipmentCategory.MISSILE_LAUNCHER, List.of("Sub ASM"), 1000, ShipStats.ZERO, 0,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(new MissileSpec(MissileRole.ANTI_SHIP, true)));
        RiggingFitEvaluator.ModelExceptionPolicy allowOnlySy1 = (type, eqId) ->
                eqId.equals(sy1.id()) ? ModelException.ALLOW : ModelException.NONE;
        var mixedQuotaReport = RiggingFitEvaluator.evaluate(cv, List.of(
                new SlotEntry(0, sy1),
                new SlotEntry(1, customSy1Sub)), List.of(), allowOnlySy1);
        assertFalse(mixedQuotaReport.isWeaponUnfit(0), "ALLOW 槽自身免除惩罚");
        assertEquals(SlotUnfitReason.MISSILE_LIMIT_EXCEEDED, mixedQuotaReport.weaponUnfitReason(1),
                "ALLOW 合法占用了 ANTI_SHIP 名额，后续普通反舰导弹槽仍须触发限额惩罚");

        RiggingFitEvaluator.ModelExceptionPolicy forbidPolicy = (type, eqId) -> ModelException.FORBID;
        var forbidReport = RiggingFitEvaluator.evaluate(cv, List.of(new SlotEntry(0, sy1)), List.of(), forbidPolicy);
        assertEquals(SlotUnfitReason.MISSILE_FORBIDDEN, forbidReport.weaponUnfitReason(0));

        // 潜艇装非潜射导弹禁止；潜用接口导弹允许（预留）。
        ShipDefinition sub = ShipDefinitions.byId(ResourceLocation.fromNamespaceAndPath("piranport", "u47"));
        var subReport = RiggingFitEvaluator.evaluate(sub, List.of(
                new SlotEntry(0, sy1),
                new SlotEntry(1, mk10),
                new SlotEntry(2, customSy1Sub)), List.of());
        assertEquals(SlotUnfitReason.MISSILE_FORBIDDEN, subReport.weaponUnfitReason(0));
        assertEquals(SlotUnfitReason.MISSILE_FORBIDDEN, subReport.weaponUnfitReason(1));
        assertFalse(subReport.isWeaponUnfit(2));
    }

    @Test
    void combatCatalogChannelsAndFrozenParametersMatchDesign() {
        WeaponCombatSpec sy1 = WeaponCombatCatalog.find(ResourceLocation.fromNamespaceAndPath("piranport", "sy1_launcher")).orElseThrow();
        WeaponCombatSpec mk10 = WeaponCombatCatalog.find(ResourceLocation.fromNamespaceAndPath("piranport", "mk10_launcher")).orElseThrow();

        assertEquals(CombatWeaponChannel.ANTI_SHIP_MISSILE, sy1.combatChannel());
        assertEquals(AmmunitionType.ANTI_SHIP_MISSILE, sy1.requiredAmmo(null, null));
        assertEquals(160, sy1.reloadTicks());
        assertEquals(38.0F, sy1.baseDamage(), 1.0E-5F);
        assertEquals(0.35F, sy1.apArmorIgnore(), 1.0E-5F);
        assertEquals(0.8F, sy1.aaProximityRadius(), 1.0E-5F);
        assertEquals(128.0, sy1.effectiveRange(), 1.0E-5);
        assertTrue(sy1.requiresFullLock());

        assertEquals(CombatWeaponChannel.ANTI_AIR_MISSILE, mk10.combatChannel());
        assertEquals(AmmunitionType.ANTI_AIRCRAFT_MISSILE, mk10.requiredAmmo(null, null));
        assertEquals(100, mk10.reloadTicks());
        assertEquals(24.0F, mk10.baseDamage(), 1.0E-5F);
        assertEquals(0.0F, mk10.apArmorIgnore(), 1.0E-5F);
        assertEquals(2.5F, mk10.aaProximityRadius(), 1.0E-5F);
        assertEquals(72.0, mk10.effectiveRange(), 1.0E-5);
        assertFalse(mk10.requiresFullLock());
    }

    @Test
    void missileBallisticsLaunchPitchBoundedTurnAndMawsDualThresholds() {
        Vec3 dirNorth = MissileBallisticsMath.missileLaunchDirection(180.0F, MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
        assertEquals(Math.sin(Math.toRadians(45.0)), dirNorth.y, 1.0E-4);
        assertEquals(1.0, dirNorth.length(), 1.0E-5);

        Vec3 steered = MissileBallisticsMath.steerDirectionToward(
                new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 0.0, -1.0), 14.0F);
        double deg = Math.toDegrees(Math.acos(Math.clamp(steered.dot(new Vec3(0.0, 0.0, 1.0)), -1.0, 1.0)));
        assertTrue(deg <= 14.05 && deg > 13.5, "Steer step must respect 14 deg/tick cap: " + deg);

        AABB shipBox = new AABB(-0.3, 63.0, -0.3, 0.3, 64.8, 0.3);
        // 来袭直穿舰体：35 格外速度 1.65 b/t -> 21t 命中，远超最短拦截时长，触发 MAWS 且允许自动反导。
        var directThreat = MissileBallisticsMath.assessThreat(
                new Vec3(0.0, 64.0, 35.0), new Vec3(0.0, 0.0, -1.65),
                100, true, shipBox, Vec3.ZERO, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
        assertTrue(directThreat.mawsAlert());
        assertTrue(directThreat.autoInterceptQualified());

        // 擦边飞过：侧偏 8 格（CPA < 16 -> 触发 MAWS），但 0..40t 不穿过 +1.5 包络，禁止触发自动反导。
        var grazingThreat = MissileBallisticsMath.assessThreat(
                new Vec3(8.0, 64.0, 40.0), new Vec3(0.0, 0.0, -1.65),
                100, false, shipBox, Vec3.ZERO, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
        assertTrue(grazingThreat.mawsAlert());
        assertFalse(grazingThreat.autoInterceptQualified());

        // 贴脸必撞死弹：距中心 3.2 格、剩余约 1.2 tick 撞舰，已晚于 MK-10 最快拦截时刻，不得浪费反导弹。
        var tooCloseThreat = MissileBallisticsMath.assessThreat(
                new Vec3(0.0, 64.0, 3.2), new Vec3(0.0, 0.0, -2.0),
                100, true, shipBox, Vec3.ZERO, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
        assertTrue(tooCloseThreat.mawsAlert());
        assertFalse(tooCloseThreat.autoInterceptQualified());

        // 短寿命死弹（剩余 10t < 20t 撞击预测窗）不进入 40t 自动反导预测窗，禁止白打。
        var shortLived = MissileBallisticsMath.assessThreat(
                new Vec3(0.0, 64.0, 35.0), new Vec3(0.0, 0.0, -1.65),
                10, true, shipBox, Vec3.ZERO, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
        assertTrue(shortLived.mawsAlert());
        assertFalse(shortLived.autoInterceptQualified());

        // 末段散布半径按角色连续受 dispersionMultiplier 乘法缩放。
        assertEquals(0.30, MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_SHIP, 1.0F), 1.0E-5);
        assertEquals(0.45, MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_SHIP, 1.50F), 1.0E-5);
        assertEquals(0.25, MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_AIR, 1.0F), 1.0E-5);
        assertEquals(0.375, MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_AIR, 1.50F), 1.0E-5);

        // 超出 96 格探测半径或背向飞离：均静默。
        var outOfRange = MissileBallisticsMath.assessThreat(
                new Vec3(0.0, 64.0, 110.0), new Vec3(0.0, 0.0, -1.65),
                100, true, shipBox, Vec3.ZERO, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE);
        assertFalse(outOfRange.mawsAlert());
        assertFalse(outOfRange.autoInterceptQualified());

        // 连续胶囊体净空回归：+45° 擦角落 [0,1]x[1,2]x[-1,0] 距离 0.48 格 <= 0.50（原离散点采样漏检反例）必须精准捕获；离壁 0.65 > 0.50 放行。
        Vec3 cornerOrigin = new Vec3(0.5, 0.483812, 0.162635);
        Vec3 launchDir = MissileBallisticsMath.missileLaunchDirection(0.0F, MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
        Vec3 cornerEnd = cornerOrigin.add(launchDir.scale(MissileBallisticsMath.LAUNCH_CLEARANCE_LENGTH));
        AABB cornerBox = new AABB(0.0, 1.0, -1.0, 1.0, 2.0, 0.0);
        double exactDist = MissileBallisticsMath.segmentToAabbDistance(cornerOrigin, cornerEnd, cornerBox);
        assertTrue(exactDist <= MissileBallisticsMath.LAUNCH_CLEARANCE_RADIUS && Math.abs(exactDist - 0.48) < 0.02,
                "Continuous segment-AABB check must catch 0.48m corner protrusion: " + exactDist);
        AABB clearBox = new AABB(0.0, 1.0, -1.0, 1.0, 2.0, -0.3);
        assertTrue(MissileBallisticsMath.segmentToAabbDistance(cornerOrigin, cornerEnd, clearBox)
                > MissileBallisticsMath.LAUNCH_CLEARANCE_RADIUS);

        // MK-10 实际架位可拦截运动学门禁：26m/28m 在双方实体次序与保守近炸余量下均可拦截；
        // 18.1m @ -2.10 b/t（旧连续线段曾放行 2.25m、但来袭弹先行推进实测 2.79m 必漏）及高桥架位 17m/4t 短寿弹必须拒发。
        Vec3 poseOrigin = new Vec3(0.0, 64.2, 0.3);
        Vec3 poseDir = MissileBallisticsMath.missileLaunchDirection(0.0F, MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
        assertTrue(MissileBallisticsMath.canMk10KinematicIntercept(
                poseOrigin, poseDir, new Vec3(0.0, 64.5, 26.0), new Vec3(0.0, 0.0, -1.65),
                100, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                shipBox, Vec3.ZERO));
        assertTrue(MissileBallisticsMath.canMk10KinematicIntercept(
                poseOrigin, poseDir, new Vec3(0.0, 64.5, 28.0), new Vec3(0.0, 0.0, -0.95),
                100, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                shipBox, Vec3.ZERO));
        Vec3 mountOrigin = new Vec3(1.0, 65.57, -0.40);
        Vec3 mountTo18Dir = MissileBallisticsMath.missileLaunchDirection(
                (float) Math.toDegrees(Math.atan2(1.0, 18.5)), MissileBallisticsMath.LAUNCH_PITCH_UP_DEG);
        assertFalse(MissileBallisticsMath.canMk10KinematicIntercept(
                mountOrigin, mountTo18Dir, new Vec3(0.0, 64.5, 18.1), new Vec3(0.0, 0.0, -2.10),
                100, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                shipBox, Vec3.ZERO));
        assertFalse(MissileBallisticsMath.canMk10KinematicIntercept(
                new Vec3(0.0, 66.2, 0.3), poseDir, new Vec3(0.0, 64.5, 17.0), new Vec3(0.0, 0.0, -2.10),
                100, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                shipBox, Vec3.ZERO));
        assertFalse(MissileBallisticsMath.canMk10KinematicIntercept(
                poseOrigin, poseDir, new Vec3(0.0, 64.5, 26.0), new Vec3(0.0, 0.0, -1.65),
                4, MissileBallisticsMath.MK10_MAX_ENGAGE_RANGE, MissileBallisticsMath.MK10_PROXIMITY_RADIUS,
                shipBox, Vec3.ZERO));
    }
}
