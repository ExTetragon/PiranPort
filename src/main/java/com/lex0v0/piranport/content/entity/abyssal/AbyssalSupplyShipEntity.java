package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.util.ModLog;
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
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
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

// 0.3.1 深海补给舰（补给酱）：高价值低甲目标，平时绕据点慢游，仅受击或玩家抵近 18 格内触发 <= 48 格半径切向绕圈规避；击沉必掉舰R「战利品」。
public final class AbyssalSupplyShipEntity extends AbstractNavalSurfaceEntity implements Enemy {
    public static final double EVASION_TRIGGER_RANGE = 18.0;
    public static final double HOME_ANCHOR_MAX_RADIUS = 48.0;
    private static final double IDLE_MIN_RADIUS = 16.0;
    private static final double IDLE_MAX_RADIUS = 28.0;
    private static final double SELF_DEFENSE_RANGE = 24.0;
    private static final int HURT_EVADE_TICKS = 200;

    private ResourceLocation specId = AbyssalShipSpecCatalog.ABYSSAL_SUPPLY_SHIP_ID;
    private @Nullable BlockPos homeAnchor;
    private int evadeTicksRemaining;
    private int fireCooldownTicks = 60;
    private int telegraphRemaining;
    private @Nullable Vec3 lockedAimPoint;
    private boolean orbitClockwise = true;
    private int flipCooldown;
    private long syncedCatalogRevision = -1L;

    public AbyssalSupplyShipEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 15;
        syncAttributesFromSpec(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        AbyssalShipSpec spec = AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP;
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.25)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalSupplyShipEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return AbstractAbyssalGunshipEntity.checkAbyssalSurfaceNaturalSpawn(level, spawnType, pos);
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, AbyssalShipSpec.ABYSSAL_SUPPLY_SHIP);
    }

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    public boolean isEvading() {
        return evadeTicksRemaining > 0;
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
        if (homeAnchor == null) {
            homeAnchor = blockPosition().immutable();
        }
        syncAttributesFromSpec(true);
        return data;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && amount > 0.0F) {
            evadeTicksRemaining = HURT_EVADE_TICKS;
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1.6, getZ(), 6, 0.35, 0.25, 0.35, 0.08);
            }
        }
        return hurt;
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
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
                level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.06, getZ(), 0.0, 0.06, 0.0);
            }
            return;
        }
        if (!isAlive() || isNoAi()) {
            clearSurfaceDrive();
            setChargingSalvo(false);
            telegraphRemaining = 0;
            lockedAimPoint = null;
            return;
        }
        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }
        if (homeAnchor == null) {
            homeAnchor = blockPosition().immutable();
        }
        if (flipCooldown > 0) flipCooldown--;
        if (evadeTicksRemaining > 0) evadeTicksRemaining--;

        AbyssalShipSpec spec = activeSpec();
        Player threat = findNearestThreat(spec.sightRange());
        if (threat != null && distanceToSqr(threat) <= EVASION_TRIGGER_RANGE * EVASION_TRIGGER_RANGE) {
            evadeTicksRemaining = Math.max(evadeTicksRemaining, 60);
        }

        if (isSurfaceFloating()) {
            if (evadeTicksRemaining > 0 && threat != null) {
                driveTangentialEvasion(threat, spec);
            } else {
                driveIdleOrbit(spec);
            }
        }

        if (threat != null && distanceToSqr(threat) <= SELF_DEFENSE_RANGE * SELF_DEFENSE_RANGE) {
            tickSelfDefense(threat, spec);
        } else {
            telegraphRemaining = 0;
            lockedAimPoint = null;
            setChargingSalvo(false);
        }
    }

    private @Nullable Player findNearestThreat(double sightRange) {
        AABB box = getBoundingBox().inflate(sightRange);
        Player nearest = null;
        double best = sightRange * sightRange;
        for (Player p : level().getEntitiesOfClass(Player.class, box,
                cand -> cand.isAlive() && !cand.isCreative() && !cand.isSpectator())) {
            double d = distanceToSqr(p);
            if (p instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double stealthMax = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, false);
                if (d > stealthMax * stealthMax) continue;
            }
            if (d < best && isLoadedSegment(getEyePosition(), p.getEyePosition()) && hasLineOfSight(p)) {
                best = d;
                nearest = p;
            }
        }
        return nearest;
    }

    // 受击或近身规避：围绕据点锚点（半径 <= 48 格）切向绕圈同时轻度拉远玩家，防止直线狂奔出视距。
    private void driveTangentialEvasion(Player threat, AbyssalShipSpec spec) {
        BlockPos anchor = homeAnchor != null ? homeAnchor : blockPosition();
        double ax = getX() - (anchor.getX() + 0.5);
        double az = getZ() - (anchor.getZ() + 0.5);
        double anchorDist = Math.sqrt(ax * ax + az * az);

        double awayX = getX() - threat.getX();
        double awayZ = getZ() - threat.getZ();
        double threatDist = Math.max(0.5, Math.sqrt(awayX * awayX + awayZ * awayZ));
        double nxAway = awayX / threatDist;
        double nzAway = awayZ / threatDist;

        double dirX;
        double dirZ;
        if (anchorDist > 1.0) {
            double ux = ax / anchorDist;
            double uz = az / anchorDist;
            // 沿据点圆周切向绕行。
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
        if (!hasClearSurfaceAhead(nx, nz, 2.4)) {
            if (flipCooldown <= 0) {
                orbitClockwise = !orbitClockwise;
                flipCooldown = 25;
            }
            if (hasClearSurfaceAhead(-nx, -nz, 2.2)) {
                setSurfaceDrive(-nx * spec.cruiseSpeed(), -nz * spec.cruiseSpeed());
            } else {
                clearSurfaceDrive();
            }
            return;
        }
        setSurfaceDrive(nx * spec.cruiseSpeed(), nz * spec.cruiseSpeed());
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

    private void tickSelfDefense(Player target, AbyssalShipSpec spec) {
        Vec3 aim = lockedAimPoint != null ? lockedAimPoint : target.getBoundingBox().getCenter();
        double dx = aim.x - getX();
        double dz = aim.z - getZ();
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), targetYaw, 10.0F));
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), targetYaw, 14.0F));

        if (fireCooldownTicks > 0) fireCooldownTicks--;
        if (telegraphRemaining > 0) {
            telegraphRemaining--;
            if (telegraphRemaining > 0) return;
            setChargingSalvo(false);
            fireWeakSelfDefenseShot(spec);
            lockedAimPoint = null;
            return;
        }
        if (fireCooldownTicks > 0 || spec.volleySize() <= 0 || spec.shellSpeed() <= 0.0F) return;
        lockedAimPoint = target.getBoundingBox().getCenter();
        fireCooldownTicks = spec.fireIntervalTicks();
        telegraphRemaining = Math.max(1, spec.telegraphTicks());
        setChargingSalvo(true);
    }

    private void fireWeakSelfDefenseShot(AbyssalShipSpec spec) {
        if (!(level() instanceof ServerLevel sl) || lockedAimPoint == null) return;
        Vec3 muzzle = new Vec3(getX(), getY() + 1.32, getZ());
        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcStatic(
                muzzle, lockedAimPoint, spec.shellSpeed(), spec.shellGravity());
        Vec3 launchDir = solved.solvable() ? solved.launchDirection() : lockedAimPoint.subtract(muzzle).normalize();
        Vec3 dispersed = BallisticFcsSolver.applyAngularDispersion(launchDir, 3.2F, java.util.concurrent.ThreadLocalRandom.current());
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, this, muzzle, dispersed,
                spec.shellSpeed(), spec.shellGravity(), spec.shellDamage(), spec.shellSplashRadius());
        if (sl.addFreshEntity(shell)) {
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.7F, 1.2F);
            ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", "supply_ship_self_defense", "id", getId());
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        tag.putInt("EvadeTicks", evadeTicksRemaining);
        tag.putInt("FireCooldown", fireCooldownTicks);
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
        evadeTicksRemaining = Math.max(0, tag.getInt("EvadeTicks"));
        fireCooldownTicks = Math.max(0, tag.getInt("FireCooldown"));
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
        telegraphRemaining = 0;
        lockedAimPoint = null;
        setChargingSalvo(false);
    }
}
