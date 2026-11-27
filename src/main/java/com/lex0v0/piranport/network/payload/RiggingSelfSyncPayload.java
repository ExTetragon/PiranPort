package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.CruiseGear;
import com.lex0v0.piranport.attachment.PlayerRiggingSummary;
import com.lex0v0.piranport.domain.combat.FireMode;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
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
            FireMode fireMode = FireMode.fromOrdinal(buf.readByte());
            boolean sentryEnabled = buf.readBoolean();
            boolean fcSecondaryPaused = buf.readBoolean();
            byte slotBlockedMask = buf.readByte();
            int selectedAmmoCount = buf.readVarInt();
            int readySalvoCount = buf.readVarInt();
            int totalChannelCount = buf.readVarInt();
            List<Long> reloadTicks = new ArrayList<>(PlayerRiggingSummary.MAX_VISIBLE_WEAPONS);
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                reloadTicks.add(Math.max(0L, buf.readVarLong()));
            }
            int lockedEntityId = buf.readVarInt();
            int accumulatedLockTicks = buf.readVarInt();
            LockStatus lockStatus = LockStatus.fromOrdinal(buf.readByte());
            long serverOverworldTick = Math.max(0L, buf.readVarLong());
            var combat = new PlayerRiggingSummary.CombatSnapshot(
                    selectedSlot, selectedShell, fireMode, sentryEnabled, fcSecondaryPaused, slotBlockedMask,
                    selectedAmmoCount, readySalvoCount, totalChannelCount, reloadTicks,
                    lockedEntityId, accumulatedLockTicks, lockStatus);
            ShipStats stats = Double.isFinite(durability) && Double.isFinite(armor) && Double.isFinite(speed)
                    ? new ShipStats(durability, armor, speed) : ShipStats.ZERO;
            return new RiggingSelfSyncPayload(new PlayerRiggingSummary.SelfSummary(
                    hasCore, status, shipId, shipSize, shipType, proficiency, fuelAmount, fuelCapacity,
                    transformed, fireControl, Math.max(0L, cooldownEndTick), weapons, equipment, ammo, cargo,
                    stats, gear, combat, serverOverworldTick));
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
            buf.writeByte(c.fireMode().ordinal());
            buf.writeBoolean(c.sentryEnabled());
            buf.writeBoolean(c.fireControlSecondaryPaused());
            buf.writeByte(c.slotBlockedMask());
            buf.writeVarInt(c.selectedAmmoCount());
            buf.writeVarInt(c.readySalvoCount());
            buf.writeVarInt(c.totalChannelCount());
            for (int i = 0; i < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS; i++) {
                buf.writeVarLong(c.reloadEndTick(i));
            }
            buf.writeVarInt(c.lockedEntityId());
            buf.writeVarInt(c.accumulatedLockTicks());
            buf.writeByte(c.lockStatus().ordinal());
            buf.writeVarLong(s.serverOverworldTick());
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
