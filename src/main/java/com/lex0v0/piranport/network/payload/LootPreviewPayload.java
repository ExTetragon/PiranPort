package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.loot.LootPreview;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.connection.ConnectionType;

public record LootPreviewPayload(long generation, int index, int parts, byte[] data) implements CustomPacketPayload {
    public static final Type<LootPreviewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "loot_preview"));
    private static final int PART_BYTES = 64 * 1024;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final StreamCodec<RegistryFriendlyByteBuf, LootPreview> PREVIEW =
            RecordStreamCodec.of(LootPreview.class, 8192, 512);

    public static final StreamCodec<RegistryFriendlyByteBuf, LootPreviewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, LootPreviewPayload::generation,
            ByteBufCodecs.VAR_INT, LootPreviewPayload::index,
            ByteBufCodecs.VAR_INT, LootPreviewPayload::parts,
            ByteBufCodecs.byteArray(PART_BYTES), LootPreviewPayload::data,
            LootPreviewPayload::new);

    public LootPreviewPayload {
        if (parts < 1 || parts > MAX_BYTES / PART_BYTES || index < 0 || index >= parts
                || data.length == 0 || data.length > PART_BYTES || (index + 1 < parts && data.length != PART_BYTES)) {
            throw new IllegalArgumentException("Invalid loot preview fragment");
        }
    }

    public static List<LootPreviewPayload> split(long generation, LootPreview preview, RegistryAccess registries) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(4096, MAX_BYTES), registries, ConnectionType.NEOFORGE);
        try {
            PREVIEW.encode(buffer, preview);
            int parts = Math.ceilDiv(buffer.readableBytes(), PART_BYTES);
            var result = new ArrayList<LootPreviewPayload>(parts);
            for (int i = 0; i < parts; i++) {
                byte[] bytes = new byte[Math.min(PART_BYTES, buffer.readableBytes())];
                buffer.readBytes(bytes);
                result.add(new LootPreviewPayload(generation, i, parts, bytes));
            }
            return List.copyOf(result);
        } finally {
            buffer.release();
        }
    }

    // 同一连接按序收包。只有完整的新一批才能替换当前预览，空预览也必须生效。
    public static final class Receiver {
        private long generation = -1;
        private int next;
        private byte[][] chunks;

        public @org.jetbrains.annotations.Nullable LootPreview accept(LootPreviewPayload part, RegistryAccess registries) {
            if (part.index == 0 && part.generation > generation) {
                generation = part.generation;
                chunks = new byte[part.parts][];
                next = 0;
            }
            if (chunks == null || part.generation != generation || part.parts != chunks.length || part.index != next) return null;
            chunks[next++] = part.data;
            if (next < chunks.length) return null;
            var buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(chunks), registries, ConnectionType.NEOFORGE);
            chunks = null;
            try {
                LootPreview preview = PREVIEW.decode(buf);
                if (buf.isReadable()) throw new IllegalArgumentException("Trailing loot preview bytes");
                return preview;
            } finally {
                buf.release();
            }
        }
    }

    @Override public Type<LootPreviewPayload> type() { return TYPE; }
}
