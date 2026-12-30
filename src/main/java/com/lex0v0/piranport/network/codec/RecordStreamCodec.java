package com.lex0v0.piranport.network.codec;

import io.netty.handler.codec.DecoderException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 轻量紧凑二进制反射 Record StreamCodec（Java 21 RecordComponent + MethodHandle）：
// 绝不走 NBT 膨胀；所有集合/数组/枚举在分配前严格校验上下界，抵御畸形或超大封包 OOM；原生支持可空引用字段。
public final class RecordStreamCodec {
    public static final int DEFAULT_MAX_COLLECTION = 8192;
    public static final int DEFAULT_MAX_STRING = 256;
    public static final long S2C_MAX_NBT_BYTES = 256L * 1024L;
    public static final long C2S_MAX_NBT_BYTES = 16L * 1024L;

    private record CacheKey(Class<?> type, int maxCollection, int maxString) {}

    private static final Map<CacheKey, StreamCodec<RegistryFriendlyByteBuf, ?>> REGISTRY_CACHE = new ConcurrentHashMap<>();
    private static final Map<CacheKey, StreamCodec<FriendlyByteBuf, ?>> FRIENDLY_CACHE = new ConcurrentHashMap<>();

    private RecordStreamCodec() {}

    // 有界读取 CompoundTag，拦截原版 NbtIo 遇到负数组长度时抛出的 NegativeArraySizeException 并转为 DecoderException。
    public static CompoundTag readBoundedNbt(FriendlyByteBuf buf, long maxBytes) {
        try {
            var tag = buf.readNbt(NbtAccounter.create(maxBytes));
            return tag instanceof CompoundTag ct ? ct : new CompoundTag();
        } catch (NegativeArraySizeException e) {
            throw new DecoderException("Malformed negative NBT array length", e);
        }
    }

    // 有界读取枚举序数，拦截原版 FriendlyByteBuf#readEnum 对负数/越界抛出的 ArrayIndexOutOfBoundsException。
    public static <E extends Enum<E>> E readBoundedEnum(FriendlyByteBuf buf, Class<E> enumClass) {
        int ord = buf.readVarInt();
        E[] values = enumClass.getEnumConstants();
        if (ord < 0 || ord >= values.length) {
            throw new DecoderException("Invalid " + enumClass.getSimpleName() + " ordinal: " + ord);
        }
        return values[ord];
    }

    public static <R extends Record> StreamCodec<RegistryFriendlyByteBuf, R> of(Class<R> type) {
        return of(type, DEFAULT_MAX_COLLECTION, DEFAULT_MAX_STRING);
    }

    @SuppressWarnings("unchecked")
    public static <R extends Record> StreamCodec<RegistryFriendlyByteBuf, R> of(
            Class<R> type, int maxCollection, int maxString) {
        CacheKey key = new CacheKey(type, maxCollection, maxString);
        StreamCodec<RegistryFriendlyByteBuf, ?> cached = REGISTRY_CACHE.get(key);
        if (cached != null) return (StreamCodec<RegistryFriendlyByteBuf, R>) cached;
        StreamCodec<RegistryFriendlyByteBuf, R> built = buildRecordCodec(type, maxCollection, maxString, true);
        StreamCodec<RegistryFriendlyByteBuf, ?> prev = REGISTRY_CACHE.putIfAbsent(key, built);
        return (StreamCodec<RegistryFriendlyByteBuf, R>) (prev != null ? prev : built);
    }

    public static <R extends Record> StreamCodec<FriendlyByteBuf, R> ofFriendly(Class<R> type) {
        return ofFriendly(type, DEFAULT_MAX_COLLECTION, DEFAULT_MAX_STRING);
    }

    @SuppressWarnings("unchecked")
    public static <R extends Record> StreamCodec<FriendlyByteBuf, R> ofFriendly(
            Class<R> type, int maxCollection, int maxString) {
        CacheKey key = new CacheKey(type, maxCollection, maxString);
        StreamCodec<FriendlyByteBuf, ?> cached = FRIENDLY_CACHE.get(key);
        if (cached != null) return (StreamCodec<FriendlyByteBuf, R>) cached;
        StreamCodec<FriendlyByteBuf, R> built = buildRecordCodec(type, maxCollection, maxString, false);
        StreamCodec<FriendlyByteBuf, ?> prev = FRIENDLY_CACHE.putIfAbsent(key, built);
        return (StreamCodec<FriendlyByteBuf, R>) (prev != null ? prev : built);
    }

    private interface FieldCodec<B extends FriendlyByteBuf> {
        void encode(B buf, @Nullable Object value);

        @Nullable Object decode(B buf);
    }

    private record BoundField<B extends FriendlyByteBuf>(
            String name,
            MethodHandle getter,
            FieldCodec<B> codec) {}

    private static <B extends FriendlyByteBuf, R extends Record> StreamCodec<B, R> buildRecordCodec(
            Class<R> type, int maxCollection, int maxString, boolean allowRegistryTypes) {
        if (!type.isRecord()) {
            throw new IllegalArgumentException("Not a record: " + type.getName());
        }
        RecordComponent[] comps = type.getRecordComponents();
        Class<?>[] paramTypes = new Class<?>[comps.length];
        @SuppressWarnings("unchecked")
        BoundField<B>[] fields = (BoundField<B>[]) new BoundField[comps.length];
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (int i = 0; i < comps.length; i++) {
            RecordComponent comp = comps[i];
            paramTypes[i] = comp.getType();
            MethodHandle getter;
            try {
                Method accessor = comp.getAccessor();
                accessor.setAccessible(true);
                getter = lookup.unreflect(accessor);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException("Cannot access " + type.getName() + "." + comp.getName(), ex);
            }
            FieldCodec<B> fc = resolveFieldCodec(comp.getGenericType(), true, maxCollection, maxString, allowRegistryTypes);
            fields[i] = new BoundField<>(comp.getName(), getter, fc);
        }
        MethodHandle ctor;
        try {
            Constructor<R> c = type.getDeclaredConstructor(paramTypes);
            c.setAccessible(true);
            ctor = lookup.unreflectConstructor(c);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot access canonical ctor of " + type.getName(), ex);
        }
        return new StreamCodec<>() {
            @Override
            public void encode(B buf, R value) {
                for (BoundField<B> f : fields) {
                    Object v;
                    try {
                        v = f.getter.invoke(value);
                    } catch (Error error) {
                        throw error;
                    } catch (Throwable ex) {
                        throw new IllegalStateException("Failed reading " + type.getSimpleName() + "." + f.name, ex);
                    }
                    f.codec.encode(buf, v);
                }
            }

            @Override
            @SuppressWarnings("unchecked")
            public R decode(B buf) {
                Object[] args = new Object[fields.length];
                for (int i = 0; i < fields.length; i++) {
                    args[i] = fields[i].codec.decode(buf);
                }
                try {
                    return (R) ctor.invokeWithArguments(args);
                } catch (RuntimeException | Error ex) {
                    throw ex;
                } catch (Throwable ex) {
                    throw new IllegalArgumentException("Failed constructing " + type.getSimpleName() + ": " + ex.getMessage(), ex);
                }
            }
        };
    }

    public static int readBoundedCount(FriendlyByteBuf buf, int maxCollection) {
        int count = buf.readVarInt();
        if (count < 0 || count > maxCollection) {
            throw new IllegalArgumentException("Invalid collection size: " + count + " (max " + maxCollection + ")");
        }
        return count;
    }

    private static <B extends FriendlyByteBuf> FieldCodec<B> nullableWrap(FieldCodec<B> inner) {
        return new FieldCodec<>() {
            @Override
            public void encode(B buf, @Nullable Object value) {
                buf.writeBoolean(value != null);
                if (value != null) {
                    inner.encode(buf, value);
                }
            }

            @Override
            public @Nullable Object decode(B buf) {
                return buf.readBoolean() ? inner.decode(buf) : null;
            }
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <B extends FriendlyByteBuf> FieldCodec<B> resolveFieldCodec(
            Type type, boolean nullableAllowed, int maxCollection, int maxString, boolean allowRegistryTypes) {
        if (type instanceof Class<?> cls) {
            if (cls == boolean.class) return prim((b, v) -> b.writeBoolean((Boolean) v), FriendlyByteBuf::readBoolean);
            if (cls == byte.class) return prim((b, v) -> b.writeByte((Byte) v), FriendlyByteBuf::readByte);
            if (cls == short.class) return prim((b, v) -> b.writeShort((Short) v), FriendlyByteBuf::readShort);
            if (cls == int.class) return prim((b, v) -> b.writeVarInt((Integer) v), FriendlyByteBuf::readVarInt);
            if (cls == long.class) return prim((b, v) -> b.writeVarLong((Long) v), FriendlyByteBuf::readVarLong);
            if (cls == float.class) return prim((b, v) -> b.writeFloat((Float) v), FriendlyByteBuf::readFloat);
            if (cls == double.class) return prim((b, v) -> b.writeDouble((Double) v), FriendlyByteBuf::readDouble);

            if (cls == byte[].class) {
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        byte[] arr = v == null ? new byte[0] : (byte[]) v;
                        buf.writeVarInt(arr.length);
                        buf.writeBytes(arr);
                    }
                    @Override public Object decode(B buf) {
                        int len = readBoundedCount(buf, maxCollection);
                        byte[] arr = new byte[len];
                        buf.readBytes(arr);
                        return arr;
                    }
                };
            }
            if (cls == int[].class) {
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        int[] arr = v == null ? new int[0] : (int[]) v;
                        buf.writeVarInt(arr.length);
                        for (int x : arr) buf.writeVarInt(x);
                    }
                    @Override public Object decode(B buf) {
                        int len = readBoundedCount(buf, maxCollection);
                        int[] arr = new int[len];
                        for (int i = 0; i < len; i++) arr[i] = buf.readVarInt();
                        return arr;
                    }
                };
            }
            if (cls == long[].class) {
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        long[] arr = v == null ? new long[0] : (long[]) v;
                        buf.writeVarInt(arr.length);
                        for (long x : arr) buf.writeVarLong(x);
                    }
                    @Override public Object decode(B buf) {
                        int len = readBoundedCount(buf, maxCollection);
                        long[] arr = new long[len];
                        for (int i = 0; i < len; i++) arr[i] = buf.readVarLong();
                        return arr;
                    }
                };
            }

            FieldCodec<B> nonNull;
            if (cls == Boolean.class) nonNull = prim((b, v) -> b.writeBoolean((Boolean) v), FriendlyByteBuf::readBoolean);
            else if (cls == Byte.class) nonNull = prim((b, v) -> b.writeByte((Byte) v), FriendlyByteBuf::readByte);
            else if (cls == Short.class) nonNull = prim((b, v) -> b.writeShort((Short) v), FriendlyByteBuf::readShort);
            else if (cls == Integer.class) nonNull = prim((b, v) -> b.writeVarInt((Integer) v), FriendlyByteBuf::readVarInt);
            else if (cls == Long.class) nonNull = prim((b, v) -> b.writeVarLong((Long) v), FriendlyByteBuf::readVarLong);
            else if (cls == Float.class) nonNull = prim((b, v) -> b.writeFloat((Float) v), FriendlyByteBuf::readFloat);
            else if (cls == Double.class) nonNull = prim((b, v) -> b.writeDouble((Double) v), FriendlyByteBuf::readDouble);
            else if (cls == String.class) nonNull = prim((b, v) -> b.writeUtf((String) v, maxString), b -> b.readUtf(maxString));
            else if (cls == ResourceLocation.class) nonNull = prim((b, v) -> b.writeResourceLocation((ResourceLocation) v), FriendlyByteBuf::readResourceLocation);
            else if (cls == UUID.class) nonNull = prim((b, v) -> b.writeUUID((UUID) v), b -> b.readUUID());
            else if (cls == BlockPos.class) nonNull = prim((b, v) -> b.writeBlockPos((BlockPos) v), b -> b.readBlockPos());
            else if (cls == ItemStack.class && allowRegistryTypes) {
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        ItemStack.OPTIONAL_STREAM_CODEC.encode((RegistryFriendlyByteBuf) buf, v == null ? ItemStack.EMPTY : (ItemStack) v);
                    }
                    @Override public Object decode(B buf) {
                        return ItemStack.OPTIONAL_STREAM_CODEC.decode((RegistryFriendlyByteBuf) buf);
                    }
                };
            } else if (cls.isEnum()) {
                Object[] constants = cls.getEnumConstants();
                nonNull = new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        buf.writeVarInt(((Enum<?>) v).ordinal());
                    }
                    @Override public Object decode(B buf) {
                        int ord = buf.readVarInt();
                        if (ord < 0 || ord >= constants.length) {
                            throw new IllegalArgumentException("Invalid ordinal " + ord + " for " + cls.getSimpleName());
                        }
                        return constants[ord];
                    }
                };
            } else if (cls.isRecord()) {
                StreamCodec<B, Record> nested = (StreamCodec<B, Record>) (allowRegistryTypes
                        ? of((Class<? extends Record>) cls, maxCollection, maxString)
                        : ofFriendly((Class<? extends Record>) cls, maxCollection, maxString));
                nonNull = new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) { nested.encode(buf, (Record) v); }
                    @Override public Object decode(B buf) { return nested.decode(buf); }
                };
            } else {
                throw new IllegalArgumentException("Unsupported RecordStreamCodec type: " + cls.getName());
            }
            return nullableAllowed ? nullableWrap(nonNull) : nonNull;
        }
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) {
            Type[] args = pt.getActualTypeArguments();
            if (raw == Optional.class) {
                FieldCodec<B> inner = resolveFieldCodec(args[0], false, maxCollection, maxString, allowRegistryTypes);
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        Optional<?> opt = v == null ? Optional.empty() : (Optional<?>) v;
                        buf.writeBoolean(opt.isPresent());
                        if (opt.isPresent()) inner.encode(buf, opt.get());
                    }
                    @Override public Object decode(B buf) {
                        return buf.readBoolean() ? Optional.of(inner.decode(buf)) : Optional.empty();
                    }
                };
            }
            if (raw == List.class) {
                FieldCodec<B> elem = resolveFieldCodec(args[0], false, maxCollection, maxString, allowRegistryTypes);
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        List<?> list = v == null ? List.of() : (List<?>) v;
                        if (list.size() > maxCollection) {
                            throw new IllegalArgumentException("List exceeds max size " + maxCollection + ": " + list.size());
                        }
                        buf.writeVarInt(list.size());
                        for (Object item : list) elem.encode(buf, item);
                    }
                    @Override public Object decode(B buf) {
                        int count = readBoundedCount(buf, maxCollection);
                        if (count == 0) return List.of();
                        List<Object> out = new ArrayList<>(Math.min(count, 64));
                        for (int i = 0; i < count; i++) out.add(elem.decode(buf));
                        return List.copyOf(out);
                    }
                };
            }
            if (raw == Set.class) {
                FieldCodec<B> elem = resolveFieldCodec(args[0], false, maxCollection, maxString, allowRegistryTypes);
                Class<?> elemCls = args[0] instanceof Class<?> c ? c : null;
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        Set<?> set = v == null ? Set.of() : (Set<?>) v;
                        if (set.size() > maxCollection) {
                            throw new IllegalArgumentException("Set exceeds max size " + maxCollection + ": " + set.size());
                        }
                        buf.writeVarInt(set.size());
                        for (Object item : set) elem.encode(buf, item);
                    }
                    @Override public Object decode(B buf) {
                        int count = readBoundedCount(buf, maxCollection);
                        if (count == 0) return Set.of();
                        if (elemCls != null && elemCls.isEnum()) {
                            EnumSet es = EnumSet.noneOf((Class<Enum>) elemCls);
                            for (int i = 0; i < count; i++) es.add((Enum) elem.decode(buf));
                            return Set.copyOf(es);
                        }
                        Set<Object> out = new LinkedHashSet<>(Math.min(count, 64));
                        for (int i = 0; i < count; i++) out.add(elem.decode(buf));
                        return Set.copyOf(out);
                    }
                };
            }
            if (raw == Map.class || raw == EnumMap.class) {
                FieldCodec<B> kc = resolveFieldCodec(args[0], false, maxCollection, maxString, allowRegistryTypes);
                FieldCodec<B> vc = resolveFieldCodec(args[1], false, maxCollection, maxString, allowRegistryTypes);
                boolean useEnumMap = raw == EnumMap.class && args[0] instanceof Class<?> ek && ek.isEnum();
                Class<?> enumKeyCls = useEnumMap ? (Class<?>) args[0] : null;
                return new FieldCodec<>() {
                    @Override public void encode(B buf, @Nullable Object v) {
                        Map<?, ?> map = v == null ? Map.of() : (Map<?, ?>) v;
                        if (map.size() > maxCollection) {
                            throw new IllegalArgumentException("Map exceeds max size " + maxCollection + ": " + map.size());
                        }
                        buf.writeVarInt(map.size());
                        for (var e : map.entrySet()) {
                            kc.encode(buf, e.getKey());
                            vc.encode(buf, e.getValue());
                        }
                    }
                    @Override public Object decode(B buf) {
                        int count = readBoundedCount(buf, maxCollection);
                        if (useEnumMap) {
                            EnumMap out = new EnumMap((Class<Enum>) enumKeyCls);
                            for (int i = 0; i < count; i++) out.put((Enum) kc.decode(buf), vc.decode(buf));
                            return out;
                        }
                        if (count == 0) return Map.of();
                        Map<Object, Object> out = new LinkedHashMap<>(Math.min(count, 64));
                        for (int i = 0; i < count; i++) out.put(kc.decode(buf), vc.decode(buf));
                        return java.util.Collections.unmodifiableMap(out);
                    }
                };
            }
        }
        throw new IllegalArgumentException("Unsupported generic RecordStreamCodec type: " + type.getTypeName());
    }

    private interface Writer<B extends FriendlyByteBuf> {
        void write(B buf, Object value);
    }

    private interface Reader<B extends FriendlyByteBuf> {
        Object read(B buf);
    }

    private static <B extends FriendlyByteBuf> FieldCodec<B> prim(Writer<B> w, Reader<B> r) {
        return new FieldCodec<>() {
            @Override public void encode(B buf, @Nullable Object value) { w.write(buf, value); }
            @Override public Object decode(B buf) { return r.read(buf); }
        };
    }
}
