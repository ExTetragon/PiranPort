package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl;
import com.lex0v0.piranport.domain.abyssal.AbyssalFireSchedule.Round;
import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.rigging.PlayerRiggingAircraftController;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.domain.combat.DeckTakeoffPose;
import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftCombatCatalog;
import com.lex0v0.piranport.domain.combat.AircraftCombatSpec;
import com.lex0v0.piranport.domain.combat.AircraftControlMode;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.AircraftSortieStateMath;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModEntityTypes;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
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

    static final EntityDataAccessor<Byte> DATA_ROLE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Boolean> DATA_HOSTILE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Byte> DATA_TACTICAL_MODE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Byte> DATA_FLIGHT_STATE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Float> DATA_BATTLE_HP =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> DATA_MAX_BATTLE_HP =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> DATA_FUEL_MB =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> DATA_AMMO_COUNT =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Byte> DATA_CONTROL_MODE =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Float> DATA_BANK_ROLL =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<String> DATA_EQUIPMENT_ID =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<Integer> DATA_OWNER_ENTITY_ID =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Byte> DATA_DECK_SLOT =
            SynchedEntityData.defineId(NavalAircraftEntity.class, EntityDataSerializers.BYTE);

    @Nullable UUID ownerUuid;
    int sourceSlot = -1;
    ResourceLocation equipmentId = AircraftCombatCatalog.PHANTOM_FG1.equipmentId();
    float dispersionMultiplier = 1.0F;
    boolean unfitPenalty;
    private boolean terminated;
    int remainingAmmo;
    int fuelMb;
    double fuelDrainRemainder;
    float battleHp = 24.0F;
    private float maxBattleHp = 24.0F;
    float perPlaneHp = 8.0F;
    int maxWingmenCount = 3;
    int completedPasses;
    int pendingRippleDrops;
    int rippleDroppedSoFar;
    int rippleCooldownTicks;
    int currentPassTotalDrops;
    int regroupTicksRemaining;
    private float regroupAaHitMultiplier = AircraftSortieStateMath.DEFAULT_REGROUP_AA_HIT_MULTIPLIER;
    private long lastDamagedTick;
    int airCombatCooldownTicks;
    boolean firstStrikePassCompleted;
    int escortStandbyTicks;
    int abyssalPatrolRemainingTicks;
    float abyssalSpeed = AircraftBallisticsMath.ABYSSAL_STRIKE_SPEED;
    float abyssalDamage = AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_DAMAGE;
    float abyssalSplashRadius = AircraftBallisticsMath.ABYSSAL_STRIKE_SPLASH_RADIUS;
    int abyssalPayloadCount = AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_COUNT;
    boolean allowTerrainDestruction = true;
    AbyssalFriendlyFireMode friendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    float friendlyFireDamageMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
    boolean attackDropExecuted;

    @Override
    public AbyssalFriendlyFireMode friendlyFireMode() {
        return friendlyFireMode;
    }

    @Override
    public float friendlyFireDamageMultiplier() {
        return friendlyFireDamageMultiplier;
    }
    @Nullable UUID targetUuid;
    @Nullable Vec3 lastKnownTargetPos;
    @Nullable Vec3 reconStationPos;
    @Nullable UUID escortingWaveUuid;
    float orbitAngleRad;
    private @Nullable Vec3 lastOwnerPos;
    Vec3 smoothedOwnerVel = Vec3.ZERO;
    @Nullable Vec3 pendingManualInput;
    float manualYawDeg;
    float manualPitchDeg;

    // 定翼机运动学与四段式航线状态（起飞拉平 -> 切入平飞 -> 越顶脱离 -> 压坡度回环返航）。
    private boolean hasHeading;
    float headingYawDeg;
    private float headingPitchDeg;
    private float smoothedBankRollDeg;
    int approachTicks;
    int breakawayTicks;
    float breakawayYawDeg;
    double breakawayTargetY;
    @Nullable Vec3 setupEntryPoint;
    boolean setupEntryCompleted;
    int airScanCooldown;
    @Nullable UUID cachedAirTargetUuid;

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
            @Nullable Entity initialTarget, @Nullable Vec3 stationPos,
            @Nullable DeckTakeoffPose takeoffPose) {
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

        if (takeoffPose != null) {
            Vec3 liftoff = takeoffPose.liftoffPos();
            plane.setPos(liftoff.x, liftoff.y, liftoff.z);
            plane.initializeLaunchHeading(takeoffPose.takeoffYawDeg(), takeoffPose.climbPitchDeg(),
                    spec.cruiseSpeedBlocksPerTick());
        } else {
            Vec3 launchForward = new Vec3(owner.getLookAngle().x, 0.0, owner.getLookAngle().z);
            if (launchForward.lengthSqr() < 1.0E-4) {
                launchForward = new Vec3(0.0, 0.0, 1.0);
            } else {
                launchForward = launchForward.normalize();
            }
            Vec3 spawnPos = owner.position().add(launchForward.scale(1.8)).add(0.0, 2.2, 0.0);
            plane.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
            float initYaw = (float) (Mth.atan2(-launchForward.x, launchForward.z) * Mth.RAD_TO_DEG);
            plane.initializeLaunchHeading(initYaw, DeckTakeoffPose.DEFAULT_FRIENDLY_CLIMB_PITCH_DEG,
                    spec.cruiseSpeedBlocksPerTick());
        }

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
        plane.entityData.set(DATA_OWNER_ENTITY_ID, owner.getId());
        plane.entityData.set(DATA_DECK_SLOT, (byte) Math.clamp(slot, -1, 127));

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
        return createAbyssalMissionAircraft(level, carrier, profile, target, null);
    }

    public static NavalAircraftEntity createAbyssalMissionAircraft(
            ServerLevel level, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier,
            AbyssalAirWingProfile profile, @Nullable Entity target,
            @Nullable DeckTakeoffPose takeoffPose) {
        return createAbyssalMissionAircraft(level, carrier, profile, target, takeoffPose, -1);
    }

    public static NavalAircraftEntity createAbyssalMissionAircraft(
            ServerLevel level, com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity carrier,
            AbyssalAirWingProfile profile, @Nullable Entity target,
            @Nullable DeckTakeoffPose takeoffPose, int deckSlotIndex) {
        AbyssalAirWingProfile resolved = profile == null ? AbyssalAirWingProfile.defaultFor(AircraftRole.BOMBER) : profile;
        AircraftRole role = resolved.role();
        NavalAircraftEntity plane = new NavalAircraftEntity(ModEntityTypes.NAVAL_AIRCRAFT.get(), level);
        plane.ownerUuid = carrier.getUUID();
        plane.sourceSlot = deckSlotIndex;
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
        if (takeoffPose != null) {
            Vec3 liftoff = takeoffPose.liftoffPos();
            plane.setPos(liftoff.x, liftoff.y, liftoff.z);
            plane.initializeLaunchHeading(takeoffPose.takeoffYawDeg(), takeoffPose.climbPitchDeg(), plane.abyssalSpeed);
        } else {
            Vec3 forward = target != null
                    ? target.position().subtract(carrier.position()).multiply(1.0, 0.0, 1.0)
                    : carrier.getLookAngle().multiply(1.0, 0.0, 1.0);
            if (forward.lengthSqr() < 1.0E-4) forward = new Vec3(0.0, 0.0, 1.0);
            else forward = forward.normalize();
            Vec3 spawn = carrier.position().add(forward.scale(1.8)).add(0.0, 2.8, 0.0);
            plane.setPos(spawn.x, spawn.y, spawn.z);
            float initYaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
            plane.initializeLaunchHeading(initYaw, DeckTakeoffPose.DEFAULT_ABYSSAL_CLIMB_PITCH_DEG, plane.abyssalSpeed);
        }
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
        plane.entityData.set(DATA_OWNER_ENTITY_ID, carrier.getId());
        plane.entityData.set(DATA_DECK_SLOT, (byte) Math.clamp(deckSlotIndex, -1, 127));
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
        builder.define(DATA_OWNER_ENTITY_ID, -1);
        builder.define(DATA_DECK_SLOT, (byte) -1);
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
    public int ownerEntityId() { return entityData.get(DATA_OWNER_ENTITY_ID); }
    public int deckSlotIndex() { return entityData.get(DATA_DECK_SLOT); }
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

    private @Nullable Round abyssalMission;
    private @Nullable AbyssalFireControl fighterFire;

    public void attachAbyssalMission(@Nullable Round round) {
        abyssalMission = round;
    }

    public static int estimateAbyssalArrival(boolean torpedo, double distance, double speed, double height, int takeoff) {
        int fall = torpedo ? 0 : com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.estimateBombFallTicks(
                Math.max(0.0, height - 0.45), 0, AerialBombEntity.INITIAL_DROP_VY, AerialBombEntity.DEFAULT_GRAVITY);
        double release = torpedo ? 16 : Math.clamp(
                com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.bombReleaseLeadDistance(speed * 0.48, fall) + 1.5, 5.5, 14.0);
        int approach = Math.max(takeoff, (int) Math.ceil((distance - release) / Math.max(0.1, speed)));
        int flight = torpedo ? (int) Math.ceil(Math.min(distance, release) / 0.78) : fall;
        return Math.max(0, approach) + 1 + Math.max(1, flight);
    }

    void updateAbyssalMission(ServerLevel level, Entity target) {
        if (abyssalMission == null) return;
        if (!abyssalMission.target().equals(target.getUUID())) {
            clearAbyssalFire();
            return;
        }
        if (pendingRippleDrops > 0) {
            abyssalMission.touch(level.getGameTime());
        } else {
            double distance = Math.hypot(target.getX() - getX(), target.getZ() - getZ());
            int eta = estimateAbyssalArrival(role() == AircraftRole.TORPEDO_BOMBER,
                    distance, abyssalSpeed, getY() - target.getY(), Math.max(0, 8 - tickCount));
            abyssalMission.predict(level.getGameTime(), eta);
        }
    }

    void resolveDrop(boolean launched) {
        if (abyssalMission != null) {
            abyssalMission.resolve(launched);
            if (!abyssalMission.pending()) abyssalMission = null;
        }
    }

    AbyssalFireControl fighterFire(boolean fixed) {
        if (fighterFire == null) fighterFire = new AbyssalFireControl(fixed);
        return fighterFire;
    }

    private void clearAbyssalFire() {
        if (abyssalMission != null) abyssalMission.cancel();
        abyssalMission = null;
        if (fighterFire != null) fighterFire.clear();
    }

    @Override
    public void onRemovedFromLevel() {
        clearAbyssalFire();
        super.onRemovedFromLevel();
    }

    public void commandRtb() {
        clearAbyssalFire();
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
        clearAbyssalFire();
        if (level() instanceof ServerLevel sl) {
            if (cause == TerminationCause.RTB_LANDED) {
                sl.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 4, 0.22, 0.08, 0.22, 0.02);
            }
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
            AircraftAbyssalBehavior.tickAbyssalAircraft(this, sl);
        } else {
            AircraftPlayerSortieBehavior.tickPlayerAircraft(this, sl);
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

    // 定翼机有限转弯速率与俯仰平滑控制：实时推导压坡度机翼滚转角（Roll），杜绝折线急拐与原地 180° 折返。

    net.minecraft.util.RandomSource randomSource() { return this.random; }
    SynchedEntityData syncedData() { return this.entityData; }

    Vec3 wingLateralRightVec() {
        float yawRad = headingYawDeg * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yawRad);
        double fz = Mth.cos(yawRad);
        return new Vec3(-fz, 0.0, fx);
    }

    void startBreakaway(int ticks, float yawOffsetDeg, double climbY) {
        this.breakawayTicks = ticks;
        this.breakawayYawDeg = Mth.wrapDegrees(this.headingYawDeg + yawOffsetDeg);
        this.breakawayTargetY = climbY;
        setFlightState(AircraftFlightState.ATTACK);
    }

    void tickBreakawaySegment(ServerLevel sl, Vec3 carrierPos, float speed, double maxRadius) {
        Vec3 forward = directionFromAngles(breakawayYawDeg, 0.0F);
        Vec3 goal = new Vec3(getX() + forward.x * 16.0, breakawayTargetY, getZ() + forward.z * 16.0);
        steerAndMove(sl, carrierPos, goal, speed, maxRadius + 16.0, false);
        breakawayTicks--;
        if (breakawayTicks <= 0) {
            commandRtb();
        }
    }

    static Vec3 computeBombReleaseVelocity(Vec3 releasePos, Vec3 predictedImpact, double maxHorizSpeed) {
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

    void steerAndMove(ServerLevel sl, Vec3 carrierPos, Vec3 desiredPoint,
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

    static Vec3 directionFromAngles(float yawDeg, float pitchDeg) {
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        float pitchRad = pitchDeg * Mth.DEG_TO_RAD;
        float cosPitch = Mth.cos(pitchRad);
        return new Vec3(-Mth.sin(yawRad) * cosPitch, -Mth.sin(pitchRad), Mth.cos(yawRad) * cosPitch);
    }

    void moveWithWingSpanGuard(ServerLevel sl, Vec3 carrierPos, Vec3 step, double maxRadius) {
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

    void updateOwnerVelocity(Vec3 currentOwnerPos) {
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

    static double resolveSafeCruiseY(ServerLevel sl, double x, double z, double fallbackY, double offsetAboveWater) {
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

    Vec3 resolveBombGroundImpact(ServerLevel sl, Vec3 targetXZ, double dropY) {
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
