package com.lex0v0.piranport.domain.codec;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域轻量反射 Record Codec（Java 21 RecordComponent + MethodHandle）：
// 绕过 DFU RecordCodecBuilder 16 字段上限，自动 camelCase→snake_case 映射，支持任意嵌套 Record、集合、Optional 与可空默认值。
public final class RecordCodec {
    private static final Codec<UUID> UUID_CODEC = Codec.STRING.comapFlatMap(raw -> {
        try {
            return DataResult.success(UUID.fromString(raw.trim()));
        } catch (IllegalArgumentException ex) {
            return DataResult.error(() -> "Invalid UUID: " + raw);
        }
    }, UUID::toString);

    private static final Map<Class<?>, Codec<?>> CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Codec<?>> ENUM_CACHE = new ConcurrentHashMap<>();

    private RecordCodec() {}

    @SuppressWarnings("unchecked")
    public static <R extends Record> Codec<R> of(Class<R> type) {
        Codec<?> cached = CACHE.get(type);
        if (cached != null) return (Codec<R>) cached;
        Codec<R> built = builder(type).build();
        Codec<?> prev = CACHE.putIfAbsent(type, built);
        return (Codec<R>) (prev != null ? prev : built);
    }

    public static <R extends Record> Builder<R> builder(Class<R> type) {
        if (!type.isRecord()) {
            throw new IllegalArgumentException("Not a record: " + type.getName());
        }
        return new Builder<>(type);
    }

    @SuppressWarnings("unchecked")
    public static <E extends Enum<E>> Codec<E> enumCodec(Class<E> enumClass) {
        return (Codec<E>) ENUM_CACHE.computeIfAbsent(enumClass, k -> buildEnumCodec((Class<E>) k));
    }

    public static String toSnakeCase(String camel) {
        StringBuilder sb = new StringBuilder(camel.length() + 4);
        for (int i = 0; i < camel.length(); i++) {
            char c = camel.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0 && sb.charAt(sb.length() - 1) != '_') {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static final class Builder<R extends Record> {
        private final Class<R> type;
        private final Map<String, String> keyOverrides = new HashMap<>();
        private final Map<String, List<String>> aliases = new HashMap<>();
        private final Map<String, Codec<?>> codecOverrides = new HashMap<>();
        private final Map<String, Supplier<?>> defaults = new HashMap<>();
        private final Set<String> nullableFields = new HashSet<>();
        private boolean defaultEmptyCollections;
        private boolean allOptionalNullable;

        private Builder(Class<R> type) {
            this.type = type;
        }

        public Builder<R> key(String component, String jsonKey) {
            keyOverrides.put(component, jsonKey);
            return this;
        }

        public Builder<R> alias(String component, String... altKeys) {
            aliases.computeIfAbsent(component, k -> new ArrayList<>()).addAll(List.of(altKeys));
            return this;
        }

        public Builder<R> codec(String component, Codec<?> codec) {
            codecOverrides.put(component, codec);
            return this;
        }

        public Builder<R> defaultValue(String component, @Nullable Object value) {
            if (value == null) {
                nullableFields.add(component);
            }
            defaults.put(component, () -> value);
            return this;
        }

        public Builder<R> nullable(String... components) {
            for (String c : components) {
                nullableFields.add(c);
                defaults.putIfAbsent(c, () -> null);
            }
            return this;
        }

        /** 缺失的 List / Set / Map 字段自动回退为空不可变集合。 */
        public Builder<R> defaultEmptyCollections() {
            this.defaultEmptyCollections = true;
            return this;
        }

        /** 缺失的非原始引用字段全部回退为 null（适合带外部上下文默认值的 DTO Record）。 */
        public Builder<R> allOptionalNullable() {
            this.allOptionalNullable = true;
            return this;
        }

        public Codec<R> build() {
            return buildMapCodec().codec();
        }

        public MapCodec<R> buildMapCodec() {
            RecordComponent[] comps = type.getRecordComponents();
            Set<String> validNames = new HashSet<>(comps.length * 2);
            for (RecordComponent c : comps) validNames.add(c.getName());
            validateComponentNames(validNames, keyOverrides.keySet(), "key");
            validateComponentNames(validNames, aliases.keySet(), "alias");
            validateComponentNames(validNames, codecOverrides.keySet(), "codec");
            validateComponentNames(validNames, defaults.keySet(), "defaultValue");
            validateComponentNames(validNames, nullableFields, "nullable");
            Class<?>[] paramTypes = new Class<?>[comps.length];
            FieldSpec[] fields = new FieldSpec[comps.length];
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            for (int i = 0; i < comps.length; i++) {
                RecordComponent comp = comps[i];
                String name = comp.getName();
                Class<?> raw = comp.getType();
                paramTypes[i] = raw;
                String jsonKey = keyOverrides.getOrDefault(name, toSnakeCase(name));
                List<String> alt = aliases.getOrDefault(name, List.of());
                boolean isOptional = raw == Optional.class;
                Codec<Object> codec = resolveComponentCodec(comp, codecOverrides.get(name), isOptional);
                boolean hasDefault = defaults.containsKey(name) || isOptional;
                Supplier<?> defSup = defaults.get(name);
                if (isOptional && defSup == null) {
                    defSup = Optional::empty;
                }
                boolean nullable = nullableFields.contains(name);
                if (!hasDefault && defaultEmptyCollections) {
                    if (raw == List.class) { hasDefault = true; defSup = List::of; }
                    else if (raw == Set.class) { hasDefault = true; defSup = Set::of; }
                    else if (raw == Map.class) { hasDefault = true; defSup = Map::of; }
                }
                if (!hasDefault && allOptionalNullable && !raw.isPrimitive()) {
                    hasDefault = true;
                    nullable = true;
                    defSup = () -> null;
                }
                MethodHandle getter = unreflectGetter(lookup, comp);
                fields[i] = new FieldSpec(name, jsonKey, alt, codec, getter, isOptional, hasDefault, nullable, defSup);
            }
            MethodHandle ctor = unreflectCanonicalCtor(lookup, type, paramTypes);
            return new ReflectiveMapCodec<>(type, fields, ctor);
        }

        private void validateComponentNames(Set<String> valid, Set<String> configured, String option) {
            for (String name : configured) {
                if (!valid.contains(name)) {
                    throw new IllegalArgumentException(
                            "RecordCodec." + option + ": unknown component '" + name + "' on " + type.getName());
                }
            }
        }
    }

    private record FieldSpec(
            String name,
            String jsonKey,
            List<String> aliases,
            Codec<Object> codec,
            MethodHandle getter,
            boolean isOptional,
            boolean hasDefault,
            boolean nullable,
            @Nullable Supplier<?> defaultSupplier) {}

    private static final class ReflectiveMapCodec<R extends Record> extends MapCodec<R> {
        private final Class<R> type;
        private final FieldSpec[] fields;
        private final MethodHandle ctor;

        ReflectiveMapCodec(Class<R> type, FieldSpec[] fields, MethodHandle ctor) {
            this.type = type;
            this.fields = fields;
            this.ctor = ctor;
        }

        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.of(fields).map(f -> ops.createString(f.jsonKey));
        }

        @Override
        public <T> DataResult<R> decode(DynamicOps<T> ops, MapLike<T> input) {
            Object[] args = new Object[fields.length];
            T emptyVal = ops.empty();
            for (int i = 0; i < fields.length; i++) {
                FieldSpec f = fields[i];
                T raw = input.get(f.jsonKey);
                if (raw == null && !f.aliases.isEmpty()) {
                    for (String alt : f.aliases) {
                        raw = input.get(alt);
                        if (raw != null) break;
                    }
                }
                if (raw == null || raw.equals(emptyVal)) {
                    if (f.hasDefault) {
                        args[i] = f.defaultSupplier != null ? f.defaultSupplier.get() : null;
                        continue;
                    }
                    return DataResult.error(() -> type.getSimpleName() + ": missing required field '" + f.jsonKey + "'");
                }
                DataResult<Object> parsed = f.codec.parse(ops, raw);
                if (parsed.isError()) {
                    String err = parsed.error().map(DataResult.Error::message).orElse("invalid value");
                    return DataResult.error(() -> type.getSimpleName() + "." + f.jsonKey + ": " + err);
                }
                Object val = parsed.getOrThrow();
                args[i] = f.isOptional ? Optional.ofNullable(val) : val;
            }
            try {
                @SuppressWarnings("unchecked")
                R instance = (R) ctor.invokeWithArguments(args);
                return DataResult.success(instance);
            } catch (IllegalArgumentException ex) {
                return DataResult.error(() -> type.getSimpleName() + ": " + ex.getMessage());
            } catch (Error error) {
                throw error;
            } catch (Throwable ex) {
                return DataResult.error(() -> type.getSimpleName() + " ctor failed: " + ex.getMessage());
            }
        }

        @Override
        public <T> RecordBuilder<T> encode(R value, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            for (FieldSpec f : fields) {
                Object fieldVal;
                try {
                    fieldVal = f.getter.invoke(value);
                } catch (Error error) {
                    throw error;
                } catch (Throwable ex) {
                    return prefix.withErrorsFrom(DataResult.error(() -> type.getSimpleName() + "." + f.name + ": " + ex.getMessage()));
                }
                if (f.isOptional) {
                    Optional<?> opt = (Optional<?>) fieldVal;
                    if (opt != null && opt.isPresent()) {
                        prefix.add(f.jsonKey, f.codec.encodeStart(ops, opt.get()));
                    }
                } else if (fieldVal == null) {
                    if (!f.nullable && !f.hasDefault) {
                        return prefix.withErrorsFrom(DataResult.error(() -> type.getSimpleName() + "." + f.jsonKey + ": null non-optional field"));
                    }
                } else {
                    prefix.add(f.jsonKey, f.codec.encodeStart(ops, fieldVal));
                }
            }
            return prefix;
        }
    }

    @SuppressWarnings("unchecked")
    private static Codec<Object> resolveComponentCodec(RecordComponent comp, @Nullable Codec<?> override, boolean unwrapOptional) {
        if (override != null) {
            return (Codec<Object>) override;
        }
        Type generic = comp.getGenericType();
        if (unwrapOptional && generic instanceof ParameterizedType pt) {
            return (Codec<Object>) resolveTypeCodec(pt.getActualTypeArguments()[0]);
        }
        return (Codec<Object>) resolveTypeCodec(generic);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Codec<?> resolveTypeCodec(Type type) {
        if (type instanceof Class<?> cls) {
            if (cls == boolean.class || cls == Boolean.class) return Codec.BOOL;
            if (cls == byte.class || cls == Byte.class) return Codec.BYTE;
            if (cls == short.class || cls == Short.class) return Codec.SHORT;
            if (cls == int.class || cls == Integer.class) return Codec.INT;
            if (cls == long.class || cls == Long.class) return Codec.LONG;
            if (cls == float.class || cls == Float.class) return Codec.FLOAT;
            if (cls == double.class || cls == Double.class) return Codec.DOUBLE;
            if (cls == String.class) return Codec.STRING;
            if (cls == ResourceLocation.class) return ResourceLocation.CODEC;
            if (cls == UUID.class) return UUID_CODEC;
            if (cls.isEnum()) return enumCodec((Class<? extends Enum>) cls);
            if (cls.isRecord()) return of((Class<? extends Record>) cls);
            throw new IllegalArgumentException("Unsupported RecordCodec type: " + cls.getName());
        }
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) {
            Type[] args = pt.getActualTypeArguments();
            if (raw == List.class) {
                return resolveTypeCodec(args[0]).listOf();
            }
            if (raw == Set.class) {
                Codec elem = resolveTypeCodec(args[0]);
                Class<?> elemCls = args[0] instanceof Class<?> c ? c : null;
                return elem.listOf().xmap(
                        list -> {
                            List<?> l = (List<?>) list;
                            if (l.isEmpty()) return Set.of();
                            if (elemCls != null && elemCls.isEnum()) {
                                EnumSet es = EnumSet.noneOf((Class<Enum>) elemCls);
                                es.addAll(l);
                                return Set.copyOf(es);
                            }
                            return Set.copyOf(new LinkedHashSet<>(l));
                        },
                        set -> List.copyOf((Set<?>) set));
            }
            if (raw == Map.class || raw == EnumMap.class) {
                Codec keyCodec = resolveTypeCodec(args[0]);
                Codec valCodec = resolveTypeCodec(args[1]);
                Codec<Map> mapCodec = Codec.unboundedMap(keyCodec, valCodec);
                if (raw == EnumMap.class && args[0] instanceof Class<?> ek && ek.isEnum()) {
                    return mapCodec.xmap(
                            m -> {
                                EnumMap em = new EnumMap((Class<Enum>) ek);
                                em.putAll(m);
                                return em;
                            },
                            m -> m);
                }
                return mapCodec.xmap(LinkedHashMap::new, m -> m);
            }
            if (raw == Optional.class) {
                return resolveTypeCodec(args[0]);
            }
        }
        throw new IllegalArgumentException("Unsupported generic RecordCodec type: " + type.getTypeName());
    }

    private static <E extends Enum<E>> Codec<E> buildEnumCodec(Class<E> cls) {
        Method tryParse = findStaticStringParser(cls, "tryParse");
        Method pathGetter = findNoArgStringMethod(cls, "path");
        E[] constants = cls.getEnumConstants();
        Map<String, E> lookup = new HashMap<>(constants.length * 2);
        for (E c : constants) {
            lookup.put(c.name().toLowerCase(Locale.ROOT), c);
            if (pathGetter != null) {
                Object p = invokeEnumMethod(pathGetter, c);
                if (p instanceof String s && !s.isBlank()) {
                    lookup.put(s.trim().toLowerCase(Locale.ROOT), c);
                }
            }
        }
        return Codec.STRING.comapFlatMap(raw -> {
            if (raw == null || raw.isBlank()) {
                return DataResult.error(() -> "Blank enum value for " + cls.getSimpleName());
            }
            if (tryParse != null) {
                Object res = invokeEnumMethod(tryParse, null, raw);
                if (res instanceof Optional<?> opt) {
                    if (opt.isPresent() && cls.isInstance(opt.get())) {
                        return DataResult.success(cls.cast(opt.get()));
                    }
                } else if (cls.isInstance(res)) {
                    return DataResult.success(cls.cast(res));
                }
            }
            E hit = lookup.get(raw.trim().toLowerCase(Locale.ROOT));
            if (hit != null) {
                return DataResult.success(hit);
            }
            return DataResult.error(() -> "Unknown " + cls.getSimpleName() + ": " + raw);
        }, e -> e.name().toLowerCase(Locale.ROOT));
    }

    private static @Nullable Object invokeEnumMethod(Method method, @Nullable Object receiver, Object... args) {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Error error) throw error;
            throw new IllegalStateException("Enum method failed: " + method, ex.getCause());
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Cannot access enum method: " + method, ex);
        }
    }

    private static @Nullable Method findStaticStringParser(Class<?> cls, String name) {
        try {
            Method m = cls.getMethod(name, String.class);
            if (Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        } catch (NoSuchMethodException ignored) {}
        return null;
    }

    private static @Nullable Method findNoArgStringMethod(Class<?> cls, String name) {
        try {
            Method m = cls.getMethod(name);
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == String.class) {
                m.setAccessible(true);
                return m;
            }
        } catch (NoSuchMethodException ignored) {}
        return null;
    }

    private static MethodHandle unreflectGetter(MethodHandles.Lookup lookup, RecordComponent comp) {
        try {
            Method accessor = comp.getAccessor();
            accessor.setAccessible(true);
            return lookup.unreflect(accessor);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Cannot access record component " + comp.getDeclaringRecord().getName() + "." + comp.getName(), ex);
        }
    }

    private static MethodHandle unreflectCanonicalCtor(MethodHandles.Lookup lookup, Class<?> type, Class<?>[] paramTypes) {
        try {
            Constructor<?> ctor = type.getDeclaredConstructor(paramTypes);
            ctor.setAccessible(true);
            return lookup.unreflectConstructor(ctor);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot access canonical ctor of " + type.getName(), ex);
        }
    }
}
