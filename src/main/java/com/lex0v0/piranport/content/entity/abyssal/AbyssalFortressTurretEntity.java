package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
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
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 0.3.3 深海基地高平两用固定炮台：220 HP / 18 护甲 / 4 韧性，完全固定不可移动且摧毁不重生；优先防空拦截 48 格内玩家舰载机，否则炮击水面玩家（永不破块）。
public final class AbyssalFortressTurretEntity extends AbstractNavalSurfaceEntity implements Enemy {
    private static final int AA_COOLDOWN_TICKS = 24;
    private static final float AA_BURST_DAMAGE = 9.0F;

    private ResourceLocation specId = AbyssalShipSpecCatalog.ABYSSAL_FORTRESS_TURRET_ID;
    private int aaCooldownTicks = 15;
    private int surfaceCooldownTicks = 30;
    private int telegraphRemaining;
    private int volleyRemaining;
    private int volleyStaggerTimer;
    private @Nullable Vec3 lockedAimPoint;
    private long syncedCatalogRevision = -1L;

    public AbyssalFortressTurretEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 25;
        syncAttributesFromSpec(true);
    }

    public ResourceLocation specId() {
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, AbyssalShipSpec.ABYSSAL_FORTRESS_TURRET);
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

    private void syncAttributesFromSpec(boolean healToFull) {
        this.syncedCatalogRevision = AbyssalShipSpecCatalog.revision();
        AbyssalShipSpec spec = activeSpec();
        setAttrBase(Attributes.MAX_HEALTH, spec.maxHealth());
        setAttrBase(Attributes.ARMOR, spec.armor());
        setAttrBase(Attributes.ARMOR_TOUGHNESS, spec.armorToughness());
        setAttrBase(Attributes.FOLLOW_RANGE, spec.sightRange());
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
        // 固定炮台锚定于基座方块顶面，不漂浮不水平位移。
        Vec3 vel = getDeltaMovement();
        double vy = onGround() ? Math.min(0.0, vel.y) : Math.max(-0.4, vel.y - 0.08);
        setDeltaMovement(0.0, vy, 0.0);
        if (Math.abs(vy) > 1.0E-4) {
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        }
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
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
        if (!isAlive() || isNoAi() || sl.getDifficulty() == Difficulty.PEACEFUL) {
            telegraphRemaining = 0;
            volleyRemaining = 0;
            setChargingSalvo(false);
            return;
        }
        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }

        AbyssalShipSpec spec = activeSpec();
        double range = spec.sightRange();

        // 优先级 1：防空模式 —— 优先拦截 48 格内的玩家舰载机。
        if (aaCooldownTicks > 0) aaCooldownTicks--;
        NavalAircraftEntity airTarget = findNearestPlayerAircraft(sl, range);
        if (airTarget != null) {
            aimTurretAt(airTarget.getBoundingBox().getCenter());
            if (aaCooldownTicks <= 0) {
                fireFlakAtAircraft(sl, airTarget);
                aaCooldownTicks = AA_COOLDOWN_TICKS;
            }
            telegraphRemaining = 0;
            volleyRemaining = 0;
            setChargingSalvo(false);
            return;
        }

        // 优先级 2：对海炮击 —— 48 格内视野清晰的水面玩家。
        Player surfaceTarget = findNearestSurfacePlayer(sl, range);
        if (surfaceTarget == null) {
            telegraphRemaining = 0;
            volleyRemaining = 0;
            lockedAimPoint = null;
            setChargingSalvo(false);
            return;
        }
        aimTurretAt(lockedAimPoint != null ? lockedAimPoint : surfaceTarget.getBoundingBox().getCenter());
        tickSurfaceVolley(sl, surfaceTarget, spec);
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

    private @Nullable NavalAircraftEntity findNearestPlayerAircraft(ServerLevel sl, double range) {
        AABB box = getBoundingBox().inflate(range);
        List<NavalAircraftEntity> planes = sl.getEntitiesOfClass(NavalAircraftEntity.class, box,
                p -> !p.isTerminated() && !p.isHostile());
        NavalAircraftEntity best = null;
        double bestDistSqr = range * range;
        Vec3 origin = position().add(0.0, 1.45, 0.0);
        for (NavalAircraftEntity plane : planes) {
            double d2 = distanceToSqr(plane);
            if (d2 < bestDistSqr && NavalCombatDamage.hasClearBlockLine(sl, this, origin, plane.position())) {
                bestDistSqr = d2;
                best = plane;
            }
        }
        return best;
    }

    private void fireFlakAtAircraft(ServerLevel sl, NavalAircraftEntity target) {
        Vec3 muzzle = position().add(0.0, 1.45, 0.0);
        Vec3 dst = target.getBoundingBox().getCenter();
        // 高射炮防空曳光粒子连线 + 近炸黑烟爆破（零地形破坏）。
        for (int i = 1; i <= 6; i++) {
            double t = i / 6.0;
            sl.sendParticles(ParticleTypes.SMOKE,
                    Mth.lerp(t, muzzle.x, dst.x),
                    Mth.lerp(t, muzzle.y, dst.y),
                    Mth.lerp(t, muzzle.z, dst.z),
                    1, 0.08, 0.08, 0.08, 0.0);
        }
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, dst.x, dst.y, dst.z, 6, 0.5, 0.5, 0.5, 0.03);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 5, 0.15, 0.15, 0.15, 0.04);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.95F, 0.85F);
        target.hurtAircraft(this, AA_BURST_DAMAGE, true);
    }

    private @Nullable Player findNearestSurfacePlayer(ServerLevel sl, double range) {
        AABB box = getBoundingBox().inflate(range);
        Player best = null;
        double bestDistSqr = range * range;
        Vec3 origin = position().add(0.0, 1.45, 0.0);
        for (Player cand : sl.getEntitiesOfClass(Player.class, box)) {
            if (!cand.isAlive() || cand.isCreative() || cand.isSpectator()) continue;
            double d2 = distanceToSqr(cand);
            if (d2 > bestDistSqr) continue;
            if (cand instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
                double stealthMax = UnderwaterStealthPolicy.effectiveDetectionRange(range, true, false);
                if (d2 > stealthMax * stealthMax) continue;
            }
            if (NavalCombatDamage.hasClearBlockLine(sl, this, origin, cand.getEyePosition())) {
                bestDistSqr = d2;
                best = cand;
            }
        }
        return best;
    }

    private void tickSurfaceVolley(ServerLevel sl, Player target, AbyssalShipSpec spec) {
        if (volleyRemaining > 0) {
            setChargingSalvo(false);
            if (volleyStaggerTimer > 0) {
                volleyStaggerTimer--;
                return;
            }
            fireHostileShell(sl, lockedAimPoint != null ? lockedAimPoint : target.getBoundingBox().getCenter(), spec);
            volleyRemaining--;
            volleyStaggerTimer = Math.max(1, spec.volleyStaggerTicks());
            if (volleyRemaining <= 0) {
                lockedAimPoint = null;
                surfaceCooldownTicks = Math.max(20, spec.fireIntervalTicks());
            }
            return;
        }
        if (telegraphRemaining > 0) {
            telegraphRemaining--;
            setChargingSalvo(true);
            if (telegraphRemaining == 0) {
                volleyRemaining = Math.max(1, spec.volleySize());
                volleyStaggerTimer = 0;
            }
            return;
        }
        if (surfaceCooldownTicks > 0) {
            surfaceCooldownTicks--;
            return;
        }
        lockedAimPoint = target.getBoundingBox().getCenter();
        if (spec.telegraphTicks() <= 0) {
            volleyRemaining = Math.max(1, spec.volleySize());
            volleyStaggerTimer = 0;
        } else {
            telegraphRemaining = spec.telegraphTicks();
            setChargingSalvo(true);
            sl.playSound(null, getX(), getY() + 1.2, getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.75F, 1.25F);
        }
    }

    private void fireHostileShell(ServerLevel sl, Vec3 aimPoint, AbyssalShipSpec spec) {
        Vec3 muzzle = position().add(0.0, 1.45, 0.0);
        var solved = BallisticFcsSolver.solveLowArcLead(
                muzzle, aimPoint, Vec3.ZERO, spec.shellSpeed(), spec.shellGravity());
        Vec3 dir = solved.solvable() ? solved.launchDirection() : aimPoint.subtract(muzzle).normalize();
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, this, muzzle, dir, spec.shellSpeed(), spec.shellGravity(), spec.shellDamage(), spec.shellSplashRadius());
        sl.addFreshEntity(shell);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 7, 0.16, 0.16, 0.16, 0.05);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.85F, 1.35F);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        tag.putInt("SurfaceCooldown", surfaceCooldownTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SpecId")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("SpecId"));
            if (parsed != null) specId = parsed;
        }
        syncAttributesFromSpec(false);
        if (tag.contains("SurfaceCooldown")) surfaceCooldownTicks = Math.max(0, tag.getInt("SurfaceCooldown"));
    }
}
