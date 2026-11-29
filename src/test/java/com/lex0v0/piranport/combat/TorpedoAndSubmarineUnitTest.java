package com.lex0v0.piranport.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// 纯领域鱼雷扇面/声自导数学与潜艇潜航/隐匿/进水规则单元测试（零游戏启动，对应 TP01）。
class TorpedoAndSubmarineUnitTest {

    @Test
    void ultraNarrowThreeTorpedoFanCentersOnZero() {
        float[] single = TorpedoBallisticsMath.fanYawOffsetsDeg(1);
        assertArrayEquals(new float[]{0.0F}, single, 1.0E-5F);

        float[] fan = TorpedoBallisticsMath.fanYawOffsetsDeg(3);
        assertEquals(3, fan.length);
        assertEquals(-1.5F, fan[0], 1.0E-5F);
        assertEquals(0.0F, fan[1], 1.0E-5F);
        assertEquals(1.5F, fan[2], 1.0E-5F);
    }

    @Test
    void guidedSteeringRespectsFiveDegPerTickAnd120DegCumulativeCap() {
        double dx = 0.0, dy = 0.0, dz = 1.0;
        double budget = TorpedoBallisticsMath.MAX_CUMULATIVE_TURN_DEG;
        int steps = 0;
        boolean exhausted = false;
        // 持续尝试向正后方（180°）转向：24 tick 后累计满 120° 耗尽并停止转向，绝不拐满 180° 回头咬己。
        while (!exhausted && steps < 40) {
            var step = TorpedoBallisticsMath.steerTowards(dx, dy, dz, 0.0, 0.0, -1.0,
                    TorpedoBallisticsMath.MAX_TURN_RATE_DEG_PER_TICK, budget);
            assertTrue(step.turnedDeg() <= TorpedoBallisticsMath.MAX_TURN_RATE_DEG_PER_TICK + 1.0E-6);
            dx = step.nextX();
            dy = step.nextY();
            dz = step.nextZ();
            budget = Math.max(0.0, budget - step.turnedDeg());
            exhausted = step.budgetExhausted();
            steps++;
        }
        assertTrue(exhausted);
        assertEquals(24, steps);
        assertEquals(0.0, budget, 1.0E-4);
        // 最终与初始正前向夹角精确为 120°（cos(120°) = -0.5），绝非 180°。
        assertEquals(-0.5, dz, 1.0E-3);
    }

    @Test
    void forwardConeAndYawRotationPreservePitch() {
        var rot = TorpedoBallisticsMath.rotateYaw(0.0, 0.5, 0.8660254, 1.5);
        assertEquals(0.5, rot.y(), 1.0E-4);
        assertTrue(TorpedoBallisticsMath.isWithinForwardCone(0.0, 1.0, 0.3, 1.0, 20.0));
        assertFalse(TorpedoBallisticsMath.isWithinForwardCone(0.0, 1.0, 1.0, 1.0, 20.0));
    }

    @Test
    void stealthPolicyShrinksDetectionAndRespectsSonarAndFireReveal() {
        assertTrue(UnderwaterStealthPolicy.isStealthActive(true, true, 2.5, 100L, 0L));
        assertFalse(UnderwaterStealthPolicy.isStealthActive(true, true, 1.5, 100L, 0L));
        assertFalse(UnderwaterStealthPolicy.isStealthActive(true, true, 3.0, 100L, 140L));
        assertFalse(UnderwaterStealthPolicy.isStealthActive(false, true, 3.0, 100L, 0L));

        assertEquals(12.0, UnderwaterStealthPolicy.effectiveDetectionRange(40.0, true, false), 1.0E-6);
        assertEquals(40.0, UnderwaterStealthPolicy.effectiveDetectionRange(40.0, true, true), 1.0E-6);
        assertEquals(40.0, UnderwaterStealthPolicy.effectiveDetectionRange(40.0, false, false), 1.0E-6);
    }

    @Test
    void diveTicksAdvanceAndFourXSurfaceRechargeClampCorrectly() {
        assertEquals(2399, UnderwaterStealthPolicy.advanceDiveTicks(2400, 2400, true, false));
        assertEquals(2400, UnderwaterStealthPolicy.advanceDiveTicks(2400, 2400, true, true));
        assertEquals(104, UnderwaterStealthPolicy.advanceDiveTicks(100, 2400, false, false));
        assertEquals(2400, UnderwaterStealthPolicy.advanceDiveTicks(2398, 2400, false, false));
        assertEquals(0, UnderwaterStealthPolicy.advanceDiveTicks(0, 2400, true, false));
    }

    @Test
    void floodingDecayAndQuickRepairSixSecondGateMatchSpec() {
        assertEquals(0, UnderwaterStealthPolicy.extraFloodingDecayPerTick(true, true));
        assertEquals(1, UnderwaterStealthPolicy.extraFloodingDecayPerTick(false, true));
        assertEquals(2, UnderwaterStealthPolicy.extraFloodingDecayPerTick(true, false));
        assertEquals(2, UnderwaterStealthPolicy.extraFloodingDecayPerTick(false, false));

        assertFalse(UnderwaterStealthPolicy.canQuickRepairClearFlooding(219L, 100L, 240, false));
        assertTrue(UnderwaterStealthPolicy.canQuickRepairClearFlooding(220L, 100L, 240, false));
        assertTrue(UnderwaterStealthPolicy.canQuickRepairClearFlooding(101L, 100L, 240, true));
    }

    @Test
    void torpedoSpecsRegisteredInCatalogWithAccurateCostsAndDamage() {
        WeaponCombatSpec sextuple = WeaponCombatCatalog.find(ResourceLocation.fromNamespaceAndPath("piranport", "japanese_sextuple_610mm")).orElseThrow();
        WeaponCombatSpec g7e = WeaponCombatCatalog.find(ResourceLocation.fromNamespaceAndPath("piranport", "g7e_t10_submarine")).orElseThrow();

        assertTrue(sextuple.isTorpedo());
        assertEquals(3, sextuple.barrels());
        assertEquals(3, sextuple.ammoCostPerShot());
        assertEquals(280, sextuple.reloadTicks());
        assertEquals(28.0F, sextuple.torpedoDamage(TorpedoType.STRAIGHT));
        assertEquals(22.0F, sextuple.torpedoDamage(TorpedoType.GUIDED));
        assertEquals(AmmunitionType.STRAIGHT_RUNNING_TORPEDO, sextuple.requiredAmmo(null, TorpedoType.STRAIGHT));
        assertEquals(AmmunitionType.GUIDED_TORPEDO, sextuple.requiredAmmo(null, TorpedoType.GUIDED));

        assertTrue(g7e.isTorpedo());
        assertEquals(1, g7e.barrels());
        assertEquals(1, g7e.ammoCostPerShot());
        assertEquals(100, g7e.reloadTicks());
        assertEquals(32.0F, g7e.torpedoDamage(TorpedoType.STRAIGHT));
        assertEquals(26.0F, g7e.torpedoDamage(TorpedoType.GUIDED));
    }
}
