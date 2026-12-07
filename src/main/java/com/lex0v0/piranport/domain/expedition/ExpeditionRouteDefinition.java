package com.lex0v0.piranport.domain.expedition;

import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 远征航线的不可变配置和有界网络表示。
public record ExpeditionRouteDefinition(
        ResourceLocation id, String code, int sortOrder, String titleKey, String descKey,
        int durationSeconds, int fuelCostMb, int ammoPointsCost, int proficiencyGain,
        boolean requireAbyssalWill, List<String> tags, Requirements requirements,
        Set<ShipType> bonusShipTypes, Set<ResourceLocation> bonusTactics,
        int guaranteedCrudeOilMb, List<ItemDrop> guaranteedItems, List<ChanceDrop> bonusDrops,
        @Nullable ForeignRawOreSpec foreignRawOre) {

    private static final int MAX_TAGS = 16;
    private static final int MAX_TYPE_GROUPS = 16;
    private static final int MAX_SHIP_TYPES = ShipType.values().length;
    private static final int MAX_TACTICS = 32;
    private static final int MAX_DROPS = 64;
    private static final int MAX_FOREIGN_MATERIALS = 32;

    public static final StreamCodec<FriendlyByteBuf, ExpeditionRouteDefinition> STREAM_CODEC =
            StreamCodec.of(ExpeditionRouteDefinition::encode, ExpeditionRouteDefinition::decode);

    public ExpeditionRouteDefinition {
        tags = List.copyOf(tags);
        bonusShipTypes = Set.copyOf(bonusShipTypes);
        bonusTactics = Set.copyOf(bonusTactics);
        guaranteedItems = List.copyOf(guaranteedItems);
        bonusDrops = List.copyOf(bonusDrops);
    }

    public record Requirements(int minShips, int minSmall, int minMedium, int minLarge, int minMediumOrLarge,
                               List<Set<ShipType>> requiredAnyOfTypes, int minWeapons, int minArmor) {
        public Requirements {
            requiredAnyOfTypes = requiredAnyOfTypes.stream().map(Set::copyOf).toList();
        }
    }

    public record ItemDrop(ResourceLocation itemId, int minCount, int maxCount) {}

    public record ChanceDrop(ResourceLocation itemId, int minCount, int maxCount, double chance, String poolKind) {
        public ChanceDrop {
            if ("item".equals(poolKind)) Objects.requireNonNull(itemId, "itemId");
        }

        public boolean isBlueprintPool() {
            return switch (poolKind) {
                case "blueprint_small_ship", "blueprint_any_ship", "blueprint_device", "blueprint_equipment",
                        "blueprint_mixed_50_50", "blueprint_aircraft_or_equip" -> true;
                case "item" -> false;
                default -> throw new IllegalArgumentException("Unknown expedition pool: " + poolKind);
            };
        }
    }

    public record ForeignRawOreSpec(int slots, int minCount, int maxCount, List<String> materialNames,
                                    List<ItemDrop> fullFallback, List<ItemDrop> halfFallback) {
        public ForeignRawOreSpec {
            materialNames = List.copyOf(materialNames);
            fullFallback = List.copyOf(fullFallback);
            halfFallback = List.copyOf(halfFallback);
        }
    }

    public boolean hasOceanOrDeepTag() {
        return tags.contains("ocean") || tags.contains("deep");
    }

    private static void encode(FriendlyByteBuf buffer, ExpeditionRouteDefinition route) {
        buffer.writeResourceLocation(route.id());
        buffer.writeUtf(route.code());
        buffer.writeVarInt(route.sortOrder());
        buffer.writeUtf(route.titleKey());
        buffer.writeUtf(route.descKey());
        buffer.writeVarInt(route.durationSeconds());
        buffer.writeVarInt(route.fuelCostMb());
        buffer.writeVarInt(route.ammoPointsCost());
        buffer.writeVarInt(route.proficiencyGain());
        buffer.writeBoolean(route.requireAbyssalWill());
        writeList(buffer, route.tags(), MAX_TAGS, FriendlyByteBuf::writeUtf);
        writeRequirements(buffer, route.requirements());
        writeList(buffer, route.bonusShipTypes(), MAX_SHIP_TYPES, FriendlyByteBuf::writeEnum);
        writeList(buffer, route.bonusTactics(), MAX_TACTICS, FriendlyByteBuf::writeResourceLocation);
        buffer.writeVarInt(route.guaranteedCrudeOilMb());
        writeList(buffer, route.guaranteedItems(), MAX_DROPS, ExpeditionRouteDefinition::writeItemDrop);
        writeList(buffer, route.bonusDrops(), MAX_DROPS, ExpeditionRouteDefinition::writeChanceDrop);
        ForeignRawOreSpec foreign = route.foreignRawOre();
        buffer.writeBoolean(foreign != null);
        if (foreign != null) {
            buffer.writeVarInt(foreign.slots());
            buffer.writeVarInt(foreign.minCount());
            buffer.writeVarInt(foreign.maxCount());
            writeList(buffer, foreign.materialNames(), MAX_FOREIGN_MATERIALS, FriendlyByteBuf::writeUtf);
            writeList(buffer, foreign.fullFallback(), MAX_DROPS, ExpeditionRouteDefinition::writeItemDrop);
            writeList(buffer, foreign.halfFallback(), MAX_DROPS, ExpeditionRouteDefinition::writeItemDrop);
        }
    }

    private static ExpeditionRouteDefinition decode(FriendlyByteBuf buffer) {
        return new ExpeditionRouteDefinition(
                buffer.readResourceLocation(), buffer.readUtf(), buffer.readVarInt(), buffer.readUtf(), buffer.readUtf(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(),
                readList(buffer, MAX_TAGS, FriendlyByteBuf::readUtf), readRequirements(buffer), readShipTypes(buffer),
                Set.copyOf(readList(buffer, MAX_TACTICS, FriendlyByteBuf::readResourceLocation)), buffer.readVarInt(),
                readList(buffer, MAX_DROPS, ExpeditionRouteDefinition::readItemDrop),
                readList(buffer, MAX_DROPS, ExpeditionRouteDefinition::readChanceDrop),
                buffer.readBoolean() ? readForeignRawOre(buffer) : null);
    }

    private static void writeRequirements(FriendlyByteBuf buffer, Requirements requirements) {
        buffer.writeVarInt(requirements.minShips());
        buffer.writeVarInt(requirements.minSmall());
        buffer.writeVarInt(requirements.minMedium());
        buffer.writeVarInt(requirements.minLarge());
        buffer.writeVarInt(requirements.minMediumOrLarge());
        writeList(buffer, requirements.requiredAnyOfTypes(), MAX_TYPE_GROUPS,
                (out, types) -> writeList(out, types, MAX_SHIP_TYPES, FriendlyByteBuf::writeEnum));
        buffer.writeVarInt(requirements.minWeapons());
        buffer.writeVarInt(requirements.minArmor());
    }

    private static Requirements readRequirements(FriendlyByteBuf buffer) {
        return new Requirements(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(),
                readList(buffer, MAX_TYPE_GROUPS, ExpeditionRouteDefinition::readShipTypes),
                buffer.readVarInt(), buffer.readVarInt());
    }

    private static Set<ShipType> readShipTypes(FriendlyByteBuf buffer) {
        return Set.copyOf(readList(buffer, MAX_SHIP_TYPES, ExpeditionRouteDefinition::readShipType));
    }

    private static ShipType readShipType(FriendlyByteBuf buffer) {
        int ord = buffer.readVarInt();
        ShipType[] values = ShipType.values();
        if (ord < 0 || ord >= values.length) {
            throw new IllegalArgumentException("Invalid ShipType ordinal: " + ord);
        }
        return values[ord];
    }

    private static void writeItemDrop(FriendlyByteBuf buffer, ItemDrop drop) {
        buffer.writeResourceLocation(drop.itemId());
        buffer.writeVarInt(drop.minCount());
        buffer.writeVarInt(drop.maxCount());
    }

    private static ItemDrop readItemDrop(FriendlyByteBuf buffer) {
        return new ItemDrop(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt());
    }

    private static void writeChanceDrop(FriendlyByteBuf buffer, ChanceDrop drop) {
        buffer.writeBoolean(drop.itemId() != null);
        if (drop.itemId() != null) buffer.writeResourceLocation(drop.itemId());
        buffer.writeVarInt(drop.minCount());
        buffer.writeVarInt(drop.maxCount());
        buffer.writeDouble(drop.chance());
        buffer.writeUtf(drop.poolKind());
    }

    private static ChanceDrop readChanceDrop(FriendlyByteBuf buffer) {
        ResourceLocation itemId = buffer.readBoolean() ? buffer.readResourceLocation() : null;
        return new ChanceDrop(itemId, buffer.readVarInt(), buffer.readVarInt(), buffer.readDouble(), buffer.readUtf());
    }

    private static ForeignRawOreSpec readForeignRawOre(FriendlyByteBuf buffer) {
        return new ForeignRawOreSpec(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                readList(buffer, MAX_FOREIGN_MATERIALS, FriendlyByteBuf::readUtf),
                readList(buffer, MAX_DROPS, ExpeditionRouteDefinition::readItemDrop),
                readList(buffer, MAX_DROPS, ExpeditionRouteDefinition::readItemDrop));
    }

    private static <T> void writeList(FriendlyByteBuf buffer, Collection<T> values, int limit,
                                      BiConsumer<FriendlyByteBuf, T> write) {
        checkCollectionSize(values.size(), limit);
        buffer.writeVarInt(values.size());
        for (T value : values) write.accept(buffer, value);
    }

    private static <T> List<T> readList(FriendlyByteBuf buffer, int limit, Function<FriendlyByteBuf, T> read) {
        int size = buffer.readVarInt();
        checkCollectionSize(size, limit);
        List<T> values = new ArrayList<>(size);
        for (int index = 0; index < size; index++) values.add(read.apply(buffer));
        return values;
    }

    private static void checkCollectionSize(int size, int limit) {
        if (size < 0 || size > limit) {
            throw new IllegalArgumentException("Invalid expedition collection size " + size + " (max " + limit + ")");
        }
    }
}
