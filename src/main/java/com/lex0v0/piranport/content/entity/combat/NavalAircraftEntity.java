package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.rigging.PlayerRiggingAircraftController;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftControlMode;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftSortieStateMath;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 统一舰载机逻辑实体（覆盖玩家四型舰载机与原型深海轻母任务机）：不落盘、原子终局、半翼展区块防护、高速母舰前馈与视角/操控接口预留。
public final class NavalAircraftEntity extends Entity implements AbyssalProjectileContext {
    public enum TerminationCause {
        RTB_LANDED,
        SHOT_DOWN,
        OUT_OF_FUEL,
        RECALLED_BOUNDARY,
        OWNER_INVALID
    }

    // 预留给未来侦察机视角切换的相机锚点数据（纯坐标/朝向，零客户端类依赖）。
    public record CameraAnchor(Vec3 position, float yawDeg, float pitchDeg) {}

    private static final EntityDataAccessor<Byte> DATA_ROLE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_TACTICAL_MODE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_FLIGHT_STATE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_BATTLE_HP =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_MAX_BATTLE_HP =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_FUEL_MB =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_AMMO_COUNT =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> DATA_CONTROL_MODE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> DATA_BANK_ROLL =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> DATA_EQUIPMENT_ID =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.STRING);

    private @Nullable UUID ownerUuid;
    private int sourceSlot = -1;
    private ResourceLocation equipmentId = AircraftCombatCatalog.PHANTOM_FG1.equipmentId();
    private float dispersionMultiplier = 1.0F;
    private boolean unfitPenalty;
    private boolean terminated;
    private int remainingAmmo;
    private int fuelMb;
    private double fuelDrainRemainder;
    private float battleHp = 24.0F;
    private float maxBattleHp = 24.0F;
    private float perPlaneHp = 8.0F;
    private int maxWingmenCount = 3;
    private int completedPasses;
    private int pendingRippleDrops;
    private int rippleDroppedSoFar;
    private int rippleCooldownTicks;
    private int currentPassTotalDrops;
    private int regroupTicksRemaining;
    private float regroupAaHitMultiplier = AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER;
    private long lastDamagedTick;
    private int airCombatCooldownTicks;
    private boolean firstStrikePassCompleted;
    private int escortStandbyTicks;
    private int abyssalPatrolRemainingTicks;
    private float abyssalSpeed = AircraftBallisticsMath.ABYSSAL_STRIKE_SPEED;
    private float abyssalDamage = AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_DAMAGE;
    private float abyssalSplashRadius = AircraftBallisticsMath.ABYSSAL_STRIKE_SPLASH_RADIUS;
    private int abyssalPayloadCount = AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_COUNT;
    private boolean allowTerrainDestruction = true;
    private AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
    private boolean attackDropExecuted;

    @Override
    public AbyssalFriendlyFireMode friendlyFireMode() {
        return friendlyFireMode;
    }

    @Override
    public float friendlyFireDamageMultiplier() {
        return friendlyFireDamageMultiplier;
    }
    private @Nullable UUID targetUuid;
    private @Nullable Vec3 lastKnownTargetPos;
    private @Nullable Vec3 reconStationPos;
    private @Nullable UUID escortingWaveUuid;
    private float orbitAngleRad;
    private @Nullable Vec3 lastOwnerPos;
    private Vec3 smoothedOwnerVel = Vec3.ZERO;
    private @Nullable Vec3 pendingManualInput;
    private float manualYawDeg;
    private float manualPitchDeg;

    // 定翼机运动学与四段式航线状态（起飞拉平 -> 切入平飞 -> 越顶脱离 -> 压坡度回环返航）。
    private boolean hasHeading;
    private float headingYawDeg;
    private float headingPitchDeg;
    private float smoothedBankRollDeg;
    private int approachTicks;
    private int breakawayTicks;
    private float breakawayYawDeg;
    private double breakawayTargetY;
    private @Nullable Vec3 setupEntryPoint;
    private boolean setupEntryCompleted;
    private int airScanCooldown;
    private @Nullable UUID cachedAirTargetUuid;

    // 客户端 3-tick 位置/姿态平滑插值（杜绝服务端同步包覆盖导致的橡皮筋抖动与闪烁）。
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private float lerpYRot;
    private float lerpXRot;
    private float clientRollDeg;
    private float clientRollDegO;

    public NavalAircraftEntity(EntityType<? extends NavalAircraftEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
        this.noPhysics = true;
    }

    public static NavalAircraftEntity createPlayerAircraft(
            ServerLevel level, ServerPlayer owner, int slot, AircraftCombatSpec spec,
            AircraftTacticalMode tacticalMode, int loadedAmmo, int initialFuelMb,
            boolean unfitPenalty, float dispersionMultiplier,
            @Nullable Entity initialTarget, @Nullable Vec3 stationPos) {
        NavalAircraftEntity plane = new NavalAircraftEntity(ModEntityTypes.NAVAL_AIRCRAFT.get(), level);
        plane.ownerUuid = owner.getUUID();
        plane.sourceSlot = slot;
        plane.equipmentId = spec.equipmentId();
        plane.unfitPenalty = unfitPenalty;
        plane.dispersionMultiplier = Math.max(1.0F, dispersionMultiplier);
        plane.remainingAmmo = Math.max(0, loadedAmmo);
        plane.fuelMb = Math.max(0, initialFuelMb);
        plane.battleHp = spec.maxBattleHp();
        plane.maxBattleHp = spec.maxBattleHp();
        plane.perPlaneHp = spec.perPlaneHp();
        plane.maxWingmenCount = spec.maxVisualWingmen();
        plane.regroupAaHitMultiplier = spec.regroupAaHitMultiplier();
        plane.lastOwnerPos = owner.position();
        plane.orbitAngleRad = (slot * 1.15F) % Mth.TWO_PI;

        Vec3 launchForward = new Vec3(owner.getLookAngle().x, 0.0, owner.getLookAngle().z);
        if (launchForward.lengthSqr() < 1.0E-4) {
            launchForward = new Vec3(0.0, 0.0, 1.0);
        } else {
            launchForward = launchForward.normalize();
        }
        Vec3 spawnPos = owner.position().add(launchForward.scale(1.8)).add(0.0, 2.2, 0.0);
        plane.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        float initYaw = (float) (Mth.atan2(-launchForward.x, launchForward.z) * Mth.RAD_TO_DEG);
        float initPitch = -14.0F;
        plane.initializeLaunchHeading(initYaw, initPitch, spec.cruiseSpeedBlocksPerTick());

        plane.entityData.set(DATA_ROLE, (byte) spec.role().ordinal());
        plane.entityData.set(DATA_HOSTILE, false);
        plane.entityData.set(DATA_TACTICAL_MODE, (byte) (tacticalMode != null ? tacticalMode.ordinal() : 0));
        plane.entityData.set(DATA_BATTLE_HP, plane.battleHp);
        plane.entityData.set(DATA_MAX_BATTLE_HP, plane.maxBattleHp);
        plane.entityData.set(DATA_FUEL_MB, plane.fuelMb);
        plane.entityData.set(DATA_AMMO_COUNT, plane.remainingAmmo);
        plane.entityData.set(DATA_CONTROL_MODE, (byte) AircraftControlMode.AUTONOMOUS.ordinal());
        plane.entityData.set(DATA_BANK_ROLL, 0.0F);
        plane.entityData.set(DATA_EQUIPMENT_ID, plane.equipmentId.toString());

        if (initialTarget != null && initialTarget.isAlive()) {
            plane.targetUuid = initialTarget.getUUID();
            plane.lastKnownTargetPos = initialTarget.getBoundingBox().getCenter();
        }
        plane.reconStationPos = stationPos;
        plane.setFlightState(initialFlightState(spec.role(), tacticalMode, initialTarget != null));
        return plane;
    }

    public static NavalAircraftEntity createAbyssalMissionAircraft(
            ServerLevel level, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier,
            boolean escortRole, @Nullable Entity target) {
        return createAbyssalMissionAircraft(level, carrier,
                AbyssalAirWingProfile.defaultFor(escortRole ? AircraftRole.FIGHTER : AircraftRole.BOMBER), target);
    }

    // 完整深海多机种任务机工厂：支持 FIGHTER（护航制空）/ BOMBER（投弹）/ TORPEDO_BOMBER（空投敌雷）/ RECONNAISSANCE（前出侦察）。
    public static NavalAircraftEntity createAbyssalMissionAircraft(
            ServerLevel level, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier,
            AbyssalAirWingProfile profile, @Nullable Entity target) {
        AbyssalAirWingProfile resolved = profile == null ? AbyssalAirWingProfile.defaultFor(AircraftRole.BOMBER) : profile;
        AircraftRole role = resolved.role();
        NavalAircraftEntity plane = new NavalAircraftEntity(ModEntityTypes.NAVAL_AIRCRAFT.get(), level);
        plane.ownerUuid = carrier.getUUID();
        plane.sourceSlot = -1;
        plane.equipmentId = resolved.visualEquipmentId() != null
                ? resolved.visualEquipmentId()
                : defaultEquipmentIdForRole(role);
        plane.battleHp = resolved.battleHp();
        plane.maxBattleHp = resolved.battleHp();
        plane.maxWingmenCount = role == AircraftRole.RECONNAISSANCE ? 1 : 3;
        plane.perPlaneHp = plane.maxBattleHp / plane.maxWingmenCount;
        plane.abyssalSpeed = resolved.speed();
        plane.abyssalDamage = resolved.damage();
        plane.abyssalSplashRadius = resolved.splashRadius();
        plane.abyssalPayloadCount = resolved.payloadCount();
        plane.remainingAmmo = Math.max(0, resolved.payloadCount());
        plane.fuelMb = AircraftCombatSpec.FUEL_CAPACITY_MB;
        plane.abyssalPatrolRemainingTicks = resolved.patrolTicks();
        plane.allowTerrainDestruction = resolved.terrainDestruction().allowsConfigTerrainDestruction();
        AbyssalFriendlyFireSpec ffSnap = AbyssalFriendlyFirePolicy.resolveLaunchSnapshot(carrier, resolved.friendlyFire());
        plane.friendlyFireMode = ffSnap.mode();
        plane.friendlyFireDamageMultiplier = ffSnap.damageMultiplier();
        plane.lastOwnerPos = carrier.position();
        if (target != null && target.isAlive()) {
            plane.targetUuid = target.getUUID();
            plane.lastKnownTargetPos = target.getBoundingBox().getCenter();
        }
        Vec3 forward = target != null
                ? target.position().subtract(carrier.position()).multiply(1.0, 0.0, 1.0)
                : carrier.getLookAngle().multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0E-4) forward = new Vec3(0.0, 0.0, 1.0);
        else forward = forward.normalize();
        Vec3 spawn = carrier.position().add(forward.scale(1.8)).add(0.0, 2.8, 0.0);
        plane.setPos(spawn.x, spawn.y, spawn.z);
        float initYaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
        plane.initializeLaunchHeading(initYaw, -12.0F, plane.abyssalSpeed);
        plane.entityData.set(DATA_ROLE, (byte) role.ordinal());
        plane.entityData.set(DATA_HOSTILE, true);
        plane.entityData.set(DATA_TACTICAL_MODE, (byte) AircraftTacticalMode.CAP.ordinal());
        plane.entityData.set(DATA_BATTLE_HP, plane.battleHp);
        plane.entityData.set(DATA_MAX_BATTLE_HP, plane.maxBattleHp);
        plane.entityData.set(DATA_FUEL_MB, plane.fuelMb);
        plane.entityData.set(DATA_AMMO_COUNT, plane.remainingAmmo);
        plane.entityData.set(DATA_CONTROL_MODE, (byte) AircraftControlMode.AUTONOMOUS.ordinal());
        plane.entityData.set(DATA_BANK_ROLL, 0.0F);
        plane.entityData.set(DATA_EQUIPMENT_ID, plane.equipmentId.toString());
        plane.setFlightState(role == AircraftRole.FIGHTER || role == AircraftRole.RECONNAISSANCE
                ? AircraftFlightState.PATROL : AircraftFlightState.APPROACH);
        return plane;
    }

    private static ResourceLocation defaultEquipmentIdForRole(AircraftRole role) {
        return switch (role) {
            case FIGHTER -> AircraftCombatCatalog.PHANTOM_FG1.equipmentId();
            case BOMBER -> AircraftCombatCatalog.B25_DOOLITTLE.equipmentId();
            case TORPEDO_BOMBER -> AircraftCombatCatalog.TU91.equipmentId();
            case RECONNAISSANCE -> AircraftCombatCatalog.C6N_SAIUN.equipmentId();
        };
    }

    private void initializeLaunchHeading(float yawDeg, float pitchDeg, float speed) {
        this.hasHeading = true;
        this.headingYawDeg = Mth.wrapDegrees(yawDeg);
        this.headingPitchDeg = Mth.clamp(pitchDeg, -38.0F, 38.0F);
        this.setYRot(this.headingYawDeg);
        this.yRotO = this.headingYawDeg;
        this.setXRot(this.headingPitchDeg);
        this.xRotO = this.headingPitchDeg;
        Vec3 dir = directionFromAngles(this.headingYawDeg, this.headingPitchDeg);
        this.setDeltaMovement(dir.scale(speed));
    }

    private static AircraftFlightState initialFlightState(AircraftRole role, @Nullable AircraftTacticalMode mode, boolean hasTarget) {
        return switch (role) {
            case FIGHTER -> {
                AircraftTacticalMode m = mode == null ? AircraftTacticalMode.CAP : mode;
                yield switch (m) {
                    case CAP -> AircraftFlightState.PATROL;
                    case ESCORT -> AircraftFlightState.ESCORT;
                    case STRAFE -> hasTarget ? AircraftFlightState.APPROACH : AircraftFlightState.PATROL;
                };
            }
            case BOMBER, TORPEDO_BOMBER -> AircraftFlightState.APPROACH;
            case RECONNAISSANCE -> AircraftFlightState.PATROL;
        };
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ROLE, (byte) 0);
        builder.define(DATA_HOSTILE, false);
        builder.define(DATA_TACTICAL_MODE, (byte) 0);
        builder.define(DATA_FLIGHT_STATE, (byte) AircraftFlightState.PATROL.ordinal());
        builder.define(DATA_BATTLE_HP, 24.0F);
        builder.define(DATA_MAX_BATTLE_HP, 24.0F);
        builder.define(DATA_FUEL_MB, AircraftCombatSpec.FUEL_CAPACITY_MB);
        builder.define(DATA_AMMO_COUNT, 0);
        builder.define(DATA_CONTROL_MODE, (byte) AircraftControlMode.AUTONOMOUS.ordinal());
        builder.define(DATA_BANK_ROLL, 0.0F);
        builder.define(DATA_EQUIPMENT_ID, AircraftCombatCatalog.PHANTOM_FG1.equipmentId().toString());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    // 覆写客户端网络插值目标：确保服务端每 3 tick 的实体同步包平滑过渡，避免瞬移抽搐与动画跳帧。
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (tickCount <= 1 || position().distanceToSqr(x, y, z) > 48.0 * 48.0) {
            setPos(x, y, z);
            setYRot(yRot);
            setXRot(xRot);
            this.yRotO = yRot;
            this.xRotO = xRot;
            this.lerpSteps = 0;
            return;
        }
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
        this.lerpSteps = Math.max(steps, 2);
    }

    public float getBankRoll(float partialTick) {
        if (level().isClientSide) {
            return Mth.lerp(partialTick, clientRollDegO, clientRollDeg);
        }
        return entityData.get(DATA_BANK_ROLL);
    }

    // 舰载机实体不随世界持久化；重启或重载后由玩家附件统一执行安全清算解锁，杜绝卡槽死锁。
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean isPickable() {
        return !isTerminated();
    }

    @Override
    public boolean isAttackable() {
        return !isTerminated();
    }

    public AircraftRole role() {
        return AircraftRole.fromOrdinal(entityData.get(DATA_ROLE));
    }

    public boolean isHostile() {
        return entityData.get(DATA_HOSTILE);
    }

    public AircraftTacticalMode tacticalMode() {
        return AircraftTacticalMode.fromOrdinal(entityData.get(DATA_TACTICAL_MODE));
    }

    public AircraftFlightState flightState() {
        return AircraftFlightState.fromOrdinal(entityData.get(DATA_FLIGHT_STATE));
    }

    public float battleHp() {
        return entityData.get(DATA_BATTLE_HP);
    }

    public float maxBattleHp() {
        return Math.max(1.0F, entityData.get(DATA_MAX_BATTLE_HP));
    }

    public int fuelMb() {
        return entityData.get(DATA_FUEL_MB);
    }

    public int remainingAmmo() {
        return entityData.get(DATA_AMMO_COUNT);
    }

    public AircraftControlMode controlMode() {
        return AircraftControlMode.fromOrdinal(entityData.get(DATA_CONTROL_MODE));
    }

    // 预留给未来版本：切换自主飞行 / 手动操控模式（0.2.12 默认保持 AUTONOMOUS）。
    public void setControlMode(AircraftControlMode mode) {
        AircraftControlMode next = mode == null ? AircraftControlMode.AUTONOMOUS : mode;
        entityData.set(DATA_CONTROL_MODE, (byte) next.ordinal());
    }

    // 预留给未来版本：接收手动驾驶向量与视角输入（当切换至 MANUAL_PILOT 时消费）。
    public void applyManualPilotInput(Vec3 moveInput, float yawDeg, float pitchDeg) {
        this.pendingManualInput = moveInput;
        this.manualYawDeg = yawDeg;
        this.manualPitchDeg = Mth.clamp(pitchDeg, -60.0F, 60.0F);
    }

    // 预留给未来版本：提供平滑插值相机锚点供侦察视角附着（无客户端类依赖，双端安全）。
    public CameraAnchor getReconCameraAnchor(float partialTick) {
        Vec3 pos = getPosition(partialTick).add(0.0, -0.35, 0.0);
        return new CameraAnchor(pos, getViewYRot(partialTick), getViewXRot(partialTick));
    }

    public @Nullable UUID ownerUuid() { return ownerUuid; }
    public int sourceSlot() { return sourceSlot; }
    public ResourceLocation equipmentId() {
        if (level().isClientSide()) {
            ResourceLocation synced = ResourceLocation.tryParse(entityData.get(DATA_EQUIPMENT_ID));
            if (synced != null) return synced;
        }
        return equipmentId;
    }
    public long lastDamagedTick() { return lastDamagedTick; }
    public boolean isTerminated() { return terminated || isRemoved(); }
    public boolean isReturningToBase() { return flightState() == AircraftFlightState.RTB; }
    public boolean isAttackDropExecuted() { return attackDropExecuted; }
    public int completedPasses() { return completedPasses; }
    public int pendingRippleDrops() { return pendingRippleDrops; }
    public int regroupTicksRemaining() { return regroupTicksRemaining; }
    public float perPlaneHp() { return perPlaneHp; }
    public @Nullable UUID targetUuid() { return targetUuid; }
    public @Nullable Vec3 reconStationPos() { return reconStationPos; }

    public int visualWingmenCount() {
        int maxW = isHostile()
                ? (role() == AircraftRole.RECONNAISSANCE ? 1 : 3)
                : AircraftCombatCatalog.find(equipmentId())
                        .map(AircraftCombatSpec::maxVisualWingmen)
                        .orElse(role() == AircraftRole.RECONNAISSANCE ? 1 : maxWingmenCount);
        float maxHp = maxBattleHp();
        return AircraftSortieStateMath.alivePlanes(battleHp(), maxHp / Math.max(1, maxW), Math.max(1, maxW));
    }

    public void setFlightState(AircraftFlightState state) {
        entityData.set(DATA_FLIGHT_STATE, (byte) (state == null ? AircraftFlightState.PATROL : state).ordinal());
    }

    public void commandRtb() {
        if (isTerminated()) return;
        setFlightState(AircraftFlightState.RTB);
        pendingRippleDrops = 0;
        regroupTicksRemaining = 0;
        targetUuid = null;
        escortingWaveUuid = null;
    }

    public void reassignFighterOrder(AircraftTacticalMode newMode, @Nullable Entity newTarget) {
        if (isTerminated() || role() != AircraftRole.FIGHTER || isHostile()) return;
        AircraftTacticalMode mode = newMode == null ? AircraftTacticalMode.CAP : newMode;
        entityData.set(DATA_TACTICAL_MODE, (byte) mode.ordinal());
        escortStandbyTicks = 0;
        escortingWaveUuid = null;
        completedPasses = 0;
        pendingRippleDrops = 0;
        regroupTicksRemaining = 0;
        if (mode == AircraftTacticalMode.STRAFE && newTarget != null && newTarget.isAlive()) {
            targetUuid = newTarget.getUUID();
            lastKnownTargetPos = newTarget.getBoundingBox().getCenter();
            setFlightState(AircraftFlightState.APPROACH);
        } else if (mode == AircraftTacticalMode.ESCORT) {
            targetUuid = null;
            setFlightState(AircraftFlightState.ESCORT);
        } else {
            targetUuid = null;
            setFlightState(AircraftFlightState.PATROL);
        }
    }

    public boolean reassignAttackTarget(Entity newTarget) {
        if (isTerminated() || isHostile() || !role().isAttackWave()) return false;
        AircraftCombatSpec spec = AircraftCombatCatalog.find(equipmentId).orElse(null);
        int maxPasses = spec != null ? spec.maxPasses() : 1;
        if (completedPasses >= maxPasses || remainingAmmo <= 0 || isReturningToBase()
                || pendingRippleDrops > 0 || breakawayTicks > 0
                || newTarget == null || !newTarget.isAlive()) {
            return false;
        }
        targetUuid = newTarget.getUUID();
        lastKnownTargetPos = newTarget.getBoundingBox().getCenter();
        attackDropExecuted = false;
        if (flightState() == AircraftFlightState.REGROUP && regroupTicksRemaining > 10) {
            regroupTicksRemaining = 10;
        } else {
            regroupTicksRemaining = 0;
            approachTicks = 0;
            setupEntryCompleted = true;
            setFlightState(AircraftFlightState.APPROACH);
        }
        return true;
    }

    public void reassignReconStation(@Nullable Entity newTarget, @Nullable Vec3 stationPos) {
        if (isTerminated() || isHostile() || role() != AircraftRole.RECONNAISSANCE) return;
        if (newTarget != null && newTarget.isAlive()) {
            targetUuid = newTarget.getUUID();
            lastKnownTargetPos = newTarget.getBoundingBox().getCenter();
            reconStationPos = null;
        } else {
            targetUuid = null;
            reconStationPos = stationPos;
        }
        setFlightState(AircraftFlightState.PATROL);
    }

    public boolean isHostileTo(@Nullable Entity observer) {
        if (isTerminated() || observer == null) return false;
        boolean observerAbyssal = observer.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)
                || (observer instanceof NavalMissileEntity obsM && obsM.isHostile());
        if (isHostile()) {
            return !observerAbyssal;
        }
        if (ownerUuid != null && ownerUuid.equals(observer.getUUID())) return false;
        if (observerAbyssal) {
            return true;
        }
        if (observer instanceof ServerPlayer obsSp && level() instanceof ServerLevel sl && ownerUuid != null) {
            Entity owner = sl.getEntity(ownerUuid);
            if (owner instanceof ServerPlayer ownerSp) {
                return NavalCombatDamage.isEligiblePvpPlayer(ownerSp, obsSp);
            }
        }
        return false;
    }

    // 统一单向原子终局裁定：无论由击落、油尽、着舰还是边界清算触发，仅首次生效。
    public boolean terminateOnce(TerminationCause cause) {
        if (terminated) return false;
        terminated = true;
        if (level() instanceof ServerLevel sl) {
            if (isHostile()) {
                if (ownerUuid != null && sl.getEntity(ownerUuid) instanceof com.lex0v0.piranport.content.entity.abyssal.AbyssalCarrierHost carrier) {
                    carrier.onMissionAircraftEnded(getUUID(), cause);
                }
                if (ownerUuid != null && sl.getEntity(ownerUuid) instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity carrierShip) {
                    var squad = com.lex0v0.piranport.content.entity.abyssal.AbyssalSquadManager.get(sl).findFor(carrierShip);
                    if (squad != null) {
                        squad.clampContactsByLostSpotter(getUUID(), sl.getGameTime());
                    }
                }
            } else if (ownerUuid != null && sl.getEntity(ownerUuid) instanceof ServerPlayer ownerSp) {
                PlayerRiggingAircraftController.onAircraftEntityTerminated(ownerSp, this, cause);
            }
        }
        if (!isRemoved()) {
            discard();
        }
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isTerminated() || !NavalCombatDamage.isPositiveFinite(amount)) return false;
        Entity attacker = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        return hurtAircraft(source.getDirectEntity(), attacker, amount, false);
    }

    // 供 MK-10 防空导弹、副炮 AA 弹、敌/友方 CAP 战斗机统一调用的原子受击入口。
    public boolean hurtAircraft(@Nullable Entity attacker, float rawDamage, boolean hostileAttack) {
        return hurtAircraft(null, attacker, rawDamage, hostileAttack);
    }

    public boolean hurtAircraft(@Nullable Entity direct, @Nullable Entity attacker, float rawDamage, boolean hostileAttack) {
        if (level().isClientSide || isTerminated() || !NavalCombatDamage.isPositiveFinite(rawDamage)) return false;
        if (attacker != null && ownerUuid != null && attacker.getUUID().equals(ownerUuid)) return false;
        float finalDmg = rawDamage;
        if (isHostile() && AbyssalFriendlyFirePolicy.isAbyssalFriendlyPair(attacker, this, hostileAttack)) {
            boolean directHit = !(direct instanceof NavalShellEntity shell && shell.shellType() == com.lex0v0.piranport.domain.combat.ShellType.AA);
            AbyssalFriendlyFireDecision ff = NavalCombatDamage.evaluateFriendlyFire(
                    level(), direct, attacker, this, hostileAttack, directHit);
            if (ff == null || !ff.allowDamage()) return false;
            finalDmg *= ff.damageMultiplier();
        }
        if (hostileAttack) {
            finalDmg = NavalCombatDamage.applyCombatMultiplier(attacker, this, finalDmg, true);
        } else if (!isHostile() && attacker instanceof ServerPlayer shooterSp && level() instanceof ServerLevel sl && ownerUuid != null) {
            Entity owner = sl.getEntity(ownerUuid);
            if (owner instanceof ServerPlayer ownerSp) {
                if (!NavalCombatDamage.isEligiblePvpPlayer(shooterSp, ownerSp)) {
                    return false;
                }
                finalDmg = NavalCombatDamage.applyCombatMultiplier(shooterSp, ownerSp, finalDmg, false);
            }
        }
        // 0.3.8 航空压制：己方轰炸机/鱼雷机在首轮突击完成前，若空域存在友方 CAP 战斗机或彩云中继，防空承伤 -35%。
        if (!isHostile() && !firstStrikePassCompleted && ownerUuid != null && level() instanceof ServerLevel sl) {
            AircraftRole role = role();
            if ((role == AircraftRole.BOMBER || role == AircraftRole.TORPEDO_BOMBER)
                    && sl.getEntity(ownerUuid) instanceof ServerPlayer ownerSp
                    && com.lex0v0.piranport.rigging.PlayerRiggingRules.hasData(ownerSp)
                    && com.lex0v0.piranport.rigging.CoreTacticRuntime.hasAirSupremacySupport(
                            ownerSp, ownerSp.getData(com.lex0v0.piranport.registry.ModAttachments.PLAYER_RIGGING))) {
                finalDmg *= (float) Math.clamp(com.lex0v0.piranport.rigging.CoreTacticRuntime.tacticEffect(
                        com.lex0v0.piranport.domain.rigging.CoreTacticMath.AIR_SUPREMACY,
                        "aa_damage_mult", com.lex0v0.piranport.domain.rigging.CoreTacticMath.AIR_SUPREMACY_FIRST_PASS_AA_MULT), 0.1, 1.5);
            }
        }
        // 0.5.2 档位 2：REGROUP 盘旋期高炮/AA 弹命中折算 ×0.40（防空导弹 SAM 维持直击威慑）。
        if (!isHostile() && hostileAttack && flightState() == AircraftFlightState.REGROUP
                && !(direct instanceof NavalMissileEntity)) {
            finalDmg *= AircraftSortieStateMath.aaExposureMultiplier(AircraftFlightState.REGROUP, regroupAaHitMultiplier);
        }
        if (!NavalCombatDamage.isPositiveFinite(finalDmg)) return false;

        float beforeHp = battleHp;
        battleHp = Math.max(0.0F, battleHp - finalDmg);
        entityData.set(DATA_BATTLE_HP, battleHp);
        int planesLost = AircraftSortieStateMath.planesLostOnDamage(beforeHp, battleHp, perPlaneHp, maxWingmenCount);
        long now = level() instanceof ServerLevel sl ? sl.getServer().overworld().getGameTime() : 0L;
        lastDamagedTick = now;

        boolean killed = battleHp <= 0.0F;
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(killed ? ParticleTypes.EXPLOSION : ParticleTypes.SMOKE,
                    getX(), getY(), getZ(), killed ? 2 : 5, 0.4, 0.3, 0.4, 0.05);
            if (planesLost > 0 && !killed) {
                Vec3 right = wingLateralRightVec();
                double lat = AircraftSortieStateMath.wingmanLateralOffset(Math.max(1, planesLost));
                Vec3 crashPos = position().add(right.scale(lat));
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, crashPos.x, crashPos.y, crashPos.z, 8, 0.3, 0.25, 0.3, 0.03);
                sl.sendParticles(ParticleTypes.FLAME, crashPos.x, crashPos.y, crashPos.z, 6, 0.25, 0.2, 0.25, 0.06);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, crashPos.x, crashPos.y - 0.3, crashPos.z, 5, 0.25, 0.4, 0.25, 0.01);
                sl.playSound(null, crashPos.x, crashPos.y, crashPos.z,
                        SoundEvents.GENERIC_EXPLODE.value(), isHostile() ? SoundSource.HOSTILE : SoundSource.PLAYERS, 0.50F, 1.45F);
            }
            if (!hostileAttack && attacker instanceof ServerPlayer shooterSp) {
                PlayerRiggingNetworking.sendHitFeedback(shooterSp,
                        killed ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_NORMAL,
                        finalDmg);
                if (killed && isHostile()) {
                    com.lex0v0.piranport.event.NpcGameEvents.recordHostileAircraftKill(shooterSp);
                    com.lex0v0.piranport.rigging.CoreTacticRuntime.onAaBarrageInterceptOrShootdown(shooterSp);
                }
            }
            if (!isHostile() && ownerUuid != null && sl.getEntity(ownerUuid) instanceof ServerPlayer ownerSp) {
                PlayerRiggingAircraftController.syncAircraftProgress(ownerSp, this);
            }
        }
        if (killed) {
            terminateOnce(TerminationCause.SHOT_DOWN);
        }
        return true;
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
        if (airCombatCooldownTicks > 0) {
            airCombatCooldownTicks--;
        }
        if (isHostile()) {
            tickAbyssalAircraft(sl);
        } else {
            tickPlayerAircraft(sl);
        }
    }

    private void clientTick() {
        clientRollDegO = clientRollDeg;
        float targetRoll = entityData.get(DATA_BANK_ROLL);
        clientRollDeg = Mth.lerp(0.35F, clientRollDeg, targetRoll);

        if (lerpSteps > 0) {
            double inv = 1.0 / lerpSteps;
            double nx = getX() + (lerpX - getX()) * inv;
            double ny = getY() + (lerpY - getY()) * inv;
            double nz = getZ() + (lerpZ - getZ()) * inv;
            float nyRot = getYRot() + Mth.wrapDegrees(lerpYRot - getYRot()) * (float) inv;
            float nxRot = getXRot() + (lerpXRot - getXRot()) * (float) inv;
            setPos(nx, ny, nz);
            setYRot(nyRot);
            setXRot(nxRot);
            lerpSteps--;
        }
        if (tickCount % 3 == 0) {
            Vec3 vel = getDeltaMovement();
            level().addParticle(isHostile() ? ParticleTypes.SMOKE : ParticleTypes.CLOUD,
                    getX(), getY(), getZ(), -vel.x * 0.04, 0.01, -vel.z * 0.04);
        }
    }

    private void tickPlayerAircraft(ServerLevel sl) {
        if (ownerUuid == null) {
            terminateOnce(TerminationCause.OWNER_INVALID);
            return;
        }
        Entity ownerEnt = sl.getEntity(ownerUuid);
        if (!(ownerEnt instanceof ServerPlayer owner) || !owner.isAlive() || owner.isSpectator()
                || !PlayerRiggingRules.isTransformed(owner)) {
            terminateOnce(TerminationCause.OWNER_INVALID);
            return;
        }
        PlayerRiggingData data = owner.getData(ModAttachments.PLAYER_RIGGING);
        UUID registered = data.activeSortieEntityUuid(sourceSlot);
        if (registered == null || !registered.equals(getUUID())) {
            discard();
            return;
        }

        AircraftCombatSpec spec = AircraftCombatCatalog.find(equipmentId).orElse(AircraftCombatCatalog.PHANTOM_FG1);
        updateOwnerVelocity(owner.position());

        // 耗油结算：仅 ATTACK 俯冲按 6 mB/t，REGROUP/巡航/RTB 严格按 4 mB/t；低于动态返航保留油量自动 RTB。
        AircraftFlightState state = flightState();
        int baseDrain = state == AircraftFlightState.ATTACK
                ? AircraftCombatSpec.COMBAT_FUEL_MB_PER_TICK : AircraftCombatSpec.CRUISE_FUEL_MB_PER_TICK;
        double engFuelBonus = com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier
                .bonusesFor(owner).effectValue("aircraft_fuel");
        double drainMult = Math.max(0.25, 1.0 + engFuelBonus);
        int rtbReserveMb = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
        if (!owner.isCreative()) {
            if (state != AircraftFlightState.RTB) {
                fuelDrainRemainder += baseDrain * drainMult;
                int drain = (int) Math.floor(fuelDrainRemainder);
                fuelDrainRemainder -= drain;
                if (drain > 0) {
                    fuelMb = Math.max(0, fuelMb - drain);
                    entityData.set(DATA_FUEL_MB, fuelMb);
                }
                if (fuelMb <= 0) {
                    terminateOnce(TerminationCause.OUT_OF_FUEL);
                    return;
                }
                if (fuelMb < AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB
                        || (state != AircraftFlightState.ATTACK && pendingRippleDrops <= 0 && fuelMb <= rtbReserveMb)) {
                    commandRtb();
                    state = AircraftFlightState.RTB;
                }
            } else if (fuelMb > 1) {
                fuelDrainRemainder += AircraftCombatSpec.CRUISE_FUEL_MB_PER_TICK * drainMult;
                int rtbDrain = (int) Math.floor(fuelDrainRemainder);
                fuelDrainRemainder -= rtbDrain;
                if (rtbDrain > 0) {
                    fuelMb = Math.max(1, fuelMb - rtbDrain);
                    entityData.set(DATA_FUEL_MB, fuelMb);
                }
            }
        }

        // 预留手动操控分支（0.2.12 默认走 AUTONOMOUS）。
        if (controlMode() == AircraftControlMode.MANUAL_PILOT && pendingManualInput != null && state != AircraftFlightState.RTB) {
            Vec3 desired = pendingManualInput.lengthSqr() > 1.0E-6
                    ? pendingManualInput.normalize().scale(spec.cruiseSpeedBlocksPerTick())
                    : Vec3.ZERO;
            moveWithWingSpanGuard(sl, owner.position(), desired, spec.maxOperatingRadius());
            setYRot(manualYawDeg);
            setXRot(manualPitchDeg);
            PlayerRiggingAircraftController.syncAircraftProgress(owner, this);
            return;
        }

        if (state == AircraftFlightState.RTB) {
            tickPlayerRtb(sl, owner, spec);
        } else {
            switch (spec.role()) {
                case FIGHTER -> tickPlayerFighter(sl, owner, spec);
                case BOMBER -> tickPlayerBomber(sl, owner, spec);
                case TORPEDO_BOMBER -> tickPlayerTorpedoBomber(sl, owner, spec);
                case RECONNAISSANCE -> tickPlayerRecon(sl, owner, spec);
            }
        }

        if (!isTerminated()) {
            PlayerRiggingAircraftController.syncAircraftProgress(owner, this);
        }
    }

    private void tickPlayerRtb(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        Vec3 carrierDeck = owner.position().add(0.0, 1.4, 0.0);
        if (position().distanceTo(carrierDeck) <= AircraftBallisticsMath.RTB_LANDING_RADIUS) {
            terminateOnce(TerminationCause.RTB_LANDED);
            return;
        }
        double[] lead = AircraftBallisticsMath.predictCarrierInterceptPoint(
                getX(), getY(), getZ(),
                carrierDeck.x, carrierDeck.y, carrierDeck.z,
                smoothedOwnerVel.x, smoothedOwnerVel.y, smoothedOwnerVel.z,
                spec.boostSpeedBlocksPerTick(), 30.0);
        Vec3 dest = new Vec3(lead[0], lead[1], lead[2]);
        steerAndMove(sl, owner.position(), dest, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius() + 24.0, true);
        if (position().distanceTo(owner.position().add(0.0, 1.4, 0.0)) <= AircraftBallisticsMath.RTB_LANDING_RADIUS) {
            terminateOnce(TerminationCause.RTB_LANDED);
        }
    }

    private void tickPlayerFighter(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (remainingAmmo < spec.ammoPerEngagement()) {
            commandRtb();
            return;
        }
        AircraftTacticalMode mode = tacticalMode();
        if (mode == AircraftTacticalMode.STRAFE) {
            tickFighterStrafe(sl, owner, spec);
            return;
        }

        // 先检测敌方在空飞行目标（绝不拦截导弹、绝不打未显式锁定的演习空靶）。
        Entity airEnemy = findCapAirTarget(sl, owner, 44.0);
        if (airEnemy != null) {
            setFlightState(AircraftFlightState.ATTACK);
            Vec3 goal = airEnemy.getBoundingBox().getCenter().add(0.0, 1.0, 0.0);
            steerAndMove(sl, owner.position(), goal, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (position().distanceTo(airEnemy.getBoundingBox().getCenter()) <= 10.5 && airCombatCooldownTicks <= 0) {
                executeFighterAirBurst(sl, owner, airEnemy, spec);
            }
            return;
        }

        if (mode == AircraftTacticalMode.ESCORT) {
            NavalAircraftEntity wave = resolveEscortWave(sl, owner);
            if (wave != null) {
                setFlightState(AircraftFlightState.ESCORT);
                escortStandbyTicks = 0;
                Vec3 waveDir = wave.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4
                        ? new Vec3(wave.getDeltaMovement().x, 0.0, wave.getDeltaMovement().z).normalize()
                        : owner.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
                Vec3 escortPos = wave.position().add(waveDir.scale(AircraftBallisticsMath.ESCORT_LEAD_DISTANCE))
                        .add(0.0, 3.0, 0.0);
                steerAndMove(sl, owner.position(), escortPos, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
                return;
            }
            // 无攻击波时在母舰前上方 20 格盘旋等候 240t；超时自动转 CAP。
            escortStandbyTicks++;
            if (escortStandbyTicks > AircraftBallisticsMath.ESCORT_STANDBY_MAX_TICKS) {
                entityData.set(DATA_TACTICAL_MODE, (byte) AircraftTacticalMode.CAP.ordinal());
                setFlightState(AircraftFlightState.PATROL);
            } else {
                setFlightState(AircraftFlightState.ESCORT);
                Vec3 lookFlat = new Vec3(owner.getLookAngle().x, 0.0, owner.getLookAngle().z);
                if (lookFlat.lengthSqr() < 1.0E-4) lookFlat = new Vec3(0.0, 0.0, 1.0);
                else lookFlat = lookFlat.normalize();
                orbitAngleRad = (orbitAngleRad + 0.09F) % Mth.TWO_PI;
                Vec3 center = owner.position().add(smoothedOwnerVel.scale(8.0))
                        .add(lookFlat.scale(AircraftBallisticsMath.ESCORT_STANDBY_OFFSET));
                double patrolY = resolveSafeCruiseY(sl, center.x, center.z, owner.getY(), spec.cruiseAltitudeAboveWater());
                Vec3 desired = new Vec3(center.x + Math.cos(orbitAngleRad) * 6.0, patrolY, center.z + Math.sin(orbitAngleRad) * 6.0);
                steerAndMove(sl, owner.position(), desired, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
                return;
            }
        }

        // CAP 自主防空伞：绑定「母舰实时坐标 + 速度前馈」，高速航母冲刺时不掉队。
        setFlightState(AircraftFlightState.PATROL);
        orbitAngleRad = (orbitAngleRad + 0.075F) % Mth.TWO_PI;
        double[] lead = AircraftBallisticsMath.predictCarrierInterceptPoint(
                getX(), getY(), getZ(),
                owner.getX(), owner.getY(), owner.getZ(),
                smoothedOwnerVel.x, 0.0, smoothedOwnerVel.z,
                spec.boostSpeedBlocksPerTick(), 24.0);
        double patrolRadius = 14.0;
        double gx = lead[0] + Math.cos(orbitAngleRad) * patrolRadius;
        double gz = lead[2] + Math.sin(orbitAngleRad) * patrolRadius;
        double gy = resolveSafeCruiseY(sl, gx, gz, owner.getY(), spec.cruiseAltitudeAboveWater());
        double distToCarrier = position().distanceTo(owner.position());
        float speed = distToCarrier > 24.0 ? spec.boostSpeedBlocksPerTick() : spec.cruiseSpeedBlocksPerTick();
        steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz), speed, spec.maxOperatingRadius(), false);
    }

    private void tickFighterStrafe(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (pendingRippleDrops > 0) {
            Entity t = targetUuid != null ? sl.getEntity(targetUuid) : null;
            setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = directionFromAngles(headingYawDeg, 0.0F);
            steerAndMove(sl, owner.position(), position().add(forward.scale(14.0)),
                    spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (rippleCooldownTicks > 0) {
                rippleCooldownTicks--;
                return;
            }
            if (t != null && t.isAlive() && !t.isSpectator()
                    && NavalCombatDamage.hasClearBlockLine(sl, this, position(), t.getBoundingBox().getCenter())) {
                float segDmg = spec.primaryBaseDamage() / Math.max(1, currentPassTotalDrops);
                if (unfitPenalty && random.nextFloat() < 0.25F) segDmg *= 0.85F;
                float refScale = AircraftSortieStateMath.salvoArmorReferenceScale(currentPassTotalDrops);
                if (t instanceof NavalAircraftEntity enemyPlane) {
                    enemyPlane.hurtAircraft(owner, segDmg, false);
                } else {
                    NavalCombatDamage.hurtWithAircraftDirect(sl, this, owner, t, segDmg, refScale, false);
                }
                sl.sendParticles(ParticleTypes.CRIT, t.getX(), t.getY() + 0.8, t.getZ(), 5, 0.3, 0.3, 0.3, 0.14);
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.72F, 1.65F);
            }
            pendingRippleDrops--;
            rippleDroppedSoFar++;
            rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (pendingRippleDrops <= 0) {
                completedPasses++;
                int reserve = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                        position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
                if (AircraftSortieStateMath.shouldEnterRegroup(completedPasses, spec.maxPasses(),
                        remainingAmmo, Math.max(1, spec.ammoPerEngagement()), fuelMb, reserve)
                        && resolveOrRetargetPlayerTarget(sl, owner, spec, false) != null) {
                    enterRegroupOrbit(spec.regroupOrbitTicks());
                } else {
                    revertFighterAfterStrafe(spec);
                }
            }
            return;
        }
        if (regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(sl, owner, spec, 18.0, false)) {
                revertFighterAfterStrafe(spec);
            }
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(sl, owner, spec, false);
        if (target == null || target.isUnderWater()
                || owner.position().distanceTo(target.position()) > AircraftBallisticsMath.STRAFE_MAX_LOCK_RANGE
                || !NavalCombatDamage.hasClearBlockLine(sl, this, position(), target.getBoundingBox().getCenter())) {
            revertFighterAfterStrafe(spec);
            return;
        }
        setFlightState(AircraftFlightState.ATTACK);
        Vec3 diveGoal = target.getBoundingBox().getCenter().add(0.0, 3.5, 0.0);
        steerAndMove(sl, owner.position(), diveGoal, spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        if (position().distanceTo(diveGoal) <= 9.0) {
            if (remainingAmmo >= spec.ammoPerEngagement()
                    && NavalCombatDamage.hasClearBlockLine(sl, this, position(), target.getBoundingBox().getCenter())) {
                remainingAmmo = Math.max(0, remainingAmmo - spec.ammoPerEngagement());
                entityData.set(DATA_AMMO_COUNT, remainingAmmo);
                currentPassTotalDrops = Math.max(1, spec.strafeBurstCount());
                pendingRippleDrops = currentPassTotalDrops;
                rippleDroppedSoFar = 0;
                rippleCooldownTicks = 0;
                return;
            }
            revertFighterAfterStrafe(spec);
        }
    }

    private void revertFighterAfterStrafe(AircraftCombatSpec spec) {
        targetUuid = null;
        completedPasses = 0;
        pendingRippleDrops = 0;
        regroupTicksRemaining = 0;
        entityData.set(DATA_TACTICAL_MODE, (byte) AircraftTacticalMode.CAP.ordinal());
        if (remainingAmmo < spec.ammoPerEngagement() || fuelMb < AircraftCombatSpec.RTB_FUEL_THRESHOLD_MB) {
            commandRtb();
        } else {
            setFlightState(AircraftFlightState.PATROL);
        }
    }

    private void executeFighterAirBurst(ServerLevel sl, ServerPlayer owner, Entity airEnemy, AircraftCombatSpec spec) {
        if (remainingAmmo < spec.ammoPerEngagement()) {
            commandRtb();
            return;
        }
        remainingAmmo = Math.max(0, remainingAmmo - spec.ammoPerEngagement());
        entityData.set(DATA_AMMO_COUNT, remainingAmmo);
        airCombatCooldownTicks = Math.max(10, spec.airCombatIntervalTicks());
        float dmg = spec.secondaryBaseDamage();
        if (airEnemy instanceof NavalAircraftEntity enemyPlane) {
            enemyPlane.hurtAircraft(owner, dmg, false);
        } else {
            NavalCombatDamage.hurtWithAircraftDirect(sl, this, owner, airEnemy, dmg, false);
        }
        sl.sendParticles(ParticleTypes.CRIT, airEnemy.getX(), airEnemy.getY() + 0.5, airEnemy.getZ(), 8, 0.3, 0.3, 0.3, 0.12);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.65F, 1.8F);
        if (remainingAmmo < spec.ammoPerEngagement()) {
            commandRtb();
        }
    }

    private void tickPlayerBomber(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (breakawayTicks > 0) {
            tickBreakawaySegment(sl, owner.position(), spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius());
            return;
        }
        boolean allowUnderwater = spec.aswDamageMultiplier() > 1.001F;
        if (pendingRippleDrops > 0) {
            setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = directionFromAngles(headingYawDeg, 0.0F);
            steerAndMove(sl, owner.position(), position().add(forward.scale(14.0)),
                    spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (rippleCooldownTicks > 0) {
                rippleCooldownTicks--;
                return;
            }
            if (remainingAmmo > 0) {
                Entity cur = targetUuid != null ? sl.getEntity(targetUuid) : null;
                Vec3 anchor = (cur != null && cur.isAlive()) ? cur.getBoundingBox().getCenter()
                        : (lastKnownTargetPos != null ? lastKnownTargetPos : position().add(forward.scale(6.0)));
                double scatterBase = 0.8 * dispersionMultiplier;
                double ox = (random.nextDouble() * 2.0 - 1.0) * scatterBase;
                double oz = (random.nextDouble() * 2.0 - 1.0) * scatterBase;
                Vec3 predicted = resolveBombGroundImpact(sl, anchor.add(ox, 0.0, oz), getY());
                boolean overWater = NavalCombatDamage.isWaterAt(sl, predicted);
                Vec3 right = wingLateralRightVec();
                Vec3 releasePos = position().add(right.scale(AircraftSortieStateMath.wingmanLateralOffset(rippleDroppedSoFar)))
                        .add(0.0, -0.45, 0.0);
                Vec3 bombVel = computeBombReleaseVelocity(releasePos, predicted, Math.max(0.85, spec.cruiseSpeedBlocksPerTick()));
                AerialBombEntity bomb = AerialBombEntity.createPlayer(
                        sl, owner, releasePos, bombVel,
                        spec.primaryBaseDamage(), spec.splashRadius(),
                        AircraftSortieStateMath.salvoArmorReferenceScale(currentPassTotalDrops),
                        spec.aswDamageMultiplier(),
                        AircraftSortieStateMath.isPrimaryTerrainBomb(rippleDroppedSoFar),
                        targetUuid, predicted, overWater);
                sl.addFreshEntity(bomb);
                remainingAmmo = Math.max(0, remainingAmmo - 1);
                entityData.set(DATA_AMMO_COUNT, remainingAmmo);
                if (rippleDroppedSoFar == 0) {
                    sl.playSound(null, getX(), getY(), getZ(),
                            com.lex0v0.piranport.registry.ModSounds.BOMB_DIVE.get(), SoundSource.PLAYERS, 0.88F, 1.0F);
                    firstStrikePassCompleted = true;
                }
            }
            rippleDroppedSoFar++;
            pendingRippleDrops--;
            rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (pendingRippleDrops <= 0 || remainingAmmo <= 0) {
                pendingRippleDrops = 0;
                finishPlayerAttackPass(sl, owner, spec, allowUnderwater, 18.0F, getY() + 2.5);
            }
            return;
        }
        if (regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(sl, owner, spec, 18.0, allowUnderwater)) {
                commandRtb();
            }
            return;
        }
        if (attackDropExecuted || remainingAmmo <= 0 || completedPasses >= spec.maxPasses()) {
            commandRtb();
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(sl, owner, spec, allowUnderwater);
        if (target == null) {
            commandRtb();
            return;
        }
        // 目标存活：若可见则刷新有效坐标，若进掩体遮挡则沿用最后有效位置空投。
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (NavalCombatDamage.hasClearBlockLine(sl, this, position(), targetCenter)) {
            lastKnownTargetPos = targetCenter;
        }
        Vec3 dropAnchor = lastKnownTargetPos != null ? lastKnownTargetPos : targetCenter;
        double cruiseY = resolveSafeCruiseY(sl, dropAnchor.x, dropAnchor.z, dropAnchor.y, spec.cruiseAltitudeAboveWater());
        approachTicks++;

        // 近距目标先绕飞侧向拉平切入点建立平飞航线，防止斜向上草率投弹或 2-tick 闪灭。
        Vec3 steerGoal = new Vec3(dropAnchor.x, cruiseY, dropAnchor.z);
        double horizDist = Math.hypot(getX() - dropAnchor.x, getZ() - dropAnchor.z);
        if (!setupEntryCompleted) {
            if (setupEntryPoint == null && approachTicks == 1 && horizDist < 20.0 && Math.abs(getY() - cruiseY) > 2.2) {
                setupEntryPoint = computeLateralSetupPoint(dropAnchor, owner.position(), 22.0, cruiseY, (sourceSlot & 1) == 0);
            }
            if (setupEntryPoint != null) {
                double entryDist = Math.hypot(getX() - setupEntryPoint.x, getZ() - setupEntryPoint.z);
                if (entryDist <= 7.0 || approachTicks >= 22 || Math.abs(getY() - cruiseY) <= 1.8 && horizDist >= 12.0) {
                    setupEntryCompleted = true;
                    setupEntryPoint = null;
                } else {
                    steerGoal = setupEntryPoint;
                }
            } else {
                setupEntryCompleted = true;
            }
        }

        setFlightState(AircraftFlightState.APPROACH);
        steerAndMove(sl, owner.position(), steerGoal, spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        horizDist = Math.hypot(getX() - dropAnchor.x, getZ() - dropAnchor.z);
        double releaseY = getY() - 0.45;
        int estFallTicks = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                releaseY, dropAnchor.y, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY);
        double leadDist = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.bombReleaseLeadDistance(
                spec.cruiseSpeedBlocksPerTick() * 0.48, estFallTicks);
        double releaseRadius = Math.max(5.5, Math.min(14.0, leadDist + 1.5));
        Vec3 curVel = getDeltaMovement();
        double velHoriz = Math.hypot(curVel.x, curVel.z);
        boolean headingInbound = horizDist <= 5.5 || (velHoriz > 1.0E-4
                && ((dropAnchor.x - getX()) * curVel.x + (dropAnchor.z - getZ()) * curVel.z) / (horizDist * velHoriz) > 0.35);
        boolean altitudeReady = Math.abs(getY() - cruiseY) <= 2.4 && tickCount >= 8;
        if (setupEntryCompleted && horizDist <= releaseRadius && headingInbound && (altitudeReady || approachTicks >= 45)) {
            int alive = AircraftSortieStateMath.alivePlanes(battleHp, perPlaneHp, maxWingmenCount);
            int dropCount = AircraftSortieStateMath.actualPassDropCount(
                    role(), remainingAmmo, spec.dropPerPass(), alive, spec.maxVisualWingmen());
            if (dropCount > 0) {
                currentPassTotalDrops = dropCount;
                pendingRippleDrops = dropCount;
                rippleDroppedSoFar = 0;
                rippleCooldownTicks = 0;
                setFlightState(AircraftFlightState.ATTACK);
            } else {
                attackDropExecuted = true;
                startBreakaway(11, (sourceSlot & 1) == 0 ? 18.0F : -18.0F, cruiseY + 2.5);
            }
        }
    }

    private static Vec3 computeBombReleaseVelocity(Vec3 releasePos, Vec3 predictedImpact, double maxHorizSpeed) {
        int fallTicks = Math.max(1, com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                releasePos.y, predictedImpact.y, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY));
        double vx = (predictedImpact.x - releasePos.x) / fallTicks;
        double vz = (predictedImpact.z - releasePos.z) / fallTicks;
        double h = Math.hypot(vx, vz);
        if (h > maxHorizSpeed && h > 1.0E-6) {
            double s = maxHorizSpeed / h;
            vx *= s;
            vz *= s;
        }
        return new Vec3(vx, AerialBombEntity.INITIAL_DROP_VY, vz);
    }

    private void tickPlayerTorpedoBomber(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        if (breakawayTicks > 0) {
            tickBreakawaySegment(sl, owner.position(), spec.boostSpeedBlocksPerTick(), spec.maxOperatingRadius());
            return;
        }
        if (pendingRippleDrops > 0) {
            setFlightState(AircraftFlightState.ATTACK);
            Vec3 forward = directionFromAngles(headingYawDeg, 0.0F);
            steerAndMove(sl, owner.position(), position().add(forward.scale(14.0)),
                    spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
            if (rippleCooldownTicks > 0) {
                rippleCooldownTicks--;
                return;
            }
            if (remainingAmmo > 0) {
                Entity cur = targetUuid != null ? sl.getEntity(targetUuid) : null;
                Vec3 aimTarget = (cur != null && cur.isAlive()) ? cur.getBoundingBox().getCenter()
                        : (lastKnownTargetPos != null ? lastKnownTargetPos : position().add(forward.scale(14.0)));
                Vec3 toTarget = aimTarget.subtract(position());
                Vec3 baseDir = new Vec3(toTarget.x, -0.28, toTarget.z).normalize();
                double yawSpreadDeg = 3.0 * dispersionMultiplier;
                double fanDeg = currentPassTotalDrops <= 1 ? 0.0
                        : ((rippleDroppedSoFar - (currentPassTotalDrops - 1) * 0.5) * yawSpreadDeg * 1.4);
                double rad = Math.toRadians(fanDeg);
                double cos = Math.cos(rad);
                double sin = Math.sin(rad);
                Vec3 dir = new Vec3(baseDir.x * cos - baseDir.z * sin, baseDir.y, baseDir.x * sin + baseDir.z * cos).normalize();
                WeaponCombatSpec torpSpec = WeaponCombatCatalog.find(spec.equipmentId()).orElse(null);
                float ignore = torpSpec != null && torpSpec.apArmorIgnore() > 0.0F
                        ? torpSpec.apArmorIgnore() : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
                Vec3 right = wingLateralRightVec();
                Vec3 dropPos = position().add(right.scale(AircraftSortieStateMath.wingmanLateralOffset(rippleDroppedSoFar)))
                        .add(0.0, -0.5, 0.0);
                NavalTorpedoEntity torpedo = NavalTorpedoEntity.createAirDropped(
                        sl, owner, dropPos, dir, torpSpec, spec.primaryBaseDamage(),
                        ignore, AircraftSortieStateMath.salvoArmorReferenceScale(currentPassTotalDrops),
                        AircraftSortieStateMath.isPrimaryTerrainBomb(rippleDroppedSoFar), targetUuid);
                sl.addFreshEntity(torpedo);
                remainingAmmo = Math.max(0, remainingAmmo - 1);
                entityData.set(DATA_AMMO_COUNT, remainingAmmo);
                if (rippleDroppedSoFar == 0) {
                    sl.playSound(null, getX(), getY(), getZ(),
                            com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.PLAYERS, 0.88F, 1.05F);
                    firstStrikePassCompleted = true;
                }
            }
            rippleDroppedSoFar++;
            pendingRippleDrops--;
            rippleCooldownTicks = Math.max(0, spec.rippleIntervalTicks() - 1);
            if (pendingRippleDrops <= 0 || remainingAmmo <= 0) {
                pendingRippleDrops = 0;
                finishPlayerAttackPass(sl, owner, spec, false, 24.0F, getY() + 4.5);
            }
            return;
        }
        if (regroupTicksRemaining > 0) {
            if (!tickRegroupOrbit(sl, owner, spec, 24.0, false)) {
                commandRtb();
            }
            return;
        }
        if (attackDropExecuted || remainingAmmo <= 0 || completedPasses >= spec.maxPasses()) {
            commandRtb();
            return;
        }
        Entity target = resolveOrRetargetPlayerTarget(sl, owner, spec, false);
        if (target == null) {
            commandRtb();
            return;
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (NavalCombatDamage.hasClearBlockLine(sl, this, position(), targetCenter)) {
            lastKnownTargetPos = targetCenter;
        }
        Vec3 aimTarget = lastKnownTargetPos != null ? lastKnownTargetPos : targetCenter;
        Vec3 fromTarget = position().subtract(aimTarget);
        Vec3 horizFrom = new Vec3(fromTarget.x, 0.0, fromTarget.z);
        if (horizFrom.lengthSqr() < 1.0E-4) {
            horizFrom = owner.position().subtract(aimTarget).multiply(1.0, 0.0, 1.0);
        }
        Vec3 approachDir = horizFrom.lengthSqr() > 1.0E-4 ? horizFrom.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 releaseStandOff = aimTarget.add(approachDir.scale(15.0));
        double skimY = resolveSafeCruiseY(sl, releaseStandOff.x, releaseStandOff.z, aimTarget.y, spec.cruiseAltitudeAboveWater());
        Vec3 steerGoal = new Vec3(releaseStandOff.x, skimY, releaseStandOff.z);
        approachTicks++;

        double distToTarget = Math.hypot(getX() - aimTarget.x, getZ() - aimTarget.z);
        if (!setupEntryCompleted) {
            if (setupEntryPoint == null && approachTicks == 1 && distToTarget < 22.0) {
                setupEntryPoint = computeLateralSetupPoint(aimTarget, owner.position(), 26.0, skimY, (sourceSlot & 1) == 0);
            }
            if (setupEntryPoint != null) {
                double entryDist = Math.hypot(getX() - setupEntryPoint.x, getZ() - setupEntryPoint.z);
                if (entryDist <= 7.5 || approachTicks >= 24) {
                    setupEntryCompleted = true;
                    setupEntryPoint = null;
                } else {
                    steerGoal = setupEntryPoint;
                }
            } else {
                setupEntryCompleted = true;
            }
        }

        setFlightState(AircraftFlightState.APPROACH);
        steerAndMove(sl, owner.position(), steerGoal, spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);

        distToTarget = Math.hypot(getX() - aimTarget.x, getZ() - aimTarget.z);
        float yawToTarget = (float) (Mth.atan2(-(aimTarget.x - getX()), aimTarget.z - getZ()) * Mth.RAD_TO_DEG);
        float headingErr = Math.abs(Mth.wrapDegrees(yawToTarget - headingYawDeg));
        boolean linedUp = tickCount >= 8 && Math.abs(getY() - skimY) <= 2.2 && headingErr <= 42.0F;
        if (setupEntryCompleted && distToTarget <= 21.0 && (linedUp || approachTicks >= 45)) {
            int alive = AircraftSortieStateMath.alivePlanes(battleHp, perPlaneHp, maxWingmenCount);
            int dropCount = AircraftSortieStateMath.actualPassDropCount(
                    role(), remainingAmmo, spec.dropPerPass(), alive, spec.maxVisualWingmen());
            if (dropCount > 0) {
                currentPassTotalDrops = dropCount;
                pendingRippleDrops = dropCount;
                rippleDroppedSoFar = 0;
                rippleCooldownTicks = 0;
                setFlightState(AircraftFlightState.ATTACK);
            } else {
                attackDropExecuted = true;
                startBreakaway(11, (sourceSlot & 1) == 0 ? 24.0F : -24.0F, skimY + 4.5);
            }
        }
    }

    private void finishPlayerAttackPass(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec,
                                        boolean allowUnderwater, float breakawayYawAbs, double climbY) {
        completedPasses++;
        int reserve = AircraftSortieStateMath.dynamicRtbFuelReserveMb(
                position().distanceTo(owner.position()), spec.cruiseSpeedBlocksPerTick());
        boolean canRegroup = AircraftSortieStateMath.shouldEnterRegroup(
                completedPasses, spec.maxPasses(), remainingAmmo, 1, fuelMb, reserve)
                && resolveOrRetargetPlayerTarget(sl, owner, spec, allowUnderwater) != null;
        if (canRegroup) {
            enterRegroupOrbit(spec.regroupOrbitTicks());
        } else {
            attackDropExecuted = true;
            startBreakaway(11, (sourceSlot & 1) == 0 ? breakawayYawAbs : -breakawayYawAbs, climbY);
        }
    }

    private void enterRegroupOrbit(int orbitTicks) {
        this.regroupTicksRemaining = Math.max(10, orbitTicks);
        setFlightState(AircraftFlightState.REGROUP);
    }

    private boolean tickRegroupOrbit(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec,
                                     double orbitRadius, boolean allowUnderwater) {
        Entity target = resolveOrRetargetPlayerTarget(sl, owner, spec, allowUnderwater);
        if (target == null) return false;
        Vec3 anchor = target.getBoundingBox().getCenter();
        lastKnownTargetPos = anchor;
        setFlightState(AircraftFlightState.REGROUP);
        orbitAngleRad = (orbitAngleRad + ((sourceSlot & 1) == 0 ? 0.11F : -0.11F)) % Mth.TWO_PI;
        double gx = anchor.x + Math.cos(orbitAngleRad) * orbitRadius;
        double gz = anchor.z + Math.sin(orbitAngleRad) * orbitRadius;
        double gy = resolveSafeCruiseY(sl, gx, gz, anchor.y, spec.cruiseAltitudeAboveWater() + 1.5);
        steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz),
                spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
        regroupTicksRemaining--;
        if (regroupTicksRemaining <= 0) {
            approachTicks = 0;
            setupEntryCompleted = true;
            setFlightState(AircraftFlightState.APPROACH);
        }
        return true;
    }

    // 目标存活则沿用；死亡/失格时在 min(autoRetargetRadius, 32m) 已加载区块内自动转火最近合法敌方（绝不惹未仇恨中立生物）。
    private @Nullable Entity resolveOrRetargetPlayerTarget(ServerLevel sl, ServerPlayer owner,
                                                           AircraftCombatSpec spec, boolean allowUnderwater) {
        Entity current = targetUuid != null ? sl.getEntity(targetUuid) : null;
        if (current != null && current.isAlive() && !current.isSpectator()
                && current.level().dimension() == sl.dimension()
                && !NavalCombatDamage.isFriendlyOrImmune(current, owner)
                && (allowUnderwater || !current.isUnderWater())) {
            return current;
        }
        double radius = Math.min(spec.autoRetargetRadius(), AircraftSortieStateMath.DEFAULT_AUTO_RETARGET_RADIUS);
        if (radius <= 0.5) return null;
        Vec3 center = lastKnownTargetPos != null ? lastKnownTargetPos : position();
        if (!NavalCombatDamage.isChunkLoaded(sl, center.x, center.z)) return null;
        boolean weaponsFree = PlayerRiggingRules.isWeaponsFreeMode(owner);
        AABB box = AABB.ofSize(center, radius * 2.0, radius, radius * 2.0);
        Entity best = null;
        double bestDistSqr = radius * radius;
        for (Entity cand : sl.getEntities(this, box, e ->
                NavalCombatDamage.isValidCombatAirTarget(e, owner, null,
                        NavalCombatDamage.AirTargetContext.SY1_SURFACE_LOCK, weaponsFree)
                        && (allowUnderwater || !e.isUnderWater()))) {
            if (!NavalCombatDamage.isChunkLoaded(sl, cand.getX(), cand.getZ())) continue;
            double d2 = cand.position().distanceToSqr(center);
            if (d2 < bestDistSqr && cand.position().distanceTo(owner.position()) <= spec.maxOperatingRadius()) {
                bestDistSqr = d2;
                best = cand;
            }
        }
        if (best != null) {
            targetUuid = best.getUUID();
            lastKnownTargetPos = best.getBoundingBox().getCenter();
            return best;
        }
        return null;
    }

    private Vec3 wingLateralRightVec() {
        float yawRad = headingYawDeg * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yawRad);
        double fz = Mth.cos(yawRad);
        return new Vec3(-fz, 0.0, fx);
    }

    private void startBreakaway(int ticks, float yawOffsetDeg, double climbY) {
        this.breakawayTicks = ticks;
        this.breakawayYawDeg = Mth.wrapDegrees(this.headingYawDeg + yawOffsetDeg);
        this.breakawayTargetY = climbY;
        setFlightState(AircraftFlightState.ATTACK);
    }

    private void tickBreakawaySegment(ServerLevel sl, Vec3 carrierPos, float speed, double maxRadius) {
        Vec3 forward = directionFromAngles(breakawayYawDeg, 0.0F);
        Vec3 goal = new Vec3(getX() + forward.x * 16.0, breakawayTargetY, getZ() + forward.z * 16.0);
        steerAndMove(sl, carrierPos, goal, speed, maxRadius + 16.0, false);
        breakawayTicks--;
        if (breakawayTicks <= 0) {
            commandRtb();
        }
    }

    private static Vec3 computeLateralSetupPoint(Vec3 targetPos, Vec3 carrierPos, double radius, double altitudeY, boolean rightSide) {
        Vec3 dir = new Vec3(targetPos.x - carrierPos.x, 0.0, targetPos.z - carrierPos.z);
        if (dir.lengthSqr() < 1.0E-4) dir = new Vec3(0.0, 0.0, 1.0);
        else dir = dir.normalize();
        Vec3 side = rightSide ? new Vec3(-dir.z, 0.0, dir.x) : new Vec3(dir.z, 0.0, -dir.x);
        // 落在目标侧后方约 45° 位置，迫使机群先爬升/拉平并拐入正对目标的平飞进近航线。
        Vec3 offset = side.scale(radius * 0.80).add(dir.scale(-radius * 0.55));
        return new Vec3(targetPos.x + offset.x, altitudeY, targetPos.z + offset.z);
    }

    private void tickPlayerRecon(ServerLevel sl, ServerPlayer owner, AircraftCombatSpec spec) {
        setFlightState(AircraftFlightState.PATROL);
        Vec3 anchor;
        if (targetUuid != null) {
            Entity t = sl.getEntity(targetUuid);
            if (t != null && t.isAlive() && t.level().dimension() == sl.dimension()) {
                anchor = t.position();
            } else {
                targetUuid = null;
                anchor = reconStationPos != null ? reconStationPos : owner.position();
            }
        } else if (reconStationPos != null) {
            anchor = reconStationPos;
        } else {
            anchor = owner.position().add(smoothedOwnerVel.scale(8.0));
        }

        // 限制彩云哨位不超过最大离舰半径 128 格。
        Vec3 offset = anchor.subtract(owner.position());
        double horizDist = Math.hypot(offset.x, offset.z);
        if (horizDist > spec.maxOperatingRadius() - 4.0) {
            double scale = (spec.maxOperatingRadius() - 4.0) / horizDist;
            anchor = new Vec3(owner.getX() + offset.x * scale, anchor.y, owner.getZ() + offset.z * scale);
        }

        orbitAngleRad = (orbitAngleRad + 0.055F) % Mth.TWO_PI;
        double gx = anchor.x + Math.cos(orbitAngleRad) * 9.0;
        double gz = anchor.z + Math.sin(orbitAngleRad) * 9.0;
        double gy = resolveSafeCruiseY(sl, gx, gz, owner.getY(), spec.cruiseAltitudeAboveWater());
        steerAndMove(sl, owner.position(), new Vec3(gx, gy, gz), spec.cruiseSpeedBlocksPerTick(), spec.maxOperatingRadius(), false);
    }

    private void tickAbyssalAircraft(ServerLevel sl) {
        if (sl.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL || ownerUuid == null) {
            terminateOnce(TerminationCause.OWNER_INVALID);
            return;
        }
        Entity carrierEnt = sl.getEntity(ownerUuid);
        if (!(carrierEnt instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier)
                || !(carrier instanceof com.lex0v0.piranport.content.entity.abyssal.AbyssalCarrierHost)
                || !carrier.isAlive() || carrier.isNoAi()) {
            terminateOnce(TerminationCause.OWNER_INVALID);
            return;
        }
        abyssalPatrolRemainingTicks--;
        if (abyssalPatrolRemainingTicks <= 0) {
            commandRtb();
        }
        if (isReturningToBase()) {
            Vec3 home = carrier.position().add(0.0, 2.2, 0.0);
            if (position().distanceTo(home) <= 4.5) {
                terminateOnce(TerminationCause.RTB_LANDED);
                return;
            }
            steerAndMove(sl, carrier.position(), home, 1.45F, 128.0, true);
            return;
        }

        AircraftRole currentRole = role();
        if (currentRole == AircraftRole.FIGHTER) {
            // 深海护航机：优先拦截附近玩家飞机，否则在母舰上方警戒盘旋。
            Entity enemyPlane = findAbyssalEscortTarget(sl, carrier, 44.0);
            if (enemyPlane != null) {
                setFlightState(AircraftFlightState.ATTACK);
                steerAndMove(sl, carrier.position(), enemyPlane.getBoundingBox().getCenter(),
                        abyssalSpeed, 96.0, false);
                if (position().distanceTo(enemyPlane.getBoundingBox().getCenter()) <= 9.0 && airCombatCooldownTicks <= 0) {
                    airCombatCooldownTicks = 30;
                    if (enemyPlane instanceof NavalAircraftEntity p) {
                        p.hurtAircraft(this, carrier, Math.max(1.0F, abyssalDamage), true);
                    }
                    sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 0.65F, 1.4F);
                }
                return;
            }
            setFlightState(AircraftFlightState.PATROL);
            orbitAngleRad = (orbitAngleRad + 0.075F) % Mth.TWO_PI;
            double gx = carrier.getX() + Math.cos(orbitAngleRad) * 14.0;
            double gz = carrier.getZ() + Math.sin(orbitAngleRad) * 14.0;
            double gy = resolveSafeCruiseY(sl, gx, gz, carrier.getY(), 12.0);
            steerAndMove(sl, carrier.position(), new Vec3(gx, gy, gz), abyssalSpeed, 96.0, false);
            return;
        }

        if (currentRole == AircraftRole.RECONNAISSANCE) {
            // 深海前出侦察机：高空 16 格巡弋目标/前出海域，仅对具真实空对地无遮挡视线且未隐匿脱距的目标上报至所属编队态势板。
            setFlightState(AircraftFlightState.PATROL);
            Entity target = targetUuid != null ? sl.getEntity(targetUuid) : null;
            if (tickCount % 10 == 0 && carrier instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity carrierShip) {
                var squad = carrierShip.activeSquad(sl);
                if (squad != null && squad.state() == com.lex0v0.piranport.domain.abyssal.AbyssalSquadState.ACTIVE) {
                    boolean reportedTracked = false;
                    if (target instanceof LivingEntity livingTarget && livingTarget.isAlive()
                            && !livingTarget.isSpectator()
                            && !(livingTarget instanceof ServerPlayer spCheck && spCheck.isCreative())) {
                        boolean stealthed = livingTarget instanceof ServerPlayer sp
                                && com.lex0v0.piranport.rigging.RiggingTransformRules.isSubmarineStealthed(sp);
                        double maxDetect = stealthed ? 18.0 : 64.0;
                        if (distanceToSqr(livingTarget) <= maxDetect * maxDetect
                                && NavalCombatDamage.hasClearBlockLine(sl, this, position(), livingTarget.getEyePosition())) {
                            boolean sub = livingTarget.isUnderWater() || stealthed;
                            squad.reportContact(getUUID(), livingTarget, sub, sl.getGameTime());
                            lastKnownTargetPos = livingTarget.position();
                            reportedTracked = true;
                        } else {
                            targetUuid = null;
                            target = null;
                        }
                    }
                    if (!reportedTracked) {
                        for (ServerPlayer sp : sl.players()) {
                            if (!sp.isAlive() || sp.isCreative() || sp.isSpectator()) continue;
                            boolean stealthed = com.lex0v0.piranport.rigging.RiggingTransformRules.isSubmarineStealthed(sp);
                            double maxRange = stealthed ? 18.0 : 48.0;
                            if (distanceToSqr(sp) <= maxRange * maxRange
                                    && NavalCombatDamage.hasClearBlockLine(sl, this, position(), sp.getEyePosition())) {
                                squad.reportContact(getUUID(), sp, sp.isUnderWater() || stealthed, sl.getGameTime());
                                targetUuid = sp.getUUID();
                                lastKnownTargetPos = sp.position();
                                target = sp;
                                break;
                            }
                        }
                    }
                }
            }
            Vec3 anchor = target != null && target.isAlive()
                    ? carrier.position().lerp(target.position(), 0.65)
                    : (lastKnownTargetPos != null ? lastKnownTargetPos : carrier.position());
            orbitAngleRad = (orbitAngleRad + 0.055F) % Mth.TWO_PI;
            double gx = anchor.x + Math.cos(orbitAngleRad) * 16.0;
            double gz = anchor.z + Math.sin(orbitAngleRad) * 16.0;
            double gy = resolveSafeCruiseY(sl, gx, gz, carrier.getY(), 16.0);
            steerAndMove(sl, carrier.position(), new Vec3(gx, gy, gz), abyssalSpeed, 112.0, false);
            return;
        }

        // 深海攻击机/鱼雷机：越顶脱离段完毕后平滑掉头返航。
        if (breakawayTicks > 0) {
            tickBreakawaySegment(sl, carrier.position(), Math.max(1.25F, abyssalSpeed * 1.15F), 112.0);
            return;
        }

        Entity target = targetUuid != null ? sl.getEntity(targetUuid) : null;
        if (target == null || !target.isAlive() || target.isSpectator()
                || (target instanceof ServerPlayer sp && sp.isCreative())) {
            commandRtb();
            return;
        }
        Vec3 targetCenter = target.getBoundingBox().getCenter();

        if (currentRole == AircraftRole.TORPEDO_BOMBER) {
            if (pendingRippleDrops > 0) {
                setFlightState(AircraftFlightState.ATTACK);
                Vec3 fwd = directionFromAngles(headingYawDeg, 0.0F);
                steerAndMove(sl, carrier.position(), position().add(fwd.scale(14.0)), abyssalSpeed, 112.0, false);
                if (rippleCooldownTicks > 0) { rippleCooldownTicks--; return; }
                Vec3 aimHoriz = new Vec3(targetCenter.x - getX(), 0.0, targetCenter.z - getZ());
                Vec3 baseDir = aimHoriz.lengthSqr() > 1.0E-4
                        ? new Vec3(aimHoriz.normalize().x, -0.35, aimHoriz.normalize().z).normalize()
                        : new Vec3(0.0, -0.35, 1.0).normalize();
                double spreadDeg = currentPassTotalDrops <= 1 ? 0.0
                        : ((rippleDroppedSoFar - (currentPassTotalDrops - 1) * 0.5) * 6.0);
                AbyssalFriendlyFireSpec ffSpec = new AbyssalFriendlyFireSpec(friendlyFireMode, friendlyFireDamageMultiplier);
                Vec3 dropPos = position().add(wingLateralRightVec().scale(
                        AircraftSortieStateMath.wingmanLateralOffset(rippleDroppedSoFar))).add(0.0, -0.6, 0.0);
                NavalTorpedoEntity torp = NavalTorpedoEntity.createHostile(
                        sl, carrier, dropPos, baseDir.yRot((float) Math.toRadians(spreadDeg)),
                        Math.max(4.0F, abyssalDamage), 0.78F, false, false, null,
                        95, 1.0, ffSpec, allowTerrainDestruction && AircraftSortieStateMath.isPrimaryTerrainBomb(rippleDroppedSoFar));
                sl.addFreshEntity(torp);
                if (rippleDroppedSoFar == 0) {
                    sl.playSound(null, getX(), getY(), getZ(),
                            com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.HOSTILE, 0.9F, 0.95F);
                }
                rippleDroppedSoFar++;
                pendingRippleDrops--;
                rippleCooldownTicks = 3;
                if (pendingRippleDrops <= 0) {
                    completedPasses = 1;
                    attackDropExecuted = true;
                    startBreakaway(10, 22.0F, getY() + 4.5);
                }
                return;
            }
            // 深海鱼雷机（强制 maxPasses=1）：低空 4.5 格抵近目标 4t 错峰空投敌方直航雷后拉起返航。
            double gy = resolveSafeCruiseY(sl, targetCenter.x, targetCenter.z, targetCenter.y, 4.5);
            setFlightState(AircraftFlightState.APPROACH);
            steerAndMove(sl, carrier.position(), new Vec3(targetCenter.x, gy, targetCenter.z),
                    abyssalSpeed, 112.0, false);
            double horizDist = Math.hypot(getX() - targetCenter.x, getZ() - targetCenter.z);
            if (tickCount >= 8 && horizDist <= 16.0 && !attackDropExecuted) {
                currentPassTotalDrops = Math.max(1, abyssalPayloadCount);
                pendingRippleDrops = currentPassTotalDrops;
                rippleDroppedSoFar = 0;
                rippleCooldownTicks = 0;
                setFlightState(AircraftFlightState.ATTACK);
            }
            return;
        }

        if (pendingRippleDrops > 0) {
            setFlightState(AircraftFlightState.ATTACK);
            Vec3 fwd = directionFromAngles(headingYawDeg, 0.0F);
            steerAndMove(sl, carrier.position(), position().add(fwd.scale(14.0)), abyssalSpeed, 112.0, false);
            if (rippleCooldownTicks > 0) { rippleCooldownTicks--; return; }
            AbyssalFriendlyFireSpec ffSpec = new AbyssalFriendlyFireSpec(friendlyFireMode, friendlyFireDamageMultiplier);
            double ox = (random.nextDouble() * 2.0 - 1.0) * 1.1;
            double oz = (random.nextDouble() * 2.0 - 1.0) * 1.1;
            Vec3 predicted = resolveBombGroundImpact(sl, targetCenter.add(ox, 0.0, oz), getY());
            boolean overWater = NavalCombatDamage.isWaterAt(sl, predicted);
            Vec3 releasePos = position().add(wingLateralRightVec().scale(
                    AircraftSortieStateMath.wingmanLateralOffset(rippleDroppedSoFar))).add(0.0, -0.45, 0.0);
            Vec3 bombVel = computeBombReleaseVelocity(releasePos, predicted, Math.max(0.85, abyssalSpeed));
            AerialBombEntity bomb = AerialBombEntity.createHostile(
                    sl, carrier, releasePos, bombVel,
                    Math.max(1.0F, abyssalDamage), Math.max(1.0F, abyssalSplashRadius),
                    AircraftSortieStateMath.salvoArmorReferenceScale(currentPassTotalDrops),
                    ffSpec, allowTerrainDestruction && AircraftSortieStateMath.isPrimaryTerrainBomb(rippleDroppedSoFar),
                    predicted, overWater);
            sl.addFreshEntity(bomb);
            if (rippleDroppedSoFar == 0) {
                sl.playSound(null, getX(), getY(), getZ(),
                        com.lex0v0.piranport.registry.ModSounds.BOMB_DIVE.get(), SoundSource.HOSTILE, 0.90F, 0.95F);
            }
            rippleDroppedSoFar++;
            pendingRippleDrops--;
            rippleCooldownTicks = 2;
            if (pendingRippleDrops <= 0) {
                completedPasses = 1;
                attackDropExecuted = true;
                startBreakaway(10, 20.0F, getY() + 2.5);
            }
            return;
        }
        // 深海轰炸机（强制 maxPasses=1）：3t 错峰抛投物理航空炸弹，随后越顶脱离返航。
        double gy = resolveSafeCruiseY(sl, targetCenter.x, targetCenter.z, targetCenter.y, 10.0);
        setFlightState(AircraftFlightState.APPROACH);
        steerAndMove(sl, carrier.position(), new Vec3(targetCenter.x, gy, targetCenter.z),
                abyssalSpeed, 112.0, false);
        double abHorizDist = Math.hypot(getX() - targetCenter.x, getZ() - targetCenter.z);
        int abFallTicks = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                getY() - 0.45, targetCenter.y, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY);
        double abLead = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.bombReleaseLeadDistance(
                abyssalSpeed * 0.48, abFallTicks);
        double abReleaseRadius = Math.max(5.5, Math.min(14.0, abLead + 1.5));
        Vec3 abVel = getDeltaMovement();
        double abVelH = Math.hypot(abVel.x, abVel.z);
        boolean abInbound = abHorizDist <= 5.5 || (abVelH > 1.0E-4
                && ((targetCenter.x - getX()) * abVel.x + (targetCenter.z - getZ()) * abVel.z) / (abHorizDist * abVelH) > 0.35);
        if (tickCount >= 8 && abHorizDist <= abReleaseRadius && abInbound && !attackDropExecuted) {
            currentPassTotalDrops = Math.max(1, abyssalPayloadCount);
            pendingRippleDrops = currentPassTotalDrops;
            rippleDroppedSoFar = 0;
            rippleCooldownTicks = 0;
            setFlightState(AircraftFlightState.ATTACK);
        }
    }

    // 定翼机有限转弯速率与俯仰平滑控制：实时推导压坡度机翼滚转角（Roll），杜绝折线急拐与原地 180° 折返。
    private void steerAndMove(ServerLevel sl, Vec3 carrierPos, Vec3 desiredPoint,
                              float speed, double maxRadius, boolean isRtb) {
        Vec3 delta = desiredPoint.subtract(position());
        double dist = delta.length();
        if (dist < 1.0E-4) {
            updateBankRoll(0.0F);
            return;
        }
        float desiredYaw = (float) (Mth.atan2(-delta.x, delta.z) * Mth.RAD_TO_DEG);
        float desiredPitch = Mth.clamp((float) (-Mth.atan2(delta.y, delta.horizontalDistance()) * Mth.RAD_TO_DEG), -38.0F, 38.0F);
        if (!hasHeading) {
            headingYawDeg = Mth.wrapDegrees(desiredYaw);
            headingPitchDeg = desiredPitch;
            hasHeading = true;
        }

        float maxYawRate;
        if (isRtb && dist < 16.0) {
            maxYawRate = 36.0F;
        } else if (role() == AircraftRole.FIGHTER) {
            maxYawRate = 18.0F;
        } else {
            maxYawRate = 13.0F;
        }
        float yawDiff = Mth.wrapDegrees(desiredYaw - headingYawDeg);
        float appliedYawDelta = Mth.clamp(yawDiff, -maxYawRate, maxYawRate);
        headingYawDeg = Mth.wrapDegrees(headingYawDeg + appliedYawDelta);

        float maxPitchRate = isRtb && dist < 16.0 ? 22.0F : 9.0F;
        float pitchDiff = desiredPitch - headingPitchDeg;
        headingPitchDeg = Mth.clamp(headingPitchDeg + Mth.clamp(pitchDiff, -maxPitchRate, maxPitchRate), -38.0F, 38.0F);

        float targetBankRoll = Mth.clamp(-appliedYawDelta * 2.8F, -42.0F, 42.0F);
        updateBankRoll(targetBankRoll);

        Vec3 dir = directionFromAngles(headingYawDeg, headingPitchDeg);
        double actualSpeed = isRtb && dist < speed ? dist : speed;
        Vec3 step = dir.scale(actualSpeed);
        moveWithWingSpanGuard(sl, carrierPos, step, isRtb ? maxRadius + 64.0 : maxRadius);
    }

    private void updateBankRoll(float targetRoll) {
        smoothedBankRollDeg = Mth.lerp(0.45F, smoothedBankRollDeg, targetRoll);
        if (Math.abs(smoothedBankRollDeg - entityData.get(DATA_BANK_ROLL)) > 1.2F
                || (Math.abs(smoothedBankRollDeg) < 0.5F && entityData.get(DATA_BANK_ROLL) != 0.0F)) {
            entityData.set(DATA_BANK_ROLL, Math.abs(smoothedBankRollDeg) < 0.5F ? 0.0F : smoothedBankRollDeg);
        }
    }

    private static Vec3 directionFromAngles(float yawDeg, float pitchDeg) {
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        float pitchRad = pitchDeg * Mth.DEG_TO_RAD;
        float cosPitch = Mth.cos(pitchRad);
        return new Vec3(-Mth.sin(yawRad) * cosPitch, -Mth.sin(pitchRad), Mth.cos(yawRad) * cosPitch);
    }

    private void moveWithWingSpanGuard(ServerLevel sl, Vec3 carrierPos, Vec3 step, double maxRadius) {
        Vec3 start = position();
        Vec3 next = start.add(step);
        var chunkSource = sl.getChunkSource();
        boolean chunksReady = AircraftBallisticsMath.allWingSpanChunksMatch(
                start.x, start.z, next.x, next.z,
                AircraftBallisticsMath.WINGSPAN_HALF_RADIUS,
                (cx, cz) -> chunkSource.getChunkNow(cx, cz) != null);
        if (!chunksReady) {
            if (!isReturningToBase()) {
                commandRtb();
            } else {
                // 返航途中若边缘区块未加载，停步朝母舰方向待命或由母舰距离清算。
                setDeltaMovement(Vec3.ZERO);
            }
            return;
        }
        double nextCarrierDist = Math.hypot(next.x - carrierPos.x, next.z - carrierPos.z);
        if (!isReturningToBase() && nextCarrierDist > maxRadius) {
            commandRtb();
            return;
        }
        setDeltaMovement(step);
        setPos(next.x, next.y, next.z);
        syncRotationFromVelocity(step);
    }

    private void syncRotationFromVelocity(Vec3 vel) {
        if (vel.lengthSqr() < 1.0E-6) return;
        float yaw = (float) (Mth.atan2(-vel.x, vel.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(vel.y, vel.horizontalDistance()) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        setXRot(Mth.clamp(pitch, -65.0F, 65.0F));
    }

    private void updateOwnerVelocity(Vec3 currentOwnerPos) {
        if (lastOwnerPos == null) {
            lastOwnerPos = currentOwnerPos;
            smoothedOwnerVel = Vec3.ZERO;
            return;
        }
        Vec3 delta = currentOwnerPos.subtract(lastOwnerPos);
        lastOwnerPos = currentOwnerPos;
        if (delta.lengthSqr() > 16.0) {
            smoothedOwnerVel = Vec3.ZERO;
            return;
        }
        smoothedOwnerVel = smoothedOwnerVel.scale(0.5).add(delta.scale(0.5));
    }

    private @Nullable NavalAircraftEntity resolveEscortWave(ServerLevel sl, ServerPlayer owner) {
        if (escortingWaveUuid != null) {
            Entity existing = sl.getEntity(escortingWaveUuid);
            if (existing instanceof NavalAircraftEntity wave && !wave.isTerminated() && !wave.isReturningToBase()
                    && !wave.isHostile() && owner.getUUID().equals(wave.ownerUuid()) && wave.role().isAttackWave()) {
                return wave;
            }
            escortingWaveUuid = null;
        }
        PlayerRiggingData data = owner.getData(ModAttachments.PLAYER_RIGGING);
        NavalAircraftEntity newest = null;
        int newestAge = Integer.MAX_VALUE;
        for (int slot = 0; slot < PlayerRiggingData.WEAPON_WARMUP_SLOTS; slot++) {
            UUID id = data.activeSortieEntityUuid(slot);
            if (id == null || id.equals(getUUID())) continue;
            Entity ent = sl.getEntity(id);
            if (ent instanceof NavalAircraftEntity wave && !wave.isTerminated() && !wave.isReturningToBase()
                    && wave.role().isAttackWave()) {
                if (wave.tickCount < newestAge) {
                    newestAge = wave.tickCount;
                    newest = wave;
                }
            }
        }
        if (newest != null) {
            escortingWaveUuid = newest.getUUID();
        }
        return newest;
    }

    private @Nullable Entity findCapAirTarget(ServerLevel sl, ServerPlayer owner, double radius) {
        if (cachedAirTargetUuid != null) {
            Entity cached = sl.getEntity(cachedAirTargetUuid);
            if (cached != null
                    && distanceToSqr(cached) <= radius * radius
                    && NavalCombatDamage.isValidCombatAirTarget(cached, owner, null, NavalCombatDamage.AirTargetContext.CAP_INTERCEPT)) {
                if (airScanCooldown > 0) {
                    airScanCooldown--;
                    return cached;
                }
            } else {
                cachedAirTargetUuid = null;
            }
        }
        if (airScanCooldown > 0) {
            airScanCooldown--;
            return null;
        }
        AABB box = getBoundingBox().inflate(radius);
        List<Entity> candidates = sl.getEntities(this, box, e ->
                NavalCombatDamage.isValidCombatAirTarget(e, owner, null, NavalCombatDamage.AirTargetContext.CAP_INTERCEPT));
        Entity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (Entity cand : candidates) {
            double d2 = distanceToSqr(cand);
            if (d2 < bestDistSqr && NavalCombatDamage.hasClearBlockLine(sl, this, position(), cand.getBoundingBox().getCenter())) {
                bestDistSqr = d2;
                best = cand;
            }
        }
        cachedAirTargetUuid = best != null ? best.getUUID() : null;
        airScanCooldown = 3;
        return best;
    }

    private @Nullable Entity findAbyssalEscortTarget(ServerLevel sl, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier, double radius) {
        if (cachedAirTargetUuid != null) {
            Entity cached = sl.getEntity(cachedAirTargetUuid);
            if (cached instanceof NavalAircraftEntity plane && !plane.isTerminated() && !plane.isHostile()
                    && distanceToSqr(plane) <= radius * radius) {
                if (airScanCooldown > 0) {
                    airScanCooldown--;
                    return plane;
                }
            } else {
                cachedAirTargetUuid = null;
            }
        }
        if (airScanCooldown > 0) {
            airScanCooldown--;
            return null;
        }
        NavalAircraftEntity best = null;
        if (ActiveAirspaceIndex.hasAircraft(sl)) {
            AABB box = getBoundingBox().inflate(radius);
            List<NavalAircraftEntity> candidates = ActiveAirspaceIndex.collectAircraft(sl, box,
                    plane -> !plane.isTerminated() && !plane.isHostile());
            double bestD2 = Double.MAX_VALUE;
            for (NavalAircraftEntity cand : candidates) {
                double d2 = distanceToSqr(cand);
                if (d2 < bestD2 && NavalCombatDamage.hasClearBlockLine(sl, this, position(), cand.position())) {
                    bestD2 = d2;
                    best = cand;
                }
            }
        }
        cachedAirTargetUuid = best != null ? best.getUUID() : null;
        airScanCooldown = 3;
        return best;
    }

    private static double resolveSafeCruiseY(ServerLevel sl, double x, double z, double fallbackY, double offsetAboveWater) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        if (sl.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) {
            return fallbackY + offsetAboveWater;
        }
        double base = fallbackY;
        int curY = Mth.floor(fallbackY);
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos(bx, curY, bz);
        if (sl.getFluidState(probe).is(FluidTags.WATER)) {
            int maxY = sl.getMaxBuildHeight() - 4;
            while (curY < maxY) {
                probe.set(bx, curY + 1, bz);
                if (!sl.getFluidState(probe).is(FluidTags.WATER)) break;
                curY++;
            }
            base = curY + 1.0;
        }
        return Math.min(sl.getMaxBuildHeight() - 6.0, base + offsetAboveWater);
    }

    private Vec3 resolveBombGroundImpact(ServerLevel sl, Vec3 targetXZ, double dropY) {
        Vec3 top = new Vec3(targetXZ.x, dropY, targetXZ.z);
        Vec3 bottom = new Vec3(targetXZ.x, Math.max(sl.getMinBuildHeight() + 1.0, targetXZ.y - 6.0), targetXZ.z);
        if (!NavalCombatDamage.isChunkLoaded(sl, targetXZ.x, targetXZ.z)) {
            return targetXZ.add(0.0, 0.20, 0.0);
        }
        HitResult clip = sl.clip(new ClipContext(top, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.SOURCE_ONLY, this));
        if (clip instanceof net.minecraft.world.phys.BlockHitResult bhr
                && clip.getType() == HitResult.Type.BLOCK
                && !sl.getBlockState(bhr.getBlockPos()).is(net.minecraft.world.level.block.Blocks.BARRIER)) {
            // 爆心相对命中的顶面微抬 0.20 格，防止贴死地面碰撞面导致 hasClearBlastLine 自遮挡吞掉同层溅射。
            return clip.getLocation().add(0.0, 0.20, 0.0);
        }
        return targetXZ.add(0.0, 0.20, 0.0);
    }
}
