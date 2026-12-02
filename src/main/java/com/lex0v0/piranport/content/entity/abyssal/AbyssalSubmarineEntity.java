package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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

// 0.3.3 深海潜艇：默认于水面下 3.5 格潜航巡逻，水下发射敌方声导/直航进水鱼雷，对深水炸弹具备 1.6x 弱点倍率。
public final class AbyssalSubmarineEntity extends AbstractNavalSurfaceEntity implements Enemy {
    private static final double HOME_PATROL_RADIUS = 36.0;
    private static final float DEPTH_CHARGE_WEAKNESS_MULT = 1.6F;

    private ResourceLocation specId = AbyssalShipSpecCatalog.ABYSSAL_SUBMARINE_ID;
    private int torpedoCooldownTicks = 50;
    private int telegraphRemaining;
    private int revealTicks;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private @Nullable Player combatTarget;
    private long syncedCatalogRevision = -1L;
    private @Nullable BlockPos homeAnchor;

    public AbyssalSubmarineEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 18;
        syncAttributesFromSpec(true);
    }

    public ResourceLocation specId() {
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, AbyssalShipSpec.ABYSSAL_SUBMARINE);
    }

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    public boolean isSubmergedStealthed() {
        return isInWater() && revealTicks <= 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        AbyssalShipSpec spec = AbyssalShipSpec.ABYSSAL_SUBMARINE;
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.50)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    public static boolean checkNaturalSpawnRules(EntityType<AbyssalSubmarineEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return AbstractAbyssalGunshipEntity.checkAbyssalSurfaceNaturalSpawn(level, spawnType, pos);
    }

    @Override
    protected boolean isSubmergedNavigation() {
        return true;
    }

    @Override
    protected double submergedTargetDepth() {
        return 3.5;
    }

    @Override
    public boolean canDetectSubmergedStealth() {
        // 深海潜艇具备水下被动听音能力，可反制潜航中的玩家潜艇。
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float effective = amount;
        if (source.getDirectEntity() instanceof DepthChargeEntity) {
            effective = amount * DEPTH_CHARGE_WEAKNESS_MULT;
        }
        return super.hurt(source, effective);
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

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.getFluidState(blockPosition()).is(FluidTags.WATER)
                ? level.noCollision(this) && level.isUnobstructed(this) : super.checkSpawnObstruction(level);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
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
        if (!isAlive() || isNoAi() || level().getDifficulty() == Difficulty.PEACEFUL) {
            telegraphRemaining = 0;
            setChargingSalvo(false);
            clearSurfaceDrive();
            return;
        }
        if (revealTicks > 0) {
            revealTicks--;
        }
        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }

        AbyssalShipSpec spec = activeSpec();
        LivingEntity previous = getTarget();
        boolean keepPrev = previous instanceof Player p && isValidSubTarget(p, spec.sightRange());
        Player candidate = keepPrev ? (Player) previous : findNearestSubTarget(spec.sightRange());
        if (candidate != previous) {
            setTarget(candidate);
        }
        LivingEntity accepted = getTarget();
        if (!(accepted instanceof Player target) || (accepted != candidate && !isValidSubTarget(target, spec.sightRange()))) {
            combatTarget = null;
            telegraphRemaining = 0;
            setChargingSalvo(false);
            driveSubmergedPatrol(spec);
            return;
        }
        combatTarget = target;

        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        double horizDist = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), yaw, 14.0F));
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), yaw, 14.0F));

        driveSubmergedEngage(spec, dx, dz, horizDist);
        tickTorpedoSequence(target, spec, horizDist);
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

    private void driveSubmergedEngage(AbyssalShipSpec spec, double dx, double dz, double dist) {
        if (!isInWater() || dist < 0.5) return;
        if (--strafeFlipCooldown <= 0) {
            strafeRight = !strafeRight;
            strafeFlipCooldown = 70 + random.nextInt(60);
        }
        double rx = dx / dist;
        double rz = dz / dist;
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double radial = dist < spec.minEngageRange() ? -0.75 : dist > spec.maxEngageRange() ? 0.75 : 0.0;
        double dirX = tx * 0.65 + rx * radial;
        double dirZ = tz * 0.65 + rz * radial;
        double len = Math.hypot(dirX, dirZ);
        if (len < 1.0E-4 || !hasClearSubmergedAhead(dirX / len, dirZ / len, 2.2)) {
            strafeRight = !strafeRight;
            clearSurfaceDrive();
            return;
        }
        setSurfaceDrive((dirX / len) * spec.cruiseSpeed(), (dirZ / len) * spec.cruiseSpeed());
    }

    private void tickTorpedoSequence(Player target, AbyssalShipSpec spec, double horizDist) {
        if (torpedoCooldownTicks > 0) {
            torpedoCooldownTicks--;
        }
        if (telegraphRemaining > 0) {
            telegraphRemaining--;
            setChargingSalvo(true);
            if (telegraphRemaining == 0) {
                fireHostileTorpedo(target, spec);
                setChargingSalvo(false);
                torpedoCooldownTicks = Math.max(40, spec.fireIntervalTicks());
            }
            return;
        }
        if (torpedoCooldownTicks <= 0 && horizDist <= spec.maxEngageRange() + 4.0 && isInWater()) {
            if (spec.telegraphTicks() <= 0) {
                fireHostileTorpedo(target, spec);
                torpedoCooldownTicks = Math.max(40, spec.fireIntervalTicks());
            } else {
                telegraphRemaining = spec.telegraphTicks();
                setChargingSalvo(true);
            }
        }
    }

    private void fireHostileTorpedo(Player target, AbyssalShipSpec spec) {
        if (!(level() instanceof ServerLevel sl)) return;
        Vec3 muzzle = position().add(0.0, 0.9, 0.0);
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(muzzle);
        if (toTarget.lengthSqr() < 1.0E-4) return;
        // 深海潜艇使用轻度声导水下鱼雷，命中造成 50% 穿甲与进水，永不破块。
        NavalTorpedoEntity torpedo = NavalTorpedoEntity.createHostile(
                sl, this, muzzle, toTarget.normalize(),
                spec.shellDamage(), spec.shellSpeed(), true, true, target.getUUID());
        if (sl.addFreshEntity(torpedo)) {
            revealTicks = 80;
            sl.sendParticles(ParticleTypes.BUBBLE_POP, muzzle.x, muzzle.y, muzzle.z, 12, 0.4, 0.4, 0.4, 0.08);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.HOSTILE, 0.9F, 0.85F);
        }
    }

    private boolean isValidSubTarget(Player player, double sightRange) {
        if (player == null || !player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        if (distanceToSqr(player) > sightRange * sightRange) return false;
        // 潜艇只锁定在水中或贴水面的目标，避免对陆地内陆玩家无效盲射。
        boolean inOrOnWater = player.isInWater() || NavalCombatDamage.isWaterAt(level(), player.position().add(0.0, -0.45, 0.0));
        return inOrOnWater && isLoadedSegment(getEyePosition(), player.getEyePosition());
    }

    private @Nullable Player findNearestSubTarget(double sightRange) {
        AABB box = getBoundingBox().inflate(sightRange);
        Player best = null;
        double bestDistSqr = sightRange * sightRange;
        for (Player cand : level().getEntitiesOfClass(Player.class, box, p -> isValidSubTarget(p, sightRange))) {
            double d = distanceToSqr(cand);
            if (cand instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double maxDetect = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, true);
                if (d > maxDetect * maxDetect) continue;
            }
            if (d < bestDistSqr) {
                bestDistSqr = d;
                best = cand;
            }
        }
        return best;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        tag.putInt("TorpedoCooldown", torpedoCooldownTicks);
        if (homeAnchor != null) {
            tag.putInt("HomeX", homeAnchor.getX());
            tag.putInt("HomeY", homeAnchor.getY());
            tag.putInt("HomeZ", homeAnchor.getZ());
        }
        if (Double.isFinite(savedSubmergedTargetY)) {
            tag.putDouble("SavedSubY", savedSubmergedTargetY);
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
        if (tag.contains("TorpedoCooldown")) torpedoCooldownTicks = Math.max(0, tag.getInt("TorpedoCooldown"));
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
        if (tag.contains("SavedSubY")) {
            savedSubmergedTargetY = tag.getDouble("SavedSubY");
        }
    }
}
