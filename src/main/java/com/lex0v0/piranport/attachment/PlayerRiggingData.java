package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 玩家舰装数据容器：持久化核心、变身态、冷却截止刻、血量快照与热换装预热截止刻，射控与运行态保持瞬态。
public final class PlayerRiggingData {
    public static final float NO_SAVED_HEALTH = -1.0F;
    public static final int WEAPON_WARMUP_SLOTS = 6;
    public static final int EQUIPMENT_WARMUP_SLOTS = 4;
    public static final int TOTAL_WARMUP_SLOTS = WEAPON_WARMUP_SLOTS + EQUIPMENT_WARMUP_SLOTS;
    public static final int UNINITIALIZED_DIVE_TICKS = -1;
    private static final AtomicLong CORE_GENERATION_SEQ = new AtomicLong(0L);

    public static final Codec<PlayerRiggingData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("core", ItemStack.EMPTY).forGetter(data -> data.core.copy()),
            Codec.BOOL.optionalFieldOf("transformed", false).forGetter(PlayerRiggingData::transformed),
            Codec.LONG.optionalFieldOf("cooldown_end_tick", 0L).forGetter(PlayerRiggingData::cooldownEndTick),
            Codec.FLOAT.optionalFieldOf("saved_health", NO_SAVED_HEALTH).forGetter(PlayerRiggingData::savedHealth),
            Codec.LONG.listOf().optionalFieldOf("weapon_warmups", List.of()).forGetter(data -> toList(data.weaponWarmupEndTicks)),
            Codec.LONG.listOf().optionalFieldOf("equipment_warmups", List.of()).forGetter(data -> toList(data.equipmentWarmupEndTicks)),
            UUIDUtil.CODEC.optionalFieldOf("active_target_dummy").forGetter(data -> Optional.ofNullable(data.activeTargetDummyUuid)),
            Codec.LONG.optionalFieldOf("damage_control_cooldown_end_tick", 0L).forGetter(PlayerRiggingData::damageControlCooldownEndTick),
            Codec.INT.optionalFieldOf("pending_repair_weapon_mask", 0).forGetter(PlayerRiggingData::pendingRepairWeaponMask),
            Codec.INT.optionalFieldOf("pending_repair_equipment_mask", 0).forGetter(PlayerRiggingData::pendingRepairEquipmentMask),
            Codec.LONG.listOf().optionalFieldOf("repair_warmup_ends", List.of()).forGetter(data -> toList(data.repairWarmupEndTicks)),
            Codec.LONG.listOf().optionalFieldOf("repair_reload_ends", List.of()).forGetter(data -> toList(data.repairReloadEndTicks)),
            Codec.INT.listOf().optionalFieldOf("repair_reload_durations", List.of()).forGetter(data -> toIntList(data.repairReloadDurations)),
            Codec.INT.optionalFieldOf("dive_ticks_remaining", UNINITIALIZED_DIVE_TICKS).forGetter(PlayerRiggingData::diveTicksRemainingRaw),
            Codec.LONG.optionalFieldOf("dive_last_update_tick", 0L).forGetter(PlayerRiggingData::diveLastUpdateTick),
            Codec.BYTE.optionalFieldOf("selected_torpedo", (byte) 0).forGetter(PlayerRiggingData::encodeTorpedoAndGuardFlags)
    ).apply(instance, PlayerRiggingData::new));

    private ItemStack core;
    private boolean transformed;
    private long cooldownEndTick;
    private float savedHealth;
    private final long[] weaponWarmupEndTicks = new long[WEAPON_WARMUP_SLOTS];
    private final long[] equipmentWarmupEndTicks = new long[EQUIPMENT_WARMUP_SLOTS];
    @Nullable private UUID activeTargetDummyUuid;
    private long damageControlCooldownEndTick;
    private int pendingRepairWeaponMask;
    private int pendingRepairEquipmentMask;
    private final long[] repairWarmupEndTicks = new long[TOTAL_WARMUP_SLOTS];
    private final long[] repairReloadEndTicks = new long[TOTAL_WARMUP_SLOTS];
    private final int[] repairReloadDurations = new int[TOTAL_WARMUP_SLOTS];
    private int diveTicksRemaining = UNINITIALIZED_DIVE_TICKS;
    private long diveLastUpdateTick;

    private boolean fireControlActive;
    private boolean surfaceSprinting;
    private byte submarineInputMask;
    private boolean submarinePoseLocked;
    private long stealthBrokenEndTick;
    private long floodingAppliedTick;
    private long coreGeneration;
    private int fuelSubRemainder;
    private CruiseGear cruiseGear = CruiseGear.IDLE;
    private int aircraftRefuelTickCounter;
    @Nullable private ResourceLocation activeCoreShipId;
    @Nullable private RiggingStatsSnapshot statsSnapshot;
    @Nullable private ShipStats appliedAttributeStats;
    private double appliedToughnessBonus = Double.NaN;
    @Nullable private RiggingFitEvaluator.OverweightLevel appliedOverweightLevel;
    private double lastTickX;
    private double lastTickZ;
    private boolean hasLastTickPos;

    // 0.2.8 瞬态生存与被动设备损耗累加状态（不持久化，死亡/重登按边界清理）。
    private long quickRepairCooldownEndTick;
    private long damageControlShieldEndTick;
    private float damageControlRegenBudget;
    private float damageControlRegenPerPulse;
    private int damageControlRegenPulsesRemaining;
    private int damageControlRegenTickCounter;
    private double propulsionWearAccumulator;
    private int radarTrackingWearCounter;
    private int sonarTrackingWearCounter;

    // 模块 5 / 0.2.11 瞬态战斗状态（不持久化，退变身/退射控按边界清理）。
    private int selectedWeaponSlot;
    private ShellType selectedShellType = ShellType.HE;
    private TorpedoType selectedTorpedoType = TorpedoType.STRAIGHT;
    private FireMode fireMode = FireMode.SALVO;
    private FireMode missileFireMode = FireMode.SALVO;
    private boolean sentryAutoDefense;
    private boolean missileAutoGuardEnabled;
    private boolean fireControlSecondaryPaused;
    private boolean quickRepairSuppressedByFire;
    private byte slotBlockedMask;
    private long mk10AutoGuardCooldownEndTick;
    private @Nullable UUID activeAutoInterceptorUuid;
    private int mk10ThreatEntityId = -1;
    private @Nullable MawsThreatSnapshot mawsThreat;
    private final Map<UUID, Long> mawsAlertCooldowns = new HashMap<>();
    private final long[] weaponReloadEndTicks = new long[WEAPON_WARMUP_SLOTS];
    private final int[] weaponReloadDurationTicks = new int[WEAPON_WARMUP_SLOTS];
    private final boolean[] weaponAwaitingAmmoReload = new boolean[WEAPON_WARMUP_SLOTS];
    private final int[] weaponSlotRevisions = new int[WEAPON_WARMUP_SLOTS];
    private final long[] secondaryReloadEndTicks = new long[EQUIPMENT_WARMUP_SLOTS];
    private final int[] secondaryReloadDurationTicks = new int[EQUIPMENT_WARMUP_SLOTS];
    private int rippleNextSlot;
    private int secondaryScanCounter;
    private long nextSalvoId = 1L;
    private final Deque<QueuedSalvoShot> pendingSalvoShots = new ArrayDeque<>();
    private final FireControlLockState lockState = new FireControlLockState();

    public record MawsThreatSnapshot(int missileEntityId, double x, double y, double z, int distanceMeters) {}

    public enum LockSource {
        NONE,
        FIRE_CONTROL
    }

    record QueuedSalvoShot(long fireAtTick, long salvoId, int slotIndex, CombatWeaponChannel channel,
                           ShellType shellType, TorpedoType torpedoType,
                           @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock, boolean reportFcsWear,
                           long snapshotCoreGen, int snapshotSlotRevision,
                           @Nullable ResourceLocation snapshotEquipId, @Nullable UUID snapshotTargetUuid,
                           LockSource snapshotLockSource) {}

    private PlayerRiggingData(ItemStack core, boolean transformed, long cooldownEndTick, float savedHealth,
                              List<Long> weaponWarmups, List<Long> equipmentWarmups, Optional<UUID> activeTargetDummy,
                              long damageControlCooldownEndTick, int pendingRepairWeaponMask, int pendingRepairEquipmentMask,
                              List<Long> repairWarmupEnds, List<Long> repairReloadEnds, List<Integer> repairReloadDurations,
                              int diveTicksRemaining, long diveLastUpdateTick, byte torpedoAndGuardFlags) {
        this.core = core == null || core.isEmpty() ? ItemStack.EMPTY : core.copy();
        this.transformed = transformed;
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
        this.savedHealth = transformed && Float.isFinite(savedHealth) && savedHealth > 0.0F ? savedHealth : NO_SAVED_HEALTH;
        copyFromList(weaponWarmups, this.weaponWarmupEndTicks);
        copyFromList(equipmentWarmups, this.equipmentWarmupEndTicks);
        this.activeTargetDummyUuid = activeTargetDummy != null ? activeTargetDummy.orElse(null) : null;
        this.damageControlCooldownEndTick = Math.max(0L, damageControlCooldownEndTick);
        this.pendingRepairWeaponMask = pendingRepairWeaponMask & ((1 << WEAPON_WARMUP_SLOTS) - 1);
        this.pendingRepairEquipmentMask = pendingRepairEquipmentMask & ((1 << EQUIPMENT_WARMUP_SLOTS) - 1);
        copyFromList(repairWarmupEnds, this.repairWarmupEndTicks);
        copyFromList(repairReloadEnds, this.repairReloadEndTicks);
        copyFromIntList(repairReloadDurations, this.repairReloadDurations);
        this.diveTicksRemaining = diveTicksRemaining < 0 ? UNINITIALIZED_DIVE_TICKS : diveTicksRemaining;
        this.diveLastUpdateTick = Math.max(0L, diveLastUpdateTick);
        this.selectedTorpedoType = TorpedoType.fromOrdinal(torpedoAndGuardFlags & 0x0F);
        this.missileAutoGuardEnabled = (torpedoAndGuardFlags & 0x10) != 0;
        this.fireControlActive = false;
        this.coreGeneration = this.core.isEmpty() ? 0L : CORE_GENERATION_SEQ.incrementAndGet();
        this.activeCoreShipId = transformed ? RiggingCoreRules.definition(this.core).map(ship -> ship.id()).orElse(null) : null;
    }

    private byte encodeTorpedoAndGuardFlags() {
        return (byte) ((selectedTorpedoType.ordinal() & 0x0F) | (missileAutoGuardEnabled ? 0x10 : 0));
    }

    public static PlayerRiggingData empty() {
        return new PlayerRiggingData(ItemStack.EMPTY, false, 0L, NO_SAVED_HEALTH, List.of(), List.of(),
                Optional.empty(), 0L, 0, 0, List.of(), List.of(), List.of(), UNINITIALIZED_DIVE_TICKS, 0L, (byte) 0);
    }

    public boolean hasCore() { return !core.isEmpty(); }
    public ItemStack coreCopy() { return core.isEmpty() ? ItemStack.EMPTY : core.copy(); }
    public boolean transformed() { return transformed; }
    public long cooldownEndTick() { return cooldownEndTick; }
    public float savedHealth() { return savedHealth; }
    public boolean fireControlActive() { return fireControlActive; }
    public boolean surfaceSprinting() { return surfaceSprinting; }
    public byte submarineInputMask() { return submarineInputMask; }
    public int diveTicksRemainingRaw() { return diveTicksRemaining; }
    public int resolvedDiveTicksRemaining(int maxTicks) {
        int cap = Math.max(20, maxTicks);
        return diveTicksRemaining < 0 ? cap : Math.clamp(diveTicksRemaining, 0, cap);
    }
    public long diveLastUpdateTick() { return diveLastUpdateTick; }
    public long stealthBrokenEndTick() { return stealthBrokenEndTick; }
    public long floodingAppliedTick() { return floodingAppliedTick; }
    public long coreGeneration() { return coreGeneration; }
    public CruiseGear cruiseGear() { return cruiseGear; }
    public int fuelSubRemainder() { return fuelSubRemainder; }
    public int aircraftRefuelTickCounter() { return aircraftRefuelTickCounter; }
    public @Nullable ResourceLocation activeCoreShipId() { return activeCoreShipId; }
    public int selectedWeaponSlot() { return selectedWeaponSlot; }
    public ShellType selectedShellType() { return selectedShellType; }
    public TorpedoType selectedTorpedoType() { return selectedTorpedoType; }
    public FireMode fireMode() { return fireMode; }
    public FireMode missileFireMode() { return missileFireMode; }
    public boolean sentryAutoDefense() { return sentryAutoDefense; }
    public boolean isMissileAutoGuardEnabled() { return missileAutoGuardEnabled; }
    public boolean fireControlSecondaryPaused() { return fireControlSecondaryPaused; }
    public boolean isQuickRepairSuppressedByFire() { return quickRepairSuppressedByFire; }
    public long mk10AutoGuardCooldownEndTick() { return mk10AutoGuardCooldownEndTick; }
    public @Nullable UUID activeAutoInterceptorUuid() { return activeAutoInterceptorUuid; }
    public int mk10ThreatEntityId() { return mk10ThreatEntityId; }
    public @Nullable MawsThreatSnapshot mawsThreat() { return mawsThreat; }
    public byte slotBlockedMask() { return slotBlockedMask; }
    public FireControlLockState lockState() { return lockState; }
    public long weaponReloadEndTick(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? weaponReloadEndTicks[slot] : 0L;
    }
    int weaponReloadDurationTicks(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? weaponReloadDurationTicks[slot] : 0;
    }
    public long[] copyWeaponReloadEndTicks() {
        return Arrays.copyOf(weaponReloadEndTicks, weaponReloadEndTicks.length);
    }
    long secondaryReloadEndTick(int slot) {
        return slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS ? secondaryReloadEndTicks[slot] : 0L;
    }
    int secondaryReloadDurationTicks(int slot) {
        return slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS ? secondaryReloadDurationTicks[slot] : 0;
    }
    void setWeaponReload(int slot, long endTick, int durationTicks) {
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            weaponReloadEndTicks[slot] = Math.max(0L, endTick);
            weaponReloadDurationTicks[slot] = endTick > 0L ? Math.max(1, durationTicks) : 0;
        }
    }
    void setWeaponReloadEndTick(int slot, long endTick) {
        setWeaponReload(slot, endTick, 0);
    }
    void setSecondaryReload(int slot, long endTick, int durationTicks) {
        if (slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) {
            secondaryReloadEndTicks[slot] = Math.max(0L, endTick);
            secondaryReloadDurationTicks[slot] = endTick > 0L ? Math.max(1, durationTicks) : 0;
        }
    }
    void setSecondaryReloadEndTick(int slot, long endTick) {
        setSecondaryReload(slot, endTick, 0);
    }
    void copyActiveReloadsFrom(PlayerRiggingData source, long now) {
        if (source == null) return;
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            if (source.weaponReloadEndTicks[i] > now) {
                weaponReloadEndTicks[i] = source.weaponReloadEndTicks[i];
                weaponReloadDurationTicks[i] = source.weaponReloadDurationTicks[i];
            }
        }
        for (int i = 0; i < EQUIPMENT_WARMUP_SLOTS; i++) {
            if (source.secondaryReloadEndTicks[i] > now) {
                secondaryReloadEndTicks[i] = source.secondaryReloadEndTicks[i];
                secondaryReloadDurationTicks[i] = source.secondaryReloadDurationTicks[i];
            }
        }
        if (source.mk10AutoGuardCooldownEndTick > now) {
            mk10AutoGuardCooldownEndTick = source.mk10AutoGuardCooldownEndTick;
        }
        missileAutoGuardEnabled = source.missileAutoGuardEnabled;
        missileFireMode = source.missileFireMode;
    }
    int pendingRepairWeaponMask() { return pendingRepairWeaponMask; }
    int pendingRepairEquipmentMask() { return pendingRepairEquipmentMask; }
    void setPendingRepairMasks(int weaponMask, int equipmentMask) {
        this.pendingRepairWeaponMask = weaponMask & ((1 << WEAPON_WARMUP_SLOTS) - 1);
        this.pendingRepairEquipmentMask = equipmentMask & ((1 << EQUIPMENT_WARMUP_SLOTS) - 1);
    }
    void markPendingRepair(RiggingRegion region, int slot) {
        if (region == RiggingRegion.WEAPONS && slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            pendingRepairWeaponMask |= (1 << slot);
        } else if (region == RiggingRegion.EQUIPMENT && slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) {
            pendingRepairEquipmentMask |= (1 << slot);
        }
    }
    void clearPendingRepair(RiggingRegion region, int slot) {
        if (region == RiggingRegion.WEAPONS && slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            pendingRepairWeaponMask &= ~(1 << slot);
        } else if (region == RiggingRegion.EQUIPMENT && slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) {
            pendingRepairEquipmentMask &= ~(1 << slot);
        }
    }
    void clearAllPendingRepairs() {
        pendingRepairWeaponMask = 0;
        pendingRepairEquipmentMask = 0;
    }

    private static int repairSlotFlatIndex(RiggingRegion region, int slot) {
        if (region == RiggingRegion.WEAPONS && slot >= 0 && slot < WEAPON_WARMUP_SLOTS) return slot;
        if (region == RiggingRegion.EQUIPMENT && slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) return WEAPON_WARMUP_SLOTS + slot;
        return -1;
    }

    void recordRepairSchedule(RiggingRegion region, int slot, long warmupEnd, long reloadEnd, int reloadDuration) {
        int idx = repairSlotFlatIndex(region, slot);
        if (idx < 0) return;
        repairWarmupEndTicks[idx] = Math.max(0L, warmupEnd);
        repairReloadEndTicks[idx] = Math.max(0L, reloadEnd);
        repairReloadDurations[idx] = reloadEnd > 0L ? Math.max(1, reloadDuration) : 0;
    }

    long repairWarmupEndTick(RiggingRegion region, int slot) {
        int idx = repairSlotFlatIndex(region, slot);
        return idx >= 0 ? repairWarmupEndTicks[idx] : 0L;
    }

    long repairReloadEndTick(RiggingRegion region, int slot) {
        int idx = repairSlotFlatIndex(region, slot);
        return idx >= 0 ? repairReloadEndTicks[idx] : 0L;
    }

    int repairReloadDurationTicks(RiggingRegion region, int slot) {
        int idx = repairSlotFlatIndex(region, slot);
        return idx >= 0 ? repairReloadDurations[idx] : 0;
    }

    void clearRepairScheduleSlot(RiggingRegion region, int slot) {
        int idx = repairSlotFlatIndex(region, slot);
        if (idx < 0) return;
        repairWarmupEndTicks[idx] = 0L;
        repairReloadEndTicks[idx] = 0L;
        repairReloadDurations[idx] = 0;
    }

    void clearAllRepairSchedules() {
        Arrays.fill(repairWarmupEndTicks, 0L);
        Arrays.fill(repairReloadEndTicks, 0L);
        Arrays.fill(repairReloadDurations, 0);
    }

    void copyActiveRepairSchedulesFrom(PlayerRiggingData source, long now) {
        if (source == null) return;
        for (int i = 0; i < TOTAL_WARMUP_SLOTS; i++) {
            boolean keepWarmup = source.repairWarmupEndTicks[i] > now;
            boolean keepReload = source.repairReloadEndTicks[i] > now;
            repairWarmupEndTicks[i] = keepWarmup ? source.repairWarmupEndTicks[i] : 0L;
            repairReloadEndTicks[i] = keepReload ? source.repairReloadEndTicks[i] : 0L;
            repairReloadDurations[i] = keepReload ? source.repairReloadDurations[i] : 0;
        }
    }
    void setSelectedWeaponSlot(int slot) {
        this.selectedWeaponSlot = Math.clamp(slot, 0, WEAPON_WARMUP_SLOTS - 1);
    }
    void setSelectedShellType(ShellType type) {
        this.selectedShellType = type == null ? ShellType.HE : type;
    }
    void setSelectedTorpedoType(TorpedoType type) {
        this.selectedTorpedoType = type == null ? TorpedoType.STRAIGHT : type;
    }
    void setSubmarineInputMask(byte mask) {
        this.submarineInputMask = this.transformed ? mask : 0;
    }
    boolean isSubmarinePoseLocked() { return submarinePoseLocked; }
    void setSubmarinePoseLocked(boolean locked) { this.submarinePoseLocked = locked; }
    long allocateSalvoId() { return nextSalvoId++; }
    void enqueueSalvoShot(QueuedSalvoShot shot) {
        if (shot == null) return;
        if (pendingSalvoShots.isEmpty() || pendingSalvoShots.peekLast().fireAtTick() <= shot.fireAtTick()) {
            pendingSalvoShots.addLast(shot);
            return;
        }
        List<QueuedSalvoShot> ordered = new ArrayList<>(pendingSalvoShots.size() + 1);
        boolean inserted = false;
        for (QueuedSalvoShot existing : pendingSalvoShots) {
            if (!inserted && shot.fireAtTick() < existing.fireAtTick()) {
                ordered.add(shot);
                inserted = true;
            }
            ordered.add(existing);
        }
        if (!inserted) ordered.add(shot);
        pendingSalvoShots.clear();
        pendingSalvoShots.addAll(ordered);
    }
    void setDiveTicksRemaining(int ticks) {
        this.diveTicksRemaining = ticks < 0 ? UNINITIALIZED_DIVE_TICKS : ticks;
    }
    void setDiveLastUpdateTick(long tick) {
        this.diveLastUpdateTick = Math.max(0L, tick);
    }
    void setStealthBrokenEndTick(long tick) {
        this.stealthBrokenEndTick = Math.max(0L, tick);
    }
    void setFloodingAppliedTick(long tick) {
        this.floodingAppliedTick = Math.max(0L, tick);
    }
    void setFireMode(FireMode mode) {
        this.fireMode = mode == null ? FireMode.SALVO : mode;
    }
    void setMissileFireMode(FireMode mode) {
        this.missileFireMode = mode == null ? FireMode.SALVO : mode;
    }
    void setSentryAutoDefense(boolean enabled) {
        this.sentryAutoDefense = enabled;
    }
    void setMissileAutoGuardEnabled(boolean enabled) {
        this.missileAutoGuardEnabled = enabled;
    }
    void setFireControlSecondaryPaused(boolean paused) {
        this.fireControlSecondaryPaused = paused;
    }
    void setQuickRepairSuppressedByFire(boolean suppressed) {
        this.quickRepairSuppressedByFire = suppressed;
    }
    void setMk10AutoGuardCooldownEndTick(long tick) {
        this.mk10AutoGuardCooldownEndTick = Math.max(0L, tick);
    }
    void setActiveAutoInterceptorUuid(@Nullable UUID uuid) {
        this.activeAutoInterceptorUuid = uuid;
    }
    void setMk10ThreatEntityId(int entityId) {
        this.mk10ThreatEntityId = entityId;
    }
    void setMawsThreat(@Nullable MawsThreatSnapshot threat) {
        this.mawsThreat = threat;
    }
    boolean tryConsumeMawsAlertCooldown(UUID missileUuid, long now, int cooldownTicks) {
        if (missileUuid == null) return false;
        if (mawsAlertCooldowns.size() > 32) {
            mawsAlertCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
        }
        Long nextAllowed = mawsAlertCooldowns.get(missileUuid);
        if (nextAllowed != null && nextAllowed > now) return false;
        mawsAlertCooldowns.put(missileUuid, now + Math.max(1, cooldownTicks));
        return true;
    }
    void setSlotBlockedMask(byte mask) {
        this.slotBlockedMask = mask;
    }
    int rippleNextSlot() { return rippleNextSlot; }
    void setRippleNextSlot(int slot) { this.rippleNextSlot = Math.floorMod(slot, WEAPON_WARMUP_SLOTS); }
    int weaponSlotRevision(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? weaponSlotRevisions[slot] : 0;
    }
    void bumpWeaponSlotRevision(int slot) {
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            weaponSlotRevisions[slot]++;
        }
    }
    void bumpAllWeaponSlotRevisions() {
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            weaponSlotRevisions[i]++;
        }
    }
    int secondaryScanCounter() { return secondaryScanCounter; }
    void setSecondaryScanCounter(int counter) { this.secondaryScanCounter = Math.max(0, counter); }
    Deque<QueuedSalvoShot> pendingSalvoShots() { return pendingSalvoShots; }
    boolean isSlotQueuedInSalvo(int slot) {
        for (QueuedSalvoShot shot : pendingSalvoShots) {
            if (shot.slotIndex() == slot) return true;
        }
        return false;
    }
    public boolean isWeaponAwaitingAmmoReload(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS && weaponAwaitingAmmoReload[slot];
    }

    void setWeaponAwaitingAmmoReload(int slot, boolean awaiting) {
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            weaponAwaitingAmmoReload[slot] = awaiting;
        }
    }

    void clearCombatTransientState() {
        Arrays.fill(weaponReloadEndTicks, 0L);
        Arrays.fill(weaponReloadDurationTicks, 0);
        Arrays.fill(weaponAwaitingAmmoReload, false);
        Arrays.fill(secondaryReloadEndTicks, 0L);
        Arrays.fill(secondaryReloadDurationTicks, 0);
        pendingSalvoShots.clear();
        lockState.clear();
        rippleNextSlot = 0;
        secondaryScanCounter = 0;
        fireControlSecondaryPaused = false;
        quickRepairSuppressedByFire = false;
        mk10ThreatEntityId = -1;
        mawsThreat = null;
        mawsAlertCooldowns.clear();
        slotBlockedMask = 0;
    }

    public long warmupEndTick(RiggingRegion region, int slot) {
        if (region == RiggingRegion.WEAPONS && slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            return weaponWarmupEndTicks[slot];
        }
        if (region == RiggingRegion.EQUIPMENT && slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) {
            return equipmentWarmupEndTicks[slot];
        }
        return 0L;
    }

    public long[] copyWarmupArray() {
        long[] all = new long[TOTAL_WARMUP_SLOTS];
        System.arraycopy(weaponWarmupEndTicks, 0, all, 0, WEAPON_WARMUP_SLOTS);
        System.arraycopy(equipmentWarmupEndTicks, 0, all, WEAPON_WARMUP_SLOTS, EQUIPMENT_WARMUP_SLOTS);
        return all;
    }

    public RiggingStatsSnapshot effectiveSnapshot(long now) {
        if (statsSnapshot == null || statsSnapshot.needsRefreshAt(now)) {
            statsSnapshot = RiggingStatsSnapshot.compute(core, this, now);
        }
        return statsSnapshot;
    }

    @Nullable ShipStats appliedAttributeStats() {
        return appliedAttributeStats;
    }

    void setAppliedAttributeStats(@Nullable ShipStats stats) {
        this.appliedAttributeStats = stats;
    }

    double appliedToughnessBonus() { return appliedToughnessBonus; }
    void setAppliedToughnessBonus(double toughness) { this.appliedToughnessBonus = toughness; }
    @Nullable RiggingFitEvaluator.OverweightLevel appliedOverweightLevel() { return appliedOverweightLevel; }
    void setAppliedOverweightLevel(@Nullable RiggingFitEvaluator.OverweightLevel level) { this.appliedOverweightLevel = level; }

    public long damageControlCooldownEndTick() { return damageControlCooldownEndTick; }
    void setDamageControlCooldownEndTick(long tick) { this.damageControlCooldownEndTick = Math.max(0L, tick); }
    public long quickRepairCooldownEndTick() { return quickRepairCooldownEndTick; }
    void setQuickRepairCooldownEndTick(long tick) { this.quickRepairCooldownEndTick = Math.max(0L, tick); }
    public long damageControlShieldEndTick() { return damageControlShieldEndTick; }
    void setDamageControlShieldEndTick(long tick) { this.damageControlShieldEndTick = Math.max(0L, tick); }
    float damageControlRegenBudget() { return damageControlRegenBudget; }
    float damageControlRegenPerPulse() { return damageControlRegenPerPulse; }
    int damageControlRegenPulsesRemaining() { return damageControlRegenPulsesRemaining; }
    int damageControlRegenTickCounter() { return damageControlRegenTickCounter; }
    void startDamageControlRegen(float budget, float perPulse, int totalPulses) {
        this.damageControlRegenBudget = Math.max(0.0F, budget);
        this.damageControlRegenPerPulse = Math.max(0.0F, perPulse);
        this.damageControlRegenPulsesRemaining = Math.max(0, totalPulses);
        this.damageControlRegenTickCounter = 0;
    }
    void setDamageControlRegenBudget(float budget) { this.damageControlRegenBudget = Math.max(0.0F, budget); }
    void setDamageControlRegenPulsesRemaining(int pulses) { this.damageControlRegenPulsesRemaining = Math.max(0, pulses); }
    void setDamageControlRegenTickCounter(int counter) { this.damageControlRegenTickCounter = Math.max(0, counter); }
    void clearDamageControlRegen() {
        this.damageControlRegenBudget = 0.0F;
        this.damageControlRegenPerPulse = 0.0F;
        this.damageControlRegenPulsesRemaining = 0;
        this.damageControlRegenTickCounter = 0;
    }
    void copyDamageControlRegenFrom(PlayerRiggingData source) {
        if (source == null || source.damageControlRegenPulsesRemaining <= 0 || source.damageControlRegenBudget <= 1.0E-4F) {
            clearDamageControlRegen();
            return;
        }
        this.damageControlRegenBudget = source.damageControlRegenBudget;
        this.damageControlRegenPerPulse = source.damageControlRegenPerPulse;
        this.damageControlRegenPulsesRemaining = source.damageControlRegenPulsesRemaining;
        this.damageControlRegenTickCounter = source.damageControlRegenTickCounter;
    }
    double propulsionWearAccumulator() { return propulsionWearAccumulator; }
    void setPropulsionWearAccumulator(double acc) { this.propulsionWearAccumulator = Double.isFinite(acc) ? Math.max(0.0, acc) : 0.0; }
    int radarTrackingWearCounter() { return radarTrackingWearCounter; }
    void setRadarTrackingWearCounter(int counter) { this.radarTrackingWearCounter = Math.max(0, counter); }
    int sonarTrackingWearCounter() { return sonarTrackingWearCounter; }
    void setSonarTrackingWearCounter(int counter) { this.sonarTrackingWearCounter = Math.max(0, counter); }

    public @Nullable UUID activeTargetDummyUuid() {
        return activeTargetDummyUuid;
    }

    void setActiveTargetDummyUuid(@Nullable UUID uuid) {
        this.activeTargetDummyUuid = uuid;
    }

    public boolean isDefaultEmpty() {
        return core.isEmpty() && !transformed && cooldownEndTick == 0L && savedHealth <= 0.0F
                && !fireControlActive && allZero(weaponWarmupEndTicks) && allZero(equipmentWarmupEndTicks)
                && activeTargetDummyUuid == null && damageControlCooldownEndTick == 0L
                && quickRepairCooldownEndTick == 0L
                && pendingRepairWeaponMask == 0 && pendingRepairEquipmentMask == 0
                && allZero(repairWarmupEndTicks) && allZero(repairReloadEndTicks)
                && diveTicksRemaining == UNINITIALIZED_DIVE_TICKS
                && selectedTorpedoType == TorpedoType.STRAIGHT
                && !missileAutoGuardEnabled;
    }

    // 仅允许同包服务端规则入口访问权威核心实例与状态写回。
    ItemStack internalCore() { return core; }

    void setCore(ItemStack stack) {
        this.core = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack;
        this.coreGeneration = CORE_GENERATION_SEQ.incrementAndGet();
        this.statsSnapshot = null;
        clearAllPendingRepairs();
        clearAllRepairSchedules();
    }

    void setTransformed(boolean transformed) {
        this.transformed = transformed;
        this.statsSnapshot = null;
        if (!transformed) {
            this.fireControlActive = false;
            this.surfaceSprinting = false;
            this.submarineInputMask = 0;
            this.stealthBrokenEndTick = 0L;
            this.savedHealth = NO_SAVED_HEALTH;
            this.fuelSubRemainder = 0;
            this.cruiseGear = CruiseGear.IDLE;
            this.aircraftRefuelTickCounter = 0;
            this.activeCoreShipId = null;
            this.appliedAttributeStats = null;
            this.appliedToughnessBonus = Double.NaN;
            this.appliedOverweightLevel = null;
            this.hasLastTickPos = false;
            this.propulsionWearAccumulator = 0.0;
            this.radarTrackingWearCounter = 0;
            this.sonarTrackingWearCounter = 0;
            clearWarmups();
            clearCombatTransientState();
        } else {
            this.activeCoreShipId = RiggingCoreRules.definition(this.core).map(ship -> ship.id()).orElse(null);
        }
    }

    void setCooldownEndTick(long cooldownEndTick) {
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
    }

    void setSavedHealth(float health) {
        this.savedHealth = this.transformed && Float.isFinite(health) && health > 0.0F ? health : NO_SAVED_HEALTH;
    }

    void setFireControlActive(boolean active) {
        boolean next = this.transformed && active;
        if (this.fireControlActive && !next) {
            this.pendingSalvoShots.clear();
            this.lockState.clear();
            this.slotBlockedMask = 0;
        }
        this.fireControlActive = next;
    }

    void setSurfaceSprinting(boolean sprinting) {
        this.surfaceSprinting = this.transformed && sprinting;
    }

    void resetHorizontalBaseline() {
        this.hasLastTickPos = false;
    }

    void setFuelSubRemainder(int remainder) {
        this.fuelSubRemainder = Math.clamp(remainder, 0, 19);
    }

    void setCruiseGear(CruiseGear gear) {
        this.cruiseGear = gear == null ? CruiseGear.IDLE : gear;
    }

    void setAircraftRefuelTickCounter(int counter) {
        this.aircraftRefuelTickCounter = Math.max(0, counter);
    }

    void setActiveCoreShipId(@Nullable ResourceLocation shipId) {
        this.activeCoreShipId = shipId;
    }

    void invalidateSnapshot() {
        this.statsSnapshot = null;
    }

    void setWarmupEndTick(RiggingRegion region, int slot, long endTick) {
        long normalized = Math.max(0L, endTick);
        if (region == RiggingRegion.WEAPONS && slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            weaponWarmupEndTicks[slot] = normalized;
            this.statsSnapshot = null;
        } else if (region == RiggingRegion.EQUIPMENT && slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) {
            equipmentWarmupEndTicks[slot] = normalized;
            this.statsSnapshot = null;
        }
    }

    void copyWarmupsFrom(long[] source) {
        if (source == null) {
            clearWarmups();
            return;
        }
        Arrays.fill(weaponWarmupEndTicks, 0L);
        Arrays.fill(equipmentWarmupEndTicks, 0L);
        int wLen = Math.min(WEAPON_WARMUP_SLOTS, source.length);
        for (int i = 0; i < wLen; i++) weaponWarmupEndTicks[i] = Math.max(0L, source[i]);
        int eLen = Math.min(EQUIPMENT_WARMUP_SLOTS, Math.max(0, source.length - WEAPON_WARMUP_SLOTS));
        for (int i = 0; i < eLen; i++) equipmentWarmupEndTicks[i] = Math.max(0L, source[WEAPON_WARMUP_SLOTS + i]);
        this.statsSnapshot = null;
    }

    void clearWarmups() {
        Arrays.fill(weaponWarmupEndTicks, 0L);
        Arrays.fill(equipmentWarmupEndTicks, 0L);
        this.statsSnapshot = null;
    }

    void clampWarmups(long now, long maxWarmupTicks) {
        boolean changed = clampArray(weaponWarmupEndTicks, now, maxWarmupTicks);
        changed |= clampArray(equipmentWarmupEndTicks, now, maxWarmupTicks);
        if (changed) this.statsSnapshot = null;
    }

    // 记录并计算服务端单 tick 水平位移平方，用于水面待机/巡航档位判定。
    double recordHorizontalDisplacementSqr(double x, double z) {
        if (!hasLastTickPos) {
            lastTickX = x;
            lastTickZ = z;
            hasLastTickPos = true;
            return 0.0;
        }
        double dx = x - lastTickX;
        double dz = z - lastTickZ;
        lastTickX = x;
        lastTickZ = z;
        return dx * dx + dz * dz;
    }

    private static boolean clampArray(long[] array, long now, long maxTicks) {
        boolean changed = false;
        for (int i = 0; i < array.length; i++) {
            long prev = array[i];
            long next = prev <= now ? 0L : (maxTicks > 0L ? Math.min(prev, now + maxTicks) : 0L);
            if (prev != next) {
                array[i] = next;
                changed = true;
            }
        }
        return changed;
    }

    private static List<Long> toList(long[] array) {
        if (allZero(array)) return List.of();
        List<Long> list = new ArrayList<>(array.length);
        for (long v : array) list.add(v);
        return list;
    }

    private static void copyFromList(List<Long> source, long[] target) {
        Arrays.fill(target, 0L);
        if (source == null) return;
        int len = Math.min(source.size(), target.length);
        for (int i = 0; i < len; i++) {
            Long v = source.get(i);
            target[i] = v != null && v > 0L ? v : 0L;
        }
    }

    private static List<Integer> toIntList(int[] array) {
        boolean any = false;
        for (int v : array) {
            if (v != 0) {
                any = true;
                break;
            }
        }
        if (!any) return List.of();
        List<Integer> list = new ArrayList<>(array.length);
        for (int v : array) list.add(v);
        return list;
    }

    private static void copyFromIntList(List<Integer> source, int[] target) {
        Arrays.fill(target, 0);
        if (source == null) return;
        int len = Math.min(source.size(), target.length);
        for (int i = 0; i < len; i++) {
            Integer v = source.get(i);
            target[i] = v != null && v > 0 ? v : 0;
        }
    }

    private static boolean allZero(long[] array) {
        for (long v : array) if (v != 0L) return false;
        return true;
    }
}
