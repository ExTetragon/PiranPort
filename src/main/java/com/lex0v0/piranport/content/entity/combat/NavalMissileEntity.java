package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.NavalTerrainMath.Weapon;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModSounds;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

// 0.2.11 通用舰载导弹实体：支撑上游-1（爬升/巡航/俯冲）与 MK-10（高速提前量拦截），采用单向原子 terminateOnce 防双爆。
public final class NavalMissileEntity extends AbstractNavalProjectile {
    public enum TerminationCause {
        HIT_TARGET, INTERCEPTED, PROXIMITY_DETONATE, TERRAIN_BLOCKED, TIMEOUT, UNLOADED, CANCELLED
    }

    private static final byte ROLE_ANTI_SHIP = 0;
    private static final byte ROLE_ANTI_AIR = 1;
    private static final byte STAGE_UNDERWATER_ASCENT = 0;
    private static final byte STAGE_CLIMB = 1;
    private static final byte STAGE_CRUISE = 2;
    private static final byte STAGE_TERMINAL_DIVE = 3;
    private static final byte STAGE_PURSUIT = 4;
    private static final Vec3 AS_FALLBACK_DIR = new Vec3(0.0, 0.707, 0.707);
    private static final Vec3 AA_FALLBACK_DIR = new Vec3(0.0, 1.0, 0.0);

    private static final EntityDataAccessor<Byte> DATA_ROLE =
            SynchedEntityData.defineId(NavalMissileEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_STAGE =
            SynchedEntityData.defineId(NavalMissileEntity.class, EntityDataSerializers.BYTE);

    private float baseDamage = MissileBallisticsMath.SY1_BASE_DAMAGE;
    private float armorIgnore = MissileBallisticsMath.SY1_ARMOR_IGNORE;
    private float proximityRadius = MissileBallisticsMath.SY1_PROXIMITY_RADIUS;
    private float dispersionMultiplier = 1.0F;
    private float speedScale = 1.0F;
    private int flightTicks;
    private int maxFlightTicks = MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS;
    private boolean autoInterceptor;
    private @Nullable UUID ownerUuidCached;
    private @Nullable UUID lockedTargetUuid;
    private @Nullable UUID authorizedDummyUuid;
    private @Nullable Vec3 terminalJitterOffset;

    public NavalMissileEntity(EntityType<? extends NavalMissileEntity> type, Level level) {
        super(type, level);
        this.allowTerrainDestruction = false;
    }

    private static NavalMissileEntity initMissile(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, Vec3 fallbackDir,
            byte role, byte stage, float launchSpeed, boolean hostile, boolean allowTerrain,
            float baseDamage, float armorIgnore, float proximityRadius, float dispersionMultiplier,
            int maxFlightTicks, boolean autoInterceptor, @Nullable UUID targetUuid,
            boolean resolveFf, @Nullable AbyssalFriendlyFireSpec ffSpec) {
        NavalMissileEntity m = new NavalMissileEntity(ModEntityTypes.NAVAL_MISSILE.get(), level);
        m.initLaunch(shooter, origin, launchDir, fallbackDir, launchSpeed, hostile);
        m.ownerUuidCached = shooter != null ? shooter.getUUID() : null;
        m.entityData.set(DATA_ROLE, role);
        m.entityData.set(DATA_STAGE, stage);
        m.baseDamage = baseDamage;
        m.armorIgnore = armorIgnore;
        m.proximityRadius = proximityRadius;
        m.dispersionMultiplier = dispersionMultiplier;
        m.maxFlightTicks = maxFlightTicks;
        m.autoInterceptor = autoInterceptor;
        m.allowTerrainDestruction = allowTerrain;
        if (resolveFf) m.initFriendlyFire(shooter, ffSpec);
        m.initPlayerWeaponsFree(shooter, !hostile && !autoInterceptor);
        m.lockedTargetUuid = targetUuid;
        m.authorizedDummyUuid = targetUuid;
        m.syncMissileRotation();
        return m;
    }

    public static NavalMissileEntity createAntiShip(
            Level level, LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            WeaponCombatSpec spec, UUID targetUuid, float dispersionMultiplier,
            boolean startsUnderwater, boolean hostile) {
        Vec3 norm = normalizeOrDefault(launchDir, AS_FALLBACK_DIR);
        Vec3 dir = startsUnderwater ? new Vec3(norm.x * 0.25, 1.0, norm.z * 0.25) : norm;
        float speed = startsUnderwater ? MissileBallisticsMath.SUBMARINE_ASCENT_SPEED : MissileBallisticsMath.SY1_LAUNCH_SPEED;
        NavalMissileEntity m = initMissile(level, shooter, origin, dir, AS_FALLBACK_DIR, ROLE_ANTI_SHIP,
                startsUnderwater ? STAGE_UNDERWATER_ASCENT : STAGE_CLIMB, speed, hostile,
                Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get(), spec.baseDamage(), spec.apArmorIgnore(),
                Math.max(0.2F, spec.aaProximityRadius()), Math.max(1.0F, dispersionMultiplier),
                MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS, false, targetUuid, hostile, AbyssalFriendlyFireSpec.INHERIT);
        m.speedScale = Math.clamp(spec.muzzleSpeed() / 0.95F, 0.75F, 1.60F);
        return m;
    }

    public static NavalMissileEntity createAntiAir(
            Level level, LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            WeaponCombatSpec spec, @Nullable UUID targetUuid, float dispersionMultiplier,
            boolean autoInterceptor, boolean hostile) {
        return initMissile(level, shooter, origin, launchDir, AA_FALLBACK_DIR, ROLE_ANTI_AIR,
                STAGE_CLIMB, MissileBallisticsMath.MK10_LAUNCH_SPEED, hostile, false,
                spec.baseDamage(), spec.apArmorIgnore(), Math.max(0.5F, spec.aaProximityRadius()),
                Math.max(1.0F, dispersionMultiplier), MissileBallisticsMath.MK10_MAX_FLIGHT_TICKS,
                autoInterceptor, targetUuid, false, null);
    }

    public static NavalMissileEntity createHostileAntiShip(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, UUID targetUuid) {
        return createHostileAntiShip(level, shooter, origin, launchDir, targetUuid,
                MissileBallisticsMath.SY1_BASE_DAMAGE, MissileBallisticsMath.SY1_ARMOR_IGNORE,
                AbyssalFriendlyFireSpec.INHERIT, true);
    }

    public static NavalMissileEntity createHostileAntiShip(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, @Nullable UUID targetUuid,
            float baseDamage, float armorIgnore, @Nullable AbyssalFriendlyFireSpec ffSpec,
            boolean allowWeaponTerrainDestruction) {
        return createHostileAntiShip(level, shooter, origin, launchDir, targetUuid,
                baseDamage, armorIgnore, ffSpec, allowWeaponTerrainDestruction, false);
    }

    public static NavalMissileEntity createHostileAntiShip(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, @Nullable UUID targetUuid,
            float baseDamage, float armorIgnore, @Nullable AbyssalFriendlyFireSpec ffSpec,
            boolean allowWeaponTerrainDestruction, boolean startsUnderwater) {
        Vec3 norm = normalizeOrDefault(launchDir, AS_FALLBACK_DIR);
        Vec3 dir = startsUnderwater ? new Vec3(norm.x * 0.25, 1.0, norm.z * 0.25) : norm;
        float launchSpeed = startsUnderwater ? MissileBallisticsMath.SUBMARINE_ASCENT_SPEED : MissileBallisticsMath.SY1_LAUNCH_SPEED;
        return initMissile(level, shooter, origin, dir, AS_FALLBACK_DIR, ROLE_ANTI_SHIP,
                startsUnderwater ? STAGE_UNDERWATER_ASCENT : STAGE_CLIMB, launchSpeed, true,
                allowWeaponTerrainDestruction && Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get(),
                Math.max(1.0F, baseDamage), Math.clamp(armorIgnore, 0.0F, 0.85F),
                MissileBallisticsMath.SY1_PROXIMITY_RADIUS, 1.0F, MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS,
                false, targetUuid, true, ffSpec);
    }

    public static NavalMissileEntity createHostileAntiAir(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            @Nullable UUID targetUuid, float baseDamage, @Nullable AbyssalFriendlyFireSpec ffSpec) {
        return initMissile(level, shooter, origin, launchDir, AA_FALLBACK_DIR, ROLE_ANTI_AIR,
                STAGE_CLIMB, MissileBallisticsMath.MK10_LAUNCH_SPEED, true, false,
                Math.max(1.0F, baseDamage), 0.0F, 2.5F, 1.0F, MissileBallisticsMath.MK10_MAX_FLIGHT_TICKS,
                false, targetUuid, true, ffSpec != null ? ffSpec : AbyssalFriendlyFireSpec.NEVER);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ROLE, ROLE_ANTI_SHIP);
        builder.define(DATA_STAGE, STAGE_CLIMB);
    }

    public MissileRole role() { return entityData.get(DATA_ROLE) == ROLE_ANTI_AIR ? MissileRole.ANTI_AIR : MissileRole.ANTI_SHIP; }
    public boolean isAntiShip() { return role() == MissileRole.ANTI_SHIP; }
    public boolean isAntiAir() { return role() == MissileRole.ANTI_AIR; }
    public @Nullable UUID ownerUuid() { return ownerUuidCached; }
    public @Nullable UUID targetUuid() { return lockedTargetUuid; }
    public int remainingTicks() { return Math.max(0, maxFlightTicks - flightTicks); }
    public boolean isTerminated() { return detonated || isRemoved(); }

    // 服务端单向原子终局裁定：仅首达者抢占并允许执行一次结算副作用。
    public boolean terminateOnce(TerminationCause cause) {
        if (!claimDetonation()) return false;
        if (!isRemoved()) discard();
        return true;
    }

    public boolean canBeAutoInterceptedBy(@Nullable Entity observer) {
        return !isTerminated() && isAntiShip() && observer != null
                && NavalCombatDamage.isMissileHostileTo(this, observer);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 vel = getDeltaMovement();
            setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
            level().addParticle(isAntiAir() ? ParticleTypes.CLOUD : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    getX(), getY(), getZ(), 0.0, 0.01, 0.0);
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(),
                        -vel.x * 0.1, -vel.y * 0.1, -vel.z * 0.1);
            }
            syncMissileRotation();
            return;
        }
        if (isTerminated() || !(level() instanceof ServerLevel sl)) {
            discard();
            return;
        }
        if (++flightTicks > maxFlightTicks) {
            terminateOnce(TerminationCause.TIMEOUT);
            return;
        }
        if (isAntiAir()) tickAntiAir(sl); else tickAntiShip(sl);
    }

    private void tickAntiShip(ServerLevel sl) {
        Vec3 start = position(), vel = getDeltaMovement();
        byte stage = entityData.get(DATA_STAGE);
        Entity target = resolveValidLockedTarget(sl, false);

        if (stage == STAGE_UNDERWATER_ASCENT) {
            if (!NavalCombatDamage.isWaterAt(sl, start.add(vel))) {
                entityData.set(DATA_STAGE, STAGE_CLIMB);
                stage = STAGE_CLIMB;
            }
        } else if (stage == STAGE_CRUISE && target != null
                && start.distanceTo(target.getBoundingBox().getCenter()) <= MissileBallisticsMath.SY1_TERMINAL_DIVE_RANGE) {
            enterTerminalStage(sl, start, target);
            stage = entityData.get(DATA_STAGE);
        }

        vel = steerAntiShipVelocity(stage, start, vel, target);
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            terminateOnce(TerminationCause.UNLOADED);
            return;
        }
        setDeltaMovement(vel);

        HitResult impact = NavalCombatDamage.traceImpactSegment(this, start, vel, this::canAntiShipDamage);
        if (impact.getType() != HitResult.Type.MISS && EventHooks.onProjectileImpact(this, impact)) {
            terminateOnce(TerminationCause.CANCELLED);
            return;
        }
        if (impact.getType() == HitResult.Type.BLOCK) {
            if (terminateOnce(TerminationCause.TERRAIN_BLOCKED)) {
                spawnImpactEffects(sl, impact.getLocation(), false);
                NavalCombatDamage.triggerBlockExplosion(this, resolveOwner(sl), impact, Weapon.ANTI_SHIP_MISSILE, baseDamage);
            }
            return;
        }
        if (impact instanceof EntityHitResult ehr) {
            if (terminateOnce(TerminationCause.HIT_TARGET)) {
                detonateAntiShipOnTarget(sl, ehr.getEntity(), ehr.getLocation());
            }
            return;
        }
        if (target != null && canAntiShipDamage(target)
                && NavalCombatDamage.distanceToHitbox(target, next) <= proximityRadius
                && NavalCombatDamage.hasClearBlastLine(sl, this, next, target)) {
            if (terminateOnce(TerminationCause.PROXIMITY_DETONATE)) {
                detonateAntiShipOnTarget(sl, target, next);
            }
            return;
        }

        setPos(next.x, next.y, next.z);
        syncMissileRotation();

        if (stage == STAGE_CLIMB && flightTicks >= MissileBallisticsMath.SY1_CLIMB_TICKS) {
            if (target != null && next.distanceTo(target.getBoundingBox().getCenter()) <= MissileBallisticsMath.SY1_TERMINAL_DIVE_RANGE) {
                enterTerminalStage(sl, next, target);
            } else {
                entityData.set(DATA_STAGE, STAGE_CRUISE);
            }
        }
    }

    private @Nullable Entity resolveValidLockedTarget(ServerLevel sl, boolean allowAirEntities) {
        Entity target = lockedTargetUuid != null ? sl.getEntity(lockedTargetUuid) : null;
        if (target == null) {
            lockedTargetUuid = null;
            return null;
        }
        boolean invalid;
        if (allowAirEntities && target instanceof NavalMissileEntity other) {
            invalid = other.isTerminated();
        } else if (allowAirEntities && target instanceof NavalAircraftEntity plane) {
            invalid = plane.isTerminated() || plane.level().dimension() != sl.dimension();
        } else {
            invalid = !target.isAlive() || target.isSpectator() || target.level().dimension() != sl.dimension();
        }
        if (invalid) {
            lockedTargetUuid = null;
            return null;
        }
        return target;
    }

    private void enterTerminalStage(ServerLevel sl, Vec3 pos, Entity target) {
        if (!NavalCombatDamage.hasClearBlastLine(sl, this, pos, target)) {
            lockedTargetUuid = null;
        } else if (terminalJitterOffset == null) {
            double r = MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_SHIP, dispersionMultiplier);
            if (r > 1.0E-4) {
                double angle = random.nextDouble() * Math.PI * 2.0, mag = random.nextDouble() * r;
                terminalJitterOffset = new Vec3(Math.cos(angle) * mag, 0.0, Math.sin(angle) * mag);
            } else {
                terminalJitterOffset = Vec3.ZERO;
            }
        }
        entityData.set(DATA_STAGE, STAGE_TERMINAL_DIVE);
    }

    private Vec3 steerAntiShipVelocity(byte stage, Vec3 pos, Vec3 currentVel, @Nullable Entity target) {
        Vec3 curDir = normalizeOrDefault(currentVel, new Vec3(0.0, 0.0, 1.0));
        if (stage == STAGE_UNDERWATER_ASCENT) return curDir.scale(MissileBallisticsMath.SUBMARINE_ASCENT_SPEED);
        if (stage == STAGE_CLIMB) return curDir.scale(MissileBallisticsMath.SY1_LAUNCH_SPEED);
        float speed = (stage == STAGE_TERMINAL_DIVE ? MissileBallisticsMath.SY1_DIVE_SPEED : MissileBallisticsMath.SY1_CRUISE_SPEED) * speedScale;
        if (target == null) {
            Vec3 horiz = new Vec3(curDir.x, 0.0, curDir.z);
            Vec3 blindDir = curDir.y > -0.20
                    ? (horiz.lengthSqr() > 1.0E-6
                            ? new Vec3(horiz.normalize().x, -0.20, horiz.normalize().z).normalize()
                            : new Vec3(0.0, -0.20, 1.0).normalize())
                    : curDir;
            return MissileBallisticsMath.steerDirectionToward(curDir, blindDir, 3.0F).scale(speed);
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (stage == STAGE_CRUISE) {
            Vec3 aimPoint = new Vec3(targetCenter.x, targetCenter.y + MissileBallisticsMath.SY1_CRUISE_ALT_ABOVE_TARGET, targetCenter.z);
            return MissileBallisticsMath.steerDirectionToward(curDir, aimPoint.subtract(pos),
                    MissileBallisticsMath.SY1_MAX_TURN_DEG_PER_TICK).scale(speed);
        }
        if (level() instanceof ServerLevel sl && !NavalCombatDamage.hasClearBlastLine(sl, this, pos, target)) {
            lockedTargetUuid = null;
            return curDir.scale(speed);
        }
        Vec3 desired = targetCenter.add(terminalJitterOffset != null ? terminalJitterOffset : Vec3.ZERO).subtract(pos);
        Vec3 desiredDir = normalizeOrDefault(desired, curDir);
        if (curDir.dot(desiredDir) < 0.94) {
            return MissileBallisticsMath.steerDirectionToward(curDir, desiredDir, 18.0F)
                    .scale(MissileBallisticsMath.SY1_LAUNCH_SPEED);
        }
        return MissileBallisticsMath.steerDirectionToward(curDir, desiredDir, 12.0F).scale(speed);
    }

    private void detonateAntiShipOnTarget(ServerLevel sl, Entity target, Vec3 impactPos) {
        Entity owner = resolveOwner(sl);
        boolean hit = NavalCombatDamage.hurtWithMissileDirect(sl, this, owner, target, baseDamage, armorIgnore, isHostile());
        if (hit && !isHostile() && owner instanceof ServerPlayer sp && NavalCombatDamage.isNavalCombatTarget(target)) {
            ModAdvancements.grant(sp, ModAdvancements.MISSILE_STRIKE);
        }
        spawnImpactEffects(sl, impactPos, true);
        NavalCombatDamage.triggerBlockExplosion(this, owner, new EntityHitResult(target, impactPos),
                Weapon.ANTI_SHIP_MISSILE, baseDamage);
    }

    private void tickAntiAir(ServerLevel sl) {
        Vec3 start = position(), vel = getDeltaMovement();
        byte stage = entityData.get(DATA_STAGE);
        Entity target = resolveValidLockedTarget(sl, true);

        Vec3 nextVel = vel;
        Vec3 curDir = normalizeOrDefault(vel, AA_FALLBACK_DIR);
        if (stage == STAGE_CLIMB) {
            Vec3 dir = (flightTicks >= 2 && target != null)
                    ? MissileBallisticsMath.steerDirectionToward(curDir, target.getBoundingBox().getCenter().subtract(start),
                            MissileBallisticsMath.MK10_MAX_TURN_DEG_PER_TICK)
                    : curDir;
            nextVel = dir.scale(MissileBallisticsMath.MK10_LAUNCH_SPEED);
        } else if (stage == STAGE_PURSUIT) {
            if (target != null) {
                Vec3 interceptPoint = MissileBallisticsMath.computeInterceptPoint(
                        start, target.getBoundingBox().getCenter(), target.getDeltaMovement(),
                        MissileBallisticsMath.MK10_PURSUIT_SPEED, remainingTicks());
                if (terminalJitterOffset != null) interceptPoint = interceptPoint.add(terminalJitterOffset);
                nextVel = MissileBallisticsMath.steerDirectionToward(
                        curDir, interceptPoint.subtract(start), MissileBallisticsMath.MK10_MAX_TURN_DEG_PER_TICK)
                        .scale(MissileBallisticsMath.MK10_PURSUIT_SPEED);
            } else {
                nextVel = curDir.scale(MissileBallisticsMath.MK10_PURSUIT_SPEED);
            }
        }

        Vec3 next = start.add(nextVel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            terminateOnce(TerminationCause.UNLOADED);
            return;
        }
        setDeltaMovement(nextVel);

        HitResult impact = NavalCombatDamage.traceImpactSegment(this, start, nextVel, this::canAntiAirDamage);
        if (impact.getType() == HitResult.Type.BLOCK) {
            terminateOnce(TerminationCause.TERRAIN_BLOCKED);
            spawnImpactEffects(sl, impact.getLocation(), false);
            return;
        }
        if (impact instanceof EntityHitResult ehr) {
            Entity hitTarget = ehr.getEntity();
            if (hitTarget instanceof NavalMissileEntity enemyMissile) {
                completeMissileIntercept(sl, enemyMissile, ehr.getLocation());
            } else if (terminateOnce(TerminationCause.HIT_TARGET)) {
                detonateAntiAirOnTarget(sl, hitTarget, ehr.getLocation());
            }
            return;
        }
        if (target instanceof NavalMissileEntity enemyMissile && !enemyMissile.isTerminated() && canAntiAirDamage(enemyMissile)) {
            Vec3 enemyPos = enemyMissile.position();
            if (enemyPos.distanceTo(closestPointOnSegment(start, next, enemyPos)) <= proximityRadius
                    && NavalCombatDamage.hasClearBlockLine(sl, this, start, enemyPos)) {
                completeMissileIntercept(sl, enemyMissile, enemyPos);
                return;
            }
        }
        if ((target instanceof LivingEntity || target instanceof NavalAircraftEntity) && canAntiAirDamage(target)
                && NavalCombatDamage.distanceToHitbox(target, next) <= proximityRadius
                && NavalCombatDamage.hasClearBlastLine(sl, this, next, target)) {
            if (terminateOnce(TerminationCause.PROXIMITY_DETONATE)) {
                detonateAntiAirOnTarget(sl, target, next);
            }
            return;
        }

        setPos(next.x, next.y, next.z);
        syncMissileRotation();

        if (stage == STAGE_CLIMB && flightTicks >= MissileBallisticsMath.MK10_ALIGN_TICKS) {
            entityData.set(DATA_STAGE, STAGE_PURSUIT);
            if (terminalJitterOffset == null) {
                double r = MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_AIR, dispersionMultiplier);
                if (r > 1.0E-4) {
                    double yaw = random.nextDouble() * Math.PI * 2.0;
                    double pitch = (random.nextDouble() * 2.0 - 1.0) * (Math.PI * 0.5);
                    double mag = random.nextDouble() * r, c = Math.cos(pitch);
                    terminalJitterOffset = new Vec3(Math.cos(yaw) * c * mag, Math.sin(pitch) * mag, Math.sin(yaw) * c * mag);
                } else {
                    terminalJitterOffset = Vec3.ZERO;
                }
            }
        }
    }

    private void completeMissileIntercept(ServerLevel sl, NavalMissileEntity enemyMissile, Vec3 flashPos) {
        boolean won = enemyMissile.terminateOnce(TerminationCause.INTERCEPTED);
        if (terminateOnce(TerminationCause.INTERCEPTED) && won) {
            spawnInterceptFlash(sl, flashPos);
            if (!isHostile() && resolveOwner(sl) instanceof ServerPlayer sp) {
                PlayerRiggingNetworking.sendHitFeedback(sp, RiggingHitFeedbackPayload.HIT_NORMAL, 0.0F);
                CoreTacticRuntime.onAaBarrageInterceptOrShootdown(sp);
                ModAdvancements.grant(sp, ModAdvancements.AIR_DEFENSE_ACE);
            }
        }
    }

    private void detonateAntiAirOnTarget(ServerLevel sl, Entity target, Vec3 pos) {
        Entity owner = resolveOwner(sl);
        if (target instanceof NavalAircraftEntity aircraft) {
            aircraft.hurtAircraft(this, owner, baseDamage, isHostile());
            spawnInterceptFlash(sl, pos);
            return;
        }
        if (target instanceof AerialTargetDummyEntity aerialDummy) {
            aerialDummy.recordInterceptEvent(owner);
        }
        NavalCombatDamage.hurtWithMissileDirect(sl, this, owner, target, baseDamage, 0.0F, isHostile());
        spawnInterceptFlash(sl, pos);
    }

    private boolean canAntiShipDamage(Entity candidate) {
        if (candidate == this) return false;
        Entity owner = level() instanceof ServerLevel sl ? resolveOwner(sl) : getOwner();
        return NavalCombatDamage.isValidAntiShipMissileImpactTarget(this, candidate, owner, authorizedDummyUuid, isHostile(), weaponsFree);
    }

    private boolean canAntiAirDamage(Entity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate.isSpectator() || candidate == this) return false;
        Entity owner = level() instanceof ServerLevel sl ? resolveOwner(sl) : getOwner();
        Entity observer = owner != null ? owner : this;
        if (isHostile() && candidate instanceof NavalAircraftEntity plane && plane.isHostile()) {
            var ff = NavalCombatDamage.evaluateFriendlyFire(level(), this, owner, plane, true, true);
            return ff != null && ff.allowDamage();
        }
        NavalCombatDamage.AirTargetContext ctx = autoInterceptor
                ? NavalCombatDamage.AirTargetContext.MK10_AUTO_INTERCEPT
                : NavalCombatDamage.AirTargetContext.MK10_MANUAL;
        return NavalCombatDamage.isValidCombatAirTarget(candidate, observer, authorizedDummyUuid, ctx, weaponsFree);
    }

    private @Nullable Entity resolveOwner(ServerLevel sl) {
        Entity owner = getOwner();
        return owner != null ? owner : (ownerUuidCached != null ? sl.getEntity(ownerUuidCached) : null);
    }

    private void spawnImpactEffects(ServerLevel sl, Vec3 pos, boolean hitTarget) {
        sl.sendParticles(hitTarget ? ParticleTypes.EXPLOSION : ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z, hitTarget ? 6 : 8, 0.35, 0.35, 0.35, 0.04);
        sl.playSound(null, pos.x, pos.y, pos.z,
                hitTarget ? ModSounds.SHELL_IMPACT_ARMOR_HEAVY.get() : ModSounds.SHELL_IMPACT_ARMOR.get(),
                isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS,
                hitTarget ? 1.25F : 0.75F, hitTarget ? 0.95F : 1.15F);
    }

    private void spawnInterceptFlash(ServerLevel sl, Vec3 pos) {
        sl.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y, pos.z, 3, 0.25, 0.25, 0.25, 0.02);
        sl.sendParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
        sl.playSound(null, pos.x, pos.y, pos.z, ModSounds.AA_FIRE.get(),
                isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS, 1.05F, 1.05F);
    }

    private void syncMissileRotation() {
        Vec3 vel = getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-7) return;
        double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        setYRot((float) Math.toDegrees(Mth.atan2(-vel.x, vel.z)));
        setXRot((float) Math.toDegrees(-Math.atan2(vel.y, horiz)));
    }
}
