package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 四级可插拔深海友伤裁决器：自身硬保护 > 武器/投射物覆写 > 船只运行态/型号规格 > 环境钩子/公共配置（默认 SPLASH_ONLY 0.25x）。
public final class AbyssalFriendlyFirePolicy {
    @FunctionalInterface
    public interface EnvironmentProvider {
        @Nullable AbyssalFriendlyFireDecision evaluate(
                @Nullable Level level, @Nullable Entity shooter, Entity target,
                boolean directHit, float fallbackMultiplier);
    }

    private static final List<EnvironmentProvider> ENVIRONMENT_PROVIDERS = new CopyOnWriteArrayList<>();

    private AbyssalFriendlyFirePolicy() {}

    public static void registerEnvironmentProvider(EnvironmentProvider provider) {
        if (provider != null && !ENVIRONMENT_PROVIDERS.contains(provider)) {
            ENVIRONMENT_PROVIDERS.add(provider);
        }
    }

    public static void unregisterEnvironmentProvider(EnvironmentProvider provider) {
        ENVIRONMENT_PROVIDERS.remove(provider);
    }

    public static void clearEnvironmentProvidersForTest() {
        ENVIRONMENT_PROVIDERS.clear();
    }

    public static boolean isAbyssalTarget(@Nullable Entity target) {
        if (target == null) return false;
        if (target instanceof NavalAircraftEntity plane) {
            return plane.isHostile();
        }
        return target.getType().is(ModDamageTypes.ABYSSAL_ENTITIES);
    }

    public static boolean isAbyssalFriendlyPair(@Nullable Entity shooter, @Nullable Entity target, boolean hostileAttack) {
        if (!isAbyssalTarget(target)) return false;
        if (hostileAttack) return true;
        if (shooter == null) return false;
        if (shooter instanceof NavalAircraftEntity plane) {
            return plane.isHostile();
        }
        return shooter.getType().is(ModDamageTypes.ABYSSAL_ENTITIES);
    }

    // 发射瞬间合并武器覆写与船只覆写为投射物快照（若均为 INHERIT 则保留 INHERIT，命中时动态读取环境钩子与公共配置）。
    public static AbyssalFriendlyFireSpec resolveLaunchSnapshot(
            @Nullable Entity shooter, @Nullable AbyssalFriendlyFireSpec weaponSpec) {
        if (weaponSpec != null && weaponSpec.mode().isConcrete()) {
            float mult = weaponSpec.hasMultiplierOverride()
                    ? weaponSpec.damageMultiplier()
                    : shipMultiplierOverride(shooter);
            return new AbyssalFriendlyFireSpec(weaponSpec.mode(), mult);
        }
        if (shooter instanceof AbstractAbyssalShipEntity ship) {
            AbyssalFriendlyFireSpec runtime = ship.runtimeFriendlyFireOverride();
            if (runtime.mode().isConcrete()) {
                float mult = runtime.hasMultiplierOverride()
                        ? runtime.damageMultiplier()
                        : shipMultiplierOverride(shooter);
                return new AbyssalFriendlyFireSpec(runtime.mode(), mult);
            }
            AbyssalFriendlyFireSpec specFf = ship.activeSpec().friendlyFire();
            if (specFf.mode().isConcrete()) {
                float mult = specFf.hasMultiplierOverride()
                        ? specFf.damageMultiplier()
                        : shipMultiplierOverride(shooter);
                return new AbyssalFriendlyFireSpec(specFf.mode(), mult);
            }
            AbyssalFriendlyFireSpec squadFf = ship.squadFriendlyFireOverride();
            if (squadFf.mode().isConcrete()) {
                return squadFf;
            }
        }
        return AbyssalFriendlyFireSpec.INHERIT;
    }

    public static AbyssalFriendlyFireDecision evaluate(
            @Nullable Level level, @Nullable Entity shooter, Entity target,
            boolean directHit,
            @Nullable AbyssalFriendlyFireMode weaponMode, float weaponMultiplier) {
        if (target == null) return AbyssalFriendlyFireDecision.DENY;

        // 第 1 级：自身防自爆硬保护。
        if (shooter != null && target == shooter) {
            return AbyssalFriendlyFireDecision.DENY;
        }
        if (shooter != null && target instanceof NavalAircraftEntity plane
                && shooter.getUUID().equals(plane.ownerUuid())) {
            return AbyssalFriendlyFireDecision.DENY;
        }

        float configMult = defaultConfigMultiplier();

        // 第 2 级：武器 / 投射物级覆写。
        if (weaponMode != null && weaponMode.isConcrete()) {
            float resolvedMult = weaponMultiplier >= 0.0F
                    ? weaponMultiplier
                    : resolveShipOrConfigMultiplier(shooter, configMult);
            return AbyssalFriendlyFireDecision.evaluateConcrete(weaponMode, directHit, resolvedMult);
        }

        // 第 3 级：船只运行时标志 / 型号规格覆写。
        if (shooter instanceof AbstractAbyssalShipEntity ship) {
            AbyssalFriendlyFireSpec runtime = ship.runtimeFriendlyFireOverride();
            if (runtime.mode().isConcrete()) {
                return AbyssalFriendlyFireDecision.evaluateConcrete(
                        runtime.mode(), directHit, runtime.resolveMultiplier(configMult));
            }
            AbyssalFriendlyFireSpec modelFf = ship.activeSpec().friendlyFire();
            if (modelFf.mode().isConcrete()) {
                return AbyssalFriendlyFireDecision.evaluateConcrete(
                        modelFf.mode(), directHit, modelFf.resolveMultiplier(configMult));
            }
            AbyssalFriendlyFireSpec squadFf = ship.squadFriendlyFireOverride();
            if (squadFf.mode().isConcrete()) {
                return AbyssalFriendlyFireDecision.evaluateConcrete(
                        squadFf.mode(), directHit, squadFf.resolveMultiplier(configMult));
            }
        }

        // 第 4 级：环境 / 试炼场 / 维度钩子 > 全局公共配置。
        for (EnvironmentProvider provider : ENVIRONMENT_PROVIDERS) {
            AbyssalFriendlyFireDecision override = provider.evaluate(level, shooter, target, directHit, configMult);
            if (override != null) {
                return override;
            }
        }
        return AbyssalFriendlyFireDecision.evaluateConcrete(defaultConfigMode(), directHit, configMult);
    }

    public static AbyssalFriendlyFireMode defaultConfigMode() {
        try {
            AbyssalFriendlyFireMode mode = Config.ABYSSAL_FRIENDLY_FIRE_MODE.get();
            return mode == null || !mode.isConcrete() ? AbyssalFriendlyFireMode.SPLASH_ONLY : mode;
        } catch (IllegalStateException ex) {
            return AbyssalFriendlyFireMode.SPLASH_ONLY;
        }
    }

    public static float defaultConfigMultiplier() {
        try {
            double v = Config.ABYSSAL_FRIENDLY_FIRE_DAMAGE_MULTIPLIER.get();
            return Double.isFinite(v) ? (float) Math.clamp(v, 0.0, 2.0) : 0.25F;
        } catch (IllegalStateException ex) {
            return 0.25F;
        }
    }

    private static float shipMultiplierOverride(@Nullable Entity shooter) {
        if (shooter instanceof AbstractAbyssalShipEntity ship) {
            AbyssalFriendlyFireSpec runtime = ship.runtimeFriendlyFireOverride();
            if (runtime.hasMultiplierOverride()) return runtime.damageMultiplier();
            AbyssalFriendlyFireSpec modelFf = ship.activeSpec().friendlyFire();
            if (modelFf.hasMultiplierOverride()) return modelFf.damageMultiplier();
            AbyssalFriendlyFireSpec squadFf = ship.squadFriendlyFireOverride();
            if (squadFf.hasMultiplierOverride()) return squadFf.damageMultiplier();
        }
        return AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
    }

    private static float resolveShipOrConfigMultiplier(@Nullable Entity shooter, float configMult) {
        float override = shipMultiplierOverride(shooter);
        return override >= 0.0F ? override : configMult;
    }
}
