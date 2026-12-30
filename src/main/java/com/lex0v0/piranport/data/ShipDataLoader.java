package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端舰船目录数据包加载器：读取 data/<ns>/piranport/ships/*.json 并原子替换 ShipDefinitions 活跃快照。
public final class ShipDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/ships";

    public record OrderedShip(int order, ShipDefinition definition) {}

    private record Dto(ShipType shipType, ShipNationality nationality, List<String> aliases,
                       double durability, double armor, @Nullable Double speed,
                       @Nullable Double referenceSpeed, NavalTier tier, int order) {}

    private static final Codec<Dto> CODEC = RecordCodec.builder(Dto.class)
            .defaultValue("nationality", ShipNationality.OTHER)
            .nullable("speed", "referenceSpeed")
            .defaultValue("tier", NavalTier.T1)
            .defaultValue("order", Integer.MAX_VALUE)
            .defaultEmptyCollections()
            .build();

    public ShipDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<ShipDefinition> loaded = parseAll(objects);
        if (loaded.isEmpty()) {
            ModLog.warn(ModLog.Event.DATA_CATALOG,
                    "catalog", DIRECTORY, "reason", "No valid ships, keeping builtin defaults");
            ShipDefinitions.resetToBuiltins();
            return;
        }
        ShipDefinitions.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "ships", "count", loaded.size());
    }

    public static List<ShipDefinition> parseAll(Map<ResourceLocation, JsonElement> objects) {
        List<OrderedShip> parsed = CodecDataLoader.parseList("ships", objects, ShipDataLoader::parseShip, false);
        parsed.sort(Comparator.comparingInt(OrderedShip::order).thenComparing(o -> o.definition().id().toString()));
        return parsed.stream().map(OrderedShip::definition).toList();
    }

    public static @Nullable OrderedShip parseShip(ResourceLocation id, JsonObject obj) {
        try {
            Dto d = CodecDataLoader.decode(CODEC, obj);
            double speed;
            if (d.speed != null) speed = d.speed;
            else if (d.referenceSpeed != null) speed = ShipDefinitions.speedFromReferenceKnots(d.referenceSpeed);
            else {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "ship", id, "reason", "Missing speed or reference_speed");
                return null;
            }
            if (!Double.isFinite(d.durability) || d.durability < 0.0
                    || !Double.isFinite(d.armor) || d.armor < 0.0
                    || !Double.isFinite(speed) || speed < 0.0) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "ship", id, "reason", "Negative or non-finite stats");
                return null;
            }
            Set<String> uniqueAliases = new LinkedHashSet<>();
            for (String a : d.aliases) {
                if (a != null && !a.isBlank()) uniqueAliases.add(a);
            }
            return new OrderedShip(d.order, new ShipDefinition(
                    id, d.shipType, d.nationality, List.copyOf(uniqueAliases),
                    new ShipStats(d.durability, d.armor, speed), d.tier));
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "ship", id, "reason", ex.getMessage());
            return null;
        }
    }

    static @Nullable ShipType parseShipType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ShipType type : ShipType.values()) {
            if (type.path().equals(norm) || type.name().equalsIgnoreCase(norm)) return type;
        }
        return null;
    }
}
