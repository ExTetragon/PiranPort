package com.lex0v0.piranport.util;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

// SavedData 通用 Codec 列表持久化工具：逐条容错解码，单条损坏仅记日志跳过而不阻断整份存档加载。
public final class SavedDataCodecs {
    public static final Codec<BlockPos> PACKED_POS = Codec.LONG.xmap(BlockPos::of, BlockPos::asLong);

    private SavedDataCodecs() {}

    public static <T> Codec<List<T>> lenientList(Codec<T> elemCodec, String label) {
        return new Codec<>() {
            @Override
            public <I> DataResult<Pair<List<T>, I>> decode(DynamicOps<I> ops, I input) {
                return ops.getList(input).map(stream -> {
                    List<T> out = new ArrayList<>();
                    stream.accept(elem -> {
                        DataResult<T> parsed = elemCodec.parse(ops, elem);
                        parsed.result().ifPresent(out::add);
                        parsed.error().ifPresent(err -> ModLog.warn(
                                ModLog.Event.DATA_CATALOG, "savedData", label, "decodeErr", err.message()));
                    });
                    return Pair.of(out, ops.empty());
                });
            }

            @Override
            public <I> DataResult<I> encode(List<T> input, DynamicOps<I> ops, I prefix) {
                var builder = ops.listBuilder();
                for (T item : input) {
                    builder.add(elemCodec.encodeStart(ops, item));
                }
                return builder.build(prefix);
            }
        };
    }

    public static <T> void writeList(CompoundTag tag, String key, Codec<T> codec, Collection<T> items) {
        writeList(tag, key, codec, items, NbtOps.INSTANCE);
    }

    public static <T> void writeList(CompoundTag tag, String key, Codec<T> codec, Collection<T> items,
                                     HolderLookup.Provider registries) {
        writeList(tag, key, codec, items, registries.createSerializationContext(NbtOps.INSTANCE));
    }

    private static <T> void writeList(CompoundTag tag, String key, Codec<T> codec, Collection<T> items,
                                      DynamicOps<Tag> ops) {
        ListTag list = new ListTag();
        for (T item : items) {
            DataResult<Tag> encoded = codec.encodeStart(ops, item);
            encoded.result().ifPresent(list::add);
            encoded.error().ifPresent(err -> ModLog.warn(
                    ModLog.Event.DATA_CATALOG, "savedData", key, "encodeErr", err.message()));
        }
        tag.put(key, list);
    }

    public static <T> List<T> readList(CompoundTag tag, String key, Codec<T> codec) {
        return readList(tag, key, codec, NbtOps.INSTANCE);
    }

    public static <T> List<T> readList(CompoundTag tag, String key, Codec<T> codec,
                                       HolderLookup.Provider registries) {
        return readList(tag, key, codec, registries.createSerializationContext(NbtOps.INSTANCE));
    }

    private static <T> List<T> readList(CompoundTag tag, String key, Codec<T> codec, DynamicOps<Tag> ops) {
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        List<T> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            DataResult<T> parsed = codec.parse(ops, list.getCompound(i));
            parsed.result().ifPresent(result::add);
            int idx = i;
            parsed.error().ifPresent(err -> ModLog.warn(
                    ModLog.Event.DATA_CATALOG, "savedData", key, "index", idx, "decodeErr", err.message()));
        }
        return result;
    }
}
