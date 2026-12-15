package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 追踪者精简外观下行载荷：仅传目标实体 ID、变身态、舰名与最多 6 个可见武器型号 ID。
public record RiggingAppearanceSyncPayload(int entityId, PlayerRiggingSummary.AppearanceSnapshot appearance) implements CustomPacketPayload {
    public static final Type<RiggingAppearanceSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_appearance_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingAppearanceSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingAppearanceSyncPayload decode(RegistryFriendlyByteBuf buf) {
            int entityId = buf.readVarInt();
            boolean transformed = buf.readBoolean();
            Optional<ResourceLocation> shipId = buf.readBoolean() ? Optional.of(buf.readResourceLocation()) : Optional.empty();
            int count = buf.readVarInt();
            if (count < 0 || count > PlayerRiggingSummary.MAX_VISIBLE_WEAPONS) {
                throw new IllegalArgumentException("Invalid visible weapon count: " + count);
            }
            List<Optional<ResourceLocation>> weapons = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                weapons.add(buf.readBoolean() ? Optional.of(buf.readResourceLocation()) : Optional.empty());
            }
            boolean fireControlActive = buf.readBoolean();
            int gearOrd = buf.readByte();
            CruiseGear[] gears = CruiseGear.values();
            if (gearOrd < 0 || gearOrd >= gears.length) {
                throw new IllegalArgumentException("Invalid cruise gear ordinal: " + gearOrd);
            }
            boolean hasRadar = buf.readBoolean();
            byte airborneMask = buf.readByte();
            return new RiggingAppearanceSyncPayload(entityId,
                    new PlayerRiggingSummary.AppearanceSnapshot(
                            transformed, shipId, weapons, fireControlActive, gears[gearOrd], hasRadar, airborneMask));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingAppearanceSyncPayload payload) {
            var a = payload.appearance;
            buf.writeVarInt(payload.entityId);
            buf.writeBoolean(a.transformed());
            buf.writeBoolean(a.shipId().isPresent());
            a.shipId().ifPresent(buf::writeResourceLocation);
            buf.writeVarInt(a.weaponModels().size());
            for (var model : a.weaponModels()) {
                buf.writeBoolean(model.isPresent());
                model.ifPresent(buf::writeResourceLocation);
            }
            buf.writeBoolean(a.fireControlActive());
            buf.writeByte(a.cruiseGear().ordinal());
            buf.writeBoolean(a.hasRadar());
            buf.writeByte(a.airborneAircraftSlotMask());
        }
    };

    @Override
    public Type<RiggingAppearanceSyncPayload> type() {
        return TYPE;
    }
}
