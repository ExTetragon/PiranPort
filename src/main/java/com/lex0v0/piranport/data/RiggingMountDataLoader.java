package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端舰装逻辑挂点布局数据包加载器：读取 data/<ns>/piranport/rigging_mounts/*.json，支持船型/舰种/单舰三级覆写。
public final class RiggingMountDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/rigging_mounts";

    private static final Codec<RiggingMountSlot> SLOT_CODEC = RecordCodec.builder(RiggingMountSlot.class)
            .key("slotIndex", "slot").key("boneName", "bone")
            .key("offsetX", "x").key("offsetY", "y").key("offsetZ", "z")
            .key("neutralYawDeg", "yaw_offset").key("neutralPitchDeg", "pitch_offset")
            .key("minYawDeg", "min_yaw").key("maxYawDeg", "max_yaw")
            .key("minPitchDeg", "min_pitch").key("maxPitchDeg", "max_pitch")
            .key("barrelLength", "muzzle_forward")
            .defaultValue("neutralYawDeg", 0.0F).defaultValue("neutralPitchDeg", 0.0F)
            .defaultValue("minYawDeg", -110.0F).defaultValue("maxYawDeg", 110.0F)
            .defaultValue("minPitchDeg", -35.0F).defaultValue("maxPitchDeg", 45.0F)
            .defaultValue("barrelLength", 0.55).build();

    private record RootDto(String scope, String target, @Nullable Float scale, List<RiggingMountSlot> slots) {}

    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .nullable("scale").codec("slots", SLOT_CODEC.listOf()).build();

    public RiggingMountDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        RiggingMountLayout.DataSnapshot snapshot = parseAll(objects);
        RiggingMountLayout.replaceDataLayouts(snapshot);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "rigging_mounts",
                "sizes", snapshot.sizeLayouts().size(), "types", snapshot.typeLayouts().size(),
                "ships", snapshot.shipLayouts().size());
    }

    public static RiggingMountLayout.DataSnapshot parseAll(Map<ResourceLocation, JsonElement> objects) {
        if (objects == null || objects.isEmpty()) return RiggingMountLayout.DataSnapshot.EMPTY;
        Map<ShipSize, List<RiggingMountSlot>> sizes = new EnumMap<>(ShipSize.class);
        Map<ShipType, List<RiggingMountSlot>> types = new EnumMap<>(ShipType.class);
        Map<ResourceLocation, List<RiggingMountSlot>> ships = new LinkedHashMap<>();
        Map<ShipSize, Float> scales = new EnumMap<>(ShipSize.class);

        CodecDataLoader.forEachObject("rigging_mounts", objects, true, (id, obj) -> {
            RootDto d = CodecDataLoader.decode(ROOT_CODEC, obj);
            if (d.slots.isEmpty()) return;
            String target = d.target.trim();
            switch (d.scope.trim().toLowerCase(Locale.ROOT)) {
                case "size" -> {
                    ShipSize size = parseShipSize(target);
                    if (size == null) throw new IllegalArgumentException("unknown ship size " + target);
                    sizes.put(size, List.copyOf(d.slots));
                    if (d.scale != null && Float.isFinite(d.scale) && d.scale > 0.0F) scales.put(size, d.scale);
                }
                case "type" -> {
                    ShipType type = ShipDataLoader.parseShipType(target);
                    if (type == null) throw new IllegalArgumentException("unknown ship type " + target);
                    types.put(type, List.copyOf(d.slots));
                }
                case "ship" -> {
                    ResourceLocation shipId = ResourceLocation.tryParse(target);
                    if (shipId == null) throw new IllegalArgumentException("invalid ship id " + target);
                    ships.put(shipId, List.copyOf(d.slots));
                }
                default -> throw new IllegalArgumentException("unknown scope " + d.scope);
            }
        });
        return new RiggingMountLayout.DataSnapshot(sizes, types, ships, scales);
    }

    private static @Nullable ShipSize parseShipSize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ShipSize size : ShipSize.values()) {
            if (size.path().equals(norm) || size.name().equalsIgnoreCase(norm)) return size;
        }
        return null;
    }
}
