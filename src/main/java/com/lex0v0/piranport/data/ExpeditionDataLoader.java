package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ChanceDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ForeignRawOreSpec;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ItemDrop;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.Requirements;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 数据驱动远征航线加载器：读取 data/<ns>/piranport/expeditions/*.json 并原子替换 ExpeditionCatalog。
public final class ExpeditionDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/expeditions";

    private static final Codec<ShipType> SHIP_TYPE_CODEC = Codec.STRING.comapFlatMap(raw -> {
        String norm = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        ResourceLocation id = norm.contains(":")
                ? ResourceLocation.tryParse(norm)
                : ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, norm.startsWith("ship/") ? norm : "ship/" + norm);
        ShipType type = id == null ? null : ShipType.byId(id);
        return type != null ? DataResult.success(type) : DataResult.error(() -> "Unknown ship type: " + raw);
    }, ShipType::path);

    private record DropDto(ResourceLocation item, int min, @Nullable Integer max) {
        ItemDrop toDrop() { int lo = Math.max(1, min); return new ItemDrop(item, lo, Math.max(lo, max != null ? max : lo)); }
    }
    private record ChanceDto(@Nullable ResourceLocation item, int min, @Nullable Integer max, double chance, String pool) {
        ChanceDrop toDrop() {
            int lo = Math.max(1, min);
            ChanceDrop d = new ChanceDrop(item, lo, Math.max(lo, max != null ? max : lo), Math.clamp(chance, 0.0, 1.0), pool);
            d.isBlueprintPool();
            return d;
        }
    }
    private record ReqDto(int minShips, int minSmall, int minMedium, int minLarge, int minMediumOrLarge,
                          List<List<ShipType>> requiredAnyOfTypes, int minWeapons, int minArmor) {}
    private record ForeignDto(int slots, int min, @Nullable Integer max, List<String> materials,
                              List<DropDto> halfFallback, List<DropDto> fullFallback) {}
    private record RootDto(@Nullable ResourceLocation id, @Nullable String code, int sortOrder,
                           @Nullable String titleKey, @Nullable String descKey, int durationSeconds,
                           int fuelCostMb, int ammoPointsCost, int proficiencyGain, boolean requireAbyssalWill,
                           List<String> tags, @Nullable ReqDto requirements, List<ShipType> bonusShipTypes,
                           Set<ResourceLocation> bonusTactics, int guaranteedCrudeOilMb,
                           List<DropDto> guaranteedItems, List<ChanceDto> bonusDrops, @Nullable ForeignDto foreignRawOre) {}

    private static final Codec<DropDto> DROP_CODEC = RecordCodec.builder(DropDto.class)
            .defaultValue("min", 1).nullable("max").build();
    private static final Codec<ChanceDto> CHANCE_CODEC = RecordCodec.builder(ChanceDto.class)
            .nullable("item", "max").defaultValue("min", 1).defaultValue("chance", 0.0).defaultValue("pool", "item").build();
    private static final Codec<ReqDto> REQ_CODEC = RecordCodec.builder(ReqDto.class)
            .defaultValue("minShips", 1).defaultValue("minSmall", 0).defaultValue("minMedium", 0)
            .defaultValue("minLarge", 0).defaultValue("minMediumOrLarge", 0)
            .codec("requiredAnyOfTypes", SHIP_TYPE_CODEC.listOf().listOf())
            .defaultValue("minWeapons", 0).defaultValue("minArmor", 0).defaultEmptyCollections().build();
    private static final Codec<ForeignDto> FOREIGN_CODEC = RecordCodec.builder(ForeignDto.class)
            .defaultValue("slots", 1).defaultValue("min", 1).nullable("max")
            .codec("halfFallback", DROP_CODEC.listOf()).codec("fullFallback", DROP_CODEC.listOf())
            .defaultEmptyCollections().build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .nullable("id", "code", "titleKey", "descKey", "requirements", "foreignRawOre")
            .defaultValue("sortOrder", 100).defaultValue("durationSeconds", 60)
            .defaultValue("fuelCostMb", 0).defaultValue("ammoPointsCost", 0)
            .defaultValue("proficiencyGain", 1).defaultValue("requireAbyssalWill", false)
            .defaultValue("guaranteedCrudeOilMb", 0)
            .codec("requirements", REQ_CODEC).codec("bonusShipTypes", SHIP_TYPE_CODEC.listOf())
            .codec("guaranteedItems", DROP_CODEC.listOf()).codec("bonusDrops", CHANCE_CODEC.listOf())
            .codec("foreignRawOre", FOREIGN_CODEC).defaultEmptyCollections().build();

    public ExpeditionDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, ExpeditionRouteDefinition> loaded = CodecDataLoader.parseIdMap(
                "expeditions", objects, ExpeditionDataLoader::parseDefinition, ExpeditionRouteDefinition::id, false);
        ExpeditionCatalog.replaceAll(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "expeditions", "loaded", loaded.size());
    }

    public static ExpeditionRouteDefinition parseDefinition(ResourceLocation fileId, JsonObject root) {
        RootDto d = CodecDataLoader.decode(ROOT_CODEC, root);
        ResourceLocation id = d.id != null ? d.id : fileId;
        List<String> tags = d.tags.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        Requirements req = d.requirements == null
                ? new Requirements(1, 0, 0, 0, 0, List.of(), 0, 0)
                : new Requirements(
                        Math.max(1, d.requirements.minShips), Math.max(0, d.requirements.minSmall),
                        Math.max(0, d.requirements.minMedium), Math.max(0, d.requirements.minLarge),
                        Math.max(0, d.requirements.minMediumOrLarge),
                        d.requirements.requiredAnyOfTypes.stream()
                                .filter(g -> !g.isEmpty())
                                .<Set<ShipType>>map(EnumSet::copyOf).toList(),
                        Math.max(0, d.requirements.minWeapons), Math.max(0, d.requirements.minArmor));
        Set<ShipType> bonusTypes = d.bonusShipTypes.isEmpty() ? Set.of() : EnumSet.copyOf(d.bonusShipTypes);
        ForeignRawOreSpec foreign = null;
        if (d.foreignRawOre != null) {
            var f = d.foreignRawOre;
            int lo = Math.max(1, f.min);
            foreign = new ForeignRawOreSpec(Math.max(1, f.slots), lo, Math.max(lo, f.max != null ? f.max : lo),
                    f.materials.stream().map(String::trim).filter(s -> !s.isEmpty()).toList(),
                    f.fullFallback.stream().map(DropDto::toDrop).toList(),
                    f.halfFallback.stream().map(DropDto::toDrop).toList());
        }
        return new ExpeditionRouteDefinition(
                id, d.code != null ? d.code : id.getPath().replace('_', '-'), d.sortOrder,
                d.titleKey != null ? d.titleKey : "expedition." + id.getNamespace() + "." + id.getPath() + ".title",
                d.descKey != null ? d.descKey : "expedition." + id.getNamespace() + "." + id.getPath() + ".desc",
                Math.max(1, d.durationSeconds), Math.max(0, d.fuelCostMb), Math.max(0, d.ammoPointsCost),
                Math.max(0, d.proficiencyGain), d.requireAbyssalWill, tags, req, bonusTypes, d.bonusTactics,
                Math.max(0, d.guaranteedCrudeOilMb),
                d.guaranteedItems.stream().map(DropDto::toDrop).toList(),
                d.bonusDrops.stream().map(ChanceDto::toDrop).toList(), foreign);
    }
}
