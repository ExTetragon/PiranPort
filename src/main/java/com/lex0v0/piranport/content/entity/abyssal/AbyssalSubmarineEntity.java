package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipDoctrine;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponAnchorKind;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海潜艇骨架：支持 SUB_AMBUSH_DIVE 双深度状态机（3.5 格潜望伏击 -> 射雷破隐后下潜 6.5 格撤离躲深弹 -> 冷却回浮）、型号化鱼雷齐射与对深弹 1.6x 弱点倍率。
public final class AbyssalSubmarineEntity extends AbstractAbyssalShipEntity {
    private static final double HOME_PATROL_RADIUS = 36.0;
    private static final float DEPTH_CHARGE_WEAKNESS_MULT = 1.6F;

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(0, 50);
    private int idleScanCooldown;
    private int revealTicks;
    private int evadeDiveTicksRemaining;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private @Nullable LivingEntity combatTarget;
    private @Nullable Vec3 lastTargetPos;
    private Vec3 targetVelocity = Vec3.ZERO;

    public AbyssalSubmarineEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_SUBMARINE_ID, AbyssalShipSpec.ABYSSAL_SUBMARINE, 18);
    }

    public boolean isSubmergedStealthed() {
        return isInWater() && revealTicks <= 0;
    }

    public int revealTicks() {
        return revealTicks;
    }

    public boolean isEvadingDeep() {
        return evadeDiveTicksRemaining > 0;
    }

    public void triggerFireReveal() {
        int base = (int) UnderwaterStealthPolicy.FIRE_REVEAL_DURATION_TICKS;
        if (activeOminousAffix() == com.lex0v0.piranport.domain.campaign.CampaignOminousAffix.SILENT_WOLFPACK) {
            this.revealTicks = Math.max(10, Math.round(base * 0.70F));
        } else {
            this.revealTicks = base;
        }
    }

    public void triggerPostFireEvadeDive() {
        AbyssalShipDoctrine doc = activeSpec().doctrine();
        if (doc.submergedEvadeTicks() > 0) {
            this.evadeDiveTicksRemaining = doc.submergedEvadeTicks();
            this.strafeRight = !this.strafeRight;
        }
    }

    @Override
    protected void onSquadShaken() {
        weaponRuntime.onSquadShaken(this);
    }

    @Override
    public boolean receiveSquadLogisticsBoost(float cooldownTrimRatio) {
        return weaponRuntime.applyLogisticsCooldownTrim(cooldownTrimRatio);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createShipAttributes(AbyssalShipSpec.ABYSSAL_SUBMARINE, 0.50);
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalSubmarineEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    @Override
    protected boolean isSubmergedNavigation() {
        return true;
    }

    @Override
    protected double submergedTargetDepth() {
        AbyssalShipDoctrine doc = activeSpec().doctrine();
        return evadeDiveTicksRemaining > 0 ? doc.submergedEvadeDepth() : doc.submergedCruiseDepth();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float effective = amount;
        if (source.getDirectEntity() instanceof DepthChargeEntity) {
            effective = amount * DEPTH_CHARGE_WEAKNESS_MULT;
        }
        return super.hurt(source, effective);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isInWater() && tickCount % 6 == 0) {
                level().addParticle(ParticleTypes.BUBBLE, getX(), getY() + 1.2, getZ(), 0.0, 0.06, 0.0);
            }
            if (isChargingSalvo() && tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 0.0, 0.14, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isAlive() || isNoAi() || sl.getDifficulty() == Difficulty.PEACEFUL || isCampaignDisengaging()) {
            weaponRuntime.resetCombatCycles(this);
            if (!isCampaignDisengaging()) clearSurfaceDrive();
            return;
        }
        if (revealTicks > 0) revealTicks--;
        if (evadeDiveTicksRemaining > 0) evadeDiveTicksRemaining--;
        syncSpecIfCatalogChanged();
        weaponRuntime.tickPassiveCooldowns(sl);
        if (evadeDiveTicksRemaining > 0
                && activeOminousAffix() == com.lex0v0.piranport.domain.campaign.CampaignOminousAffix.SILENT_WOLFPACK) {
            weaponRuntime.accelerateTorpedoCooldownFromSilentWolfpack();
        }

        AbyssalShipSpec spec = activeSpec();
        AbyssalFleetSquad squad = activeSquad(sl);
        boolean hasSonar = canDetectSubmergedStealth();
        LivingEntity previous = getTarget();
        boolean keepPrev = previous != null && isValidCombatTarget(sl, previous, spec.sightRange(), false, false, null, true, hasSonar);
        LivingEntity candidate;
        if (keepPrev) {
            candidate = previous;
            idleScanCooldown = 0;
        } else if (idleScanCooldown > 0) {
            idleScanCooldown--;
            candidate = null;
        } else {
            candidate = findBestCombatTarget(sl, spec.sightRange(), false, false, null, true, hasSonar);
            if (candidate == null) {
                idleScanCooldown = 8 + (getId() & 3);
            }
        }
        if (candidate != previous) {
            setTarget(candidate);
        }
        LivingEntity target = getTarget();
        if (target == null || (target != candidate && !isValidCombatTarget(sl, target, spec.sightRange(), false, false, null, true, hasSonar))) {
            combatTarget = null;
            lastTargetPos = null;
            targetVelocity = Vec3.ZERO;
            weaponRuntime.resetCombatCycles(this);
            if (isInWater() && driveCampaignReturnIfFar(spec)) {
                return;
            }
            if (squad != null && squad.state() == AbyssalSquadState.ACTIVE && !getUUID().equals(squad.activeFlagshipUuid()) && isInWater()) {
                AbyssalDoctrineSteering.SteeringResult idle = AbyssalDoctrineSteering.computeIdleSquadDrive(sl, this, squad, spec, true);
                if (Math.abs(idle.vx()) > 1.0E-5 || Math.abs(idle.vz()) > 1.0E-5) {
                    setSurfaceDrive(idle.vx(), idle.vz());
                } else {
                    clearSurfaceDrive();
                }
            } else {
                driveSubmergedPatrol(spec);
            }
            return;
        }
        reportDirectContactToSquad(sl, target);
        if (target != combatTarget) {
            lastTargetPos = null;
            targetVelocity = Vec3.ZERO;
            combatTarget = target;
        }
        updateTargetVelocity(target);

        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        double horizDist = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), yaw, 14.0F));
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), yaw, 14.0F));

        if (!isInWater() || !driveCampaignReturnIfFar(spec)) {
            driveSubmergedEngage(sl, spec, dx, dz, horizDist, squad);
        }
        boolean fired = weaponRuntime.tickTorpedoTube(
                sl, this, target, targetVelocity, spec.weapons().torpedoTube(), true,
                resolveMountPoint(AbyssalWeaponAnchorKind.TORPEDO, tickCount & 1));
        if (fired) {
            triggerFireReveal();
            triggerPostFireEvadeDive();
        }
    }

    private void updateTargetVelocity(LivingEntity target) {
        Vec3 pos = target.position();
        if (lastTargetPos == null || pos.distanceToSqr(lastTargetPos) > 16.0) {
            lastTargetPos = pos;
            targetVelocity = Vec3.ZERO;
            return;
        }
        Vec3 delta = pos.subtract(lastTargetPos);
        lastTargetPos = pos;
        targetVelocity = targetVelocity.scale(0.6).add(delta.scale(0.4));
    }

    private void driveSubmergedPatrol(AbyssalShipSpec spec) {
        if (homeAnchor == null || !isInWater()) {
            clearSurfaceDrive();
            return;
        }
        double dx = homeAnchor.getX() + 0.5 - getX();
        double dz = homeAnchor.getZ() + 0.5 - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 1.5) {
            clearSurfaceDrive();
            return;
        }
        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double radial = dist > HOME_PATROL_RADIUS ? 0.75 : dist < 14.0 ? -0.45 : 0.0;
        double dirX = tx * 0.7 + rx * radial;
        double dirZ = tz * 0.7 + rz * radial;
        double len = Math.hypot(dirX, dirZ);
        if (len < 1.0E-4 || !hasClearSubmergedAhead(dirX / len, dirZ / len, 2.2)) {
            strafeRight = !strafeRight;
            clearSurfaceDrive();
            return;
        }
        setSurfaceDrive((dirX / len) * spec.cruiseSpeed() * 0.55, (dirZ / len) * spec.cruiseSpeed() * 0.55);
    }

    private void driveSubmergedEngage(ServerLevel sl, AbyssalShipSpec spec, double dx, double dz, double dist,
                                      @Nullable AbyssalFleetSquad squad) {
        if (!isInWater() || dist < 0.5) return;
        if (--strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = 70 + random.nextInt(60);
        }
        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double radial;
        double speed = spec.cruiseSpeed();
        if (evadeDiveTicksRemaining > 0) {
            // 射后深潜撤离阶段：横向拉大角度并适度后撤躲避反潜深弹。
            radial = -0.65;
            speed *= 1.12;
        } else {
            double minR = spec.doctrine().minEngageRange();
            double maxR = spec.doctrine().maxEngageRange();
            radial = dist < minR ? -0.75 : dist > maxR ? 0.75 : 0.0;
        }
        double dirX = tx * 0.70 + rx * radial;
        double dirZ = tz * 0.70 + rz * radial;
        double len = Math.hypot(dirX, dirZ);
        if (len < 1.0E-4) {
            clearSurfaceDrive();
            return;
        }
        double formScale = evadeDiveTicksRemaining > 0 ? 0.0 : 0.70;
        AbyssalDoctrineSteering.SteeringResult res = AbyssalDoctrineSteering.blendWithSquad(
                sl, this, squad, dirX / len, dirZ / len, speed, formScale, true);
        if (res.flipStrafe()) {
            strafeRight = !strafeRight;
        }
        if (Math.abs(res.vx()) > 1.0E-5 || Math.abs(res.vz()) > 1.0E-5) {
            setSurfaceDrive(res.vx(), res.vz());
        } else {
            clearSurfaceDrive();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        weaponRuntime.saveAdditional(tag);
        if (evadeDiveTicksRemaining > 0) {
            tag.putInt("EvadeDiveTicks", evadeDiveTicksRemaining);
        }
        if (Double.isFinite(savedSubmergedTargetY)) {
            tag.putDouble("SubmergedTargetY", savedSubmergedTargetY);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        weaponRuntime.loadAdditional(tag);
        evadeDiveTicksRemaining = Math.max(0, tag.getInt("EvadeDiveTicks"));
        if (tag.contains("SubmergedTargetY")) {
            double y = tag.getDouble("SubmergedTargetY");
            if (Double.isFinite(y)) {
                setSavedSubmergedTargetY(y);
            }
        }
    }
}
