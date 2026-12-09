package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海补给舰（Ψ 级）：高价值低甲目标，平时绕据点慢游，受任意真实伤害（含友军溅射）或威胁抵近 18 格内触发 <= 48 格半径切向绕圈规避；击沉必掉舰R「战利品」。
public final class AbyssalSupplyShipEntity extends AbstractAbyssalShipEntity {
    public static final double EVASION_TRIGGER_RANGE = 18.0;
    public static final double HOME_ANCHOR_MAX_RADIUS = 48.0;
    private static final double IDLE_MIN_RADIUS = 16.0;
    private static final double IDLE_MAX_RADIUS = 28.0;
    private static final double SELF_DEFENSE_RANGE = 24.0;
    private static final int HURT_EVADE_TICKS = 200;
    public static final int LOGISTICS_PULSE_INTERVAL_TICKS = 40;
    public static final double LOGISTICS_PULSE_RADIUS = 24.0;
    public static final float LOGISTICS_COOLDOWN_TRIM_RATIO = 0.10F;

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(60, 0);
    private int evadeTicksRemaining;
    private int threatScanCooldown;
    private int smokeSprintTicks;
    private int smokeSprintCooldown;
    private int logisticsPulseCooldown = LOGISTICS_PULSE_INTERVAL_TICKS;
    private @Nullable LivingEntity cachedThreat;
    private @Nullable Vec3 lastHurtSourcePos;
    private boolean orbitClockwise = true;
    private int flipCooldown;

    public AbyssalSupplyShipEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_SUPPLY_SHIP_ID, AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP, 15);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createShipAttributes(AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP, 0.25);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalSupplyShipEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    public boolean isEvading() {
        return evadeTicksRemaining > 0;
    }

    @Override
    protected void onSquadShaken() {
        weaponRuntime.onSquadShaken(this);
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                  MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        if (homeAnchor == null) {
            setHomeAnchor(blockPosition());
        }
        return data;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && amount > 0.0F) {
            evadeTicksRemaining = HURT_EVADE_TICKS;
            threatScanCooldown = 0;
            if (source.getSourcePosition() != null) {
                lastHurtSourcePos = source.getSourcePosition();
            } else if (source.getDirectEntity() != null) {
                lastHurtSourcePos = source.getDirectEntity().position();
            } else if (source.getEntity() != null) {
                lastHurtSourcePos = source.getEntity().position();
            }
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1.6, getZ(), 6, 0.35, 0.25, 0.35, 0.08);
            }
            if (isAlive() && isConvoyTargetAo()
                    && activeOminousAffix() == com.lex0v0.piranport.domain.campaign.CampaignOminousAffix.SUPPLY_INTERDICTION
                    && smokeSprintCooldown <= 0) {
                smokeSprintTicks = 80;
                smokeSprintCooldown = 320;
            }
        }
        return hurt;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
                level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.06, getZ(), 0.0, 0.06, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isAlive() || isNoAi() || isCampaignDisengaging()) {
            if (!isCampaignDisengaging()) clearSurfaceDrive();
            weaponRuntime.resetCombatCycles(this);
            cachedThreat = null;
            setTarget(null);
            return;
        }
        syncSpecIfCatalogChanged();
        weaponRuntime.tickPassiveCooldowns(sl);
        if (smokeSprintCooldown > 0) smokeSprintCooldown--;
        if (smokeSprintTicks > 0) {
            smokeSprintTicks--;
            if (smokeSprintTicks % 3 == 0) {
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.1, getZ(), 4, 0.35, 0.2, 0.35, 0.02);
            }
        }
        if (homeAnchor == null) {
            setHomeAnchor(blockPosition());
        }
        if (flipCooldown > 0) flipCooldown--;
        if (evadeTicksRemaining > 0) evadeTicksRemaining--;

        AbyssalShipSpec spec = activeSpec();
        AbyssalFleetSquad squad = activeSquad(sl);
        // Ψ-II 等高阶补给舰具备独立轻型防空副炮警戒。
        weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), position().add(0.0, 1.50, 0.0));

        // 编队轻度后勤维护：每 40t 为半径 24 格内同队友舰主炮/鱼雷冷却 -10%（附淡青微粒，绝不回血）。
        if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            if (--logisticsPulseCooldown <= 0) {
                logisticsPulseCooldown = LOGISTICS_PULSE_INTERVAL_TICKS;
                runSquadLogisticsPulse(sl, squad);
            }
        }

        LivingEntity threat = resolveThreat(sl, spec.sightRange());
        setTarget(threat);
        if (threat != null) {
            reportDirectContactToSquad(sl, threat);
            if (distanceToSqr(threat) <= EVASION_TRIGGER_RANGE * EVASION_TRIGGER_RANGE) {
                evadeTicksRemaining = Math.max(evadeTicksRemaining, 60);
            }
        }

        if (isSurfaceFloating()) {
            if (evadeTicksRemaining > 0 && (threat != null || lastHurtSourcePos != null)) {
                Vec3 avoidPos = threat != null ? threat.position() : lastHurtSourcePos;
                driveTangentialEvasion(avoidPos, spec);
            } else if (squad != null && squad.state() == AbyssalSquadState.ACTIVE && !getUUID().equals(squad.activeFlagshipUuid())) {
                AbyssalDoctrineSteering.SteeringResult idle = AbyssalDoctrineSteering.computeIdleSquadDrive(sl, this, squad, spec, false);
                if (Math.abs(idle.vx()) > 1.0E-5 || Math.abs(idle.vz()) > 1.0E-5) {
                    setSurfaceDrive(idle.vx(), idle.vz());
                } else {
                    clearSurfaceDrive();
                }
            } else {
                driveIdleOrbit(spec);
            }
        }

        if (threat != null && distanceToSqr(threat) <= SELF_DEFENSE_RANGE * SELF_DEFENSE_RANGE) {
            Vec3 aim = weaponRuntime.lockedAimPoint() != null
                    ? weaponRuntime.lockedAimPoint()
                    : threat.getBoundingBox().getCenter();
            float targetYaw = (float) Math.toDegrees(Math.atan2(-(aim.x - getX()), aim.z - getZ()));
            setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), targetYaw, 10.0F));
            setYHeadRot(Mth.approachDegrees(getYHeadRot(), targetYaw, 14.0F));
            weaponRuntime.tickMainBattery(sl, this, threat, Vec3.ZERO, spec,
                    right -> new Vec3(getX(), getY() + 1.32, getZ()), "supply_ship_self_defense");
        } else {
            weaponRuntime.resetCombatCycles(this);
        }
    }

    private void runSquadLogisticsPulse(ServerLevel sl, AbyssalFleetSquad squad) {
        double maxDistSq = LOGISTICS_PULSE_RADIUS * LOGISTICS_PULSE_RADIUS;
        boolean anyBoosted = false;
        for (AbstractAbyssalShipEntity mate : squad.collectLoadedAliveMembers(sl)) {
            if (mate == this) continue;
            if (distanceToSqr(mate) > maxDistSq) continue;
            if (mate.receiveSquadLogisticsBoost(LOGISTICS_COOLDOWN_TRIM_RATIO)) {
                anyBoosted = true;
                sl.sendParticles(ParticleTypes.GLOW,
                        mate.getX(), mate.getY() + mate.getBbHeight() + 0.15, mate.getZ(),
                        4, 0.35, 0.20, 0.35, 0.02);
            }
        }
        if (anyBoosted) {
            sl.sendParticles(ParticleTypes.GLOW, getX(), getY() + 1.65, getZ(), 6, 0.45, 0.25, 0.45, 0.03);
        }
    }

    private @Nullable LivingEntity resolveThreat(ServerLevel sl, double sightRange) {
        boolean hasSonar = canDetectSubmergedStealth();
        if (cachedThreat != null) {
            boolean stillValid = isValidCombatTarget(sl, cachedThreat, sightRange, true, false, null, false, hasSonar);
            if (stillValid && !hasSonar && cachedThreat instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double stealthMax = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, false);
                if (distanceToSqr(sp) > stealthMax * stealthMax) {
                    stillValid = false;
                }
            }
            if (!stillValid) {
                cachedThreat = null;
            }
        }
        if (threatScanCooldown > 0) {
            threatScanCooldown--;
            return cachedThreat;
        }
        cachedThreat = findBestCombatTarget(sl, sightRange, true, false, null, false, hasSonar);
        threatScanCooldown = cachedThreat != null ? 5 : (8 + (getId() & 3));
        return cachedThreat;
    }

    private void driveTangentialEvasion(Vec3 threatPos, AbyssalShipSpec spec) {
        BlockPos anchor = homeAnchor != null ? homeAnchor : blockPosition();
        double ax = getX() - (anchor.getX() + 0.5);
        double az = getZ() - (anchor.getZ() + 0.5);
        double anchorDist = Math.sqrt(ax * ax + az * az);

        double awayX = getX() - threatPos.x;
        double awayZ = getZ() - threatPos.z;
        double threatDist = Math.max(0.5, Math.sqrt(awayX * awayX + awayZ * awayZ));
        double nxAway = awayX / threatDist;
        double nzAway = awayZ / threatDist;

        double dirX;
        double dirZ;
        if (anchorDist > 1.0) {
            double ux = ax / anchorDist;
            double uz = az / anchorDist;
            double tx = orbitClockwise ? -uz : uz;
            double tz = orbitClockwise ? ux : -ux;
            double pullBack = anchorDist >= HOME_ANCHOR_MAX_RADIUS - 4.0 ? -1.15 : anchorDist < 18.0 ? 0.35 : 0.0;
            dirX = tx * 0.85 + nxAway * 0.45 + ux * pullBack;
            dirZ = tz * 0.85 + nzAway * 0.45 + uz * pullBack;
        } else {
            dirX = nxAway;
            dirZ = nzAway;
        }

        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return;
        double nx = dirX / len;
        double nz = dirZ / len;
        double speed = smokeSprintTicks > 0 ? spec.cruiseSpeed() * 1.20 : spec.cruiseSpeed();
        if (!hasClearSurfaceAhead(nx, nz, 2.4)) {
            if (flipCooldown <= 0) {
                orbitClockwise = !orbitClockwise;
                flipCooldown = 25;
            }
            if (hasClearSurfaceAhead(-nx, -nz, 2.2)) {
                setSurfaceDrive(-nx * speed, -nz * speed);
            } else {
                clearSurfaceDrive();
            }
            return;
        }
        setSurfaceDrive(nx * speed, nz * speed);
    }

    private void driveIdleOrbit(AbyssalShipSpec spec) {
        BlockPos anchor = homeAnchor != null ? homeAnchor : blockPosition();
        double ax = getX() - (anchor.getX() + 0.5);
        double az = getZ() - (anchor.getZ() + 0.5);
        double dist = Math.sqrt(ax * ax + az * az);
        if (dist < 1.0) {
            setSurfaceDrive(spec.cruiseSpeed() * 0.35, 0.0);
            return;
        }
        double ux = ax / dist;
        double uz = az / dist;
        double tx = orbitClockwise ? -uz : uz;
        double tz = orbitClockwise ? ux : -ux;
        double radial = dist > IDLE_MAX_RADIUS ? -0.75 : dist < IDLE_MIN_RADIUS ? 0.55 : 0.0;
        double dirX = tx * 0.8 + ux * radial;
        double dirZ = tz * 0.8 + uz * radial;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return;
        double nx = dirX / len;
        double nz = dirZ / len;
        if (!hasClearSurfaceAhead(nx, nz, 2.4)) {
            orbitClockwise = !orbitClockwise;
            clearSurfaceDrive();
            return;
        }
        setSurfaceDrive(nx * spec.cruiseSpeed() * 0.40, nz * spec.cruiseSpeed() * 0.40);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("EvadeTicks", evadeTicksRemaining);
        weaponRuntime.saveAdditional(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        evadeTicksRemaining = Math.max(0, tag.getInt("EvadeTicks"));
        weaponRuntime.loadAdditional(tag);
        cachedThreat = null;
        weaponRuntime.resetCombatCycles(this);
    }
}
