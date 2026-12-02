package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.util.ModLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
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

// 原型深海重巡（标准主动敌对海战实体，实现 Enemy）：重甲慢速水面迂回，带 12 tick 发射前兆后发射双发红光永不破块敌弹。
public final class AbyssalCruiserEntity extends AbstractNavalSurfaceEntity implements Enemy {
    private static final double MIN_NATURAL_WATER_DEPTH = 6.0;
    private static final double LEAD_FACTOR = 0.45;
    private static final int RE_STEALTH_DROP_GRACE_TICKS = 80;

    private ResourceLocation specId = AbyssalShipSpecCatalog.ABYSSAL_CRUISER_ID;
    private int fireCooldownTicks = 30;
    private int telegraphRemaining;
    private int volleyShotsRemaining;
    private int volleyStaggerTimer;
    private @Nullable Vec3 lockedAimPoint;
    private boolean strafeRight = true;
    private int strafeFlipCooldown;
    private @Nullable Player combatTarget;
    private int stealthDropGraceTicks;
    private @Nullable Vec3 lastTargetPos;
    private Vec3 targetVelocity = Vec3.ZERO;
    private long syncedCatalogRevision = -1L;
    private @Nullable BlockPos homeAnchor;

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    public AbyssalCruiserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 25;
        syncAttributesFromSpec(true);
    }

    public ResourceLocation specId() {
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, AbyssalShipSpec.ABYSSAL_CRUISER);
    }

    public void applySpec(ResourceLocation nextSpecId, boolean healToFull) {
        this.specId = nextSpecId == null ? AbyssalShipSpecCatalog.ABYSSAL_CRUISER_ID : nextSpecId;
        syncAttributesFromSpec(healToFull);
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
        AbyssalShipSpec spec = AbyssalShipSpec.ABYSSAL_CRUISER;
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    // 自然生成门禁：受 Config.ENABLE_ABYSSAL_NATURAL_SPAWN 控制（默认 false），开启后仅在深海开阔深水生成。
    public static boolean checkNaturalSpawnRules(EntityType<AbyssalCruiserEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION) {
            if (!Config.ENABLE_ABYSSAL_NATURAL_SPAWN.get()) return false;
            if (AbyssalSpawnGuard.isForbiddenNearSafeStructure(level, pos)) return false;
            return isOpenDeepWater(level, pos);
        }
        return true;
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        // 自然生成规则要求水面落位；Mob 的默认落位门禁拒绝任何液体。
        return level.getFluidState(blockPosition()).is(FluidTags.WATER)
                ? level.noCollision(this) && level.isUnobstructed(this) : super.checkSpawnObstruction(level);
    }

    public static boolean isOpenDeepWater(ServerLevelAccessor level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-2, -5, -2), pos.offset(2, 1, 2)) || !level.canSeeSky(pos.above())) {
            return false;
        }
        // 要求下方至少 6 格连续水深。
        for (int dy = 0; dy < (int) MIN_NATURAL_WATER_DEPTH; dy++) {
            if (!level.getFluidState(pos.below(dy)).is(FluidTags.WATER)) return false;
        }
        // 5×5 必须是露出的水面，不接受同样开阔的水下层或上方冰盖。
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos check = pos.offset(dx, 0, dz);
                BlockPos above = check.above();
                if (!level.getFluidState(check).is(FluidTags.WATER)
                        || !level.getFluidState(above).isEmpty()
                        || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    protected double draftDepth() {
        // 深海人形与舰娘同样鞋底轻踏海面滑行，不浸入半截小腿。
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
            if (isChargingSalvo() && tickCount % 2 == 0) {
                Vec3 left = computeMuzzlePosition(false);
                Vec3 right = computeMuzzlePosition(true);
                level().addParticle(ParticleTypes.FLAME, left.x, left.y, left.z, 0.0, 0.04, 0.0);
                level().addParticle(ParticleTypes.FLAME, right.x, right.y, right.z, 0.0, 0.04, 0.0);
            }
            return;
        }
        if (!isAlive() || isNoAi()) {
            resetCombatCycle();
            clearSurfaceDrive();
            return;
        }

        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }
        AbyssalShipSpec spec = activeSpec();
        LivingEntity previous = getTarget();
        boolean keepPrevious = previous instanceof Player current && isValidTarget(current, spec.sightRange());
        if (keepPrevious && !canDetectSubmergedStealth()
                && previous instanceof net.minecraft.server.level.ServerPlayer sp
                && RiggingTransformRules.isSubmarineStealthed(sp)) {
            double maxStealthDetect = UnderwaterStealthPolicy.effectiveDetectionRange(spec.sightRange(), true, false);
            if (distanceToSqr(sp) > maxStealthDetect * maxStealthDetect) {
                // 破隐 4s 结束后若潜艇仍水下隐匿在 0.3x 发现距外，给予 4s（80t）脱锁宽限让重巡打完当前蓄力后脱战丢锁。
                stealthDropGraceTicks++;
                if (stealthDropGraceTicks >= RE_STEALTH_DROP_GRACE_TICKS) {
                    keepPrevious = false;
                    stealthDropGraceTicks = 0;
                }
            } else {
                stealthDropGraceTicks = 0;
            }
        } else {
            stealthDropGraceTicks = 0;
        }
        Player candidate = keepPrevious ? (Player) previous : findNearestTarget(spec.sightRange());
        if (candidate != previous) {
            setTarget(candidate);
        }
        LivingEntity accepted = getTarget();
        if (!(accepted instanceof Player target) || (accepted != candidate && !isValidTarget(target, spec.sightRange()))) {
            resetCombatCycle();
            if (homeAnchor != null && isSurfaceFloating()) {
                double dx = homeAnchor.getX() + 0.5 - getX();
                double dz = homeAnchor.getZ() + 0.5 - getZ();
                double dist = Math.hypot(dx, dz);
                if (dist > 44.0) {
                    setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.65, (dz / dist) * spec.cruiseSpeed() * 0.65);
                } else {
                    clearSurfaceDrive();
                }
            } else {
                clearSurfaceDrive();
            }
            return;
        }
        if (target != combatTarget) {
            resetCombatCycle();
            combatTarget = target;
        }

        updateTargetVelocity(target);
        updateTurretFacing(target);
        if (isSurfaceFloating()) {
            driveBroadsideManeuver(target, spec);
        }
        tickFireSequence(target, spec);
    }

    private @Nullable Player findNearestTarget(double sightRange) {
        AABB box = getBoundingBox().inflate(sightRange);
        Player nearest = null;
        double bestDistSqr = sightRange * sightRange;
        boolean hasSonar = canDetectSubmergedStealth();
        for (Player cand : level().getEntitiesOfClass(Player.class, box, p -> isValidTarget(p, sightRange))) {
            double d = distanceToSqr(cand);
            // 初次索敌候选筛选阶段直接应用潜艇水下隐匿缩距，避免隐匿潜艇替身后可见玩家挡住重巡索敌。
            if (cand instanceof net.minecraft.server.level.ServerPlayer sp
                    && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double maxStealthDetect = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, hasSonar);
                if (d > maxStealthDetect * maxStealthDetect) {
                    continue;
                }
            }
            if (d < bestDistSqr) {
                bestDistSqr = d;
                nearest = cand;
            }
        }
        return nearest;
    }

    private boolean isValidTarget(Player player, double sightRange) {
        if (player == null || !player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        if (distanceToSqr(player) > sightRange * sightRange) return false;
        return isLoadedSegment(getEyePosition(), player.getEyePosition()) && hasLineOfSight(player);
    }

    private void updateTargetVelocity(Player target) {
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

    private void updateTurretFacing(Player target) {
        Vec3 aim = lockedAimPoint != null ? lockedAimPoint : target.getBoundingBox().getCenter();
        double dx = aim.x - getX();
        double dy = aim.y - getEyeY();
        double dz = aim.z - getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(0.1, horiz)));
        setTurretYawDeg(Mth.approachDegrees(turretYawDeg(), targetYaw, 14.0F));
        // 人形头部平滑注视目标，增强远距辨识与压迫感。
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), targetYaw, 18.0F));
        setXRot(Mth.clamp(Mth.approachDegrees(getXRot(), targetPitch, 12.0F), -35.0F, 35.0F));
    }

    private void driveBroadsideManeuver(Player target, AbyssalShipSpec spec) {
        if (strafeFlipCooldown > 0) strafeFlipCooldown--;
        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.5) return;
        double rx = dx / dist;
        double rz = dz / dist;
        // 切向侧舷机动，同时维持 18–34 格理想炮战距离。
        double tx = strafeRight ? -rz : rz;
        double tz = strafeRight ? rx : -rx;
        double radialWeight = dist > spec.maxEngageRange() ? 0.85 : dist < spec.minEngageRange() ? -0.75 : 0.0;
        double dirX = tx * 0.8 + rx * radialWeight;
        double dirZ = tz * 0.8 + rz * radialWeight;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return;
        double nx = dirX / len;
        double nz = dirZ / len;
        if (!hasClearSurfaceAhead(nx, nz, 2.2)) {
            if (strafeFlipCooldown <= 0) {
                strafeRight = !strafeRight;
                strafeFlipCooldown = 30;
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

    private void tickFireSequence(Player target, AbyssalShipSpec spec) {
        if (fireCooldownTicks > 0) fireCooldownTicks--;

        if (telegraphRemaining > 0) {
            telegraphRemaining--;
            if (level() instanceof ServerLevel sl && telegraphRemaining % 3 == 0) {
                Vec3 left = computeMuzzlePosition(false);
                Vec3 right = computeMuzzlePosition(true);
                sl.sendParticles(ParticleTypes.FLAME, left.x, left.y, left.z, 3, 0.12, 0.12, 0.12, 0.03);
                sl.sendParticles(ParticleTypes.FLAME, right.x, right.y, right.z, 3, 0.12, 0.12, 0.12, 0.03);
            }
            if (telegraphRemaining > 0) return;
            setChargingSalvo(false);
            volleyShotsRemaining = spec.volleySize();
            volleyStaggerTimer = 0;
        }

        if (volleyShotsRemaining > 0) {
            if (volleyStaggerTimer > 0 && --volleyStaggerTimer > 0) return;
            fireHostileShell(spec, (volleyShotsRemaining & 1) == 1);
            volleyShotsRemaining--;
            volleyStaggerTimer = spec.volleyStaggerTicks();
            if (volleyShotsRemaining == 0) lockedAimPoint = null;
            return;
        }

        if (fireCooldownTicks > 0) return;
        if (spec.volleySize() <= 0 || spec.shellSpeed() <= 0.0F) return;

        // 进入发射前兆（telegraph_ticks == 0 时代表无前兆即时发射）：此刻锁死本轮瞄点，不再追踪玩家后续变速规避。
        Vec3 muzzle = computeMuzzlePosition();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double approxTicks = Math.clamp(muzzle.distanceTo(targetCenter) / Math.max(0.5, spec.shellSpeed()), 2.0, 45.0);
        lockedAimPoint = targetCenter.add(targetVelocity.scale(approxTicks * LEAD_FACTOR));
        fireCooldownTicks = spec.fireIntervalTicks();
        if (spec.telegraphTicks() <= 0) {
            setChargingSalvo(false);
            volleyShotsRemaining = spec.volleySize();
            volleyStaggerTimer = 0;
            fireHostileShell(spec, (volleyShotsRemaining & 1) == 1);
            volleyShotsRemaining--;
            volleyStaggerTimer = spec.volleyStaggerTicks();
            if (volleyShotsRemaining == 0) lockedAimPoint = null;
        } else {
            telegraphRemaining = spec.telegraphTicks();
            setChargingSalvo(true);
            level().playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.1F, 0.6F);
        }
    }

    private void fireHostileShell(AbyssalShipSpec spec, boolean rightSide) {
        if (!(level() instanceof ServerLevel sl) || lockedAimPoint == null) return;
        Vec3 muzzle = computeMuzzlePosition(rightSide);
        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcStatic(
                muzzle, lockedAimPoint, spec.shellSpeed(), spec.shellGravity());
        Vec3 launchDir = solved.solvable() ? solved.launchDirection() : lockedAimPoint.subtract(muzzle).normalize();
        Vec3 dispersed = BallisticFcsSolver.applyAngularDispersion(launchDir, 1.6F, java.util.concurrent.ThreadLocalRandom.current());
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, this, muzzle, dispersed,
                spec.shellSpeed(), spec.shellGravity(), spec.shellDamage(), spec.shellSplashRadius());
        if (sl.addFreshEntity(shell)) {
            sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 8, 0.2, 0.2, 0.2, 0.06);
            sl.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, 0.2, 0.2, 0.2, 0.03);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.15F, 0.8F);
            ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", "cruiser_fire", "id", getId());
        }
    }

    public Vec3 computeMuzzlePosition() {
        float rad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(getX() - Mth.sin(rad) * 0.65, getY() + 1.38, getZ() + Mth.cos(rad) * 0.65);
    }

    // 深海人形左右对称背挂舰装炮口：按身体朝向左右展开 ±0.68 格，按炮塔朝向前伸 0.62 格。
    public Vec3 computeMuzzlePosition(boolean rightSide) {
        float bodyRad = yBodyRot * Mth.DEG_TO_RAD;
        float sideSign = rightSide ? 1.0F : -1.0F;
        double sideX = -Mth.cos(bodyRad) * 0.68 * sideSign;
        double sideZ = -Mth.sin(bodyRad) * 0.68 * sideSign;
        float turretRad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(
                getX() + sideX - Mth.sin(turretRad) * 0.62,
                getY() + 1.38,
                getZ() + sideZ + Mth.cos(turretRad) * 0.62);
    }

    private void resetCombatCycle() {
        telegraphRemaining = 0;
        volleyShotsRemaining = 0;
        volleyStaggerTimer = 0;
        lockedAimPoint = null;
        combatTarget = null;
        stealthDropGraceTicks = 0;
        lastTargetPos = null;
        targetVelocity = Vec3.ZERO;
        setChargingSalvo(false);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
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
        fireCooldownTicks = Math.max(0, tag.getInt("FireCooldown"));
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
        resetCombatCycle();
    }
}
