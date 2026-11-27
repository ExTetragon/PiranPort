package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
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
    private static final AtomicLong CORE_GENERATION_SEQ = new AtomicLong(0L);

    public static final Codec<PlayerRiggingData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("core", ItemStack.EMPTY).forGetter(data -> data.core.copy()),
            Codec.BOOL.optionalFieldOf("transformed", false).forGetter(PlayerRiggingData::transformed),
            Codec.LONG.optionalFieldOf("cooldown_end_tick", 0L).forGetter(PlayerRiggingData::cooldownEndTick),
            Codec.FLOAT.optionalFieldOf("saved_health", NO_SAVED_HEALTH).forGetter(PlayerRiggingData::savedHealth),
            Codec.LONG.listOf().optionalFieldOf("weapon_warmups", List.of()).forGetter(data -> toList(data.weaponWarmupEndTicks)),
            Codec.LONG.listOf().optionalFieldOf("equipment_warmups", List.of()).forGetter(data -> toList(data.equipmentWarmupEndTicks)),
            UUIDUtil.CODEC.optionalFieldOf("active_target_dummy").forGetter(data -> Optional.ofNullable(data.activeTargetDummyUuid))
    ).apply(instance, PlayerRiggingData::new));

    private ItemStack core;
    private boolean transformed;
    private long cooldownEndTick;
    private float savedHealth;
    private final long[] weaponWarmupEndTicks = new long[WEAPON_WARMUP_SLOTS];
    private final long[] equipmentWarmupEndTicks = new long[EQUIPMENT_WARMUP_SLOTS];
    @Nullable private UUID activeTargetDummyUuid;

    private boolean fireControlActive;
    private boolean surfaceSprinting;
    private long coreGeneration;
    private int fuelSubRemainder;
    private CruiseGear cruiseGear = CruiseGear.IDLE;
    private int aircraftRefuelTickCounter;
    @Nullable private ResourceLocation activeCoreShipId;
    @Nullable private RiggingStatsSnapshot statsSnapshot;
    @Nullable private ShipStats appliedAttributeStats;
    private double lastTickX;
    private double lastTickZ;
    private boolean hasLastTickPos;

    // 模块 5 瞬态战斗状态（不持久化，退变身/退射控按边界清理）。
    private int selectedWeaponSlot;
    private ShellType selectedShellType = ShellType.HE;
    private FireMode fireMode = FireMode.SALVO;
    private boolean sentryAutoDefense;
    private boolean fireControlSecondaryPaused;
    private byte slotBlockedMask;
    private final long[] weaponReloadEndTicks = new long[WEAPON_WARMUP_SLOTS];
    private final long[] secondaryReloadEndTicks = new long[EQUIPMENT_WARMUP_SLOTS];
    private int rippleNextSlot;
    private int secondaryScanCounter;
    private final Deque<QueuedSalvoShot> pendingSalvoShots = new ArrayDeque<>();
    private final FireControlLockState lockState = new FireControlLockState();

    record QueuedSalvoShot(long fireAtTick, int slotIndex, ShellType shellType,
                           @Nullable Vec3 fallbackAimPoint, boolean allowFcsLock) {}

    private PlayerRiggingData(ItemStack core, boolean transformed, long cooldownEndTick, float savedHealth,
                              List<Long> weaponWarmups, List<Long> equipmentWarmups, Optional<UUID> activeTargetDummy) {
        this.core = core == null || core.isEmpty() ? ItemStack.EMPTY : core.copy();
        this.transformed = transformed;
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
        this.savedHealth = transformed && Float.isFinite(savedHealth) && savedHealth > 0.0F ? savedHealth : NO_SAVED_HEALTH;
        copyFromList(weaponWarmups, this.weaponWarmupEndTicks);
        copyFromList(equipmentWarmups, this.equipmentWarmupEndTicks);
        this.activeTargetDummyUuid = activeTargetDummy != null ? activeTargetDummy.orElse(null) : null;
        this.fireControlActive = false;
        this.coreGeneration = this.core.isEmpty() ? 0L : CORE_GENERATION_SEQ.incrementAndGet();
        this.activeCoreShipId = transformed ? RiggingCoreRules.definition(this.core).map(ship -> ship.id()).orElse(null) : null;
    }

    public static PlayerRiggingData empty() {
        return new PlayerRiggingData(ItemStack.EMPTY, false, 0L, NO_SAVED_HEALTH, List.of(), List.of(), Optional.empty());
    }

    public boolean hasCore() { return !core.isEmpty(); }
    public ItemStack coreCopy() { return core.isEmpty() ? ItemStack.EMPTY : core.copy(); }
    public boolean transformed() { return transformed; }
    public long cooldownEndTick() { return cooldownEndTick; }
    public float savedHealth() { return savedHealth; }
    public boolean fireControlActive() { return fireControlActive; }
    public boolean surfaceSprinting() { return surfaceSprinting; }
    public long coreGeneration() { return coreGeneration; }
    public CruiseGear cruiseGear() { return cruiseGear; }
    public int fuelSubRemainder() { return fuelSubRemainder; }
    public int aircraftRefuelTickCounter() { return aircraftRefuelTickCounter; }
    public @Nullable ResourceLocation activeCoreShipId() { return activeCoreShipId; }
    public int selectedWeaponSlot() { return selectedWeaponSlot; }
    public ShellType selectedShellType() { return selectedShellType; }
    public FireMode fireMode() { return fireMode; }
    public boolean sentryAutoDefense() { return sentryAutoDefense; }
    public boolean fireControlSecondaryPaused() { return fireControlSecondaryPaused; }
    public byte slotBlockedMask() { return slotBlockedMask; }
    public FireControlLockState lockState() { return lockState; }
    public long weaponReloadEndTick(int slot) {
        return slot >= 0 && slot < WEAPON_WARMUP_SLOTS ? weaponReloadEndTicks[slot] : 0L;
    }
    public long[] copyWeaponReloadEndTicks() {
        return Arrays.copyOf(weaponReloadEndTicks, weaponReloadEndTicks.length);
    }
    long secondaryReloadEndTick(int slot) {
        return slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS ? secondaryReloadEndTicks[slot] : 0L;
    }
    void setWeaponReloadEndTick(int slot, long endTick) {
        if (slot >= 0 && slot < WEAPON_WARMUP_SLOTS) weaponReloadEndTicks[slot] = Math.max(0L, endTick);
    }
    void setSecondaryReloadEndTick(int slot, long endTick) {
        if (slot >= 0 && slot < EQUIPMENT_WARMUP_SLOTS) secondaryReloadEndTicks[slot] = Math.max(0L, endTick);
    }
    void setSelectedWeaponSlot(int slot) {
        this.selectedWeaponSlot = Math.clamp(slot, 0, WEAPON_WARMUP_SLOTS - 1);
    }
    void setSelectedShellType(ShellType type) {
        this.selectedShellType = type == null ? ShellType.HE : type;
    }
    void setFireMode(FireMode mode) {
        this.fireMode = mode == null ? FireMode.SALVO : mode;
    }
    void setSentryAutoDefense(boolean enabled) {
        this.sentryAutoDefense = enabled;
    }
    void setFireControlSecondaryPaused(boolean paused) {
        this.fireControlSecondaryPaused = paused;
    }
    void setSlotBlockedMask(byte mask) {
        this.slotBlockedMask = mask;
    }
    int rippleNextSlot() { return rippleNextSlot; }
    void setRippleNextSlot(int slot) { this.rippleNextSlot = Math.floorMod(slot, WEAPON_WARMUP_SLOTS); }
    int secondaryScanCounter() { return secondaryScanCounter; }
    void setSecondaryScanCounter(int counter) { this.secondaryScanCounter = Math.max(0, counter); }
    Deque<QueuedSalvoShot> pendingSalvoShots() { return pendingSalvoShots; }
    boolean isSlotQueuedInSalvo(int slot) {
        for (QueuedSalvoShot shot : pendingSalvoShots) {
            if (shot.slotIndex() == slot) return true;
        }
        return false;
    }
    void clearCombatTransientState() {
        Arrays.fill(weaponReloadEndTicks, 0L);
        Arrays.fill(secondaryReloadEndTicks, 0L);
        pendingSalvoShots.clear();
        lockState.clear();
        rippleNextSlot = 0;
        secondaryScanCounter = 0;
        fireControlSecondaryPaused = false;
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

    public @Nullable UUID activeTargetDummyUuid() {
        return activeTargetDummyUuid;
    }

    void setActiveTargetDummyUuid(@Nullable UUID uuid) {
        this.activeTargetDummyUuid = uuid;
    }

    public boolean isDefaultEmpty() {
        return core.isEmpty() && !transformed && cooldownEndTick == 0L && savedHealth <= 0.0F
                && !fireControlActive && allZero(weaponWarmupEndTicks) && allZero(equipmentWarmupEndTicks)
                && activeTargetDummyUuid == null;
    }

    // 仅允许同包服务端规则入口访问权威核心实例与状态写回。
    ItemStack internalCore() { return core; }

    void setCore(ItemStack stack) {
        this.core = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack;
        this.coreGeneration = CORE_GENERATION_SEQ.incrementAndGet();
        this.statsSnapshot = null;
    }

    void setTransformed(boolean transformed) {
        this.transformed = transformed;
        this.statsSnapshot = null;
        if (!transformed) {
            this.fireControlActive = false;
            this.surfaceSprinting = false;
            this.savedHealth = NO_SAVED_HEALTH;
            this.fuelSubRemainder = 0;
            this.cruiseGear = CruiseGear.IDLE;
            this.aircraftRefuelTickCounter = 0;
            this.activeCoreShipId = null;
            this.appliedAttributeStats = null;
            this.hasLastTickPos = false;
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

    private static boolean allZero(long[] array) {
        for (long v : array) if (v != 0L) return false;
        return true;
    }
}
