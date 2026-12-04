package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.CombatWeaponChannel;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.item.rigging.RiggingStatsCalculator;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 不可变分级只读摘要：本人摘要不含 45 格仓库明细，追踪者快照仅含渲染所需的最小外观集合。
public final class PlayerRiggingSummary {
    public static final int MAX_VISIBLE_WEAPONS = 6;

    private PlayerRiggingSummary() {}

    public record CombatSnapshot(
            int selectedSlot,
            ShellType selectedShell,
            TorpedoType selectedTorpedo,
            FireMode fireMode,
            boolean sentryEnabled,
            boolean fireControlSecondaryPaused,
            byte slotBlockedMask,
            byte slotNoAmmoMask,
            int selectedAmmoCount,
            int readySalvoCount,
            int totalChannelCount,
            List<Long> weaponReloadEndTicks,
            List<Integer> weaponReloadDurations,
            int lockedEntityId,
            int accumulatedLockTicks,
            LockStatus lockStatus,
            float sensorConvergeMultiplier,
            FireMode missileFireMode,
            boolean missileAutoGuardEnabled,
            int mk10ThreatEntityId,
            long mk10AutoGuardCooldownEndTick,
            byte lockedAircraftSlotMask,
            List<AircraftTacticalMode> aircraftTacticalModes,
            List<AircraftFlightState> aircraftFlightStates,
            List<Integer> aircraftLiveFuelMb,
            List<Integer> aircraftLiveAmmo,
            boolean hasSecondaryGun,
            boolean weaponsFreeMode) {
        public static final List<Integer> ZERO_WEAPON_DURATIONS = List.of(0, 0, 0, 0, 0, 0);
        public static final List<AircraftTacticalMode> DEFAULT_AIRCRAFT_MODES = List.of(
                AircraftTacticalMode.CAP, AircraftTacticalMode.CAP, AircraftTacticalMode.CAP,
                AircraftTacticalMode.CAP, AircraftTacticalMode.CAP, AircraftTacticalMode.CAP);
        public static final List<AircraftFlightState> DEFAULT_AIRCRAFT_STATES = List.of(
                AircraftFlightState.IDLE, AircraftFlightState.IDLE, AircraftFlightState.IDLE,
                AircraftFlightState.IDLE, AircraftFlightState.IDLE, AircraftFlightState.IDLE);

        public static final CombatSnapshot EMPTY = new CombatSnapshot(
                0, ShellType.HE, TorpedoType.STRAIGHT, FireMode.SALVO, false, false, (byte) 0, (byte) 0, 0, 0, 0,
                List.of(0L, 0L, 0L, 0L, 0L, 0L), ZERO_WEAPON_DURATIONS, -1, 0, LockStatus.TRACKING, 1.0F,
                FireMode.SALVO, false, -1, 0L, (byte) 0, DEFAULT_AIRCRAFT_MODES, DEFAULT_AIRCRAFT_STATES,
                ZERO_WEAPON_DURATIONS, ZERO_WEAPON_DURATIONS, false, false);

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, TorpedoType selectedTorpedo, FireMode fireMode,
                              boolean sentryEnabled, boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              byte slotNoAmmoMask, int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier,
                              FireMode missileFireMode, boolean missileAutoGuardEnabled,
                              int mk10ThreatEntityId, long mk10AutoGuardCooldownEndTick,
                              byte lockedAircraftSlotMask,
                              List<AircraftTacticalMode> aircraftTacticalModes,
                              List<AircraftFlightState> aircraftFlightStates,
                              List<Integer> aircraftLiveFuelMb,
                              List<Integer> aircraftLiveAmmo,
                              boolean hasSecondaryGun) {
            this(selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, slotNoAmmoMask, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier, missileFireMode, missileAutoGuardEnabled,
                    mk10ThreatEntityId, mk10AutoGuardCooldownEndTick, lockedAircraftSlotMask,
                    aircraftTacticalModes, aircraftFlightStates, aircraftLiveFuelMb, aircraftLiveAmmo,
                    hasSecondaryGun, false);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, TorpedoType selectedTorpedo, FireMode fireMode,
                              boolean sentryEnabled, boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              byte slotNoAmmoMask, int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier,
                              FireMode missileFireMode, boolean missileAutoGuardEnabled,
                              int mk10ThreatEntityId, long mk10AutoGuardCooldownEndTick,
                              byte lockedAircraftSlotMask,
                              List<AircraftTacticalMode> aircraftTacticalModes,
                              List<AircraftFlightState> aircraftFlightStates,
                              List<Integer> aircraftLiveFuelMb,
                              List<Integer> aircraftLiveAmmo) {
            this(selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, slotNoAmmoMask, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier, missileFireMode, missileAutoGuardEnabled,
                    mk10ThreatEntityId, mk10AutoGuardCooldownEndTick, lockedAircraftSlotMask,
                    aircraftTacticalModes, aircraftFlightStates, aircraftLiveFuelMb, aircraftLiveAmmo, false);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, TorpedoType selectedTorpedo, FireMode fireMode,
                              boolean sentryEnabled, boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              byte slotNoAmmoMask, int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier,
                              FireMode missileFireMode, boolean missileAutoGuardEnabled,
                              int mk10ThreatEntityId, long mk10AutoGuardCooldownEndTick) {
            this(selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, slotNoAmmoMask, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier, missileFireMode, missileAutoGuardEnabled,
                    mk10ThreatEntityId, mk10AutoGuardCooldownEndTick, (byte) 0,
                    DEFAULT_AIRCRAFT_MODES, DEFAULT_AIRCRAFT_STATES, ZERO_WEAPON_DURATIONS, ZERO_WEAPON_DURATIONS);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, TorpedoType selectedTorpedo, FireMode fireMode,
                              boolean sentryEnabled, boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              byte slotNoAmmoMask, int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier) {
            this(selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, slotNoAmmoMask, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier, FireMode.SALVO, false, -1, 0L);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, TorpedoType selectedTorpedo, FireMode fireMode,
                              boolean sentryEnabled, boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier) {
            this(selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, (byte) 0, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, FireMode fireMode, boolean sentryEnabled,
                              boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, List<Integer> weaponReloadDurations,
                              int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier) {
            this(selectedSlot, selectedShell, TorpedoType.STRAIGHT, fireMode, sentryEnabled, fireControlSecondaryPaused,
                    slotBlockedMask, (byte) 0, selectedAmmoCount, readySalvoCount, totalChannelCount,
                    weaponReloadEndTicks, weaponReloadDurations, lockedEntityId, accumulatedLockTicks,
                    lockStatus, sensorConvergeMultiplier);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, FireMode fireMode, boolean sentryEnabled,
                              boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus, float sensorConvergeMultiplier) {
            this(selectedSlot, selectedShell, TorpedoType.STRAIGHT, fireMode, sentryEnabled, fireControlSecondaryPaused, slotBlockedMask,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, weaponReloadEndTicks, ZERO_WEAPON_DURATIONS,
                    lockedEntityId, accumulatedLockTicks, lockStatus, sensorConvergeMultiplier);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, FireMode fireMode, boolean sentryEnabled,
                              boolean fireControlSecondaryPaused, byte slotBlockedMask,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus) {
            this(selectedSlot, selectedShell, TorpedoType.STRAIGHT, fireMode, sentryEnabled, fireControlSecondaryPaused, slotBlockedMask,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, weaponReloadEndTicks, ZERO_WEAPON_DURATIONS,
                    lockedEntityId, accumulatedLockTicks, lockStatus, 1.0F);
        }

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, FireMode fireMode, boolean sentryEnabled,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus) {
            this(selectedSlot, selectedShell, TorpedoType.STRAIGHT, fireMode, sentryEnabled, false, (byte) 0,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, weaponReloadEndTicks, ZERO_WEAPON_DURATIONS,
                    lockedEntityId, accumulatedLockTicks, lockStatus, 1.0F);
        }

        public CombatSnapshot {
            selectedSlot = Math.clamp(selectedSlot, 0, MAX_VISIBLE_WEAPONS - 1);
            selectedShell = selectedShell == null ? ShellType.HE : selectedShell;
            selectedTorpedo = selectedTorpedo == null ? TorpedoType.STRAIGHT : selectedTorpedo;
            fireMode = fireMode == null ? FireMode.SALVO : fireMode;
            selectedAmmoCount = Math.max(0, selectedAmmoCount);
            readySalvoCount = Math.max(0, readySalvoCount);
            totalChannelCount = Math.max(0, totalChannelCount);
            if (weaponReloadEndTicks == null || weaponReloadEndTicks.size() != MAX_VISIBLE_WEAPONS) {
                Long[] normalized = new Long[MAX_VISIBLE_WEAPONS];
                Arrays.fill(normalized, 0L);
                if (weaponReloadEndTicks != null) {
                    int n = Math.min(MAX_VISIBLE_WEAPONS, weaponReloadEndTicks.size());
                    for (int i = 0; i < n; i++) {
                        Long v = weaponReloadEndTicks.get(i);
                        normalized[i] = v != null && v > 0L ? v : 0L;
                    }
                }
                weaponReloadEndTicks = List.of(normalized);
            } else {
                weaponReloadEndTicks = List.copyOf(weaponReloadEndTicks);
            }
            if (weaponReloadDurations == null || weaponReloadDurations.size() != MAX_VISIBLE_WEAPONS) {
                Integer[] normDur = new Integer[MAX_VISIBLE_WEAPONS];
                Arrays.fill(normDur, 0);
                if (weaponReloadDurations != null) {
                    int n = Math.min(MAX_VISIBLE_WEAPONS, weaponReloadDurations.size());
                    for (int i = 0; i < n; i++) {
                        Integer v = weaponReloadDurations.get(i);
                        normDur[i] = v != null && v > 0 ? v : 0;
                    }
                }
                weaponReloadDurations = List.of(normDur);
            } else {
                weaponReloadDurations = List.copyOf(weaponReloadDurations);
            }
            accumulatedLockTicks = Math.max(0, accumulatedLockTicks);
            lockStatus = lockStatus == null ? LockStatus.TRACKING : lockStatus;
            sensorConvergeMultiplier = Float.isFinite(sensorConvergeMultiplier) && sensorConvergeMultiplier > 0.1F
                    ? sensorConvergeMultiplier : 1.0F;
            aircraftTacticalModes = normalizeModes(aircraftTacticalModes);
            aircraftFlightStates = normalizeStates(aircraftFlightStates);
            aircraftLiveFuelMb = normalizeInts(aircraftLiveFuelMb);
            aircraftLiveAmmo = normalizeInts(aircraftLiveAmmo);
        }

        private static List<AircraftTacticalMode> normalizeModes(List<AircraftTacticalMode> input) {
            if (input != null && input.size() == MAX_VISIBLE_WEAPONS) return List.copyOf(input);
            AircraftTacticalMode[] arr = new AircraftTacticalMode[MAX_VISIBLE_WEAPONS];
            Arrays.fill(arr, AircraftTacticalMode.CAP);
            if (input != null) {
                for (int i = 0; i < Math.min(MAX_VISIBLE_WEAPONS, input.size()); i++) {
                    arr[i] = input.get(i) != null ? input.get(i) : AircraftTacticalMode.CAP;
                }
            }
            return List.of(arr);
        }

        private static List<AircraftFlightState> normalizeStates(List<AircraftFlightState> input) {
            if (input != null && input.size() == MAX_VISIBLE_WEAPONS) return List.copyOf(input);
            AircraftFlightState[] arr = new AircraftFlightState[MAX_VISIBLE_WEAPONS];
            Arrays.fill(arr, AircraftFlightState.IDLE);
            if (input != null) {
                for (int i = 0; i < Math.min(MAX_VISIBLE_WEAPONS, input.size()); i++) {
                    arr[i] = input.get(i) != null ? input.get(i) : AircraftFlightState.IDLE;
                }
            }
            return List.of(arr);
        }

        private static List<Integer> normalizeInts(List<Integer> input) {
            if (input != null && input.size() == MAX_VISIBLE_WEAPONS) return List.copyOf(input);
            Integer[] arr = new Integer[MAX_VISIBLE_WEAPONS];
            Arrays.fill(arr, 0);
            if (input != null) {
                for (int i = 0; i < Math.min(MAX_VISIBLE_WEAPONS, input.size()); i++) {
                    Integer v = input.get(i);
                    arr[i] = v != null && v > 0 ? v : 0;
                }
            }
            return List.of(arr);
        }

        public boolean isAircraftSlotLocked(int slot) {
            return slot >= 0 && slot < MAX_VISIBLE_WEAPONS && ((lockedAircraftSlotMask & (1 << slot)) != 0);
        }

        public AircraftTacticalMode aircraftTacticalMode(int slot) {
            return slot >= 0 && slot < aircraftTacticalModes.size() ? aircraftTacticalModes.get(slot) : AircraftTacticalMode.CAP;
        }

        public AircraftFlightState aircraftFlightState(int slot) {
            return slot >= 0 && slot < aircraftFlightStates.size() ? aircraftFlightStates.get(slot) : AircraftFlightState.IDLE;
        }

        public int aircraftLiveFuelMb(int slot) {
            return slot >= 0 && slot < aircraftLiveFuelMb.size() ? aircraftLiveFuelMb.get(slot) : 0;
        }

        public int aircraftLiveAmmo(int slot) {
            return slot >= 0 && slot < aircraftLiveAmmo.size() ? aircraftLiveAmmo.get(slot) : 0;
        }

        public boolean isSlotBlocked(int slot) {
            return slot >= 0 && slot < MAX_VISIBLE_WEAPONS && ((slotBlockedMask & (1 << slot)) != 0);
        }

        public boolean isSlotNoAmmo(int slot) {
            return slot >= 0 && slot < MAX_VISIBLE_WEAPONS && ((slotNoAmmoMask & (1 << slot)) != 0);
        }

        public boolean lockLosValid() {
            return lockedEntityId >= 0 && lockStatus == LockStatus.TRACKING;
        }

        public long reloadEndTick(int slot) {
            return slot >= 0 && slot < weaponReloadEndTicks.size() ? weaponReloadEndTicks.get(slot) : 0L;
        }

        public int reloadDurationTicks(int slot) {
            return slot >= 0 && slot < weaponReloadDurations.size() ? weaponReloadDurations.get(slot) : 0;
        }

        public static CombatSnapshot from(PlayerRiggingData data, ItemStack core, long now) {
            return from(data, core, now, false);
        }

        public static CombatSnapshot from(PlayerRiggingData data, ItemStack core, long now, boolean creative) {
            return from(data, core, now, creative, data != null ? data.effectiveSnapshot(now) : RiggingStatsSnapshot.EMPTY);
        }

        private static CombatSnapshot from(PlayerRiggingData data, ItemStack core, long now, boolean creative,
                                           RiggingStatsSnapshot statsSnapshot) {
            if (data == null || !data.transformed() || core.isEmpty()) return EMPTY;
            boolean sentry = data.sentryAutoDefense();
            var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
            int slots = Math.min(MAX_VISIBLE_WEAPONS, weaponInv.getSlots());
            WeaponCombatSpec[] slotSpecs = new WeaponCombatSpec[slots];
            for (int i = 0; i < slots; i++) {
                slotSpecs[i] = slotSpec(weaponInv, i, slots);
            }
            int selected = data.selectedWeaponSlot();
            WeaponCombatSpec selectedSpec = (selected >= 0 && selected < slots) ? slotSpecs[selected] : null;
            if (selectedSpec == null) {
                for (int i = 0; i < slots; i++) {
                    if (slotSpecs[i] != null) {
                        selected = i;
                        selectedSpec = slotSpecs[i];
                        break;
                    }
                }
            }
            int[] ammoCounts = countAllAmmo(core);
            CombatWeaponChannel activeChannel = selectedSpec != null
                    ? selectedSpec.combatChannel()
                    : CombatWeaponChannel.MAIN_GUN;
            AmmunitionType activeAmmo = selectedSpec != null
                    ? selectedSpec.requiredAmmo(data.selectedShellType(), data.selectedTorpedoType())
                    : data.selectedShellType().ammunitionType();
            int ammoCount = ammoCounts[activeAmmo.ordinal()];

            int totalChannel = 0;
            int readyCount = 0;
            int simulatedAmmo = ammoCount;
            boolean singleMode = activeChannel == CombatWeaponChannel.ANTI_AIR_MISSILE
                    || (activeChannel == CombatWeaponChannel.ANTI_SHIP_MISSILE
                    ? data.missileFireMode() == FireMode.SINGLE
                    : data.fireMode() == FireMode.SINGLE);
            byte noAmmoMask = 0;
            List<Long> reloads = new ArrayList<>(MAX_VISIBLE_WEAPONS);
            List<Integer> reloadDurations = new ArrayList<>(MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < MAX_VISIBLE_WEAPONS; i++) {
                WeaponCombatSpec slotSp = i < slots ? slotSpecs[i] : null;
                boolean slotNoAmmo = false;
                if (!creative && slotSp != null) {
                    AmmunitionType slotAmmo = slotSp.requiredAmmo(data.selectedShellType(), data.selectedTorpedoType());
                    slotNoAmmo = ammoCounts[slotAmmo.ordinal()] < slotSp.ammoCostPerShot();
                    if (slotNoAmmo) {
                        noAmmoMask |= (byte) (1 << i);
                    }
                }
                long end = slotNoAmmo ? 0L : data.weaponReloadEndTick(i);
                reloads.add(end > now ? end : 0L);
                if (end > now) {
                    int dur = data.weaponReloadDurationTicks(i);
                    reloadDurations.add(dur > 0 ? dur : (int) Math.max(1L, Math.min(Integer.MAX_VALUE, end - now)));
                } else {
                    reloadDurations.add(0);
                }
                if (i >= slots || slotSp == null) continue;
                WeaponCombatSpec spec = slotSp;
                if (singleMode) {
                    if (i != selected) continue;
                } else if (spec.combatChannel() != activeChannel) {
                    continue;
                }
                totalChannel++;
                boolean warming = data.warmupEndTick(RiggingRegion.WEAPONS, i) > now;
                boolean reloading = end > now;
                boolean queued = data.isSlotQueuedInSalvo(i);
                if (!warming && !reloading && !queued && !slotNoAmmo && (creative || simulatedAmmo >= spec.ammoCostPerShot())) {
                    readyCount++;
                    if (!creative) {
                        simulatedAmmo -= spec.ammoCostPerShot();
                    }
                }
            }
            FireControlLockState lock = data.lockState();
            float convergeMult = statsSnapshot.sensorProfile().convergeSpeedMultiplier();
            boolean hasSecondary = statsSnapshot.hasInstalledSecondaryGun();
            return new CombatSnapshot(selected, data.selectedShellType(), data.selectedTorpedoType(), data.fireMode(), sentry,
                    data.fireControlSecondaryPaused(), data.slotBlockedMask(), noAmmoMask,
                    ammoCount, readyCount, totalChannel, reloads, reloadDurations,
                    lock.targetEntityId(), lock.accumulatedLockTicks(), lock.status(), convergeMult,
                    data.missileFireMode(), data.isMissileAutoGuardEnabled(),
                    data.mk10ThreatEntityId(), Math.max(0L, data.mk10AutoGuardCooldownEndTick()),
                    data.lockedAircraftSlotMask(), data.copyAircraftTacticalModes(),
                    data.copyAircraftFlightStates(), data.copyAircraftLiveFuelMb(), data.copyAircraftLiveAmmo(),
                    hasSecondary, data.isWeaponsFreeMode());
        }

        private static WeaponCombatSpec slotSpec(com.lex0v0.piranport.content.item.rigging.RiggingItemHandler inv,
                                                 int slot, int slots) {
            if (slot < 0 || slot >= slots) return null;
            ItemStack stack = inv.getStackInSlot(slot);
            if (!inv.isItemValid(slot, stack) || !EquipmentRules.operational(stack)) return null;
            return EquipmentRules.definition(stack)
                    .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                    .filter(spec -> spec.combatChannel().isActiveManualChannel())
                    .orElse(null);
        }

        private static int[] countAllAmmo(ItemStack core) {
            int[] totals = new int[AmmunitionType.values().length];
            var ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
            int ammoSlots = ammoInv.getSlots();
            for (int i = 0; i < ammoSlots; i++) {
                ItemStack stack = ammoInv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() instanceof AmmunitionItem item) {
                    totals[item.type().ordinal()] += stack.getCount();
                }
            }
            return totals;
        }
    }

    public record SelfSummary(
            boolean hasCore,
            RiggingCoreRules.IdentityStatus identityStatus,
            Optional<ResourceLocation> shipId,
            Optional<ShipSize> shipSize,
            Optional<ShipType> shipType,
            int proficiency,
            int fuelAmount,
            int fuelCapacity,
            boolean transformed,
            boolean fireControlActive,
            long cooldownEndTick,
            int weaponOccupied,
            int equipmentOccupied,
            int ammunitionOccupied,
            int cargoOccupied,
            ShipStats totalStats,
            CruiseGear cruiseGear,
            CombatSnapshot combat,
            long serverOverworldTick,
            RiggingFitEvaluator.OverweightLevel overweightLevel,
            byte unfitSlotMask,
            int quickRepairCount,
            int damageControlCount,
            long damageControlCooldownEndTick,
            long quickRepairCooldownEndTick,
            int quickRepairCooldownTicks,
            List<Long> secondaryReloadEndTicks,
            List<Integer> secondaryReloadDurations,
            int diveTicksRemaining,
            int maxDiveTicks,
            long stealthBrokenEndTick,
            @Nullable PlayerRiggingData.MawsThreatSnapshot mawsThreat,
            List<ResourceLocation> learnedTactics,
            List<ResourceLocation> equippedTactics,
            Optional<RiggingTacticsData.ActiveTraining> activeTraining,
            boolean landNavigationEnabled,
            boolean highAngleEvasionActive,
            boolean unsinkableActive) {
        public static final List<Long> ZERO_SECONDARY_RELOADS = List.of(0L, 0L, 0L, 0L);
        public static final List<Integer> ZERO_SECONDARY_DURATIONS = List.of(0, 0, 0, 0);
        public static final int DEFAULT_MAX_DIVE_TICKS = 2400;

        public static final SelfSummary EMPTY = new SelfSummary(
                false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(), Optional.empty(),
                0, 0, 0, false, false, 0L, 0, 0, 0, 0, ShipStats.ZERO, CruiseGear.IDLE, CombatSnapshot.EMPTY, 0L,
                RiggingFitEvaluator.OverweightLevel.NONE, (byte) 0, 0, 0, 0L, 0L, 40,
                ZERO_SECONDARY_RELOADS, ZERO_SECONDARY_DURATIONS, DEFAULT_MAX_DIVE_TICKS, DEFAULT_MAX_DIVE_TICKS, 0L, null,
                List.of(), List.of(), Optional.empty(), true, false, false);

        public boolean hasLearnedTactic(@Nullable ResourceLocation id) {
            return id != null && learnedTactics.contains(id);
        }

        public boolean hasEquippedTactic(@Nullable ResourceLocation id) {
            return id != null && equippedTactics.contains(id);
        }

        public boolean isStealthBrokenAt(long overworldTick) {
            return stealthBrokenEndTick > overworldTick;
        }

        public boolean isAircraftSlotLocked(int slot) {
            return combat.isAircraftSlotLocked(slot);
        }

        public SelfSummary {
            combat = combat == null ? CombatSnapshot.EMPTY : combat;
            serverOverworldTick = Math.max(0L, serverOverworldTick);
            overweightLevel = overweightLevel == null ? RiggingFitEvaluator.OverweightLevel.NONE : overweightLevel;
            quickRepairCount = Math.max(0, quickRepairCount);
            damageControlCount = Math.max(0, damageControlCount);
            damageControlCooldownEndTick = Math.max(0L, damageControlCooldownEndTick);
            quickRepairCooldownEndTick = Math.max(0L, quickRepairCooldownEndTick);
            quickRepairCooldownTicks = Math.max(1, quickRepairCooldownTicks);
            maxDiveTicks = Math.max(20, maxDiveTicks);
            diveTicksRemaining = Math.clamp(diveTicksRemaining, 0, maxDiveTicks);
            stealthBrokenEndTick = Math.max(0L, stealthBrokenEndTick);
            if (secondaryReloadEndTicks == null || secondaryReloadEndTicks.size() != PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS) {
                Long[] norm = new Long[PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS];
                Arrays.fill(norm, 0L);
                if (secondaryReloadEndTicks != null) {
                    int n = Math.min(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS, secondaryReloadEndTicks.size());
                    for (int i = 0; i < n; i++) {
                        Long v = secondaryReloadEndTicks.get(i);
                        norm[i] = v != null && v > 0L ? v : 0L;
                    }
                }
                secondaryReloadEndTicks = List.of(norm);
            } else {
                secondaryReloadEndTicks = List.copyOf(secondaryReloadEndTicks);
            }
            if (secondaryReloadDurations == null || secondaryReloadDurations.size() != PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS) {
                Integer[] normDur = new Integer[PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS];
                Arrays.fill(normDur, 0);
                if (secondaryReloadDurations != null) {
                    int n = Math.min(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS, secondaryReloadDurations.size());
                    for (int i = 0; i < n; i++) {
                        Integer v = secondaryReloadDurations.get(i);
                        normDur[i] = v != null && v > 0 ? v : 0;
                    }
                }
                secondaryReloadDurations = List.of(normDur);
            } else {
                secondaryReloadDurations = List.copyOf(secondaryReloadDurations);
            }
            learnedTactics = learnedTactics == null ? List.of() : List.copyOf(learnedTactics);
            equippedTactics = equippedTactics == null ? List.of() : List.copyOf(equippedTactics);
            activeTraining = activeTraining == null ? Optional.empty() : activeTraining;
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick, RiggingFitEvaluator.OverweightLevel overweightLevel,
                           byte unfitSlotMask, int quickRepairCount, int damageControlCount,
                           long damageControlCooldownEndTick, long quickRepairCooldownEndTick,
                           int quickRepairCooldownTicks, List<Long> secondaryReloadEndTicks,
                           List<Integer> secondaryReloadDurations, int diveTicksRemaining, int maxDiveTicks,
                           long stealthBrokenEndTick, @Nullable PlayerRiggingData.MawsThreatSnapshot mawsThreat) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    overweightLevel, unfitSlotMask, quickRepairCount, damageControlCount,
                    damageControlCooldownEndTick, quickRepairCooldownEndTick, quickRepairCooldownTicks,
                    secondaryReloadEndTicks, secondaryReloadDurations, diveTicksRemaining, maxDiveTicks,
                    stealthBrokenEndTick, mawsThreat, List.of(), List.of(), Optional.empty(), true, false, false);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick, RiggingFitEvaluator.OverweightLevel overweightLevel,
                           byte unfitSlotMask, int quickRepairCount, int damageControlCount,
                           long damageControlCooldownEndTick, long quickRepairCooldownEndTick,
                           int quickRepairCooldownTicks, List<Long> secondaryReloadEndTicks,
                           List<Integer> secondaryReloadDurations, int diveTicksRemaining, int maxDiveTicks,
                           long stealthBrokenEndTick) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    overweightLevel, unfitSlotMask, quickRepairCount, damageControlCount,
                    damageControlCooldownEndTick, quickRepairCooldownEndTick, quickRepairCooldownTicks,
                    secondaryReloadEndTicks, secondaryReloadDurations, diveTicksRemaining, maxDiveTicks,
                    stealthBrokenEndTick, null);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick, RiggingFitEvaluator.OverweightLevel overweightLevel,
                           byte unfitSlotMask, int quickRepairCount, int damageControlCount,
                           long damageControlCooldownEndTick, long quickRepairCooldownEndTick,
                           int quickRepairCooldownTicks, List<Long> secondaryReloadEndTicks,
                           List<Integer> secondaryReloadDurations) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    overweightLevel, unfitSlotMask, quickRepairCount, damageControlCount,
                    damageControlCooldownEndTick, quickRepairCooldownEndTick, quickRepairCooldownTicks,
                    secondaryReloadEndTicks, secondaryReloadDurations, DEFAULT_MAX_DIVE_TICKS, DEFAULT_MAX_DIVE_TICKS, 0L);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick, RiggingFitEvaluator.OverweightLevel overweightLevel,
                           byte unfitSlotMask, int quickRepairCount, int damageControlCount,
                           long damageControlCooldownEndTick, long quickRepairCooldownEndTick,
                           int quickRepairCooldownTicks, List<Long> secondaryReloadEndTicks) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    overweightLevel, unfitSlotMask, quickRepairCount, damageControlCount,
                    damageControlCooldownEndTick, quickRepairCooldownEndTick, quickRepairCooldownTicks,
                    secondaryReloadEndTicks, ZERO_SECONDARY_DURATIONS, DEFAULT_MAX_DIVE_TICKS, DEFAULT_MAX_DIVE_TICKS, 0L);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick, RiggingFitEvaluator.OverweightLevel overweightLevel,
                           byte unfitSlotMask, int quickRepairCount, int damageControlCount,
                           long damageControlCooldownEndTick) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    overweightLevel, unfitSlotMask, quickRepairCount, damageControlCount,
                    damageControlCooldownEndTick, 0L, 40, ZERO_SECONDARY_RELOADS, ZERO_SECONDARY_DURATIONS);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat,
                           long serverOverworldTick) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, serverOverworldTick,
                    RiggingFitEvaluator.OverweightLevel.NONE, (byte) 0, 0, 0, 0L, 0L, 40,
                    ZERO_SECONDARY_RELOADS, ZERO_SECONDARY_DURATIONS);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, 0L,
                    RiggingFitEvaluator.OverweightLevel.NONE, (byte) 0, 0, 0, 0L, 0L, 40,
                    ZERO_SECONDARY_RELOADS, ZERO_SECONDARY_DURATIONS);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, CombatSnapshot.EMPTY, 0L,
                    RiggingFitEvaluator.OverweightLevel.NONE, (byte) 0, 0, 0, 0L, 0L, 40,
                    ZERO_SECONDARY_RELOADS, ZERO_SECONDARY_DURATIONS);
        }

        public boolean isWeaponSlotUnfit(int slot) {
            return slot >= 0 && slot < MAX_VISIBLE_WEAPONS && ((unfitSlotMask & (1 << slot)) != 0);
        }

        public long secondaryReloadEndTick(int slot) {
            return slot >= 0 && slot < secondaryReloadEndTicks.size() ? secondaryReloadEndTicks.get(slot) : 0L;
        }

        public int secondaryReloadDurationTicks(int slot) {
            return slot >= 0 && slot < secondaryReloadDurations.size() ? secondaryReloadDurations.get(slot) : 0;
        }

        public static SelfSummary from(PlayerRiggingData data) {
            return from(data, null, 0L);
        }

        public boolean sameStateIgnoringClock(SelfSummary other) {
            if (this == other) return true;
            if (other == null) return false;
            return hasCore == other.hasCore
                    && identityStatus == other.identityStatus
                    && shipId.equals(other.shipId)
                    && shipSize.equals(other.shipSize)
                    && shipType.equals(other.shipType)
                    && proficiency == other.proficiency
                    && fuelAmount == other.fuelAmount
                    && fuelCapacity == other.fuelCapacity
                    && transformed == other.transformed
                    && fireControlActive == other.fireControlActive
                    && cooldownEndTick == other.cooldownEndTick
                    && weaponOccupied == other.weaponOccupied
                    && equipmentOccupied == other.equipmentOccupied
                    && ammunitionOccupied == other.ammunitionOccupied
                    && cargoOccupied == other.cargoOccupied
                    && totalStats.equals(other.totalStats)
                    && cruiseGear == other.cruiseGear
                    && combat.equals(other.combat)
                    && overweightLevel == other.overweightLevel
                    && unfitSlotMask == other.unfitSlotMask
                    && quickRepairCount == other.quickRepairCount
                    && damageControlCount == other.damageControlCount
                    && damageControlCooldownEndTick == other.damageControlCooldownEndTick
                    && quickRepairCooldownEndTick == other.quickRepairCooldownEndTick
                    && quickRepairCooldownTicks == other.quickRepairCooldownTicks
                    && secondaryReloadEndTicks.equals(other.secondaryReloadEndTicks)
                    && secondaryReloadDurations.equals(other.secondaryReloadDurations)
                    && diveTicksRemaining == other.diveTicksRemaining
                    && maxDiveTicks == other.maxDiveTicks
                    && stealthBrokenEndTick == other.stealthBrokenEndTick
                    && java.util.Objects.equals(mawsThreat, other.mawsThreat)
                    && learnedTactics.equals(other.learnedTactics)
                    && equippedTactics.equals(other.equippedTactics)
                    && activeTraining.equals(other.activeTraining)
                    && landNavigationEnabled == other.landNavigationEnabled
                    && highAngleEvasionActive == other.highAngleEvasionActive
                    && unsinkableActive == other.unsinkableActive;
        }

        public static SelfSummary from(PlayerRiggingData data, long now) {
            return from(data, null, now);
        }

        public static SelfSummary from(PlayerRiggingData data, @Nullable Inventory playerInventory, long now) {
            if (data == null || data.isDefaultEmpty()) return EMPTY;
            ItemStack core = data.internalCore();
            long packedConsumables = PlayerRiggingSurvivalController.countAvailableConsumablesPacked(
                    core, playerInventory,
                    ModItems.QUICK_REPAIR.get(), Config.ALLOW_AUTO_QUICK_REPAIR_FROM_INVENTORY_AND_CARGO.get(),
                    ModItems.DAMAGE_CONTROL.get(), Config.ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY.get());
            int quickRepairs = (int) (packedConsumables >>> 32);
            int damageControls = (int) packedConsumables;
            net.minecraft.server.level.ServerPlayer sp = playerInventory != null
                    && playerInventory.player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                    ? serverPlayer : null;
            int qrCooldownTicks = PlayerRiggingSurvivalController.effectiveQuickRepairCooldownTicks(sp);
            long qrEnd = data.quickRepairCooldownEndTick() > now ? data.quickRepairCooldownEndTick() : 0L;
            List<Long> secReloads = new ArrayList<>(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS);
            List<Integer> secDurations = new ArrayList<>(PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS);
            for (int i = 0; i < PlayerRiggingData.EQUIPMENT_WARMUP_SLOTS; i++) {
                long end = data.secondaryReloadEndTick(i);
                secReloads.add(end > now ? end : 0L);
                if (end > now) {
                    int dur = data.secondaryReloadDurationTicks(i);
                    secDurations.add(dur > 0 ? dur : (int) Math.max(1L, Math.min(Integer.MAX_VALUE, end - now)));
                } else {
                    secDurations.add(0);
                }
            }
            int maxDiveTicks = PlayerRiggingSurvivalController.maxSubmarineDiveTicks(sp);
            int diveRemaining = data.resolvedDiveTicksRemaining(maxDiveTicks);
            long stealthBrokenEnd = data.stealthBrokenEndTick() > now ? data.stealthBrokenEndTick() : 0L;
            if (core.isEmpty()) {
                return new SelfSummary(false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(),
                        Optional.empty(), 0, 0, 0, data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                        0, 0, 0, 0, ShipStats.ZERO, data.cruiseGear(), CombatSnapshot.EMPTY, now,
                        RiggingFitEvaluator.OverweightLevel.NONE, (byte) 0,
                        quickRepairs, damageControls, data.damageControlCooldownEndTick(),
                        qrEnd, qrCooldownTicks, secReloads, secDurations, diveRemaining, maxDiveTicks, stealthBrokenEnd,
                        data.mawsThreat());
            }
            var status = RiggingCoreRules.status(core);
            var identity = core.get(ModDataComponents.RIGGING_IDENTITY);
            var ship = RiggingCoreRules.definition(core);
            Optional<ResourceLocation> shipId = ship.map(def -> def.id())
                    .or(() -> Optional.ofNullable(identity).map(id -> id.shipId()));
            Optional<ShipType> shipType = ship.map(def -> def.type());
            Optional<ShipSize> shipSize = ship.map(def -> def.size());
            int proficiency = RiggingCoreRules.getProficiency(core);
            int fuelAmount = RiggingCoreRules.fuel(core).getFluid().getAmount();
            int fuelCapacity = RiggingCoreRules.fuelCapacity(core);
            int weapons = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS).occupiedSlots();
            int equipment = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT).occupiedSlots();
            int ammo = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION).occupiedSlots();
            int cargo = RiggingCoreRules.inventory(core, RiggingRegion.CARGO).occupiedSlots();
            RiggingStatsSnapshot snapshot = data.transformed() && now > 0L
                    ? data.effectiveSnapshot(now)
                    : RiggingStatsSnapshot.evaluatePreview(core);
            ShipStats stats = data.transformed() && now > 0L
                    ? snapshot.effectiveStats()
                    : RiggingStatsCalculator.calculate(core).orElse(ShipStats.ZERO);
            boolean creative = playerInventory != null && playerInventory.player.getAbilities().instabuild;
            CombatSnapshot combat = CombatSnapshot.from(data, core, now, creative, snapshot);
            if (sp != null) {
                float engConv = PlayerRiggingCombatController.applyEngineeringSensorBonuses(sp, snapshot.sensorProfile())
                        .convergeSpeedMultiplier();
                if (Float.compare(engConv, combat.sensorConvergeMultiplier()) != 0) {
                    combat = new CombatSnapshot(
                            combat.selectedSlot(), combat.selectedShell(), combat.selectedTorpedo(),
                            combat.fireMode(), combat.sentryEnabled(), combat.fireControlSecondaryPaused(),
                            combat.slotBlockedMask(), combat.slotNoAmmoMask(), combat.selectedAmmoCount(),
                            combat.readySalvoCount(), combat.totalChannelCount(),
                            combat.weaponReloadEndTicks(), combat.weaponReloadDurations(),
                            combat.lockedEntityId(), combat.accumulatedLockTicks(), combat.lockStatus(),
                            engConv, combat.missileFireMode(), combat.missileAutoGuardEnabled(),
                            combat.mk10ThreatEntityId(), combat.mk10AutoGuardCooldownEndTick(),
                            combat.lockedAircraftSlotMask(), combat.aircraftTacticalModes(),
                            combat.aircraftFlightStates(), combat.aircraftLiveFuelMb(), combat.aircraftLiveAmmo(),
                            combat.hasSecondaryGun(), combat.weaponsFreeMode());
                }
            }
            RiggingTacticsData tacticsData = RiggingCoreRules.tactics(core);
            List<ResourceLocation> learnedTactics = tacticsData.learnedTactics();
            List<ResourceLocation> activeEquipped = RiggingCoreRules.activeEquippedTactics(core);
            Optional<RiggingTacticsData.ActiveTraining> activeTraining = tacticsData.activeTraining();
            boolean highAngleActive = data.transformed() && data.highAngleEvasionBuffEndTick() > now;
            boolean unsinkableActive = sp != null && CoreTacticRuntime.isUnsinkableActiveServer(sp, data);
            var effectiveOverweight = sp != null
                    ? CoreTacticRuntime.effectiveOverweight(sp, snapshot.fitReport().overweightLevel())
                    : com.lex0v0.piranport.domain.rigging.CoreTacticMath.adjustedOverweight(
                            snapshot.fitReport().overweightLevel(),
                            RiggingCoreRules.hasActiveTactic(core, com.lex0v0.piranport.domain.rigging.CoreTacticMath.LIGHT_EQUIPMENT),
                            false);
            return new SelfSummary(true, status, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                    weapons, equipment, ammo, cargo, stats, data.cruiseGear(), combat, now,
                    effectiveOverweight, snapshot.fitReport().unfitWeaponMask(),
                    quickRepairs, damageControls, data.damageControlCooldownEndTick(),
                    qrEnd, qrCooldownTicks, secReloads, secDurations, diveRemaining, maxDiveTicks, stealthBrokenEnd,
                    data.transformed() ? data.mawsThreat() : null,
                    learnedTactics, activeEquipped, activeTraining,
                    data.isLandNavigationEnabled(), highAngleActive, unsinkableActive);
        }
    }

    public record AppearanceSnapshot(
            boolean transformed,
            Optional<ResourceLocation> shipId,
            List<Optional<ResourceLocation>> weaponModels,
            boolean fireControlActive,
            CruiseGear cruiseGear) {
        public static final AppearanceSnapshot EMPTY = new AppearanceSnapshot(
                false, Optional.empty(), List.of(), false, CruiseGear.IDLE);

        public AppearanceSnapshot {
            if (weaponModels.size() > MAX_VISIBLE_WEAPONS)
                throw new IllegalArgumentException("Visible weapon slots exceed limit: " + weaponModels.size());
            weaponModels = List.copyOf(weaponModels);
            fireControlActive = transformed && fireControlActive;
            cruiseGear = transformed && cruiseGear != null ? cruiseGear : CruiseGear.IDLE;
        }

        public AppearanceSnapshot(boolean transformed, Optional<ResourceLocation> shipId,
                                  List<Optional<ResourceLocation>> weaponModels) {
            this(transformed, shipId, weaponModels, false, CruiseGear.IDLE);
        }

        public boolean isEmpty() {
            return !transformed && shipId.isEmpty() && weaponModels.isEmpty() && !fireControlActive
                    && cruiseGear == CruiseGear.IDLE;
        }

        public static AppearanceSnapshot from(PlayerRiggingData data) {
            if (data == null || !data.hasCore()) return EMPTY;
            ItemStack core = data.internalCore();
            var ship = RiggingCoreRules.definition(core);
            if (ship.isEmpty()) return EMPTY;
            var weapons = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
            int weaponSlots = weapons.getSlots();
            int visible = Math.min(MAX_VISIBLE_WEAPONS, ship.get().size().weapons());
            List<Optional<ResourceLocation>> models = new ArrayList<>(visible);
            for (int slot = 0; slot < visible; slot++) {
                ItemStack stack = slot < weaponSlots ? weapons.getStackInSlot(slot) : ItemStack.EMPTY;
                models.add(EquipmentRules.definition(stack).map(EquipmentDefinition::id));
            }
            return new AppearanceSnapshot(data.transformed(), Optional.of(ship.get().id()), models,
                    data.fireControlActive(), data.cruiseGear());
        }
    }
}
