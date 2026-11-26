package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.item.equipment.EquipmentRules;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import com.lex0v0.piranport.item.rigging.RiggingStatsCalculator;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// 不可变分级只读摘要：本人摘要不含 45 格仓库明细，追踪者快照仅含渲染所需的最小外观集合。
public final class PlayerRiggingSummary {
    public static final int MAX_VISIBLE_WEAPONS = 6;

    private PlayerRiggingSummary() {}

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
            CruiseGear cruiseGear) {
        public static final SelfSummary EMPTY = new SelfSummary(
                false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(), Optional.empty(),
                0, 0, 0, false, false, 0L, 0, 0, 0, 0, ShipStats.ZERO, CruiseGear.IDLE);

        public static SelfSummary from(PlayerRiggingData data) {
            return from(data, 0L);
        }

        public static SelfSummary from(PlayerRiggingData data, long now) {
            if (data == null || data.isDefaultEmpty()) return EMPTY;
            ItemStack core = data.coreCopy();
            if (core.isEmpty()) {
                return new SelfSummary(false, RiggingCoreRules.IdentityStatus.MISSING, Optional.empty(), Optional.empty(),
                        Optional.empty(), 0, 0, 0, data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                        0, 0, 0, 0, ShipStats.ZERO, data.cruiseGear());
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
            return new SelfSummary(true, status, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    data.transformed(), data.fireControlActive(), data.cooldownEndTick(),
                    weapons, equipment, ammo, cargo, stats, data.cruiseGear());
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
