package com.lex0v0.piranport.domain.abyssal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// 2.2.5 深海测试标靶与原型深海舰纯领域单元测试。
final class AbyssalUnitTest {
    @Test
    void targetDummyPresetCyclesAllFourStatesAndClampsInvalidOrdinals() {
        TargetDummyPreset p0 = TargetDummyPreset.STATIC_UNARMORED;
        assertEquals(0.0, p0.armor());
        assertEquals(0.0, p0.armorToughness());
        assertFalse(p0.cruising());

        TargetDummyPreset p1 = p0.next();
        assertEquals(TargetDummyPreset.STATIC_HEAVY, p1);
        assertEquals(20.0, p1.armor());
        assertEquals(4.0, p1.armorToughness());
        assertFalse(p1.cruising());

        TargetDummyPreset p2 = p1.next();
        assertEquals(TargetDummyPreset.CRUISE_MEDIUM, p2);
        assertEquals(10.0, p2.armor());
        assertTrue(p2.cruising());
        assertEquals(0.20, p2.cruiseSpeed(), 1.0E-6);

        TargetDummyPreset p3 = p2.next();
        assertEquals(TargetDummyPreset.CRUISE_HEAVY, p3);
        assertEquals(20.0, p3.armor());
        assertTrue(p3.cruising());

        TargetDummyPreset p4 = p3.next();
        assertEquals(TargetDummyPreset.STATIC_SUBMERGED, p4);
        assertEquals(10.0, p4.armor());
        assertTrue(p4.submerged());
        assertFalse(p4.cruising());

        TargetDummyPreset p5 = p4.next();
        assertEquals(TargetDummyPreset.CRUISE_SUBMERGED, p5);
        assertEquals(10.0, p5.armor());
        assertTrue(p5.submerged());
        assertTrue(p5.cruising());

        assertEquals(TargetDummyPreset.STATIC_UNARMORED, p5.next());
        assertEquals(TargetDummyPreset.STATIC_UNARMORED, TargetDummyPreset.fromOrdinal(-1));
        assertEquals(TargetDummyPreset.STATIC_UNARMORED, TargetDummyPreset.fromOrdinal(99));
    }

    @Test
    void abyssalShipSpecsMatchLockedCombatParameters() {
        AbyssalShipSpec cruiser = AbyssalShipSpec.ABYSSAL_CRUISER;
        assertEquals(300.0, cruiser.maxHealth());
        assertEquals(20.0, cruiser.armor());
        assertEquals(4.0, cruiser.armorToughness());
        assertEquals(0.10, cruiser.cruiseSpeed(), 1.0E-6);
        assertEquals(40.0, cruiser.sightRange());
        assertTrue(cruiser.minEngageRange() < cruiser.maxEngageRange());
        assertEquals(12, cruiser.telegraphTicks());
        assertEquals(2, cruiser.volleySize());
        assertTrue(cruiser.shellDamage() > 0.0F);
        assertTrue(cruiser.shellSplashRadius() > 0.0F);

        AbyssalShipSpec dummy = AbyssalShipSpec.TARGET_DUMMY;
        assertEquals(1000.0, dummy.maxHealth());
        assertEquals(0, dummy.volleySize());

        AbyssalShipSpec supply = AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP;
        assertEquals(80.0, supply.maxHealth());
        assertEquals(4.0, supply.armor());
        assertEquals(1, supply.volleySize());

        AbyssalShipSpec dd = AbyssalShipSpec.ABYSSAL_DESTROYER;
        assertEquals(70.0, dd.maxHealth());
        assertEquals(6.0, dd.armor());
        assertTrue(dd.cruiseSpeed() > cruiser.cruiseSpeed());

        AbyssalShipSpec cl = AbyssalShipSpec.ABYSSAL_LIGHT_CRUISER;
        assertEquals(140.0, cl.maxHealth());
        assertEquals(12.0, cl.armor());
        assertEquals(2, cl.volleySize());

        AbyssalShipSpec bc = AbyssalShipSpec.ABYSSAL_BATTLECRUISER;
        assertEquals(360.0, bc.maxHealth());
        assertEquals(16.0, bc.armor());
        assertEquals(4.0, bc.armorToughness());
        assertEquals(3, bc.volleySize());
        assertEquals(15.0F, bc.shellDamage());
        assertTrue(bc.cruiseSpeed() > cruiser.cruiseSpeed());
        assertTrue(bc.sightRange() >= 60.0);

        assertEquals(7, AbyssalShipSpecCatalog.BUILTINS.size());
    }
}
