package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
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
    public static final float UNSET_TRUNCATED_BONUS = -1.0F;
    public static final int WEAPON_WARMUP_SLOTS = 6;
    public static final int EQUIPMENT_WARMUP_SLOTS = 4;
    public static final int TOTAL_WARMUP_SLOTS = WEAPON_WARMUP_SLOTS + EQUIPMENT_WARMUP_SLOTS;
    public static final int UNINITIALIZED_DIVE_TICKS = -1;
    private static final AtomicLong CORE_GENERATION_SEQ = new AtomicLong(0L);

    // 持久化的在空出击账本条目（记录起飞时的支付来源 creativeFree，避免跨游戏模式结算刷弹刷油或吞资源）。
    public record ActiveSortieRecord(
            int slotIndex,
            ResourceLocation equipmentId,
            AircraftTacticalMode tacticalMode,
            Optional<AmmunitionType> ammoType,
            int remainingAmmoCount,
            float remainingBattleHp,
            float maxBattleHp,
            long lastDamagedTick,
            int remainingFuelMb,
            boolean creativeFree) {
        public static final Codec<ActiveSortieRecord> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.INT.fieldOf("slot").forGetter(ActiveSortieRecord::slotIndex),
                ResourceLocation.CODEC.fieldOf("equipment_id").forGetter(ActiveSortieRecord::equipmentId),
                Codec.INT.optionalFieldOf("tactical_mode", 0)
                        .xmap(AircraftTacticalMode::fromOrdinal, AircraftTacticalMode::ordinal)
                        .forGetter(ActiveSortieRecord::tacticalMode),
                Codec.STRING.optionalFieldOf("ammo_type")
                        .xmap(opt -> opt.flatMap(ActiveSortieRecord::parseAmmo),
                                opt -> opt.map(Enum::name))
                        .forGetter(ActiveSortieRecord::ammoType),
                Codec.INT.optionalFieldOf("remaining_ammo", 0).forGetter(ActiveSortieRecord::remainingAmmoCount),
                Codec.FLOAT.optionalFieldOf("remaining_hp", 1.0F).forGetter(ActiveSortieRecord::remainingBattleHp),
                Codec.FLOAT.optionalFieldOf("max_hp", 1.0F).forGetter(ActiveSortieRecord::maxBattleHp),
                Codec.LONG.optionalFieldOf("last_damaged_tick", 0L).forGetter(ActiveSortieRecord::lastDamagedTick),
                Codec.INT.optionalFieldOf("remaining_fuel_mb", 0).forGetter(ActiveSortieRecord::remainingFuelMb),
                Codec.BOOL.optionalFieldOf("creative_free", false).forGetter(ActiveSortieRecord::creativeFree)
        ).apply(inst, ActiveSortieRecord::new));

        private static Optional<AmmunitionType> parseAmmo(String name) {
            if (name == null || name.isBlank()) return Optional.empty();
            try {
                return Optional.of(AmmunitionType.valueOf(name));
            } catch (IllegalArgumentException ignored) {
                return Optional.empty();
            }
        }
    }

    private record PendingRepairPersist(
            int weaponMask,
            int equipmentMask,
            List<Long> warmupEnds,
            List<Long> reloadEnds,
            List<Integer> reloadDurations) {
        static final PendingRepairPersist EMPTY = new PendingRepairPersist(0, 0, List.of(), List.of(), List.of());
        static final Codec<PendingRepairPersist> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.INT.optionalFieldOf("weapon_mask", 0).forGetter(PendingRepairPersist::weaponMask),
                Codec.INT.optionalFieldOf("equipment_mask", 0).forGetter(PendingRepairPersist::equipmentMask),
                Codec.LONG.listOf().optionalFieldOf("warmup_ends", List.of()).forGetter(PendingRepairPersist::warmupEnds),
                Codec.LONG.listOf().optionalFieldOf("reload_ends", List.of()).forGetter(PendingRepairPersist::reloadEnds),
                Codec.INT.listOf().optionalFieldOf("reload_durations", List.of()).forGetter(PendingRepairPersist::reloadDurations)
        ).apply(inst, PendingRepairPersist::new));
    }

    public static final Codec<PlayerRiggingData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("core", ItemStack.EMPTY).forGetter(data -> data.core.copy()),
            Codec.BOOL.optionalFieldOf("transformed", false).forGetter(PlayerRiggingData::transformed),
            Codec.LONG.optionalFieldOf("cooldown_end_tick", 0L).forGetter(PlayerRiggingData::cooldownEndTick),
            Codec.FLOAT.optionalFieldOf("saved_health", NO_SAVED_HEALTH).forGetter(PlayerRiggingData::savedHealth),
            Codec.LONG.listOf().optionalFieldOf("weapon_warmups", List.of()).forGetter(data -> toList(data.weaponWarmupEndTicks)),
            Codec.LONG.listOf().optionalFieldOf("equipment_warmups", List.of()).forGetter(data -> toList(data.equipmentWarmupEndTicks)),
            Codec.LONG.optionalFieldOf("damage_control_cooldown_end_tick", 0L).forGetter(PlayerRiggingData::damageControlCooldownEndTick),
            PendingRepairPersist.CODEC.optionalFieldOf("pending_repairs", PendingRepairPersist.EMPTY).forGetter(PlayerRiggingData::exportPendingRepairs),
            Codec.INT.optionalFieldOf("dive_ticks_remaining", UNINITIALIZED_DIVE_TICKS).forGetter(PlayerRiggingData::diveTicksRemainingRaw),
            Codec.LONG.optionalFieldOf("dive_last_update_tick", 0L).forGetter(PlayerRiggingData::diveLastUpdateTick),
            Codec.BYTE.optionalFieldOf("selected_torpedo", (byte) 0).forGetter(PlayerRiggingData::encodeTorpedoAndGuardFlags),
            ActiveSortieRecord.CODEC.listOf().optionalFieldOf("active_sorties", List.of()).forGetter(PlayerRiggingData::exportActiveSorties),
            Codec.FLOAT.optionalFieldOf("saved_truncated_health_bonus", UNSET_TRUNCATED_BONUS).forGetter(PlayerRiggingData::savedTruncatedHealthBonus)
    ).apply(instance, PlayerRiggingData::new));

    private ItemStack core;
    private boolean transformed;
    private long cooldownEndTick;
    private float savedHealth;
    private final long[] weaponWarmupEndTicks = new long[WEAPON_WARMUP_SLOTS];
    private final long[] equipmentWarmupEndTicks = new long[EQUIPMENT_WARMUP_SLOTS];
    private long damageControlCooldownEndTick;
    private int pendingRepairWeaponMask;
    private int pendingRepairEquipmentMask;
    private final long[] repairWarmupEndTicks = new long[TOTAL_WARMUP_SLOTS];
    private final long[] repairReloadEndTicks = new long[TOTAL_WARMUP_SLOTS];
    private final int[] repairReloadDurations = new int[TOTAL_WARMUP_SLOTS];
    private int diveTicksRemaining = UNINITIALIZED_DIVE_TICKS;
    private long diveLastUpdateTick;
    private float savedTruncatedHealthBonus = UNSET_TRUNCATED_BONUS;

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
    private long lastCombatHurtTick;
    private float transformRegenBudget;
    private float transformRegenPerPulse;
    private int transformRegenPulsesRemaining;
    private int transformRegenTickCounter;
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
    private byte slotBlockedMask;
    private long mk10AutoGuardCooldownEndTick;
    private @Nullable UUID activeAutoInterceptorUuid;
    private int mk10ThreatEntityId = -1;
    private @Nullable MawsThreatSnapshot mawsThreat;
    private final Map<UUID, Long> mawsAlertCooldowns = new HashMap<>();
    private final Map<Integer, ActiveSortieRecord> activeSorties = new HashMap<>();
    private final Map<Integer, UUID> activeSortieEntityUuids = new HashMap<>();
    private final AircraftTacticalMode[] aircraftTacticalModes = new AircraftTacticalMode[WEAPON_WARMUP_SLOTS];
    private final AircraftFlightState[] aircraftFlightStates = new AircraftFlightState[WEAPON_WARMUP_SLOTS];
    private final int[] aircraftLiveFuelMb = new int[WEAPON_WARMUP_SLOTS];
    private final int[] aircraftLiveAmmo = new int[WEAPON_WARMUP_SLOTS];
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
                              List<Long> weaponWarmups, List<Long> equipmentWarmups,
                              long damageControlCooldownEndTick, PendingRepairPersist pendingRepairs,
                              int diveTicksRemaining, long diveLastUpdateTick, byte torpedoAndGuardFlags,
                              List<ActiveSortieRecord> persistedSorties, float savedTruncatedHealthBonus) {
        this.core = core == null || core.isEmpty() ? ItemStack.EMPTY : core.copy();
        this.transformed = transformed;
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
        this.savedHealth = transformed && Float.isFinite(savedHealth) && savedHealth > 0.0F ? savedHealth : NO_SAVED_HEALTH;
        this.savedTruncatedHealthBonus = Float.isFinite(savedTruncatedHealthBonus) && savedTruncatedHealthBonus >= 0.0F
                ? savedTruncatedHealthBonus : UNSET_TRUNCATED_BONUS;
        copyFromList(weaponWarmups, this.weaponWarmupEndTicks);
        copyFromList(equipmentWarmups, this.equipmentWarmupEndTicks);
        this.damageControlCooldownEndTick = Math.max(0L, damageControlCooldownEndTick);
        PendingRepairPersist pr = pendingRepairs == null ? PendingRepairPersist.EMPTY : pendingRepairs;
        this.pendingRepairWeaponMask = pr.weaponMask() & ((1 << WEAPON_WARMUP_SLOTS) - 1);
        this.pendingRepairEquipmentMask = pr.equipmentMask() & ((1 << EQUIPMENT_WARMUP_SLOTS) - 1);
        copyFromList(pr.warmupEnds(), this.repairWarmupEndTicks);
        copyFromList(pr.reloadEnds(), this.repairReloadEndTicks);
        copyFromIntList(pr.reloadDurations(), this.repairReloadDurations);
        this.diveTicksRemaining = diveTicksRemaining < 0 ? UNINITIALIZED_DIVE_TICKS : diveTicksRemaining;
        this.diveLastUpdateTick = Math.max(0L, diveLastUpdateTick);
        this.selectedTorpedoType = TorpedoType.fromOrdinal(torpedoAndGuardFlags & 0x0F);
        this.missileAutoGuardEnabled = (torpedoAndGuardFlags & 0x10) != 0;
        this.fireControlActive = false;
        this.coreGeneration = this.core.isEmpty() ? 0L : CORE_GENERATION_SEQ.incrementAndGet();
        this.activeCoreShipId = transformed ? RiggingCoreRules.definition(this.core).map(ship -> ship.id()).orElse(null) : null;
        Arrays.fill(this.aircraftTacticalModes, AircraftTacticalMode.CAP);
        Arrays.fill(this.aircraftFlightStates, AircraftFlightState.IDLE);
        if (persistedSorties != null) {
            for (ActiveSortieRecord rec : persistedSorties) {
                if (rec != null && rec.slotIndex() >= 0 && rec.slotIndex() < WEAPON_WARMUP_SLOTS) {
                    this.activeSorties.put(rec.slotIndex(), rec);
                    this.aircraftTacticalModes[rec.slotIndex()] = rec.tacticalMode();
                    this.aircraftLiveFuelMb[rec.slotIndex()] = Math.max(0, rec.remainingFuelMb());
                    this.aircraftLiveAmmo[rec.slotIndex()] = Math.max(0, rec.remainingAmmoCount());
                }
            }
        }
    }

    private PendingRepairPersist exportPendingRepairs() {
        return new PendingRepairPersist(
                pendingRepairWeaponMask,
                pendingRepairEquipmentMask,
                toList(repairWarmupEndTicks),
                toList(repairReloadEndTicks),
                toIntList(repairReloadDurations));
    }

    private List<ActiveSortieRecord> exportActiveSorties() {
        return activeSorties.isEmpty() ? List.of() : List.copyOf(activeSorties.values());
    }

    private byte encodeTorpedoAndGuardFlags() {
        return (byte) ((selectedTorpedoType.ordinal() & 0x0F) | (missileAutoGuardEnabled ? 0x10 : 0));
    }

    public static PlayerRiggingData empty() {
        return new PlayerRiggingData(ItemStack.EMPTY, false, 0L, NO_SAVED_HEALTH, List.of(), List.of(),
                0L, PendingRepairPersist.EMPTY, UNINITIALIZED_DIVE_TICKS, 0L, (byte) 0, List.of(), UNSET_TRUNCATED_BONUS);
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
    public boolean hasActiveSortie(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS && activeSorties.containsKey(slot);
    }
    public boolean hasAnyActiveSortie() {
        return !activeSorties.isEmpty();
    }
    public byte lockedAircraftSlotMask() {
        int mask = 0;
        for (int slot : activeSorties.keySet()) {
            if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
                mask |= (1 << slot);
            }
        }
        return (byte) mask;
    }
    public @Nullable ActiveSortieRecord activeSortie(int slot) {
        return activeSorties.get(slot);
    }
    public Map<Integer, ActiveSortieRecord> activeSortiesView() {
        return Map.copyOf(activeSorties);
    }
    public @Nullable UUID activeSortieEntityUuid(int slot) {
        return activeSortieEntityUuids.get(slot);
    }
    public void putActiveSortie(ActiveSortieRecord record, @Nullable UUID entityUuid, AircraftFlightState state) {
        if (record == null || record.slotIndex() < 0 || record.slotIndex() >= WEAPON_WARMUP_SLOTS) return;
        int slot = record.slotIndex();
        activeSorties.put(slot, record);
        if (entityUuid != null) {
            activeSortieEntityUuids.put(slot, entityUuid);
        } else {
            activeSortieEntityUuids.remove(slot);
        }
        aircraftTacticalModes[slot] = record.tacticalMode();
        aircraftFlightStates[slot] = state == null ? AircraftFlightState.PATROL : state;
        aircraftLiveFuelMb[slot] = Math.max(0, record.remainingFuelMb());
        aircraftLiveAmmo[slot] = Math.max(0, record.remainingAmmoCount());
    }
    public void updateActiveSortieProgress(int slot, int remainingAmmo, float remainingHp, long lastDamagedTick,
                                           int remainingFuelMb, AircraftFlightState state,
                                           AircraftTacticalMode tacticalMode) {
        ActiveSortieRecord existing = activeSorties.get(slot);
        if (existing == null) return;
        AircraftTacticalMode nextMode = tacticalMode != null ? tacticalMode : existing.tacticalMode();
        ActiveSortieRecord updated = new ActiveSortieRecord(
                slot,
                existing.equipmentId(),
                nextMode,
                existing.ammoType(),
                Math.max(0, remainingAmmo),
                Math.clamp(remainingHp, 0.0F, existing.maxBattleHp()),
                existing.maxBattleHp(),
                Math.max(existing.lastDamagedTick(), lastDamagedTick),
                Math.max(0, remainingFuelMb),
                existing.creativeFree());
        activeSorties.put(slot, updated);
        aircraftTacticalModes[slot] = nextMode;
        aircraftFlightStates[slot] = state == null ? AircraftFlightState.PATROL : state;
        aircraftLiveFuelMb[slot] = updated.remainingFuelMb();
        aircraftLiveAmmo[slot] = updated.remainingAmmoCount();
    }
    public @Nullable ActiveSortieRecord removeActiveSortie(int slot) {
        activeSortieEntityUuids.remove(slot);
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            aircraftFlightStates[slot] = AircraftFlightState.IDLE;
            aircraftLiveFuelMb[slot] = 0;
            aircraftLiveAmmo[slot] = 0;
        }
        return activeSorties.remove(slot);
    }
    public AircraftTacticalMode aircraftTacticalMode(int slot) {
        if (slot < 0 || slot >= WEAPON_WARMUP_SLOTS) return AircraftTacticalMode.CAP;
        AircraftTacticalMode m = aircraftTacticalModes[slot];
        return m == null ? AircraftTacticalMode.CAP : m;
    }
    public void setAircraftTacticalMode(int slot, AircraftTacticalMode mode) {
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) {
            aircraftTacticalModes[slot] = mode == null ? AircraftTacticalMode.CAP : mode;
        }
    }
    public void resetAircraftTacticalMode(int slot) {
        setAircraftTacticalMode(slot, AircraftTacticalMode.CAP);
    }
    public AircraftFlightState aircraftFlightState(int slot) {
        if (slot < 0 || slot >= WEAPON_WARMUP_SLOTS) return AircraftFlightState.IDLE;
        AircraftFlightState s = aircraftFlightStates[slot];
        return s == null ? AircraftFlightState.IDLE : s;
    }
    public int aircraftLiveFuelMb(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? aircraftLiveFuelMb[slot] : 0;
    }
    public int aircraftLiveAmmo(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? aircraftLiveAmmo[slot] : 0;
    }
    public List<AircraftTacticalMode> copyAircraftTacticalModes() {
        List<AircraftTacticalMode> list = new ArrayList<>(WEAPON_WARMUP_SLOTS);
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            list.add(aircraftTacticalMode(i));
        }
        return List.copyOf(list);
    }
    public List<AircraftFlightState> copyAircraftFlightStates() {
        List<AircraftFlightState> list = new ArrayList<>(WEAPON_WARMUP_SLOTS);
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            list.add(aircraftFlightState(i));
        }
        return List.copyOf(list);
    }
    public List<Integer> copyAircraftLiveFuelMb() {
        List<Integer> list = new ArrayList<>(WEAPON_WARMUP_SLOTS);
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            list.add(aircraftLiveFuelMb[i]);
        }
        return List.copyOf(list);
    }
    public List<Integer> copyAircraftLiveAmmo() {
        List<Integer> list = new ArrayList<>(WEAPON_WARMUP_SLOTS);
        for (int i = 0; i < WEAPON_WARMUP_SLOTS; i++) {
            list.add(aircraftLiveAmmo[i]);
        }
        return List.copyOf(list);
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
    public float savedTruncatedHealthBonus() { return savedTruncatedHealthBonus; }
    void setSavedTruncatedHealthBonus(float bonus) {
        this.savedTruncatedHealthBonus = Float.isFinite(bonus) && bonus >= 0.0F ? bonus : UNSET_TRUNCATED_BONUS;
    }
    public long lastCombatHurtTick() { return lastCombatHurtTick; }
    void setLastCombatHurtTick(long tick) { this.lastCombatHurtTick = Math.max(0L, tick); }
    public boolean isTransformRegenActive() {
        return transformed && transformRegenPulsesRemaining > 0 && transformRegenBudget > 1.0E-4F;
    }
    public float transformRegenBudget() { return transformRegenBudget; }
    float transformRegenPerPulse() { return transformRegenPerPulse; }
    int transformRegenPulsesRemaining() { return transformRegenPulsesRemaining; }
    int transformRegenTickCounter() { return transformRegenTickCounter; }
    void startTransformRegen(float budget, float perPulse, int totalPulses) {
        this.transformRegenBudget = Math.max(0.0F, budget);
        this.transformRegenPerPulse = Math.max(0.0F, perPulse);
        this.transformRegenPulsesRemaining = Math.max(0, totalPulses);
        this.transformRegenTickCounter = 0;
    }
    void setTransformRegenBudget(float budget) { this.transformRegenBudget = Math.max(0.0F, budget); }
    void setTransformRegenPulsesRemaining(int pulses) { this.transformRegenPulsesRemaining = Math.max(0, pulses); }
    void setTransformRegenTickCounter(int counter) { this.transformRegenTickCounter = Math.max(0, counter); }
    void clearTransformRegen() {
        this.transformRegenBudget = 0.0F;
        this.transformRegenPerPulse = 0.0F;
        this.transformRegenPulsesRemaining = 0;
        this.transformRegenTickCounter = 0;
    }
    void copyTransformRegenFrom(PlayerRiggingData source) {
        if (source == null || source.transformRegenPulsesRemaining <= 0 || source.transformRegenBudget <= 1.0E-4F) {
            clearTransformRegen();
            return;
        }
        this.transformRegenBudget = source.transformRegenBudget;
        this.transformRegenPerPulse = source.transformRegenPerPulse;
        this.transformRegenPulsesRemaining = source.transformRegenPulsesRemaining;
        this.transformRegenTickCounter = source.transformRegenTickCounter;
    }
    double propulsionWearAccumulator() { return propulsionWearAccumulator; }
    void setPropulsionWearAccumulator(double acc) { this.propulsionWearAccumulator = Double.isFinite(acc) ? Math.max(0.0, acc) : 0.0; }
    int radarTrackingWearCounter() { return radarTrackingWearCounter; }
    void setRadarTrackingWearCounter(int counter) { this.radarTrackingWearCounter = Math.max(0, counter); }
    int sonarTrackingWearCounter() { return sonarTrackingWearCounter; }
    void setSonarTrackingWearCounter(int counter) { this.sonarTrackingWearCounter = Math.max(0, counter); }

    public boolean isDefaultEmpty() {
        return core.isEmpty() && !transformed && cooldownEndTick == 0L && savedHealth <= 0.0F
                && !fireControlActive && allZero(weaponWarmupEndTicks) && allZero(equipmentWarmupEndTicks)
                && damageControlCooldownEndTick == 0L
                && quickRepairCooldownEndTick == 0L
                && pendingRepairWeaponMask == 0 && pendingRepairEquipmentMask == 0
                && allZero(repairWarmupEndTicks) && allZero(repairReloadEndTicks)
                && diveTicksRemaining == UNINITIALIZED_DIVE_TICKS
                && selectedTorpedoType == TorpedoType.STRAIGHT
                && !missileAutoGuardEnabled
                && activeSorties.isEmpty()
                && savedTruncatedHealthBonus < 0.0F;
    }

    // 仅允许同包服务端规则入口访问权威核心实例与状态写回。
    ItemStack internalCore() { return core; }

    void setCore(ItemStack stack) {
        this.core = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack;
        this.coreGeneration = CORE_GENERATION_SEQ.incrementAndGet();
        this.statsSnapshot = null;
        clearAllPendingRepairs();
        clearAllRepairSchedules();
        Arrays.fill(this.aircraftTacticalModes, AircraftTacticalMode.CAP);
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
            clearTransformRegen();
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
            if (!this.transformed) {
                this.lockState.clear();
            }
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
