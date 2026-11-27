package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ammunition.AmmunitionType;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.item.AmmunitionItem;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.item.rigging.RiggingStatsCalculator;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// 不可变分级只读摘要：本人摘要不含 45 格仓库明细，追踪者快照仅含渲染所需的最小外观集合。
public final class PlayerRiggingSummary {
    public static final int MAX_VISIBLE_WEAPONS = 6;

    private PlayerRiggingSummary() {}

    public record CombatSnapshot(
            int selectedSlot,
            ShellType selectedShell,
            FireMode fireMode,
            boolean sentryEnabled,
            boolean fireControlSecondaryPaused,
            byte slotBlockedMask,
            int selectedAmmoCount,
            int readySalvoCount,
            int totalChannelCount,
            List<Long> weaponReloadEndTicks,
            int lockedEntityId,
            int accumulatedLockTicks,
            LockStatus lockStatus) {
        public static final CombatSnapshot EMPTY = new CombatSnapshot(
                0, ShellType.HE, FireMode.SALVO, false, false, (byte) 0, 0, 0, 0,
                List.of(0L, 0L, 0L, 0L, 0L, 0L), -1, 0, LockStatus.TRACKING);

        public CombatSnapshot(int selectedSlot, ShellType selectedShell, FireMode fireMode, boolean sentryEnabled,
                              int selectedAmmoCount, int readySalvoCount, int totalChannelCount,
                              List<Long> weaponReloadEndTicks, int lockedEntityId, int accumulatedLockTicks,
                              LockStatus lockStatus) {
            this(selectedSlot, selectedShell, fireMode, sentryEnabled, false, (byte) 0,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, weaponReloadEndTicks,
                    lockedEntityId, accumulatedLockTicks, lockStatus);
        }

        public CombatSnapshot {
            selectedSlot = Math.clamp(selectedSlot, 0, MAX_VISIBLE_WEAPONS - 1);
            selectedShell = selectedShell == null ? ShellType.HE : selectedShell;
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
            accumulatedLockTicks = Math.max(0, accumulatedLockTicks);
            lockStatus = lockStatus == null ? LockStatus.TRACKING : lockStatus;
        }

        public boolean isSlotBlocked(int slot) {
            return slot >= 0 && slot < MAX_VISIBLE_WEAPONS && ((slotBlockedMask & (1 << slot)) != 0);
        }

        public boolean lockLosValid() {
            return lockedEntityId >= 0 && lockStatus == LockStatus.TRACKING;
        }

        public long reloadEndTick(int slot) {
            return slot >= 0 && slot < weaponReloadEndTicks.size() ? weaponReloadEndTicks.get(slot) : 0L;
        }

        public static CombatSnapshot from(PlayerRiggingData data, ItemStack core, long now) {
            if (data == null || !data.transformed() || core.isEmpty()) return EMPTY;
            boolean sentry = data.sentryAutoDefense() || Config.ALLOW_SECONDARY_SENTRY_IN_NORMAL_FORM.get();
            var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
            int slots = Math.min(MAX_VISIBLE_WEAPONS, weaponInv.getSlots());
            int selected = data.selectedWeaponSlot();
            WeaponCombatSpec selectedSpec = slotSpec(weaponInv, selected);
            if (selectedSpec == null) {
                for (int i = 0; i < slots; i++) {
                    WeaponCombatSpec cand = slotSpec(weaponInv, i);
                    if (cand != null) {
                        selected = i;
                        selectedSpec = cand;
                        break;
                    }
                }
            }
            boolean depthChannel = selectedSpec != null && selectedSpec.isDepthCharge();
            AmmunitionType activeAmmo = depthChannel ? AmmunitionType.DEPTH_CHARGE : data.selectedShellType().ammunitionType();
            int ammoCount = countAmmo(core, activeAmmo);

            int totalChannel = 0;
            int readyCount = 0;
            int simulatedAmmo = ammoCount;
            boolean singleMode = data.fireMode() == FireMode.SINGLE;
            List<Long> reloads = new ArrayList<>(MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < MAX_VISIBLE_WEAPONS; i++) {
                long end = data.weaponReloadEndTick(i);
                reloads.add(end > now ? end : 0L);
                if (i >= slots) continue;
                WeaponCombatSpec spec = slotSpec(weaponInv, i);
                if (spec == null) continue;
                if (singleMode) {
                    if (i != selected) continue;
                } else {
                    boolean matches = depthChannel ? spec.isDepthCharge() : spec.isMainGun();
                    if (!matches) continue;
                }
                totalChannel++;
                boolean warming = data.warmupEndTick(RiggingRegion.WEAPONS, i) > now;
                boolean reloading = end > now;
                boolean queued = data.isSlotQueuedInSalvo(i);
                if (!warming && !reloading && !queued && simulatedAmmo >= spec.ammoCostPerShot()) {
                    readyCount++;
                    simulatedAmmo -= spec.ammoCostPerShot();
                }
            }
            FireControlLockState lock = data.lockState();
            return new CombatSnapshot(selected, data.selectedShellType(), data.fireMode(), sentry,
                    data.fireControlSecondaryPaused(), data.slotBlockedMask(),
                    ammoCount, readyCount, totalChannel, reloads,
                    lock.targetEntityId(), lock.accumulatedLockTicks(), lock.status());
        }

        private static WeaponCombatSpec slotSpec(com.lex0v0.piranport.item.rigging.RiggingItemHandler inv, int slot) {
            if (slot < 0 || slot >= inv.getSlots()) return null;
            ItemStack stack = inv.getStackInSlot(slot);
            if (!inv.isItemValid(slot, stack) || !EquipmentRules.operational(stack)) return null;
            return EquipmentRules.definition(stack)
                    .flatMap(def -> WeaponCombatCatalog.find(def.id()))
                    .filter(spec -> spec.isMainGun() || spec.isDepthCharge())
                    .orElse(null);
        }

        private static int countAmmo(ItemStack core, AmmunitionType type) {
            var ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
            int total = 0;
            for (int i = 0; i < ammoInv.getSlots(); i++) {
                ItemStack stack = ammoInv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() instanceof AmmunitionItem item && item.type() == type) {
                    total += stack.getCount();
                }
            }
            return total;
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
            long serverOverworldTick) {
        public static final SelfSummary EMPTY = new SelfSummary(
                false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(), Optional.empty(),
                0, 0, 0, false, false, 0L, 0, 0, 0, 0, ShipStats.ZERO, CruiseGear.IDLE, CombatSnapshot.EMPTY, 0L);

        public SelfSummary {
            combat = combat == null ? CombatSnapshot.EMPTY : combat;
            serverOverworldTick = Math.max(0L, serverOverworldTick);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear, CombatSnapshot combat) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, combat, 0L);
        }

        public SelfSummary(boolean hasCore, RiggingCoreRules.IdentityStatus identityStatus,
                           Optional<ResourceLocation> shipId, Optional<ShipSize> shipSize,
                           Optional<ShipType> shipType, int proficiency, int fuelAmount, int fuelCapacity,
                           boolean transformed, boolean fireControlActive, long cooldownEndTick,
                           int weaponOccupied, int equipmentOccupied, int ammunitionOccupied, int cargoOccupied,
                           ShipStats totalStats, CruiseGear cruiseGear) {
            this(hasCore, identityStatus, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControlActive, cooldownEndTick, weaponOccupied, equipmentOccupied,
                    ammunitionOccupied, cargoOccupied, totalStats, cruiseGear, CombatSnapshot.EMPTY, 0L);
        }

        public static SelfSummary from(PlayerRiggingData data) {
            return from(data, 0L);
        }

        public static SelfSummary from(PlayerRiggingData data, long now) {
            if (data == null || data.isDefaultEmpty()) return EMPTY;
            ItemStack core = data.coreCopy();
            if (core.isEmpty()) {
                return new SelfSummary(false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(),
                        Optional.empty(), 0, 0, 0, data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                        0, 0, 0, 0, ShipStats.ZERO, data.cruiseGear(), CombatSnapshot.EMPTY, now);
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
            ShipStats stats = data.transformed() && now > 0L
                    ? data.effectiveSnapshot(now).effectiveStats()
                    : RiggingStatsCalculator.calculate(core).orElse(ShipStats.ZERO);
            CombatSnapshot combat = CombatSnapshot.from(data, core, now);
            return new SelfSummary(true, status, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                    weapons, equipment, ammo, cargo, stats, data.cruiseGear(), combat, now);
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
            ItemStack core = data.coreCopy();
            var ship = RiggingCoreRules.definition(core);
            if (ship.isEmpty()) return EMPTY;
            var weapons = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
            int visible = Math.min(MAX_VISIBLE_WEAPONS, ship.get().size().weapons());
            List<Optional<ResourceLocation>> models = new ArrayList<>(visible);
            for (int slot = 0; slot < visible; slot++) {
                ItemStack stack = slot < weapons.getSlots() ? weapons.getStackInSlot(slot) : ItemStack.EMPTY;
                models.add(EquipmentRules.definition(stack).map(EquipmentDefinition::id));
            }
            return new AppearanceSnapshot(data.transformed(), Optional.of(ship.get().id()), models,
                    data.fireControlActive(), data.cruiseGear());
        }
    }
}
