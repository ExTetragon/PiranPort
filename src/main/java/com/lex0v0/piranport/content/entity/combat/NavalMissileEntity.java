package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.MissileRole;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 0.2.11 通用舰载导弹实体：支撑上游-1（爬升/巡航/俯冲）与 MK-10（高速提前量拦截），采用单向原子 terminateOnce 防双爆。
public final class NavalMissileEntity extends Projectile implements AbyssalProjectileContext {
    public enum TerminationCause {
        HIT_TARGET,
        INTERCEPTED,
        PROXIMITY_DETONATE,
        TERRAIN_BLOCKED,
        TIMEOUT,
        UNLOADED
    }

    private static final byte ROLE_ANTI_SHIP = 0;
    private static final byte ROLE_ANTI_AIR = 1;

    private static final byte STAGE_UNDERWATER_ASCENT = 0;
    private static final byte STAGE_CLIMB = 1;
    private static final byte STAGE_CRUISE = 2;
    private static final byte STAGE_TERMINAL_DIVE = 3;
    private static final byte STAGE_PURSUIT = 4;

    private static final EntityDataAccessor<Byte> DATA_ROLE =
            SynchedEntityData.defineId(NavalMissileEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE =
            SynchedEntityData.defineId(NavalMissileEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_STAGE =
            SynchedEntityData.defineId(NavalMissileEntity.class, EntityDataSerializers.BYTE);

    private float baseDamage = MissileBallisticsMath.SY1_BASE_DAMAGE;
    private float armorIgnore = MissileBallisticsMath.SY1_ARMOR_IGNORE;
    private float proximityRadius = MissileBallisticsMath.SY1_PROXIMITY_RADIUS;
    private float dispersionMultiplier = 1.0F;
    private int flightTicks;
    private int maxFlightTicks = MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS;
    private boolean autoInterceptor;
    private boolean allowTerrainDestruction;
    private boolean weaponsFree;
    private @Nullable UUID ownerUuidCached;
    private AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;

    @Override
    public AbyssalFriendlyFireMode friendlyFireMode() {
        return friendlyFireMode;
    }

    @Override
    public float friendlyFireDamageMultiplier() {
        return friendlyFireDamageMultiplier;
    }

    public boolean allowsTerrainDestruction() {
        return allowTerrainDestruction;
    }

    public void setWeaponsFree(boolean weaponsFree) {
        this.weaponsFree = weaponsFree;
    }
    private @Nullable UUID lockedTargetUuid;
    private @Nullable UUID authorizedDummyUuid;
    private @Nullable Vec3 terminalJitterOffset;
    private boolean terminated;

    public NavalMissileEntity(EntityType<? extends NavalMissileEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public static NavalMissileEntity createAntiShip(
            Level level, LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            WeaponCombatSpec spec, UUID targetUuid, float dispersionMultiplier,
            boolean startsUnderwater, boolean hostile) {
        NavalMissileEntity m = new NavalMissileEntity(ModEntityTypes.NAVAL_MISSILE.get(), level);
        m.setOwner(shooter);
        m.ownerUuidCached = shooter != null ? shooter.getUUID() : null;
        m.setPos(origin.x, origin.y, origin.z);
        m.entityData.set(DATA_ROLE, ROLE_ANTI_SHIP);
        m.entityData.set(DATA_HOSTILE, hostile);
        m.baseDamage = spec.baseDamage();
        m.armorIgnore = spec.apArmorIgnore();
        m.proximityRadius = Math.max(0.2F, spec.aaProximityRadius());
        m.dispersionMultiplier = Math.max(1.0F, dispersionMultiplier);
        m.maxFlightTicks = MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS;
        m.allowTerrainDestruction = Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get();
        if (hostile) {
            AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(shooter, AbyssalFriendlyFireSpec.INHERIT);
            m.friendlyFireMode = snapshot.mode();
            m.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
        }
        m.weaponsFree = !hostile && shooter instanceof net.minecraft.world.entity.player.Player p
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.isWeaponsFreeMode(p);
        m.lockedTargetUuid = targetUuid;
        m.authorizedDummyUuid = targetUuid;
        Vec3 norm = launchDir.lengthSqr() > 1.0E-8 ? launchDir.normalize() : new Vec3(0.0, 0.707, 0.707);
        if (startsUnderwater) {
            m.entityData.set(DATA_STAGE, STAGE_UNDERWATER_ASCENT);
            m.setDeltaMovement(new Vec3(norm.x * 0.25, 1.0, norm.z * 0.25).normalize().scale(MissileBallisticsMath.SUBMARINE_ASCENT_SPEED));
        } else {
            m.entityData.set(DATA_STAGE, STAGE_CLIMB);
            m.setDeltaMovement(norm.scale(MissileBallisticsMath.SY1_LAUNCH_SPEED));
        }
        m.syncMissileRotation();
        return m;
    }

    public static NavalMissileEntity createAntiAir(
            Level level, LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            WeaponCombatSpec spec, @Nullable UUID targetUuid, float dispersionMultiplier,
            boolean autoInterceptor, boolean hostile) {
        NavalMissileEntity m = new NavalMissileEntity(ModEntityTypes.NAVAL_MISSILE.get(), level);
        m.setOwner(shooter);
        m.ownerUuidCached = shooter != null ? shooter.getUUID() : null;
        m.setPos(origin.x, origin.y, origin.z);
        m.entityData.set(DATA_ROLE, ROLE_ANTI_AIR);
        m.entityData.set(DATA_HOSTILE, hostile);
        m.entityData.set(DATA_STAGE, STAGE_CLIMB);
        m.baseDamage = spec.baseDamage();
        m.armorIgnore = spec.apArmorIgnore();
        m.proximityRadius = Math.max(0.5F, spec.aaProximityRadius());
        m.dispersionMultiplier = Math.max(1.0F, dispersionMultiplier);
        m.maxFlightTicks = MissileBallisticsMath.MK10_MAX_FLIGHT_TICKS;
        m.autoInterceptor = autoInterceptor;
        m.weaponsFree = !hostile && !autoInterceptor && shooter instanceof net.minecraft.world.entity.player.Player p
                && com.lex0v0.piranport.rigging.PlayerRiggingRules.isWeaponsFreeMode(p);
        m.lockedTargetUuid = targetUuid;
        m.authorizedDummyUuid = targetUuid;
        Vec3 norm = launchDir.lengthSqr() > 1.0E-8 ? launchDir.normalize() : new Vec3(0.0, 1.0, 0.0);
        m.setDeltaMovement(norm.scale(MissileBallisticsMath.MK10_LAUNCH_SPEED));
        m.syncMissileRotation();
        return m;
    }

    // 测试/深海敌弹直接构造敌对反舰导弹入口（兼容旧签名，遵循统一反舰导弹破块配置与四级友伤策略）。
    public static NavalMissileEntity createHostileAntiShip(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, UUID targetUuid) {
        return createHostileAntiShip(level, shooter, origin, launchDir, targetUuid,
                MissileBallisticsMath.SY1_BASE_DAMAGE, MissileBallisticsMath.SY1_ARMOR_IGNORE,
                AbyssalFriendlyFireSpec.INHERIT, true);
    }

    // 深海完整反舰导弹工厂：支持自定义伤害、穿甲率、友伤快照与统一地形破坏开关（被拦截销毁永不破块）。
    public static NavalMissileEntity createHostileAntiShip(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir, @Nullable UUID targetUuid,
            float baseDamage, float armorIgnore, @Nullable AbyssalFriendlyFireSpec ffSpec,
            boolean allowWeaponTerrainDestruction) {
        NavalMissileEntity m = new NavalMissileEntity(ModEntityTypes.NAVAL_MISSILE.get(), level);
        if (shooter != null) {
            m.setOwner(shooter);
            m.ownerUuidCached = shooter.getUUID();
        }
        m.setPos(origin.x, origin.y, origin.z);
        m.entityData.set(DATA_ROLE, ROLE_ANTI_SHIP);
        m.entityData.set(DATA_HOSTILE, true);
        m.entityData.set(DATA_STAGE, STAGE_CLIMB);
        m.baseDamage = Math.max(1.0F, baseDamage);
        m.armorIgnore = Math.clamp(armorIgnore, 0.0F, 0.85F);
        m.proximityRadius = MissileBallisticsMath.SY1_PROXIMITY_RADIUS;
        m.maxFlightTicks = MissileBallisticsMath.SY1_MAX_FLIGHT_TICKS;
        m.allowTerrainDestruction = allowWeaponTerrainDestruction && Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get();
        AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(shooter, ffSpec);
        m.friendlyFireMode = snapshot.mode();
        m.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
        m.lockedTargetUuid = targetUuid;
        m.authorizedDummyUuid = targetUuid;
        Vec3 norm = launchDir.lengthSqr() > 1.0E-8 ? launchDir.normalize() : new Vec3(0.0, 0.707, 0.707);
        m.setDeltaMovement(norm.scale(MissileBallisticsMath.SY1_LAUNCH_SPEED));
        m.syncMissileRotation();
        return m;
    }

    // 深海防空导弹（SAM）工厂：供要塞炮台Ⅱ等拦截玩家舰载机与 SY-1 反舰导弹，固定不破块。
    public static NavalMissileEntity createHostileAntiAir(
            Level level, @Nullable LivingEntity shooter, Vec3 origin, Vec3 launchDir,
            @Nullable UUID targetUuid, float baseDamage, @Nullable AbyssalFriendlyFireSpec ffSpec) {
        NavalMissileEntity m = new NavalMissileEntity(ModEntityTypes.NAVAL_MISSILE.get(), level);
        if (shooter != null) {
            m.setOwner(shooter);
            m.ownerUuidCached = shooter.getUUID();
        }
        m.setPos(origin.x, origin.y, origin.z);
        m.entityData.set(DATA_ROLE, ROLE_ANTI_AIR);
        m.entityData.set(DATA_HOSTILE, true);
        m.entityData.set(DATA_STAGE, STAGE_CLIMB);
        m.baseDamage = Math.max(1.0F, baseDamage);
        m.armorIgnore = 0.0F;
        m.proximityRadius = 2.5F;
        m.maxFlightTicks = MissileBallisticsMath.MK10_MAX_FLIGHT_TICKS;
        m.allowTerrainDestruction = false;
        AbyssalFriendlyFireSpec snapshot = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(
                shooter, ffSpec != null ? ffSpec : AbyssalFriendlyFireSpec.NEVER);
        m.friendlyFireMode = snapshot.mode();
        m.friendlyFireDamageMultiplier = snapshot.damageMultiplier();
        m.lockedTargetUuid = targetUuid;
        m.authorizedDummyUuid = targetUuid;
        Vec3 norm = launchDir.lengthSqr() > 1.0E-8 ? launchDir.normalize() : new Vec3(0.0, 1.0, 0.0);
        m.setDeltaMovement(norm.scale(MissileBallisticsMath.MK10_LAUNCH_SPEED));
        m.syncMissileRotation();
        return m;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ROLE, ROLE_ANTI_SHIP);
        builder.define(DATA_HOSTILE, false);
        builder.define(DATA_STAGE, STAGE_CLIMB);
    }

    public MissileRole role() {
        return entityData.get(DATA_ROLE) == ROLE_ANTI_AIR ? MissileRole.ANTI_AIR : MissileRole.ANTI_SHIP;
    }

    public boolean isAntiShip() { return role() == MissileRole.ANTI_SHIP; }
    public boolean isAntiAir() { return role() == MissileRole.ANTI_AIR; }
    public boolean isHostile() { return entityData.get(DATA_HOSTILE); }
    public boolean isAutoInterceptor() { return autoInterceptor; }
    public @Nullable UUID ownerUuid() { return ownerUuidCached; }
    public @Nullable UUID targetUuid() { return lockedTargetUuid; }
    public boolean authorizesDummy(UUID dummyUuid) { return authorizedDummyUuid != null && authorizedDummyUuid.equals(dummyUuid); }
    public int remainingTicks() { return Math.max(0, maxFlightTicks - flightTicks); }
    public boolean isTerminated() { return terminated || isRemoved(); }

    // 服务端单向原子终局裁定：无论由撞舰、拦截弹拆毁、近炸还是超时触发，仅首达者抢占并允许执行一次结算副作用。
    public boolean terminateOnce(TerminationCause cause) {
        if (terminated) return false;
        terminated = true;
        if (!isRemoved()) {
            discard();
        }
        return true;
    }

    public boolean canBeAutoInterceptedBy(@Nullable Entity observer) {
        if (isTerminated() || !isAntiShip() || observer == null) return false;
        return NavalCombatDamage.isMissileHostileTo(this, observer);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        if (isTerminated() || !(level() instanceof ServerLevel sl)) {
            discard();
            return;
        }
        flightTicks++;
        if (flightTicks > maxFlightTicks) {
            terminateOnce(TerminationCause.TIMEOUT);
            return;
        }
        if (isAntiAir()) {
            tickAntiAir(sl);
        } else {
            tickAntiShip(sl);
        }
    }

    private void clientTick() {
        Vec3 vel = getDeltaMovement();
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        level().addParticle(isAntiAir() ? ParticleTypes.CLOUD : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                getX(), getY(), getZ(), 0.0, 0.01, 0.0);
        if (tickCount % 2 == 0) {
            level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(),
                    -vel.x * 0.1, -vel.y * 0.1, -vel.z * 0.1);
        }
        syncMissileRotation();
    }

    private void tickAntiShip(ServerLevel sl) {
        Vec3 start = position();
        Vec3 vel = getDeltaMovement();
        byte stage = entityData.get(DATA_STAGE);
        Entity target = lockedTargetUuid != null ? sl.getEntity(lockedTargetUuid) : null;
        if (target != null && (!target.isAlive() || target.isSpectator() || target.level().dimension() != sl.dimension())) {
            lockedTargetUuid = null;
            target = null;
        }

        // 1. 阶段前置检查：仅处理出水切换与已进入巡航期的俯冲接管（STAGE_CLIMB 完整走满 12 tick 后在 tick 末切换）
        if (stage == STAGE_UNDERWATER_ASCENT) {
            Vec3 rawNext = start.add(vel);
            if (!NavalCombatDamage.isWaterAt(sl, rawNext)) {
                entityData.set(DATA_STAGE, STAGE_CLIMB);
                stage = STAGE_CLIMB;
            }
        } else if (stage == STAGE_CRUISE && target != null) {
            if (start.distanceTo(target.getBoundingBox().getCenter()) <= MissileBallisticsMath.SY1_TERMINAL_DIVE_RANGE) {
                enterTerminalStage(sl, start, target);
                stage = entityData.get(DATA_STAGE);
            }
        }

        vel = steerAntiShipVelocity(stage, start, vel, target);
        Vec3 next = start.add(vel);
        if (!NavalCombatDamage.isSegmentLoaded(sl, start, next)) {
            terminateOnce(TerminationCause.UNLOADED);
            return;
        }
        setDeltaMovement(vel);

        // 2. 沿本 tick 实际转向后的轨迹先判方块与实体碰撞，再判贴体近炸（受实心方块阻塞保护）
        HitResult impact = NavalCombatDamage.traceImpactSegment(this, start, vel, candidate -> canAntiShipDamage(candidate));
        if (impact.getType() == HitResult.Type.BLOCK) {
            if (terminateOnce(TerminationCause.TERRAIN_BLOCKED)) {
                spawnImpactEffects(sl, impact.getLocation(), false);
                if (allowTerrainDestruction) {
                    NavalCombatDamage.triggerOptionalMissileTerrainExplosion(sl, this, resolveOwner(sl), impact.getLocation(), 1.8F, true);
                }
            }
            return;
        }
        if (impact instanceof EntityHitResult ehr) {
            if (terminateOnce(TerminationCause.HIT_TARGET)) {
                detonateAntiShipOnTarget(sl, ehr.getEntity(), ehr.getLocation());
            }
            return;
        }

        // 贴体 0.8 格极小近炸（严禁隔山，零邻舰溅射）
        if (target != null && canAntiShipDamage(target)) {
            double bodyDist = NavalCombatDamage.distanceToHitbox(target, next);
            if (bodyDist <= proximityRadius && NavalCombatDamage.hasClearBlastLine(sl, this, next, target)) {
                if (terminateOnce(TerminationCause.PROXIMITY_DETONATE)) {
                    detonateAntiShipOnTarget(sl, target, next);
                }
                return;
            }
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

    private void enterTerminalStage(ServerLevel sl, Vec3 pos, Entity target) {
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (!NavalCombatDamage.hasClearBlastLine(sl, this, pos, target)) {
            // 平飞转俯冲瞬间若实心遮挡，立即丢锁不再拐弯绕山
            lockedTargetUuid = null;
        } else if (terminalJitterOffset == null) {
            double r = MissileBallisticsMath.effectiveTerminalScatterRadius(MissileRole.ANTI_SHIP, dispersionMultiplier);
            if (r > 1.0E-4) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double mag = random.nextDouble() * r;
                terminalJitterOffset = new Vec3(Math.cos(angle) * mag, 0.0, Math.sin(angle) * mag);
            } else {
                terminalJitterOffset = Vec3.ZERO;
            }
        }
        entityData.set(DATA_STAGE, STAGE_TERMINAL_DIVE);
    }

    private Vec3 steerAntiShipVelocity(byte stage, Vec3 pos, Vec3 currentVel, @Nullable Entity target) {
        Vec3 curDir = currentVel.lengthSqr() > 1.0E-8 ? currentVel.normalize() : new Vec3(0.0, 0.0, 1.0);
        if (stage == STAGE_UNDERWATER_ASCENT) {
            return curDir.scale(MissileBallisticsMath.SUBMARINE_ASCENT_SPEED);
        }
        if (stage == STAGE_CLIMB) {
            return curDir.scale(MissileBallisticsMath.SY1_LAUNCH_SPEED);
        }
        float speed = stage == STAGE_TERMINAL_DIVE ? MissileBallisticsMath.SY1_DIVE_SPEED : MissileBallisticsMath.SY1_CRUISE_SPEED;
        if (target == null) {
            // 丢锁后限制俯冲下限角并自然坠海，避免垂直倒栽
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
            double cruiseY = targetCenter.y + MissileBallisticsMath.SY1_CRUISE_ALT_ABOVE_TARGET;
            Vec3 aimPoint = new Vec3(targetCenter.x, cruiseY, targetCenter.z);
            Vec3 desired = aimPoint.subtract(pos);
            return MissileBallisticsMath.steerDirectionToward(curDir, desired, MissileBallisticsMath.SY1_MAX_TURN_DEG_PER_TICK).scale(speed);
        }
        // 末段俯冲重验实心遮挡，遇遮挡丢导
        if (level() instanceof ServerLevel sl && !NavalCombatDamage.hasClearBlastLine(sl, this, pos, target)) {
            lockedTargetUuid = null;
            return curDir.scale(speed);
        }
        Vec3 jitter = terminalJitterOffset != null ? terminalJitterOffset : Vec3.ZERO;
        Vec3 desired = targetCenter.add(jitter).subtract(pos);
        Vec3 desiredDir = desired.lengthSqr() > 1.0E-8 ? desired.normalize() : curDir;
        if (curDir.dot(desiredDir) < 0.94) {
            // 近距转入末段时保留初速快拉俯冲角对齐目标，再以 2.10 b/t 全速俯冲，杜绝高仰角出筒直接飞越近靶。
            return MissileBallisticsMath.steerDirectionToward(curDir, desiredDir, 18.0F)
                    .scale(MissileBallisticsMath.SY1_LAUNCH_SPEED);
        }
        return MissileBallisticsMath.steerDirectionToward(curDir, desiredDir, 12.0F).scale(speed);
    }

    private void detonateAntiShipOnTarget(ServerLevel sl, Entity target, Vec3 impactPos) {
        Entity owner = resolveOwner(sl);
        boolean killedBefore = target instanceof LivingEntity living && living.isDeadOrDying();
        NavalCombatDamage.hurtWithMissileDirect(sl, this, owner, target, baseDamage, armorIgnore, isHostile());
        spawnImpactEffects(sl, impactPos, true);
        if (allowTerrainDestruction) {
            NavalCombatDamage.triggerOptionalMissileTerrainExplosion(sl, this, owner, impactPos, 1.8F, true);
        }
        if (!killedBefore && !isHostile() && owner instanceof ServerPlayer sp && target instanceof LivingEntity living && living.isDeadOrDying()) {
            PlayerRiggingNetworking.sendHitFeedback(sp, RiggingHitFeedbackPayload.HIT_KILL, baseDamage);
        }
    }

    private void tickAntiAir(ServerLevel sl) {
        Vec3 start = position();
        Vec3 vel = getDeltaMovement();
        byte stage = entityData.get(DATA_STAGE);
        Entity target = lockedTargetUuid != null ? sl.getEntity(lockedTargetUuid) : null;
        if (target == null) {
            lockedTargetUuid = null;
        } else if (target instanceof NavalMissileEntity otherMissile) {
            if (otherMissile.isTerminated()) {
                lockedTargetUuid = null;
                target = null;
            }
        } else if (target instanceof NavalAircraftEntity plane) {
            if (plane.isTerminated() || plane.level().dimension() != sl.dimension()) {
                lockedTargetUuid = null;
                target = null;
            }
        } else if (!target.isAlive() || target.isSpectator() || target.level().dimension() != sl.dimension()) {
            lockedTargetUuid = null;
            target = null;
        }

        Vec3 nextVel = vel;
        Vec3 curDir = vel.lengthSqr() > 1.0E-8 ? vel.normalize() : new Vec3(0.0, 1.0, 0.0);
        if (stage == STAGE_CLIMB) {
            if (flightTicks >= 2 && target != null) {
                nextVel = MissileBallisticsMath.steerDirectionToward(
                        curDir, target.getBoundingBox().getCenter().subtract(start), MissileBallisticsMath.MK10_MAX_TURN_DEG_PER_TICK)
                        .scale(MissileBallisticsMath.MK10_LAUNCH_SPEED);
            } else {
                nextVel = curDir.scale(MissileBallisticsMath.MK10_LAUNCH_SPEED);
            }
        } else if (stage == STAGE_PURSUIT) {
            if (target != null) {
                Vec3 tVel = target.getDeltaMovement();
                Vec3 interceptPoint = MissileBallisticsMath.computeInterceptPoint(
                        start, target.getBoundingBox().getCenter(), tVel,
                        MissileBallisticsMath.MK10_PURSUIT_SPEED, remainingTicks());
                if (terminalJitterOffset != null) {
                    interceptPoint = interceptPoint.add(terminalJitterOffset);
                }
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

        // 先扫掠方块/实体硬碰撞（地形阻挡严禁触发近炸），再判反导/防空近炸。
        HitResult impact = NavalCombatDamage.traceImpactSegment(this, start, nextVel, this::canAntiAirDamage);
        if (impact.getType() == HitResult.Type.BLOCK) {
            terminateOnce(TerminationCause.TERRAIN_BLOCKED);
            spawnImpactEffects(sl, impact.getLocation(), false);
            return;
        }
        if (impact instanceof EntityHitResult ehr) {
            Entity hitTarget = ehr.getEntity();
            if (hitTarget instanceof NavalMissileEntity enemyMissile) {
                boolean won = enemyMissile.terminateOnce(TerminationCause.INTERCEPTED);
                if (terminateOnce(TerminationCause.INTERCEPTED) && won) {
                    spawnInterceptFlash(sl, ehr.getLocation());
                    if (!isHostile() && resolveOwner(sl) instanceof ServerPlayer sp) {
                        PlayerRiggingNetworking.sendHitFeedback(sp, RiggingHitFeedbackPayload.HIT_NORMAL, 0.0F);
                        com.lex0v0.piranport.rigging.CoreTacticRuntime.onAaBarrageInterceptOrShootdown(sp);
                    }
                }
            } else if (terminateOnce(TerminationCause.HIT_TARGET)) {
                detonateAntiAirOnTarget(sl, hitTarget, ehr.getLocation());
            }
            return;
        }

        // 反导近炸裁定：一旦扫掠段距锁定敌反舰弹 <= 2.5 格、仍具合法拦截资格且无实心墙体，双方原子销毁且绝不余震/绝不破块。
        if (target instanceof NavalMissileEntity enemyMissile && !enemyMissile.isTerminated() && canAntiAirDamage(enemyMissile)) {
            Vec3 enemyPos = enemyMissile.position();
            double segDist = pointToSegmentDistance(enemyPos, start, next);
            if (segDist <= proximityRadius && NavalCombatDamage.hasClearBlockLine(sl, this, start, enemyPos)) {
                boolean interceptedEnemy = enemyMissile.terminateOnce(TerminationCause.INTERCEPTED);
                if (terminateOnce(TerminationCause.INTERCEPTED) && interceptedEnemy) {
                    spawnInterceptFlash(sl, enemyPos);
                    if (!isHostile() && resolveOwner(sl) instanceof ServerPlayer sp) {
                        PlayerRiggingNetworking.sendHitFeedback(sp, RiggingHitFeedbackPayload.HIT_NORMAL, 0.0F);
                        com.lex0v0.piranport.rigging.CoreTacticRuntime.onAaBarrageInterceptOrShootdown(sp);
                    }
                }
                return;
            }
        }

        // 对敌方飞行生物/空中靶机/敌方在空舰载机的 2.5 格互斥防空近炸（严禁穿实心墙体）。
        if ((target instanceof LivingEntity || target instanceof NavalAircraftEntity) && canAntiAirDamage(target)) {
            double dist = NavalCombatDamage.distanceToHitbox(target, next);
            if (dist <= proximityRadius && NavalCombatDamage.hasClearBlastLine(sl, this, next, target)) {
                if (terminateOnce(TerminationCause.PROXIMITY_DETONATE)) {
                    detonateAntiAirOnTarget(sl, target, next);
                }
                return;
            }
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
                    double mag = random.nextDouble() * r;
                    double c = Math.cos(pitch);
                    terminalJitterOffset = new Vec3(Math.cos(yaw) * c * mag, Math.sin(pitch) * mag, Math.sin(yaw) * c * mag);
                } else {
                    terminalJitterOffset = Vec3.ZERO;
                }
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
        if (owner != null) return owner;
        return ownerUuidCached != null ? sl.getEntity(ownerUuidCached) : null;
    }

    private static double pointToSegmentDistance(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSqr = ab.lengthSqr();
        if (lenSqr < 1.0E-8) return p.distanceTo(a);
        double t = Mth.clamp(p.subtract(a).dot(ab) / lenSqr, 0.0, 1.0);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private void spawnImpactEffects(ServerLevel sl, Vec3 pos, boolean hitTarget) {
        sl.sendParticles(hitTarget ? ParticleTypes.EXPLOSION : ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z, hitTarget ? 6 : 8, 0.35, 0.35, 0.35, 0.04);
        sl.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, hitTarget ? 1.1F : 0.7F, hitTarget ? 0.95F : 1.25F);
    }

    private void spawnInterceptFlash(ServerLevel sl, Vec3 pos) {
        sl.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y, pos.z, 3, 0.25, 0.25, 0.25, 0.02);
        sl.sendParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
        sl.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST,
                SoundSource.PLAYERS, 1.0F, 1.2F);
    }

    private void syncMissileRotation() {
        Vec3 vel = getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-7) return;
        double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        setYRot((float) Math.toDegrees(Mth.atan2(-vel.x, vel.z)));
        setXRot((float) Math.toDegrees(-Math.atan2(vel.y, horiz)));
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}
}
