package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// 船坞与开发工厂共用；单独同步任务快照，避免16位菜单整数截断或共享浏览状态。
public record ManufacturingSyncPayload(int containerId, CompoundTag data) implements CustomPacketPayload {
    public static final Type<ManufacturingSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "manufacturing_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManufacturingSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public ManufacturingSyncPayload decode(RegistryFriendlyByteBuf buffer) {
            return new ManufacturingSyncPayload(buffer.readVarInt(), RecordStreamCodec.readBoundedNbt(buffer, 262144L));
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, ManufacturingSyncPayload payload) {
            buffer.writeVarInt(payload.containerId); buffer.writeNbt(payload.data);
        }
    };
    @Override public Type<ManufacturingSyncPayload> type() { return TYPE; }
}
