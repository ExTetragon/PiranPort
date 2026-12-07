package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

// 0.3.1 / 0.3.4 深海补给站模板片：统一 9 步流水线、打捞风桩基、片级确定性战损、搁浅驳船考古绑定、群系适配与持久化驻军。
public final class AbyssalSupplyStationPiece extends AbstractAbyssalTemplatePiece {
    public static final ResourceKey<LootTable> SUPPLY_STATION_LOOT = lootTable("chests/abyssal_supply_station");
    private static final String TAG_FUEL_DEPOT = "FuelDepot";

    private final boolean fuelDepot;
    private int garrisonSpawnedMask;
    private final UUID squadId;

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                     BlockPos pos, Rotation rotation, boolean fuelDepot) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), manager, templateId, pos,
                standardSettings(rotation, AbyssalMarineWeatheringProcessor.SUPPLY_STATION));
        this.fuelDepot = fuelDepot;
        this.garrisonSpawnedMask = 0;
        this.squadId = UUID.randomUUID();
    }

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), manager, tag,
                id -> standardSettings(readRotation(tag), AbyssalMarineWeatheringProcessor.SUPPLY_STATION));
        this.fuelDepot = tag.getBoolean(TAG_FUEL_DEPOT);
        this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        this.squadId = readOrCreateUuid(tag, TAG_SQUAD_ID);
    }

    public boolean isFuelDepot() { return fuelDepot; }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putBoolean(TAG_FUEL_DEPOT, this.fuelDepot);
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putUUID(TAG_SQUAD_ID, this.squadId);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("supply_chest".equals(name)) bindMarkerChest(level, random, pos, SUPPLY_STATION_LOOT);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        long worldSeed = level.getSeed();

        MarineStructureHelper.extendOffshorePillarsToSeabed(
                level, chunkBox, structBox, insetDeckBox(structBox), structBox.minY(),
                MarineStructureHelper.MAX_PILLAR_EXTEND,
                MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xB1L),
                MarineStructureHelper.PillarEra.SALVAGED_SUPPLY, false);
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY, Set.of());
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.SUPPLY_STATION, Set.of());
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed,
                SUPPLY_STATION_LOOT, fuelDepot ? 6000 : 4000, 2001, AbyssalPortalRuinPiece.ARCHAEOLOGY_LOOT);
        this.garrisonSpawnedMask = spawnRemainingGarrison(
                level, structBox, seaLevel, random, chunkPos, this.garrisonSpawnedMask, this.squadId, null);
    }

    public static List<EntityType<? extends Mob>> planGarrison(Difficulty difficulty, RandomSource random) {
        return AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.SUPPLY_ESCORT_DIAMOND_ID, difficulty);
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox structBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, structBox, seaLevel, random, writeCenterChunk, 0, UUID.randomUUID(), spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox structBox, int seaLevel,
                                              RandomSource spotRng, @Nullable ChunkPos writeCenterChunk,
                                              int spawnedMask, UUID squadId, @Nullable List<Mob> outSpawned) {
        return spawnSingleSquadGarrison(level, AbyssalFleetCatalog.SUPPLY_ESCORT_DIAMOND_ID,
                structBox, seaLevel, spotRng, spawnedMask, squadId, outSpawned,
                (anchor, idx, total, occupied) -> {
                    double baseAngle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.6;
                    return findGarrisonWaterSpot(level, structBox, anchor, seaLevel, baseAngle, spotRng, writeCenterChunk, occupied);
                });
    }

    private static @Nullable BlockPos findGarrisonWaterSpot(ServerLevelAccessor level, BoundingBox structBox,
                                                            BlockPos anchor, int seaLevel, double baseAngle,
                                                            RandomSource random, @Nullable ChunkPos writeCenterChunk,
                                                            List<BlockPos> occupied) {
        double minRadius = Math.max(11.0, Math.hypot(structBox.getXSpan(), structBox.getZSpan()) * 0.5 + 2.5);
        double maxRadius = writeCenterChunk != null ? 24.0 : 26.0;
        if (maxRadius < minRadius + 1.0) maxRadius = minRadius + 4.0;
        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = baseAngle + (attempt * 0.40) + (random.nextDouble() - 0.5) * 0.3;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (isValidGarrisonSpot(level, structBox, x, z, seaLevel, false, writeCenterChunk, occupied)) {
                return new BlockPos(x, seaLevel, z);
            }
        }
        return null;
    }
}
