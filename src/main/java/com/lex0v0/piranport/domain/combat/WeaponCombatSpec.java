package com.lex0v0.piranport.domain.combat;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import net.minecraft.resources.ResourceLocation;

// 单型武器/副炮/深弹的不可变战斗参数：采用单炮座单逻辑弹口径，按联装数扣弹并标定整座威力。
public record WeaponCombatSpec(
        ResourceLocation equipmentId,
        EquipmentCategory category,
        int barrels,
        int ammoCostPerShot,
        int reloadTicks,
        int convergeTicks,
        float baseDamage,
        float underwaterDamage,
        float muzzleSpeed,
        float gravity,
        double effectiveRange,
        float lockedSigmaDeg,
        float freeSigmaDeg,
        float heSplashRadius,
        float underwaterSplashRadius,
        float apArmorIgnore,
        float aaProximityRadius,
        int durabilityCost,
        GuidanceKind guidanceKind,
        boolean requiresFullLock) {

    public boolean isMainGun() { return category == EquipmentCategory.MAIN_GUN; }
    public boolean isDepthCharge() { return category == EquipmentCategory.DEPTH_CHARGE_PROJECTOR; }
    public boolean isTorpedo() { return category == EquipmentCategory.TORPEDO_LAUNCHER; }
    public boolean isSecondary() { return category == EquipmentCategory.SECONDARY_GUN; }

    public AmmunitionType requiredAmmo(ShellType selectedShell) {
        return requiredAmmo(selectedShell, TorpedoType.STRAIGHT);
    }

    public AmmunitionType requiredAmmo(ShellType selectedShell, TorpedoType selectedTorpedo) {
        if (isDepthCharge()) return AmmunitionType.DEPTH_CHARGE;
        if (isSecondary()) return AmmunitionType.ANTI_AIRCRAFT_SHELL;
        if (isTorpedo()) return (selectedTorpedo != null ? selectedTorpedo : TorpedoType.STRAIGHT).ammunitionType();
        return (selectedShell != null ? selectedShell : ShellType.HE).ammunitionType();
    }

    // 鱼雷基准伤害：baseDamage 存直航伤害，underwaterDamage 存制导伤害。
    public float torpedoDamage(TorpedoType type) {
        return type != null && type.isGuided() ? underwaterDamage : baseDamage;
    }

    // 鱼雷水下航速：直航用 muzzleSpeed，制导略降速换取 5°/tick 高机动声自导。
    public float torpedoWaterSpeed(TorpedoType type) {
        if (type != null && type.isGuided()) {
            return "g7e_t10_submarine".equals(equipmentId.getPath()) ? 0.72F : 0.75F;
        }
        return muzzleSpeed;
    }

    // 鱼雷入水后有效航行 tick（六联 100t / G7eT10 110t）。
    public int torpedoMaxWaterTicks() {
        return "g7e_t10_submarine".equals(equipmentId.getPath()) ? 110 : 100;
    }

    // 按当前武器派生收敛度（0..1）线性插值角散布 σ。
    public float effectiveSigmaDeg(int accumulatedLockTicks, LockSensorProfile sensor, float extraMultiplier) {
        int needed = sensor != null ? sensor.effectiveConvergeTicks(convergeTicks) : convergeTicks;
        float progress = needed <= 0 ? 1.0F : Math.clamp((float) accumulatedLockTicks / needed, 0.0F, 1.0F);
        float base = lockedSigmaDeg + (freeSigmaDeg - lockedSigmaDeg) * (1.0F - progress);
        return Math.max(0.05F, base * Math.max(0.25F, extraMultiplier));
    }

    public float lockProgress(int accumulatedLockTicks, LockSensorProfile sensor) {
        int needed = sensor != null ? sensor.effectiveConvergeTicks(convergeTicks) : convergeTicks;
        if (needed <= 0) return 1.0F;
        return Math.clamp((float) accumulatedLockTicks / needed, 0.0F, 1.0F);
    }
}
