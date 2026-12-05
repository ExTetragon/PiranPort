package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海航母家族共用基类（正规航母 / 轻母）：统一数据驱动多机种联队循环放飞、防空/反潜/自卫副炮、LivingEntity 泛化索敌与防区外机动。
public abstract class AbstractAbyssalCarrierEntity extends AbstractAbyssalShipEntity implements AbyssalCarrierHost {
    private static final int SCAN_INTERVAL_TICKS = 25;

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(0, 60);
    private int scanCooldownTicks;
    private int waveCooldownTicks = 40;
    private int launchTelegraphTicks;
    private int sortieCycleIndex;
    private final List<UUID> activeMissionAircraftUuids;
    private @Nullable LivingEntity combatTarget;
    private int stealthDropGraceTicks;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;

    protected AbstractAbyssalCarrierEntity(EntityType<? extends PathfinderMob> type, Level level,
                                           ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec,
                                           int xpReward, int maxWaveCap) {
        super(type, level, defaultSpecId, fallbackSpec, xpReward);
        this.activeMissionAircraftUuids = new ArrayList<>(Math.max(1, maxWaveCap));
    }

    protected abstract int maxWaveCap();

    protected abstract double closeDefenseRange();

    protected abstract int closeDefenseCooldown();

    protected abstract double homeReturnRadius();

    protected abstract double targetLeashExtra();

    protected abstract float yawTurnStep();

    protected int maxConcurrentWaves() {
        AbyssalWeaponLoadout.AirWingSpec airWing = activeSpec().weapons().airWing();
        if (airWing != null) {
            return Math.clamp(airWing.maxConcurrentWaves(), 1, 4);
        }
        int cap = maxWaveCap();
        return cap <= 1 ? 1 : Math.clamp(activeSpec().volleySize(), 1, cap);
    }

    private double effectiveCloseDefenseRange(AbyssalShipSpec spec) {
        var sec = spec.weapons().secondaryAa();
        return (sec != null && sec.hasSurfaceDefense()) ? sec.surfaceCloseRange() : closeDefenseRange();
    }

    private int launchIntervalTicks(AbyssalShipSpec spec) {
        var airWing = spec.weapons().airWing();
        return airWing != null ? airWing.launchCooldownTicks() : Math.max(40, spec.fireIntervalTicks());
    }

    public int activeMissionAircraftCount() {
        return activeMissionAircraftUuids.size();
    }

    public @Nullable UUID activeMissionAircraftUuid() {
        return activeMissionAircraftUuids.isEmpty() ? null : activeMissionAircraftUuids.getFirst();
    }

    public int waveCooldownTicks() {
        return waveCooldownTicks;
    }

    public boolean hasActiveMissionAircraft() {
        return !activeMissionAircraftUuids.isEmpty();
    }

    @Override
    protected void onSquadShaken() {
        if (launchTelegraphTicks > 0) {
            launchTelegraphTicks = 0;
            waveCooldownTicks = Math.max(waveCooldownTicks, 25);
            setChargingSalvo(false);
        }
        weaponRuntime.onSquadShaken(this);
    }

    @Override
    public boolean receiveSquadLogisticsBoost(float cooldownTrimRatio) {
        // 严格对齐方案：补给舰仅维护主炮/鱼雷冷却，不缩短航母舰载机出击波次冷却。
        return weaponRuntime.applyLogisticsCooldownTrim(cooldownTrimRatio);
    }

    @Override
    public void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause) {
        if (activeMissionAircraftUuids.remove(aircraftUuid)) {
            int fullInterval = launchIntervalTicks(activeSpec());
            if (maxConcurrentWaves() <= 1) {
                waveCooldownTicks = fullInterval;
            } else {
                waveCooldownTicks = Math.max(waveCooldownTicks, fullInterval / 2);
            }
        }
    }

    public void clearAllMissionAircraft() {
        launchTelegraphTicks = 0;
        weaponRuntime.resetCombatCycles(this);
        setChargingSalvo(false);
        if (!activeMissionAircraftUuids.isEmpty() && level() instanceof ServerLevel sl) {
            List<UUID> copy = List.copyOf(activeMissionAircraftUuids);
            activeMissionAircraftUuids.clear();
            for (UUID id : copy) {
                Entity ent = sl.getEntity(id);
                if (ent instanceof NavalAircraftEntity plane && !plane.isTerminated()) {
                    plane.discard();
                }
            }
        } else {
            activeMissionAircraftUuids.clear();
        }
    }

    @Override
    public void die(DamageSource source) {
        clearAllMissionAircraft();
        super.die(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        clearAllMissionAircraft();
        super.remove(reason);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
                level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.06, getZ(), 0.0, 0.06, 0.0);
            }
            if (isChargingSalvo() && tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + (maxWaveCap() > 1 ? 2.1 : 2.0), getZ(), 0.0, 0.05, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (isNoAi() || !isAlive() || sl.getDifficulty() == Difficulty.PEACEFUL) {
            combatTarget = null;
            setTarget(null);
            clearAllMissionAircraft();
            return;
        }

        syncSpecIfCatalogChanged();
        AbyssalShipSpec spec = activeSpec();
        AbyssalFleetSquad squad = activeSquad(sl);
        weaponRuntime.tickPassiveCooldowns(sl);

        Iterator<UUID> it = activeMissionAircraftUuids.iterator();
        while (it.hasNext()) {
            Entity ent = sl.getEntity(it.next());
            if (!(ent instanceof NavalAircraftEntity plane) || plane.isTerminated()) {
                it.remove();
                int fullInterval = launchIntervalTicks(spec);
                waveCooldownTicks = maxConcurrentWaves() <= 1
                        ? fullInterval
                        : Math.max(waveCooldownTicks, fullInterval / 2);
            }
        }

        // 航母防空副炮/防空导弹独立警戒空域。
        Vec3 aaOrigin = position().add(0.0, 1.85, 0.0);
        weaponRuntime.tickAntiAirMissile(sl, this, spec.weapons().missilePod(), aaOrigin);
        weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), aaOrigin);

        validateOrRescanTarget(sl, spec, squad);
        setTarget(combatTarget);
        if (combatTarget == null) {
            clearAllMissionAircraft();
            if (isSurfaceFloating()) {
                if (driveCampaignReturnIfFar(spec)) {
                    return;
                }
                if (squad != null && squad.state() == AbyssalSquadState.ACTIVE && !getUUID().equals(squad.activeFlagshipUuid())) {
                    AbyssalDoctrineSteering.SteeringResult idle = AbyssalDoctrineSteering.computeIdleSquadDrive(sl, this, squad, spec, false);
                    if (Math.abs(idle.vx()) > 1.0E-5 || Math.abs(idle.vz()) > 1.0E-5) {
                        setSurfaceDrive(idle.vx(), idle.vz());
                    } else {
                        clearSurfaceDrive();
                    }
                } else if (homeAnchor != null) {
                    double dx = homeAnchor.getX() + 0.5 - getX();
                    double dz = homeAnchor.getZ() + 0.5 - getZ();
                    double dist = Math.hypot(dx, dz);
                    if (dist > homeReturnRadius()) {
                        setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.70, (dz / dist) * spec.cruiseSpeed() * 0.70);
                    } else {
                        clearSurfaceDrive();
                    }
                }
            }
            return;
        }
        if (isValidCombatTarget(sl, combatTarget, spec.sightRange(), false, false, null, false, canDetectSubmergedStealth())) {
            reportDirectContactToSquad(sl, combatTarget);
        }

        Vec3 toTarget = combatTarget.position().subtract(position());
        double horizDist = Math.hypot(toTarget.x, toTarget.z);
        float desiredYaw = (float) (Mth.atan2(-toTarget.x, toTarget.z) * Mth.RAD_TO_DEG);
        setYRot(Mth.approachDegrees(getYRot(), desiredYaw, yawTurnStep()));
        this.yBodyRot = getYRot();
        this.yHeadRot = getYRot();

        if (!isSurfaceFloating() || !driveCampaignReturnIfFar(spec)) {
            steerCarrierPosition(sl, spec, toTarget, horizDist, squad);
        }

        // 护航反潜轻母（如 Ο 级）对逼近水下潜艇投掷反潜深弹。
        weaponRuntime.tickDepthCharge(sl, this, combatTarget, Vec3.ZERO, spec.weapons().aswSuite());

        double closeRange = effectiveCloseDefenseRange(spec);
        AbyssalWeaponLoadout.SecondaryAaSpec sec = spec.weapons().secondaryAa();
        if (horizDist < closeRange && sec != null && sec.hasSurfaceDefense()) {
            launchTelegraphTicks = 0;
            setChargingSalvo(false);
            weaponRuntime.tickCloseDefenseSecondary(sl, this, combatTarget, sec, getEyePosition().add(0.0, -0.2, 0.0));
            return;
        }

        AbyssalWeaponLoadout.AirWingSpec airWing = spec.weapons().airWing();
        if (airWing == null) {
            setChargingSalvo(false);
            return;
        }

        int maxWaves = maxConcurrentWaves();
        if (activeMissionAircraftUuids.size() < maxWaves) {
            if (waveCooldownTicks > 0) {
                waveCooldownTicks--;
                setChargingSalvo(false);
            } else if (launchTelegraphTicks > 0) {
                launchTelegraphTicks--;
                setChargingSalvo(true);
                if (tickCount % 3 == 0) {
                    sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 2.15, getZ(), 4, 0.48, 0.16, 0.48, 0.02);
                }
                if (launchTelegraphTicks == 0) {
                    launchMissionWave(sl, spec, airWing, maxWaves);
                    setChargingSalvo(false);
                }
            } else if (horizDist <= spec.sightRange() * (squad != null && squad.state() == AbyssalSquadState.ACTIVE ? squad.sharedContactRangeMultiplier() : 1.0)) {
                int tele = airWing.telegraphTicks();
                if (tele <= 0) {
                    launchMissionWave(sl, spec, airWing, maxWaves);
                    setChargingSalvo(false);
                } else {
                    launchTelegraphTicks = tele;
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE,
                            maxWaves > 1 ? 0.9F : 0.85F, maxWaves > 1 ? 0.75F : 0.8F);
                }
            }
        } else {
            setChargingSalvo(false);
        }
    }

    private void validateOrRescanTarget(ServerLevel sl, AbyssalShipSpec spec, @Nullable AbyssalFleetSquad squad) {
        boolean hasSonar = canDetectSubmergedStealth();
        double relayMult = (squad != null && squad.state() == AbyssalSquadState.ACTIVE) ? squad.sharedContactRangeMultiplier() : 1.0;
        if (combatTarget != null) {
            double leash = spec.sightRange() * relayMult + targetLeashExtra();
            boolean valid = isValidCombatTarget(sl, combatTarget, leash, false, false, null, false, hasSonar, false);
            if (valid && combatTarget instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double maxStealth = effectiveStealthDetectionRange(spec.sightRange(), hasSonar);
                if (distanceToSqr(sp) > maxStealth * maxStealth) {
                    stealthDropGraceTicks++;
                    if (stealthDropGraceTicks > RE_STEALTH_DROP_GRACE_TICKS) {
                        valid = false;
                    }
                } else {
                    stealthDropGraceTicks = 0;
                }
            } else {
                stealthDropGraceTicks = 0;
            }
            if (!valid) {
                combatTarget = null;
                stealthDropGraceTicks = 0;
            } else {
                LivingEntity closerAttacker = findCloserRetaliationTarget(
                        sl, combatTarget, spec.sightRange(), false, false, null, false, hasSonar);
                if (closerAttacker != null) {
                    combatTarget = closerAttacker;
                    stealthDropGraceTicks = 0;
                }
            }
        }
        if (scanCooldownTicks > 0) {
            scanCooldownTicks--;
            return;
        }
        scanCooldownTicks = SCAN_INTERVAL_TICKS;
        if (combatTarget != null) return;

        combatTarget = findBestCombatTarget(sl, spec.sightRange(), false, false, null, false, hasSonar);
        if (combatTarget == null && squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            double relayRange = spec.sightRange() * squad.sharedContactRangeMultiplier();
            AbyssalFleetSquad.SharedContact shared = squad.findNearestContact(sl.getGameTime(), position(), relayRange, false);
            if (shared != null && sl.getEntity(shared.targetUuid()) instanceof LivingEntity sharedLiving
                    && isValidCombatTarget(sl, sharedLiving, relayRange, false, false, null, false, true, false)) {
                combatTarget = sharedLiving;
            }
        }
    }

    private void steerCarrierPosition(ServerLevel sl, AbyssalShipSpec spec, Vec3 toTarget, double horizDist, @Nullable AbyssalFleetSquad squad) {
        if (!isSurfaceFloating() && !isInWater()) return;
        Vec3 forward = horizDist > 1.0E-4
                ? new Vec3(toTarget.x / horizDist, 0.0, toTarget.z / horizDist)
                : new Vec3(0.0, 0.0, 1.0);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        if (--strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = 90 + random.nextInt(70);
        }
        double closeRange = effectiveCloseDefenseRange(spec);
        double minR = spec.doctrine().minEngageRange();
        double maxR = spec.doctrine().maxEngageRange();
        Vec3 desired;
        if (horizDist < closeRange) {
            desired = forward.scale(-1.0).add(right.scale(strafeRight ? 0.35 : -0.35));
        } else if (horizDist < minR) {
            desired = forward.scale(-0.65).add(right.scale(strafeRight ? 0.55 : -0.55));
        } else if (horizDist > maxR) {
            desired = forward.scale(0.85).add(right.scale(strafeRight ? 0.25 : -0.25));
        } else {
            desired = right.scale(strafeRight ? 0.45 : -0.45);
        }
        if (desired.lengthSqr() > 1.0E-4) {
            Vec3 norm = desired.normalize();
            if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
                AbyssalDoctrineSteering.SteeringResult blended = AbyssalDoctrineSteering.blendWithSquad(
                        sl, this, squad, norm.x, norm.z, spec.cruiseSpeed(), 1.0, false);
                if (Math.abs(blended.vx()) > 1.0E-5 || Math.abs(blended.vz()) > 1.0E-5) {
                    setSurfaceDrive(blended.vx(), blended.vz());
                } else {
                    clearSurfaceDrive();
                }
            } else {
                Vec3 move = norm.scale(spec.cruiseSpeed());
                Vec3 cur = getDeltaMovement();
                setDeltaMovement(Mth.lerp(0.25, cur.x, move.x), cur.y, Mth.lerp(0.25, cur.z, move.z));
            }
        }
    }

    private void launchMissionWave(ServerLevel sl, AbyssalShipSpec spec,
                                   AbyssalWeaponLoadout.AirWingSpec airWing, int maxWaves) {
        if (combatTarget == null || activeMissionAircraftUuids.size() >= maxWaves) return;
        List<AircraftRole> cycle = airWing.sortieCycle();
        AircraftRole role = cycle.get(Math.floorMod(sortieCycleIndex, cycle.size()));
        sortieCycleIndex = (sortieCycleIndex + 1) % cycle.size();
        AbyssalAirWingProfile profile = airWing.profileFor(role);

        NavalAircraftEntity plane = NavalAircraftEntity.createAbyssalMissionAircraft(sl, this, profile, combatTarget);
        if (sl.addFreshEntity(plane)) {
            activeMissionAircraftUuids.add(plane.getUUID());
            if (role.isAttackWave()) {
                AbyssalFleetSquad squad = activeSquad(sl);
                if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
                    squad.reportPressureWave(sl.getGameTime());
                }
            }
            if (maxWaves > 1) {
                int stagger = airWing.staggerCooldownTicks() > 0 ? airWing.staggerCooldownTicks() : 45;
                waveCooldownTicks = activeMissionAircraftUuids.size() < maxWaves ? stagger : airWing.launchCooldownTicks();
            }
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 2.25, getZ(), 9, 0.52, 0.2, 0.52, 0.02);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 0.92F, 1.15F);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("WaveCooldown", waveCooldownTicks);
        tag.putInt("SortieCycleIndex", sortieCycleIndex);
        weaponRuntime.saveAdditional(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("WaveCooldown")) waveCooldownTicks = Math.max(0, tag.getInt("WaveCooldown"));
        if (tag.contains("SortieCycleIndex")) {
            sortieCycleIndex = Math.max(0, tag.getInt("SortieCycleIndex"));
        } else if (tag.contains("NextWaveEscort")) {
            sortieCycleIndex = tag.getBoolean("NextWaveEscort") ? 1 : 0;
        }
        weaponRuntime.loadAdditional(tag);
    }
}
