package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 0.3.3 深海正规航母：420 HP / 18 护甲 / 4 韧性，同时最多放飞 2 组任务机（袭击机 + 护航机并发），兼备 18 格内自卫副炮与据点锚点巡逻。
public final class AbyssalCarrierEntity extends AbstractNavalSurfaceEntity implements Enemy, AbyssalCarrierHost {
    private static final int MAX_CONCURRENT_WAVES = 2;
    private static final int SCAN_INTERVAL_TICKS = 25;
    private static final int CLOSE_DEFENSE_COOLDOWN_TICKS = 36;
    private static final double CLOSE_DEFENSE_RANGE = 18.0;
    private static final int RE_STEALTH_DROP_GRACE_TICKS = 80;

    private ResourceLocation specId = AbyssalShipSpecCatalog.ABYSSAL_CARRIER_ID;
    private int scanCooldownTicks;
    private int waveCooldownTicks = 40;
    private int launchTelegraphTicks;
    private int closeDefenseCooldownTicks = 20;
    private int closeDefenseTelegraphTicks;
    private boolean nextWaveEscort;
    private final List<UUID> activeMissionAircraftUuids = new ArrayList<>(MAX_CONCURRENT_WAVES);
    private @Nullable Player combatTarget;
    private int stealthDropGraceTicks;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private long syncedCatalogRevision = -1L;
    private @Nullable BlockPos homeAnchor;

    public AbyssalCarrierEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 45;
        syncAttributesFromSpec(true);
    }

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    public ResourceLocation specId() {
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, AbyssalShipSpec.ABYSSAL_CARRIER);
    }

    public int activeMissionAircraftCount() {
        return activeMissionAircraftUuids.size();
    }

    private int maxConcurrentWaves() {
        return Math.clamp(activeSpec().volleySize(), 1, MAX_CONCURRENT_WAVES);
    }

    private void syncAttributesFromSpec(boolean healToFull) {
        this.syncedCatalogRevision = AbyssalShipSpecCatalog.revision();
        AbyssalShipSpec spec = activeSpec();
        setAttrBase(Attributes.MAX_HEALTH, spec.maxHealth());
        setAttrBase(Attributes.ARMOR, spec.armor());
        setAttrBase(Attributes.ARMOR_TOUGHNESS, spec.armorToughness());
        setAttrBase(Attributes.FOLLOW_RANGE, spec.sightRange());
        setAttrBase(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
        if (healToFull) {
            setHealth(getMaxHealth());
        } else if (getHealth() > getMaxHealth()) {
            setHealth(getMaxHealth());
        }
    }

    private void setAttrBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double value) {
        AttributeInstance inst = getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(value);
        }
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                  MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        syncAttributesFromSpec(true);
        return data;
    }

    public static AttributeSupplier.Builder createAttributes() {
        AbyssalShipSpec spec = AbyssalShipSpec.ABYSSAL_CARRIER;
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.90)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalCarrierEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION) {
            if (!Config.ENABLE_ABYSSAL_NATURAL_SPAWN.get()) return false;
            if (AbyssalSpawnGuard.isForbiddenNearSafeStructure(level, pos)) return false;
            return AbyssalCruiserEntity.isOpenDeepWater(level, pos);
        }
        return true;
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.getFluidState(blockPosition()).is(FluidTags.WATER)
                ? level.noCollision(this) && level.isUnobstructed(this) : super.checkSpawnObstruction(level);
    }

    @Override
    protected double draftDepth() {
        return 0.02;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override
    public void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause) {
        if (activeMissionAircraftUuids.remove(aircraftUuid)) {
            waveCooldownTicks = Math.max(waveCooldownTicks, activeSpec().fireIntervalTicks() / 2);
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
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 2.1, getZ(), 0.0, 0.05, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (isNoAi() || !isAlive() || sl.getDifficulty() == Difficulty.PEACEFUL) {
            combatTarget = null;
            clearAllMissionAircraft();
            return;
        }

        // 巡检双波次在空任务机是否已失联/销毁。
        Iterator<UUID> it = activeMissionAircraftUuids.iterator();
        while (it.hasNext()) {
            Entity ent = sl.getEntity(it.next());
            if (!(ent instanceof NavalAircraftEntity plane) || plane.isTerminated()) {
                it.remove();
                waveCooldownTicks = Math.max(waveCooldownTicks, activeSpec().fireIntervalTicks() / 2);
            }
        }

        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }
        AbyssalShipSpec spec = activeSpec();
        validateOrRescanTarget(sl, spec);
        if (combatTarget == null) {
            clearAllMissionAircraft();
            if (homeAnchor != null && isSurfaceFloating()) {
                double dx = homeAnchor.getX() + 0.5 - getX();
                double dz = homeAnchor.getZ() + 0.5 - getZ();
                double dist = Math.hypot(dx, dz);
                if (dist > 64.0) {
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
        setYRot(Mth.approachDegrees(getYRot(), desiredYaw, 5.0F));
        this.yBodyRot = getYRot();
        this.yHeadRot = getYRot();

        steerCarrierPosition(spec, toTarget, horizDist);

        if (closeDefenseCooldownTicks > 0) closeDefenseCooldownTicks--;
        if (horizDist < CLOSE_DEFENSE_RANGE) {
            launchTelegraphTicks = 0;
            if (closeDefenseTelegraphTicks > 0) {
                closeDefenseTelegraphTicks--;
                setChargingSalvo(true);
                if (closeDefenseTelegraphTicks == 0) {
                    fireCloseDefenseGun(sl, spec);
                    closeDefenseCooldownTicks = CLOSE_DEFENSE_COOLDOWN_TICKS;
                    setChargingSalvo(false);
                }
            } else if (closeDefenseCooldownTicks <= 0 && spec.shellSpeed() > 0.0F) {
                if (spec.telegraphTicks() <= 0) {
                    fireCloseDefenseGun(sl, spec);
                    closeDefenseCooldownTicks = CLOSE_DEFENSE_COOLDOWN_TICKS;
                    setChargingSalvo(false);
                } else {
                    closeDefenseTelegraphTicks = spec.telegraphTicks();
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.75F, 1.3F);
                }
            }
            return;
        }
        closeDefenseTelegraphTicks = 0;

        // 正规航母可同时维持 2 组在空任务机（每放飞 1 组后间隔短冷却即可再放飞第 2 组）。
        if (activeMissionAircraftUuids.size() < maxConcurrentWaves()) {
            if (waveCooldownTicks > 0) {
                waveCooldownTicks--;
                setChargingSalvo(false);
            } else if (launchTelegraphTicks > 0) {
                launchTelegraphTicks--;
                setChargingSalvo(true);
                if (tickCount % 3 == 0) {
                    sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 2.2, getZ(), 5, 0.5, 0.18, 0.5, 0.02);
                }
                if (launchTelegraphTicks == 0) {
                    launchMissionWave(sl);
                    waveCooldownTicks = activeMissionAircraftUuids.size() < maxConcurrentWaves() ? 45 : spec.fireIntervalTicks();
                    setChargingSalvo(false);
                }
            } else if (horizDist <= spec.sightRange()) {
                if (spec.telegraphTicks() <= 0) {
                    launchMissionWave(sl);
                    waveCooldownTicks = activeMissionAircraftUuids.size() < maxConcurrentWaves() ? 45 : spec.fireIntervalTicks();
                    setChargingSalvo(false);
                } else {
                    launchTelegraphTicks = spec.telegraphTicks();
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 0.9F, 0.75F);
                }
            }
        } else {
            setChargingSalvo(false);
        }
    }

    private void validateOrRescanTarget(ServerLevel sl, AbyssalShipSpec spec) {
        if (combatTarget != null) {
            boolean valid = combatTarget.isAlive()
                    && !combatTarget.isCreative()
                    && !combatTarget.isSpectator()
                    && combatTarget.level().dimension() == sl.dimension()
                    && distanceTo(combatTarget) <= spec.sightRange() + 14.0;
            if (valid && combatTarget instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double maxStealth = UnderwaterStealthPolicy.effectiveDetectionRange(spec.sightRange(), true, false);
                if (distanceTo(sp) > maxStealth) {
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

        AABB box = getBoundingBox().inflate(spec.sightRange());
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player cand : sl.getEntitiesOfClass(Player.class, box)) {
            if (!cand.isAlive() || cand.isCreative() || cand.isSpectator()) continue;
            double d = distanceTo(cand);
            if (d > spec.sightRange()) continue;
            if (cand instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double stealthRange = UnderwaterStealthPolicy.effectiveDetectionRange(spec.sightRange(), true, false);
                if (d > stealthRange) continue;
            }
            if (d < bestDist) {
                bestDist = d;
                best = cand;
            }
        }
        combatTarget = best;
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
        if (horizDist < CLOSE_DEFENSE_RANGE) {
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

    private void launchMissionWave(ServerLevel sl) {
        if (combatTarget == null || activeMissionAircraftUuids.size() >= maxConcurrentWaves()) return;
        boolean escort = nextWaveEscort;
        nextWaveEscort = !nextWaveEscort;
        NavalAircraftEntity plane = NavalAircraftEntity.createAbyssalMissionAircraft(sl, this, escort, combatTarget);
        if (sl.addFreshEntity(plane)) {
            activeMissionAircraftUuids.add(plane.getUUID());
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 2.3, getZ(), 10, 0.55, 0.2, 0.55, 0.02);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 0.95F, 1.1F);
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
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.75F, 1.55F);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        tag.putInt("WaveCooldown", waveCooldownTicks);
        tag.putBoolean("NextWaveEscort", nextWaveEscort);
        if (homeAnchor != null) {
            tag.putInt("HomeX", homeAnchor.getX());
            tag.putInt("HomeY", homeAnchor.getY());
            tag.putInt("HomeZ", homeAnchor.getZ());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SpecId")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("SpecId"));
            if (parsed != null) specId = parsed;
        }
        syncAttributesFromSpec(false);
        if (tag.contains("WaveCooldown")) waveCooldownTicks = Math.max(0, tag.getInt("WaveCooldown"));
        if (tag.contains("NextWaveEscort")) nextWaveEscort = tag.getBoolean("NextWaveEscort");
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
    }
}
