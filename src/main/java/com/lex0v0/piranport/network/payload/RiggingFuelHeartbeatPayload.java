package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 轻量燃料/潜航心跳下行载荷（约 10–18 字节）：替代耗油/潜航期每 5t 全量重建并发送 70+ 字段的 RiggingSelfSyncPayload。
public record RiggingFuelHeartbeatPayload(
        int fuelAmount,
        int fuelCapacity,
        int diveTicksRemaining,
        int maxDiveTicks,
        long serverOverworldTick) implements CustomPacketPayload {
    public static final Type<RiggingFuelHeartbeatPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_fuel_heartbeat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingFuelHeartbeatPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public RiggingFuelHeartbeatPayload decode(RegistryFriendlyByteBuf buf) {
                    int fuelAmount = Math.max(0, buf.readVarInt());
                    int fuelCapacity = Math.max(0, buf.readVarInt());
                    int diveTicksRemaining = Math.max(0, buf.readVarInt());
                    int maxDiveTicks = Math.max(20, buf.readVarInt());
                    long serverOverworldTick = Math.max(0L, buf.readVarLong());
                    return new RiggingFuelHeartbeatPayload(
                            fuelAmount, fuelCapacity, diveTicksRemaining, maxDiveTicks, serverOverworldTick);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, RiggingFuelHeartbeatPayload payload) {
                    buf.writeVarInt(Math.max(0, payload.fuelAmount));
                    buf.writeVarInt(Math.max(0, payload.fuelCapacity));
                    buf.writeVarInt(Math.max(0, payload.diveTicksRemaining));
                    buf.writeVarInt(Math.max(20, payload.maxDiveTicks));
                    buf.writeVarLong(Math.max(0L, payload.serverOverworldTick));
                }
            };

    public RiggingFuelHeartbeatPayload {
        fuelAmount = Math.max(0, fuelAmount);
        fuelCapacity = Math.max(0, fuelCapacity);
        diveTicksRemaining = Math.max(0, diveTicksRemaining);
        maxDiveTicks = Math.max(20, maxDiveTicks);
        serverOverworldTick = Math.max(0L, serverOverworldTick);
    }

    @Override
    public Type<RiggingFuelHeartbeatPayload> type() {
        return TYPE;
    }
}
