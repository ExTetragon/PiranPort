package com.lex0v0.piranport.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.LockSensorProfile;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import java.util.Random;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

// 模块 5 纯数学与领域单元测试：覆盖离散低伸抛物线精度、移动提前量、截断散布、混装累积锁定进度与武器梯度目录。
final class NavalCombatUnitTest {
    private static final ResourceLocation COILGUN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "experimental_coilgun");
    private static final ResourceLocation MK6_16IN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "us_triple_mk6_16in");
    private static final ResourceLocation SECONDARY = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "us_twin_3in_secondary");
    private static final ResourceLocation HEDGEHOG = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "hedgehog_projector");

    @Test
    void discreteLowArcSolverMatchesProjectileTickIntegrationWithinQuarterBlock() {
        WeaponCombatSpec mk6 = WeaponCombatCatalog.find(MK6_16IN).orElseThrow();
        Vec3 origin = new Vec3(0.0, 65.0, 0.0);
        Vec3 target = new Vec3(42.0, 68.0, 28.0);

        BallisticFcsSolver.SolveResult result = BallisticFcsSolver.solveLowArcStatic(
                origin, target, mk6.muzzleSpeed(), mk6.gravity());
        assertTrue(result.solvable());
        assertEquals(1.0, result.launchDirection().length(), 1.0E-5);

        // 按整数 tick 模拟离散步进，验证前后两帧构成的线段精确穿过目标点附近（< 0.25 格误差）。
        int tFloor = Math.max(1, (int) Math.floor(result.flightTicks()));
        int tCeil = tFloor + 1;
        Vec3 p0 = BallisticFcsSolver.simulateDiscretePosition(origin, result.launchDirection(), mk6.muzzleSpeed(), mk6.gravity(), tFloor);
        Vec3 p1 = BallisticFcsSolver.simulateDiscretePosition(origin, result.launchDirection(), mk6.muzzleSpeed(), mk6.gravity(), tCeil);
        double distToSegment = distancePointToSegment(target, p0, p1);
        assertTrue(distToSegment < 0.25, "Discrete low-arc miss distance too large: " + distToSegment);

        // 超出最大抛物线射程时明确返回不可解，不返回 NaN。
        BallisticFcsSolver.SolveResult unreachable = BallisticFcsSolver.solveLowArcStatic(
                origin, new Vec3(500.0, 65.0, 0.0), mk6.muzzleSpeed(), mk6.gravity());
        assertFalse(unreachable.solvable());
    }

    @Test
    void movingTargetLeadSolverInterceptsConstantVelocityTarget() {
        WeaponCombatSpec coilgun = WeaponCombatCatalog.find(COILGUN).orElseThrow();
        Vec3 origin = new Vec3(0.0, 65.0, 0.0);
        Vec3 targetStart = new Vec3(0.0, 65.0, 30.0);
        Vec3 targetVel = new Vec3(0.35, 0.0, 0.0);

        BallisticFcsSolver.SolveResult result = BallisticFcsSolver.solveLowArcLead(
                origin, targetStart, targetVel, coilgun.muzzleSpeed(), coilgun.gravity());
        assertTrue(result.solvable());
        assertTrue(result.launchDirection().x > 0.05, "Lead direction must bias toward target motion");

        int ticks = Math.max(1, (int) Math.round(result.flightTicks()));
        Vec3 shellPos = BallisticFcsSolver.simulateDiscretePosition(origin, result.launchDirection(),
                coilgun.muzzleSpeed(), coilgun.gravity(), ticks);
        Vec3 movedTarget = targetStart.add(targetVel.scale(ticks));
        // 离散整数 tick 步长下，目标与弹体在拦截刻距离应小于一帧步距的一半。
        assertTrue(shellPos.distanceTo(movedTarget) < coilgun.muzzleSpeed() * 0.65);
    }

    @Test
    void mixedLoadoutDerivesIndependentConvergenceFromSharedAccumulatedTicks() {
        WeaponCombatSpec coilgun = WeaponCombatCatalog.find(COILGUN).orElseThrow();
        WeaponCombatSpec mk6 = WeaponCombatCatalog.find(MK6_16IN).orElseThrow();
        LockSensorProfile optical = LockSensorProfile.OPTICAL_DEFAULT;

        // 累积 25 tick 时：小炮（20 tick）已 100% 满锁，大炮（50 tick）恰好 50% 收敛。
        assertEquals(1.0F, coilgun.lockProgress(25, optical), 1.0E-5F);
        assertEquals(0.5F, mk6.lockProgress(25, optical), 1.0E-5F);
        assertEquals(coilgun.lockedSigmaDeg(), coilgun.effectiveSigmaDeg(25, optical, 1.0F), 1.0E-5F);
        float expectedMk6Half = (mk6.lockedSigmaDeg() + mk6.freeSigmaDeg()) * 0.5F;
        assertEquals(expectedMk6Half, mk6.effectiveSigmaDeg(25, optical, 1.0F), 1.0E-4F);

        // 未来雷达将收敛速度提升 2 倍时，大炮在 25 tick 即满锁。
        LockSensorProfile radar = new LockSensorProfile(96.0, 2.0F, false);
        assertEquals(1.0F, mk6.lockProgress(25, radar), 1.0E-5F);
    }

    @Test
    void angularDispersionRespectsTruncationBoundsAndCatalogContracts() {
        Random random = new Random(20261126L);
        Vec3 forward = new Vec3(0.0, 0.0, 1.0);
        for (int i = 0; i < 200; i++) {
            Vec3 dispersed = BallisticFcsSolver.applyAngularDispersion(forward, 1.0F, random);
            assertEquals(1.0, dispersed.length(), 1.0E-5);
            double angle = BallisticFcsSolver.angularDistanceDeg(forward, dispersed);
            // 双轴各截断 ±2.5°，最大合成偏移不超过 sqrt(2) * 2.5° ≈ 3.54°。
            assertTrue(angle <= 3.65, "Dispersion exceeded truncation envelope: " + angle);
        }

        // 校验 7 项武器/设备目录与弹药隔离规则。
        assertEquals(7, WeaponCombatCatalog.ALL.size());
        assertEquals(AmmunitionType.ANTI_AIRCRAFT_SHELL, WeaponCombatCatalog.find(SECONDARY).orElseThrow().requiredAmmo(ShellType.AP));
        assertEquals(AmmunitionType.DEPTH_CHARGE, WeaponCombatCatalog.find(HEDGEHOG).orElseThrow().requiredAmmo(ShellType.HE));
        assertEquals(BallisticFcsSolver.HitTier.HIGH, BallisticFcsSolver.estimateHitTier(15.0, 0.5F, 2.0F, false));
        assertEquals(BallisticFcsSolver.HitTier.LOW, BallisticFcsSolver.estimateHitTier(64.0, 2.0F, 0.0F, false));
    }

    private static double distancePointToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSqr = ab.lengthSqr();
        if (lenSqr <= 1.0E-9) return p.distanceTo(a);
        double t = Math.clamp(p.subtract(a).dot(ab) / lenSqr, 0.0, 1.0);
        return p.distanceTo(a.add(ab.scale(t)));
    }
}
