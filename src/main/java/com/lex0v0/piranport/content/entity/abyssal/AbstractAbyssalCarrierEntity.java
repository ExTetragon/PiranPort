package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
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
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海航母家族共用基类（正规航母 / 轻母）：统一波次任务机放飞与清理、贴脸自卫副炮、走位机动、据点回归与高性能索敌。
public abstract class AbstractAbyssalCarrierEntity extends AbstractAbyssalShipEntity implements AbyssalCarrierHost {
    private static final int SCAN_INTERVAL_TICKS = 25;

    private int scanCooldownTicks;
    private int waveCooldownTicks = 40;
    private int launchTelegraphTicks;
    private int closeDefenseCooldownTicks = 20;
    private int closeDefenseTelegraphTicks;
    private boolean nextWaveEscort;
    private final List<UUID> activeMissionAircraftUuids;
    private @Nullable Player combatTarget;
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
        int cap = maxWaveCap();
        return cap <= 1 ? 1 : Math.clamp(activeSpec().volleySize(), 1, cap);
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
    public void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause) {
        if (activeMissionAircraftUuids.remove(aircraftUuid)) {
            int fullInterval = activeSpec().fireIntervalTicks();
            if (maxWaveCap() <= 1) {
                waveCooldownTicks = fullInterval;
            } else {
                waveCooldownTicks = Math.max(waveCooldownTicks, fullInterval / 2);
            }
        }
    }

    public void clearAllMissionAircraft() {
        launchTelegraphTicks = 0;
        closeDefenseTelegraphTicks = 0;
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
            clearAllMissionAircraft();
            return;
        }

        Iterator<UUID> it = activeMissionAircraftUuids.iterator();
        while (it.hasNext()) {
            Entity ent = sl.getEntity(it.next());
            if (!(ent instanceof NavalAircraftEntity plane) || plane.isTerminated()) {
                it.remove();
                int fullInterval = activeSpec().fireIntervalTicks();
                waveCooldownTicks = maxWaveCap() <= 1
                        ? fullInterval
                        : Math.max(waveCooldownTicks, fullInterval / 2);
            }
        }

        syncSpecIfCatalogChanged();
        AbyssalShipSpec spec = activeSpec();
        validateOrRescanTarget(sl, spec);
        if (combatTarget == null) {
            clearAllMissionAircraft();
            if (homeAnchor != null && isSurfaceFloating()) {
                double dx = homeAnchor.getX() + 0.5 - getX();
                double dz = homeAnchor.getZ() + 0.5 - getZ();
                double dist = Math.hypot(dx, dz);
                if (dist > homeReturnRadius()) {
                    setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.70, (dz / dist) * spec.cruiseSpeed() * 0.70);
                } else {
                    clearSurfaceDrive();
                }
            }
            return;
        }

        Vec3 toTarget = combatTarget.position().subtract(position());
        double horizDist = Math.hypot(toTarget.x, toTarget.z);
        float desiredYaw = (float) (Mth.atan2(-toTarget.x, toTarget.z) * Mth.RAD_TO_DEG);
        setYRot(Mth.approachDegrees(getYRot(), desiredYaw, yawTurnStep()));
        this.yBodyRot = getYRot();
        this.yHeadRot = getYRot();

        steerCarrierPosition(spec, toTarget, horizDist);

        double closeRange = closeDefenseRange();
        if (closeDefenseCooldownTicks > 0) closeDefenseCooldownTicks--;
        if (horizDist < closeRange) {
            launchTelegraphTicks = 0;
            if (closeDefenseTelegraphTicks > 0) {
                closeDefenseTelegraphTicks--;
                setChargingSalvo(true);
                if (closeDefenseTelegraphTicks == 0) {
                    fireCloseDefenseGun(sl, spec);
                    closeDefenseCooldownTicks = closeDefenseCooldown();
                    setChargingSalvo(false);
                }
            } else if (closeDefenseCooldownTicks <= 0 && spec.shellSpeed() > 0.0F) {
                if (spec.telegraphTicks() <= 0) {
                    fireCloseDefenseGun(sl, spec);
                    closeDefenseCooldownTicks = closeDefenseCooldown();
                    setChargingSalvo(false);
                } else {
                    closeDefenseTelegraphTicks = spec.telegraphTicks();
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE,
                            maxWaveCap() > 1 ? 0.75F : 0.7F, maxWaveCap() > 1 ? 1.3F : 1.4F);
                }
            }
            return;
        }
        closeDefenseTelegraphTicks = 0;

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
                    launchMissionWave(sl, spec, maxWaves);
                    setChargingSalvo(false);
                }
            } else if (horizDist <= spec.sightRange()) {
                if (spec.telegraphTicks() <= 0) {
                    launchMissionWave(sl, spec, maxWaves);
                    setChargingSalvo(false);
                } else {
                    launchTelegraphTicks = spec.telegraphTicks();
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE,
                            maxWaveCap() > 1 ? 0.9F : 0.85F, maxWaveCap() > 1 ? 0.75F : 0.8F);
                }
            }
        } else {
            setChargingSalvo(false);
        }
    }

    private void validateOrRescanTarget(ServerLevel sl, AbyssalShipSpec spec) {
        if (combatTarget != null) {
            double leash = spec.sightRange() + targetLeashExtra();
            boolean valid = combatTarget.isAlive()
                    && !combatTarget.isCreative()
                    && !combatTarget.isSpectator()
                    && combatTarget.level().dimension() == sl.dimension()
                    && distanceToSqr(combatTarget) <= leash * leash;
            if (valid && combatTarget instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double maxStealth = UnderwaterStealthPolicy.effectiveDetectionRange(spec.sightRange(), true, false);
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
            }
        }
        if (scanCooldownTicks > 0) {
            scanCooldownTicks--;
            return;
        }
        scanCooldownTicks = SCAN_INTERVAL_TICKS;
        if (combatTarget != null) return;

        combatTarget = findNearestPlayerTarget(sl, spec.sightRange(), false, false, null, false, false);
    }

    private void steerCarrierPosition(AbyssalShipSpec spec, Vec3 toTarget, double horizDist) {
        if (!isSurfaceFloating() && !isInWater()) return;
        Vec3 forward = horizDist > 1.0E-4
                ? new Vec3(toTarget.x / horizDist, 0.0, toTarget.z / horizDist)
                : new Vec3(0.0, 0.0, 1.0);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        if (--strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = 90 + random.nextInt(70);
        }
        Vec3 desired;
        if (horizDist < closeDefenseRange()) {
            desired = forward.scale(-1.0).add(right.scale(strafeRight ? 0.35 : -0.35));
        } else if (horizDist < spec.minEngageRange()) {
            desired = forward.scale(-0.65).add(right.scale(strafeRight ? 0.55 : -0.55));
        } else if (horizDist > spec.maxEngageRange()) {
            desired = forward.scale(0.85).add(right.scale(strafeRight ? 0.25 : -0.25));
        } else {
            desired = right.scale(strafeRight ? 0.45 : -0.45);
        }
        if (desired.lengthSqr() > 1.0E-4) {
            Vec3 move = desired.normalize().scale(spec.cruiseSpeed());
            Vec3 cur = getDeltaMovement();
            setDeltaMovement(Mth.lerp(0.25, cur.x, move.x), cur.y, Mth.lerp(0.25, cur.z, move.z));
        }
    }

    private void launchMissionWave(ServerLevel sl, AbyssalShipSpec spec, int maxWaves) {
        if (combatTarget == null || activeMissionAircraftUuids.size() >= maxWaves) return;
        boolean escort = nextWaveEscort;
        nextWaveEscort = !nextWaveEscort;
        NavalAircraftEntity plane = NavalAircraftEntity.createAbyssalMissionAircraft(sl, this, escort, combatTarget);
        if (sl.addFreshEntity(plane)) {
            activeMissionAircraftUuids.add(plane.getUUID());
            if (maxWaveCap() > 1) {
                waveCooldownTicks = activeMissionAircraftUuids.size() < maxWaves ? 45 : spec.fireIntervalTicks();
            }
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 2.25, getZ(), 9, 0.52, 0.2, 0.52, 0.02);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 0.92F, 1.15F);
        }
    }

    private void fireCloseDefenseGun(ServerLevel sl, AbyssalShipSpec spec) {
        if (combatTarget == null) return;
        Vec3 muzzle = getEyePosition().add(0.0, -0.2, 0.0);
        Vec3 targetCenter = combatTarget.getBoundingBox().getCenter();
        var solved = BallisticFcsSolver.solveLowArcLead(
                muzzle, targetCenter, Vec3.ZERO, spec.shellSpeed(), spec.shellGravity());
        Vec3 dir = solved.solvable() ? solved.launchDirection() : targetCenter.subtract(muzzle).normalize();
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, this, muzzle, dir, spec.shellSpeed(), spec.shellGravity(), spec.shellDamage(), spec.shellSplashRadius());
        sl.addFreshEntity(shell);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 6, 0.14, 0.14, 0.14, 0.04);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.72F, 1.58F);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("WaveCooldown", waveCooldownTicks);
        tag.putBoolean("NextWaveEscort", nextWaveEscort);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("WaveCooldown")) waveCooldownTicks = Math.max(0, tag.getInt("WaveCooldown"));
        if (tag.contains("NextWaveEscort")) nextWaveEscort = tag.getBoolean("NextWaveEscort");
    }
}
