package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

// 0.3.2 / 0.3.4 前哨站多片拼装模板片（海上版与沿海版共用）：9 步后处理流水线与 totalBox 排斥驻军。
public final class AbyssalOutpostPiece extends AbstractAbyssalTemplatePiece {
    public static final ResourceKey<LootTable> COMMAND_LOOT = lootTable("chests/abyssal_outpost_command");
    public static final ResourceKey<LootTable> SUPPLY_LOOT = lootTable("chests/abyssal_outpost_supply");

    public enum PieceRole { CORE_RUNWAY, COMMAND_TOWER, HANGAR, BERTH, LAND_GATE }

    private static final String TAG_COASTAL = "Coastal";
    private static final String TAG_SEAWARD = "Seaward";

    private final PieceRole role;
    private final boolean coastal;
    private final Direction seawardDirection;
    private final float weatheringStrength;
    private final Set<Direction> connectedSides;
    private @Nullable BoundingBox totalBox;
    private int garrisonSpawnedMask;
    private final UUID squadId;

    public AbyssalOutpostPiece(StructureTemplateManager manager, ResourceLocation templateId,
                               BlockPos pos, Rotation rotation, PieceRole role,
                               boolean coastal, Direction seawardDirection, float weatheringStrength) {
        this(manager, templateId, pos, rotation, role, coastal, seawardDirection, weatheringStrength, Set.of());
    }

    public AbyssalOutpostPiece(StructureTemplateManager manager, ResourceLocation templateId,
                               BlockPos pos, Rotation rotation, PieceRole role,
                               boolean coastal, Direction seawardDirection, float weatheringStrength,
                               Set<Direction> connectedSides) {
        super(ModStructurePieceTypes.ABYSSAL_OUTPOST.get(), manager, templateId, pos,
                standardSettings(rotation, AbyssalMarineWeatheringProcessor.of(weatheringStrength)));
        this.role = role;
        this.coastal = coastal;
        this.seawardDirection = seawardDirection.getAxis().isHorizontal() ? seawardDirection : Direction.SOUTH;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.70F);
        this.connectedSides = copyDirections(connectedSides);
        this.garrisonSpawnedMask = 0;
        this.squadId = UUID.randomUUID();
    }

    public AbyssalOutpostPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_OUTPOST.get(), manager, tag,
                id -> standardSettings(readRotation(tag),
                        AbyssalMarineWeatheringProcessor.of(tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.45F)));
        this.role = parseEnum(tag, TAG_ROLE, PieceRole.class, PieceRole.CORE_RUNWAY);
        this.coastal = tag.getBoolean(TAG_COASTAL);
        Direction parsed = tag.contains(TAG_SEAWARD) ? Direction.byName(tag.getString(TAG_SEAWARD)) : Direction.SOUTH;
        this.seawardDirection = (parsed != null && parsed.getAxis().isHorizontal()) ? parsed : Direction.SOUTH;
        this.weatheringStrength = tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.45F;
        this.connectedSides = readConnectedSides(tag);
        this.totalBox = readOptionalBox(tag, TAG_TOTAL_BOX);
        this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        this.squadId = readOrCreateUuid(tag, TAG_SQUAD_ID);
    }

    public void setTotalBox(@Nullable BoundingBox totalBox) { this.totalBox = totalBox; }
    public Set<Direction> connectedSides() { return connectedSides; }
    public PieceRole role() { return role; }
    public boolean isCoastal() { return coastal; }
    public Direction seawardDirection() { return seawardDirection; }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROLE, this.role.name());
        tag.putBoolean(TAG_COASTAL, this.coastal);
        tag.putString(TAG_SEAWARD, this.seawardDirection.getSerializedName());
        tag.putFloat(TAG_WEATHER, this.weatheringStrength);
        tag.putInt(TAG_CONN_MASK, MarineStructureHelper.encodeHorizontalSides(this.connectedSides));
        writeOptionalBox(tag, TAG_TOTAL_BOX, this.totalBox);
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putUUID(TAG_SQUAD_ID, this.squadId);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        BoundingBox exclusionBox = this.totalBox != null ? this.totalBox : structBox;
        long worldSeed = level.getSeed();

        if (coastal) {
            MarineStructureHelper.clearCoastalHeadroom(level, chunkBox, structBox, seaLevel + 1, 10);
        }
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        RandomSource pillarRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xC1L);
        if (coastal && role == PieceRole.LAND_GATE) {
            MarineStructureHelper.extendLandEmbankment(level, chunkBox, structBox, structBox.minY(),
                    MarineStructureHelper.MAX_LAND_FOUNDATION_EXTEND, pillarRng, seawardDirection);
        } else {
            BoundingBox deckBox = role == PieceRole.COMMAND_TOWER ? insetDeckBox(structBox) : structBox;
            MarineStructureHelper.extendOffshorePillarsToSeabed(level, chunkBox, structBox, deckBox, structBox.minY(),
                    MarineStructureHelper.MAX_PILLAR_EXTEND, pillarRng,
                    MarineStructureHelper.PillarEra.MILITARY_CONCRETE, false);
        }

        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.ACTIVE_OUTPOST, connectedSides);
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.OUTPOST, connectedSides);
        MarineStructureHelper.bindStructureContainers(level, chunkBox, structBox, random, worldSeed,
                role == PieceRole.COMMAND_TOWER ? COMMAND_LOOT : SUPPLY_LOOT, 6000, 2001, null);

        if (role == PieceRole.CORE_RUNWAY) {
            this.garrisonSpawnedMask = spawnRemainingGarrison(
                    level, exclusionBox, seaLevel, coastal ? seawardDirection : null,
                    random, chunkPos, this.garrisonSpawnedMask, this.squadId, null);
        }
    }

    public static List<EntityType<? extends Mob>> planGarrison(Difficulty difficulty, RandomSource random) {
        return AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.OUTPOST_PATROL_DOUBLE_ID, difficulty);
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                          @Nullable Direction coastalSeaward, RandomSource random,
                                          @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, exclusionBox, seaLevel, coastalSeaward, random, writeCenterChunk, 0, UUID.randomUUID(), spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                              @Nullable Direction coastalSeaward, RandomSource spotRng,
                                              @Nullable ChunkPos writeCenterChunk, int spawnedMask,
                                              UUID squadId, @Nullable List<Mob> outSpawned) {
        double centerAngle = coastalSeaward != null
                ? Math.atan2(coastalSeaward.getStepZ(), coastalSeaward.getStepX()) : 0.0;
        return spawnSingleSquadGarrison(level, AbyssalFleetCatalog.OUTPOST_PATROL_DOUBLE_ID,
                exclusionBox, seaLevel, spotRng, spawnedMask, squadId, outSpawned,
                (anchor, idx, total, occupied) -> {
                    double baseAngle = coastalSeaward != null
                            ? centerAngle + (total <= 1 ? 0.0 : ((double) idx / (total - 1)) * 2.0 - 1.0)
                                    * Math.toRadians(70.0) + (spotRng.nextDouble() - 0.5) * 0.25
                            : (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.5;
                    return findWaterSpot(level, exclusionBox, anchor, seaLevel, baseAngle,
                            coastalSeaward != null, centerAngle, spotRng, writeCenterChunk, occupied);
                });
    }

    private static @Nullable BlockPos findWaterSpot(ServerLevelAccessor level, BoundingBox exclusionBox,
                                                    BlockPos anchor, int seaLevel, double baseAngle,
                                                    boolean isCoastal, double centerAngle, RandomSource random,
                                                    @Nullable ChunkPos writeCenterChunk, List<BlockPos> occupied) {
        double minRadius = 12.0;
        double maxRadius = writeCenterChunk != null ? 30.0 : 32.0;
        for (int attempt = 0; attempt < 36; attempt++) {
            double angle = attempt == 0 ? baseAngle
                    : isCoastal ? centerAngle + (random.nextDouble() * 2.0 - 1.0) * Math.toRadians(80.0)
                    : baseAngle + attempt * 0.35 + (random.nextDouble() - 0.5) * 0.25;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (isValidGarrisonSpot(level, exclusionBox, x, z, seaLevel, false, writeCenterChunk, occupied)) {
                return new BlockPos(x, seaLevel, z);
            }
        }
        return null;
    }
}
