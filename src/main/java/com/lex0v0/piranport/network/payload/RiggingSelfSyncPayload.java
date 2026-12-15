package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.domain.combat.AircraftFlightState;
import com.lex0v0.piranport.domain.combat.AircraftTacticalMode;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoType;
import com.lex0v0.piranport.domain.equipment.AutoQuickRepairMode;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 本人轻量摘要下行载荷：仅含状态、油量、冷却与占用统计，绝不传输 45 格仓库物品明细。
public record RiggingSelfSyncPayload(PlayerRiggingSummary.SelfSummary summary) implements CustomPacketPayload {
    public static final Type<RiggingSelfSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_self_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingSelfSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingSelfSyncPayload decode(RegistryFriendlyByteBuf buf) {
            boolean hasCore = buf.readBoolean();
            var statuses = RiggingCoreRules.IdentityStatus.values();
            int statusOrdinal = buf.readVarInt();
            var status = statusOrdinal >= 0 && statusOrdinal < statuses.length ? statuses[statusOrdinal] : RiggingCoreRules.IdentityStatus.MISSING;
            Optional<ResourceLocation> shipId = buf.readBoolean() ? Optional.of(buf.readResourceLocation()) : Optional.empty();
            Optional<ShipSize> shipSize = decodeEnum(buf, ShipSize.values());
            Optional<ShipType> shipType = decodeEnum(buf, ShipType.values());
            int proficiency = buf.readVarInt();
            int fuelAmount = buf.readVarInt();
            int fuelCapacity = buf.readVarInt();
            boolean transformed = buf.readBoolean();
            boolean fireControl = buf.readBoolean();
            long cooldownEndTick = buf.readVarLong();
            int weapons = buf.readVarInt();
            int equipment = buf.readVarInt();
            int ammo = buf.readVarInt();
            int cargo = buf.readVarInt();
            double durability = buf.readDouble();
            double armor = buf.readDouble();
            double speed = buf.readDouble();
            CruiseGear gear = CruiseGear.fromOrdinal(buf.readByte());
            int selectedSlot = buf.readByte();
            ShellType selectedShell = ShellType.fromOrdinal(buf.readByte());
            TorpedoType selectedTorpedo = TorpedoType.fromOrdinal(buf.readByte());
            FireMode fireMode = FireMode.fromOrdinal(buf.readByte());
            boolean sentryEnabled = buf.readBoolean();
            boolean fcSecondaryPaused = buf.readBoolean();
            byte slotBlockedMask = buf.readByte();
            byte slotNoAmmoMask = buf.readByte();
            int selectedAmmoCount = buf.readVarInt();
            int readySalvoCount = buf.readVarInt();
            int totalChannelCount = buf.readVarInt();
            List<Long> reloadTicks = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                reloadTicks.add(Math.max(0L, buf.readVarLong()));
            }
            List<Integer> reloadDurations = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                reloadDurations.add(Math.max(0, buf.readVarInt()));
            }
            int lockedEntityId = buf.readVarInt();
            int accumulatedLockTicks = buf.readVarInt();
            LockStatus lockStatus = LockStatus.fromOrdinal(buf.readByte());
            float sensorConvergeMultiplier = buf.readFloat();
            long serverOverworldTick = Math.max(0L, buf.readVarLong());
            RiggingFitEvaluator.OverweightLevel overweight = RiggingFitEvaluator.OverweightLevel.fromOrdinal(buf.readByte());
            byte unfitSlotMask = buf.readByte();
            int quickRepairCount = Math.max(0, buf.readVarInt());
            int damageControlCount = Math.max(0, buf.readVarInt());
            long damageControlCooldownEndTick = Math.max(0L, buf.readVarLong());
            long quickRepairCooldownEndTick = Math.max(0L, buf.readVarLong());
            int quickRepairCooldownTicks = Math.max(1, buf.readVarInt());
            List<Long> secReloads = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                secReloads.add(Math.max(0L, buf.readVarLong()));
            }
            List<Integer> secDurations = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                secDurations.add(Math.max(0, buf.readVarInt()));
            }
            int diveTicksRemaining = Math.max(0, buf.readVarInt());
            int maxDiveTicks = Math.max(20, buf.readVarInt());
            long stealthBrokenEndTick = Math.max(0L, buf.readVarLong());
            FireMode missileFireMode = FireMode.fromOrdinal(buf.readByte());
            boolean missileAutoGuardEnabled = buf.readBoolean();
            int mk10ThreatEntityId = buf.readVarInt();
            long mk10AutoGuardCooldownEndTick = Math.max(0L, buf.readVarLong());
            byte packedAirAndFlags = buf.readByte();
            byte lockedAircraftSlotMask = (byte) (packedAirAndFlags & 0x3F);
            boolean hasSecondaryGun = (packedAirAndFlags & 0x40) != 0;
            boolean weaponsFreeMode = (packedAirAndFlags & 0x80) != 0;
            List<AircraftTacticalMode> aircraftModes = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                aircraftModes.add(AircraftTacticalMode.fromOrdinal(buf.readByte()));
            }
            List<AircraftFlightState> aircraftStates = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                aircraftStates.add(AircraftFlightState.fromOrdinal(buf.readByte()));
            }
            List<Integer> aircraftFuel = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                aircraftFuel.add(Math.max(0, buf.readVarInt()));
            }
            List<Integer> aircraftAmmo = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                aircraftAmmo.add(Math.max(0, buf.readVarInt()));
            }
            PlayerRiggingData.MawsThreatSnapshot mawsThreat = null;
            if (buf.readBoolean()) {
                int mId = buf.readVarInt();
                double mx = buf.readDouble();
                double my = buf.readDouble();
                double mz = buf.readDouble();
                int mDist = Math.max(0, buf.readVarInt());
                if (Double.isFinite(mx) && Double.isFinite(my) && Double.isFinite(mz)) {
                    mawsThreat = new PlayerRiggingData.MawsThreatSnapshot(mId, mx, my, mz, mDist);
                }
            }
            int learnedCount = Math.clamp(buf.readVarInt(), 0, 256);
            List<ResourceLocation> learnedTactics = new ArrayList<>(learnedCount);
            for (int i = 0; i < learnedCount; i++) {
                learnedTactics.add(buf.readResourceLocation());
            }
            int equippedCount = Math.clamp(buf.readVarInt(), 0, 64);
            List<ResourceLocation> equippedTactics = new ArrayList<>(equippedCount);
            for (int i = 0; i < equippedCount; i++) {
                equippedTactics.add(buf.readResourceLocation());
            }
            Optional<RiggingTacticsData.ActiveTraining> activeTraining = buf.readBoolean()
                    ? Optional.of(RiggingTacticsData.ActiveTraining.STREAM_CODEC.decode(buf))
                    : Optional.empty();
            byte tacticFlags = buf.readByte();
            boolean landNavigationEnabled = (tacticFlags & 0x01) != 0;
            boolean highAngleEvasionActive = (tacticFlags & 0x02) != 0;
            boolean unsinkableActive = (tacticFlags & 0x04) != 0;
            AutoQuickRepairMode autoQuickRepairMode = AutoQuickRepairMode.fromOrdinal((tacticFlags >>> 3) & 0x03);
            var combat = new PlayerRiggingSummary.CombatSnapshot(
                    selectedSlot, selectedShell, selectedTorpedo, fireMode, sentryEnabled, fcSecondaryPaused, slotBlockedMask, slotNoAmmoMask,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, reloadTicks, reloadDurations,
                    lockedEntityId, accumulatedLockTicks, lockStatus, sensorConvergeMultiplier,
                    missileFireMode, missileAutoGuardEnabled, mk10ThreatEntityId, mk10AutoGuardCooldownEndTick,
                    lockedAircraftSlotMask, aircraftModes, aircraftStates, aircraftFuel, aircraftAmmo,
                    hasSecondaryGun, weaponsFreeMode);
            ShipStats stats = Double.isFinite(durability) && Double.isFinite(armor) && Double.isFinite(speed)
                    ? new ShipStats(durability, armor, speed) : ShipStats.ZERO;
            return new RiggingSelfSyncPayload(new PlayerRiggingSummary.SelfSummary(
                    hasCore, status, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControl, Math.max(0L, cooldownEndTick), weapons, equipment, ammo, cargo,
                    stats, gear, combat, serverOverworldTick, overweight, unfitSlotMask,
                    quickRepairCount, damageControlCount, damageControlCooldownEndTick,
                    quickRepairCooldownEndTick, quickRepairCooldownTicks, secReloads, secDurations,
                    diveTicksRemaining, maxDiveTicks, stealthBrokenEndTick, mawsThreat,
                    learnedTactics, equippedTactics, activeTraining,
                    landNavigationEnabled, highAngleEvasionActive, unsinkableActive, autoQuickRepairMode));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingSelfSyncPayload payload) {
            var s = payload.summary;
            var c = s.combat();
            buf.writeBoolean(s.hasCore());
            buf.writeVarInt(s.identityStatus().ordinal());
            buf.writeBoolean(s.shipId().isPresent());
            s.shipId().ifPresent(buf::writeResourceLocation);
            encodeEnum(buf, s.shipSize());
            encodeEnum(buf, s.shipType());
            buf.writeVarInt(s.proficiency());
            buf.writeVarInt(s.fuelAmount());
            buf.writeVarInt(s.fuelCapacity());
            buf.writeBoolean(s.transformed());
            buf.writeBoolean(s.fireControlActive());
            buf.writeVarLong(s.cooldownEndTick());
            buf.writeVarInt(s.weaponOccupied());
            buf.writeVarInt(s.equipmentOccupied());
            buf.writeVarInt(s.ammunitionOccupied());
            buf.writeVarInt(s.cargoOccupied());
            buf.writeDouble(s.totalStats().durability());
            buf.writeDouble(s.totalStats().armor());
            buf.writeDouble(s.totalStats().speed());
            buf.writeByte(s.cruiseGear().ordinal());
            buf.writeByte(c.selectedSlot());
            buf.writeByte(c.selectedShell().ordinal());
            buf.writeByte(c.selectedTorpedo().ordinal());
            buf.writeByte(c.fireMode().ordinal());
            buf.writeBoolean(c.sentryEnabled());
            buf.writeBoolean(c.fireControlSecondaryPaused());
            buf.writeByte(c.slotBlockedMask());
            buf.writeByte(c.slotNoAmmoMask());
            buf.writeVarInt(c.selectedAmmoCount());
            buf.writeVarInt(c.readySalvoCount());
            buf.writeVarInt(c.totalChannelCount());
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeVarLong(c.reloadEndTick(i));
            }
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeVarInt(c.reloadDurationTicks(i));
            }
            buf.writeVarInt(c.lockedEntityId());
            buf.writeVarInt(c.accumulatedLockTicks());
            buf.writeByte(c.lockStatus().ordinal());
            buf.writeFloat(c.sensorConvergeMultiplier());
            buf.writeVarLong(s.serverOverworldTick());
            buf.writeByte(s.overweightLevel().ordinal());
            buf.writeByte(s.unfitSlotMask());
            buf.writeVarInt(s.quickRepairCount());
            buf.writeVarInt(s.damageControlCount());
            buf.writeVarLong(s.damageControlCooldownEndTick());
            buf.writeVarLong(s.quickRepairCooldownEndTick());
            buf.writeVarInt(s.quickRepairCooldownTicks());
            for (int i = 0; i < 4; i++) {
                buf.writeVarLong(s.secondaryReloadEndTick(i));
            }
            for (int i = 0; i < 4; i++) {
                buf.writeVarInt(s.secondaryReloadDurationTicks(i));
            }
            buf.writeVarInt(s.diveTicksRemaining());
            buf.writeVarInt(s.maxDiveTicks());
            buf.writeVarLong(s.stealthBrokenEndTick());
            buf.writeByte(c.missileFireMode().ordinal());
            buf.writeBoolean(c.missileAutoGuardEnabled());
            buf.writeVarInt(c.mk10ThreatEntityId());
            buf.writeVarLong(c.mk10AutoGuardCooldownEndTick());
            byte packedAirAndFlags = (byte) ((c.lockedAircraftSlotMask() & 0x3F)
                    | (c.hasSecondaryGun() ? 0x40 : 0)
                    | (c.weaponsFreeMode() ? 0x80 : 0));
            buf.writeByte(packedAirAndFlags);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeByte(c.aircraftTacticalMode(i).ordinal());
            }
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeByte(c.aircraftFlightState(i).ordinal());
            }
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeVarInt(c.aircraftLiveFuelMb(i));
            }
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeVarInt(c.aircraftLiveAmmo(i));
            }
            var maws = s.mawsThreat();
            buf.writeBoolean(maws != null);
            if (maws != null) {
                buf.writeVarInt(maws.missileEntityId());
                buf.writeDouble(maws.x());
                buf.writeDouble(maws.y());
                buf.writeDouble(maws.z());
                buf.writeVarInt(Math.max(0, maws.distanceMeters()));
            }
            buf.writeVarInt(s.learnedTactics().size());
            for (ResourceLocation id : s.learnedTactics()) {
                buf.writeResourceLocation(id);
            }
            buf.writeVarInt(s.equippedTactics().size());
            for (ResourceLocation id : s.equippedTactics()) {
                buf.writeResourceLocation(id);
            }
            buf.writeBoolean(s.activeTraining().isPresent());
            s.activeTraining().ifPresent(tr -> RiggingTacticsData.ActiveTraining.STREAM_CODEC.encode(buf, tr));
            byte tacticFlags = (byte) ((s.landNavigationEnabled() ? 0x01 : 0)
                    | (s.highAngleEvasionActive() ? 0x02 : 0)
                    | (s.unsinkableActive() ? 0x04 : 0)
                    | ((s.autoQuickRepairMode().ordinal() & 0x03) << 3));
            buf.writeByte(tacticFlags);
        }
    };

    private static <E extends Enum<E>> void encodeEnum(RegistryFriendlyByteBuf buf, Optional<E> value) {
        buf.writeBoolean(value.isPresent());
        value.ifPresent(item -> buf.writeVarInt(item.ordinal()));
    }

    private static <E extends Enum<E>> Optional<E> decodeEnum(RegistryFriendlyByteBuf buf, E[] values) {
        if (!buf.readBoolean()) return Optional.empty();
        int ordinal = buf.readVarInt();
        return ordinal >= 0 && ordinal < values.length ? Optional.of(values[ordinal]) : Optional.empty();
    }

    @Override
    public Type<RiggingSelfSyncPayload> type() {
        return TYPE;
    }
}
