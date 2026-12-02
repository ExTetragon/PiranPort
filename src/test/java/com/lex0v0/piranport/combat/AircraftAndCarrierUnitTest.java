package com.lex0v0.piranport.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftControlMode;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// 第二轮（0.2.12）纯领域单测：覆盖四型舰载机参数、视觉僚机分段、血量载荷档、返航/击落耐久清算、16.5 b/s 前馈、半翼展区块防护与轻母面板。
class AircraftAndCarrierUnitTest {

    @Test
    void fourAircraftRegisteredInCatalogsAndChannels() {
        assertEquals(4, AircraftCombatCatalog.ALL.size());
        for (AircraftCombatSpec spec : AircraftCombatCatalog.ALL) {
            var weaponSpec = WeaponCombatCatalog.find(spec.equipmentId()).orElseThrow();
            assertTrue(weaponSpec.isAircraft());
            assertTrue(weaponSpec.combatChannel().isAircraft());
            assertTrue(weaponSpec.combatChannel().isActiveManualChannel());
        }
        assertEquals(CombatWeaponChannel.FIGHTER, WeaponCombatCatalog.find(AircraftCombatCatalog.PHANTOM_FG1.equipmentId()).orElseThrow().combatChannel());
        assertEquals(12.0, AircraftCombatCatalog.PHANTOM_FG1.cruiseAltitudeAboveWater(), 1.0E-6);
        assertEquals(9.0, AircraftCombatCatalog.B25_DOOLITTLE.cruiseAltitudeAboveWater(), 1.0E-6);
        assertEquals(4.5, AircraftCombatCatalog.TU91.cruiseAltitudeAboveWater(), 1.0E-6);
        assertEquals(16.0, AircraftCombatCatalog.C6N_SAIUN.cruiseAltitudeAboveWater(), 1.0E-6);
        assertEquals(16.0, AircraftBallisticsMath.RECON_ALTITUDE_ABOVE_WATER, 1.0E-6);
        assertEquals(72.0, AircraftBallisticsMath.RECON_DEFAULT_SKY_STATION_RANGE, 1.0E-6);
        assertEquals(128.0, AircraftBallisticsMath.RECON_RELAY_MAX_RANGE, 1.0E-6);
        assertEquals(1, AircraftCombatCatalog.B25_DOOLITTLE.minSortieAmmo());
        assertEquals(1, AircraftCombatCatalog.TU91.minSortieAmmo());
        assertEquals(2, AircraftCombatCatalog.PHANTOM_FG1.minSortieAmmo());
    }

    @Test
    void wingmenAndPayloadTiersMatchFrozenSpec() {
        assertEquals(3, AircraftBallisticsMath.visualWingmenCount(AircraftRole.FIGHTER, 24.0F, 24.0F));
        assertEquals(2, AircraftBallisticsMath.visualWingmenCount(AircraftRole.FIGHTER, 16.0F, 24.0F));
        assertEquals(1, AircraftBallisticsMath.visualWingmenCount(AircraftRole.FIGHTER, 8.0F, 24.0F));
        assertEquals(1, AircraftBallisticsMath.visualWingmenCount(AircraftRole.RECONNAISSANCE, 18.0F, 18.0F));

        assertEquals(3, AircraftBallisticsMath.actualDropCount(AircraftRole.BOMBER, 3, 20.0F, 24.0F));
        assertEquals(2, AircraftBallisticsMath.actualDropCount(AircraftRole.BOMBER, 3, 12.0F, 24.0F));
        assertEquals(1, AircraftBallisticsMath.actualDropCount(AircraftRole.BOMBER, 3, 8.0F, 24.0F));
        assertEquals(1, AircraftBallisticsMath.actualDropCount(AircraftRole.BOMBER, 1, 24.0F, 24.0F));

        assertEquals(2, AircraftBallisticsMath.actualDropCount(AircraftRole.TORPEDO_BOMBER, 2, 11.0F, 22.0F));
        assertEquals(1, AircraftBallisticsMath.actualDropCount(AircraftRole.TORPEDO_BOMBER, 2, 10.5F, 22.0F));
        assertEquals(1, AircraftBallisticsMath.actualDropCount(AircraftRole.TORPEDO_BOMBER, 1, 22.0F, 22.0F));
    }

    @Test
    void durabilitySettlementAndTurnaroundPenalties() {
        assertEquals(1, AircraftBallisticsMath.computeRtbDurabilityLoss(24.0F, 24.0F, 1561));
        assertEquals(468, AircraftBallisticsMath.computeShotDownDurabilityLoss(1561));
        int halfDamaged = AircraftBallisticsMath.computeRtbDurabilityLoss(12.0F, 24.0F, 1561);
        assertEquals((int) Math.ceil(0.5 * 0.25 * 1561), halfDamaged);
        assertTrue(halfDamaged < 468);

        assertEquals(100, AircraftBallisticsMath.computeTurnaroundTicks(100, false));
        assertEquals(135, AircraftBallisticsMath.computeTurnaroundTicks(100, true));
    }

    @Test
    void carrierFeedForwardAndWingSpanChunkGuard() {
        // 16.5 b/s = 0.825 b/t 冲刺航母，战斗机加力 1.95 b/t 应产生正向前馈提前量。
        double[] lead = AircraftBallisticsMath.predictCarrierInterceptPoint(
                0.0, 22.0, 0.0,
                32.0, 0.0, 0.0,
                0.825, 0.0, 0.0,
                1.95, 30.0);
        assertTrue(lead[0] > 32.0 + 10.0, "应前馈预测高速母舰航迹");

        // 1.0 格半翼展跨入未加载区块 cx=1 时必须返回 false。
        assertFalse(AircraftBallisticsMath.allWingSpanChunksMatch(
                14.5, 8.0, 15.2, 8.0, 1.0, (cx, cz) -> cx == 0 && cz == 0));
        assertTrue(AircraftBallisticsMath.allWingSpanChunksMatch(
                4.0, 4.0, 10.0, 10.0, 1.0, (cx, cz) -> cx == 0 && cz == 0));
    }

    @Test
    void tacticalModeCycleControlModeAndLightCarrierSpec() {
        assertEquals(AircraftTacticalMode.ESCORT, AircraftTacticalMode.CAP.next());
        assertEquals(AircraftTacticalMode.STRAFE, AircraftTacticalMode.ESCORT.next());
        assertEquals(AircraftTacticalMode.CAP, AircraftTacticalMode.STRAFE.next());
        assertEquals(AircraftControlMode.AUTONOMOUS, AircraftControlMode.fromOrdinal(99));
        assertEquals(AircraftFlightState.RTB, AircraftFlightState.fromOrdinal(AircraftFlightState.RTB.ordinal()));

        var lc = AbyssalShipSpec.ABYSSAL_LIGHT_CARRIER;
        assertEquals(240.0, lc.maxHealth(), 1.0E-6);
        assertEquals(14.0, lc.armor(), 1.0E-6);
        assertEquals(2.0, lc.armorToughness(), 1.0E-6);
        assertEquals(220, lc.fireIntervalTicks());
        assertEquals(16, lc.telegraphTicks());

        // 战列舰装战斗机触发软惩罚 COMBAT_AIRCRAFT_FORBIDDEN；装彩云合法适配。
        ShipDefinition vv = ShipDefinitions.byId(ResourceLocation.fromNamespaceAndPath("piranport", "vittorio_veneto"));
        var phantom = EquipmentDefinitions.find(AircraftCombatCatalog.PHANTOM_FG1.equipmentId()).orElseThrow();
        var saiun = EquipmentDefinitions.find(AircraftCombatCatalog.C6N_SAIUN.equipmentId()).orElseThrow();
        var report = RiggingFitEvaluator.evaluate(vv, List.of(
                new RiggingFitEvaluator.SlotEntry(0, phantom),
                new RiggingFitEvaluator.SlotEntry(1, saiun)), List.of());
        assertEquals(RiggingFitEvaluator.SlotUnfitReason.COMBAT_AIRCRAFT_FORBIDDEN, report.unfitWeapons().get(0));
        assertFalse(report.isWeaponUnfit(1));
    }
}
