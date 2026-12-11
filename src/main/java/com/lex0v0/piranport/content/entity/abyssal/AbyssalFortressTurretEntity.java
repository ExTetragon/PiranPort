package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.campaign.RewardChestSupport;
import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海基地固定炮台：锚定不可推动；高优先级防空导弹（turret_dual_ii 试点 SAM）与高炮破片拦截，其次对海 LivingEntity 主炮齐射。
public final class AbyssalFortressTurretEntity extends AbstractAbyssalShipEntity {
    private static final EntityDataAccessor<Byte> DATA_DECISIVE_NODE_BIT =
            SynchedEntityData.defineId(AbyssalFortressTurretEntity.class, EntityDataSerializers.BYTE);

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(30, 0);
    private int surfaceScanCooldown;
    private @Nullable LivingEntity cachedSurfaceTarget;
    private long decisiveClusterKey;
    private boolean buoyantCombatTurret;
    private boolean overloadedDisabled;

    public AbyssalFortressTurretEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_FORTRESS_TURRET_ID, AbyssalShipSpec.ABYSSAL_FORTRESS_TURRET, 25);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_DECISIVE_NODE_BIT, (byte) 0);
    }

    public void bindDecisiveSubNode(long clusterKey, DecisiveSubNodeType nodeType) {
        this.decisiveClusterKey = clusterKey;
        this.entityData.set(DATA_DECISIVE_NODE_BIT, nodeType == null ? (byte) 0 : (byte) nodeType.bitMask());
    }

    public long decisiveClusterKey() {
        return decisiveClusterKey;
    }

    public byte decisiveNodeBit() {
        return entityData.get(DATA_DECISIVE_NODE_BIT);
    }

    public void setBuoyantCombatTurret(boolean buoyant) {
        this.buoyantCombatTurret = buoyant;
    }

    public boolean isBuoyantCombatTurret() {
        return buoyantCombatTurret;
    }

    public void setOverloadedDisabled(boolean disabled) {
        this.overloadedDisabled = disabled;
        if (disabled) {
            weaponRuntime.resetCombatCycles(this);
            cachedSurfaceTarget = null;
            setTarget(null);
        }
    }

    public boolean isOverloadedDisabled() {
        return overloadedDisabled;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return decisiveNodeBit() == 0 && super.shouldDespawnInPeaceful();
    }

    @Override
    protected boolean syncMoveSpeedFromSpec() {
        return false;
    }

    public static AttributeSupplier.Builder createAttributes() {
        AbyssalShipSpec spec = AbyssalShipSpec.ABYSSAL_FORTRESS_TURRET;
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {
        // 固定炮台不可被推动。
    }

    @Override
    public void push(double x, double y, double z) {
        // 固定炮台拒绝外力位移。
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (buoyantCombatTurret && isInWater()) {
            double vy = level().getFluidState(blockPosition().above()).is(FluidTags.WATER)
                    ? 0.14
                    : Mth.clamp((Math.floor(getY()) + 0.12 - getY()) * 0.25, -0.04, 0.10);
            setDeltaMovement(0.0, vy, 0.0);
            if (Math.abs(vy) > 1.0E-4) {
                move(MoverType.SELF, getDeltaMovement());
            }
            return;
        }
        Vec3 vel = getDeltaMovement();
        double vy = onGround() ? Math.min(0.0, vel.y) : Math.max(-0.4, vel.y - 0.08);
        setDeltaMovement(0.0, vy, 0.0);
        if (Math.abs(vy) > 1.0E-4) {
            move(MoverType.SELF, getDeltaMovement());
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && level() instanceof ServerLevel sl && this.isDeadOrDying() && decisiveNodeBit() != 0) {
            DecisiveBattleTracker.onSubNodeDestroyed(sl, this, decisiveClusterKey, decisiveNodeBit(),
                    RewardChestSupport.resolveKillerPlayer(source, this));
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isChargingSalvo() && tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.FLAME, getX(), getY() + 1.5, getZ(), 0.0, 0.05, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (isDecisiveEnemy() && !overloadedDisabled && tickCount % 20 == 0) {
            Byte runMask = DecisiveBattleTracker.activeRunWeakenedMask(sl, decisiveBeaconPos(), decisiveRunId());
            if (runMask != null && DecisiveSubNodeType.SUB_B_FORTRESS.isWeakened(runMask)) {
                setOverloadedDisabled(true);
            }
        }
        if (!isAlive() || isNoAi() || overloadedDisabled || sl.getDifficulty() == Difficulty.PEACEFUL) {
            weaponRuntime.resetCombatCycles(this);
            cachedSurfaceTarget = null;
            setTarget(null);
            if (overloadedDisabled && tickCount % 12 == 0) {
                sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 1.4, getZ(), 2, 0.25, 0.15, 0.25, 0.01);
            }
            return;
        }
        syncSpecIfCatalogChanged();
        weaponRuntime.tickPassiveCooldowns(sl);

        AbyssalShipSpec spec = activeSpec();
        Vec3 muzzle = position().add(0.0, 1.45, 0.0);

        // 优先级 1：防空导弹（SAM）与高炮防空拦截（优先于对海炮击）。
        Entity samThreat = weaponRuntime.tickAntiAirMissile(sl, this, spec.weapons().missilePod(), position().add(0.0, 1.85, 0.0));
        Entity flakThreat = weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), muzzle);
        Entity activeAirThreat = samThreat != null ? samThreat : flakThreat;
        if (activeAirThreat != null) {
            aimTurretAt(activeAirThreat.getBoundingBox().getCenter());
            setChargingSalvo(false);
            return;
        }

        // 优先级 2：对海炮击（支持 LivingEntity 玩家与反击/标签实体）。
        LivingEntity surfaceTarget = resolveSurfaceTarget(sl, spec.sightRange(), muzzle);
        setTarget(surfaceTarget);
        if (surfaceTarget == null) {
            weaponRuntime.resetCombatCycles(this);
            return;
        }
        Vec3 aim = weaponRuntime.lockedAimPoint() != null
                ? weaponRuntime.lockedAimPoint()
                : surfaceTarget.getBoundingBox().getCenter();
        aimTurretAt(aim);
        weaponRuntime.tickMainBattery(sl, this, surfaceTarget, Vec3.ZERO, spec, right -> muzzle, "fortress_turret_fire");
    }

    private @Nullable LivingEntity resolveSurfaceTarget(ServerLevel sl, double range, Vec3 origin) {
        boolean hasSonar = canDetectSubmergedStealth();
        if (cachedSurfaceTarget != null) {
            boolean valid = isValidCombatTarget(sl, cachedSurfaceTarget, range, false, true, origin, false, hasSonar);
            if (!valid) {
                cachedSurfaceTarget = null;
            }
        }
        if (surfaceScanCooldown > 0) {
            surfaceScanCooldown--;
            return cachedSurfaceTarget;
        }
        cachedSurfaceTarget = findBestCombatTarget(sl, range, false, true, origin, false, hasSonar);
        surfaceScanCooldown = cachedSurfaceTarget != null ? 5 : (8 + (getId() & 3));
        return cachedSurfaceTarget;
    }

    private void aimTurretAt(Vec3 targetPos) {
        double dx = targetPos.x - getX();
        double dy = targetPos.y - (getY() + 1.25);
        double dz = targetPos.z - getZ();
        double horiz = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(0.1, horiz)));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), yaw, 18.0F));
        setXRot(Mth.clamp(Mth.approachDegrees(getXRot(), pitch, 14.0F), -45.0F, 35.0F));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        weaponRuntime.saveAdditional(tag);
        byte nodeBit = decisiveNodeBit();
        if (nodeBit != 0) {
            tag.putLong("DecisiveClusterKey", decisiveClusterKey);
            tag.putByte("DecisiveNodeBit", nodeBit);
        }
        if (buoyantCombatTurret) {
            tag.putBoolean("BuoyantCombatTurret", true);
        }
        if (overloadedDisabled) {
            tag.putBoolean("OverloadedDisabled", true);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        weaponRuntime.loadAdditional(tag);
        decisiveClusterKey = tag.getLong("DecisiveClusterKey");
        entityData.set(DATA_DECISIVE_NODE_BIT, tag.getByte("DecisiveNodeBit"));
        buoyantCombatTurret = tag.getBoolean("BuoyantCombatTurret");
        overloadedDisabled = tag.getBoolean("OverloadedDisabled");
    }
}
