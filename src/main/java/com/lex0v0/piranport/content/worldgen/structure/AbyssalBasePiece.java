package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.registry.ModEntityTypes;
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
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 0.3.3 / 0.3.4 深海基地多片拼装模板片：水下干室防护、turret_mount_0..3 逐区块原地刷炮台、ACTIVE_FORTRESS 战损与双编队驻军。
public final class AbyssalBasePiece extends AbstractAbyssalTemplatePiece {
    public static final ResourceKey<LootTable> VAULT_LOOT = lootTable("chests/abyssal_base_vault");
    public static final ResourceKey<LootTable> ARMORY_LOOT = lootTable("chests/abyssal_base_armory");

    public enum PieceRole { CORE_CITADEL, RUNWAY_B, HEAVY_HANGAR, SUB_PEN, HEAVY_BERTH, BAFFLE }

    private static final String TAG_OUTER_SQUAD_ID = "OuterSquadId";
    private static final String TAG_INNER_SQUAD_ID = "InnerSquadId";
    private static final int[] DEEP_RADII = {20, 22, 24, 26, 28, 30, 34, 38};

    private final PieceRole role;
    private final float weatheringStrength;
    private final Set<Direction> connectedSides;
    private final @Nullable BoundingBox dryInteriorBox;
    private @Nullable BoundingBox totalBox;
    private int garrisonSpawnedMask;
    private final UUID outerSquadId;
    private final UUID innerSquadId;

    public AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                            BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength) {
        this(manager, templateId, pos, rotation, role, weatheringStrength, Set.of());
    }

    public AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                            BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength,
                            Set<Direction> connectedSides) {
        this(manager, templateId, pos, rotation, role, weatheringStrength, connectedSides,
                computeDryInteriorWorldBox(role, pos, rotation));
    }

    private AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                             BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength,
                             Set<Direction> connectedSides, @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), manager, templateId, pos,
                standardSettings(rotation, AbyssalMarineWeatheringProcessor.of(weatheringStrength, dryInteriorBox)));
        this.role = role;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.45F);
        this.connectedSides = copyDirections(connectedSides);
        this.dryInteriorBox = dryInteriorBox;
        this.garrisonSpawnedMask = 0;
        this.outerSquadId = UUID.randomUUID();
        this.innerSquadId = UUID.randomUUID();
    }

    public AbyssalBasePiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), manager, tag,
                id -> standardSettings(readRotation(tag), AbyssalMarineWeatheringProcessor.of(
                        tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F,
                        readOptionalBox(tag, TAG_DRY_BOX))));
        this.role = parseEnum(tag, TAG_ROLE, PieceRole.class, PieceRole.CORE_CITADEL);
        this.weatheringStrength = tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F;
        this.connectedSides = readConnectedSides(tag);
        this.dryInteriorBox = readOptionalBox(tag, TAG_DRY_BOX);
        this.totalBox = readOptionalBox(tag, TAG_TOTAL_BOX);
        this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        this.outerSquadId = readOrCreateUuid(tag, TAG_OUTER_SQUAD_ID);
        this.innerSquadId = readOrCreateUuid(tag, TAG_INNER_SQUAD_ID);
    }

    public static @Nullable BoundingBox computeDryInteriorWorldBox(PieceRole role, BlockPos origin, Rotation rotation) {
        return role == PieceRole.CORE_CITADEL ? rotatedLocalBox(origin, rotation, 3, 1, 9, 14, 7, 24) : null;
    }

    public void setTotalBox(@Nullable BoundingBox totalBox) { this.totalBox = totalBox; }
    public Set<Direction> connectedSides() { return connectedSides; }
    public @Nullable BoundingBox dryInteriorBox() { return dryInteriorBox; }
    public PieceRole role() { return role; }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROLE, this.role.name());
        tag.putFloat(TAG_WEATHER, this.weatheringStrength);
        tag.putInt(TAG_CONN_MASK, MarineStructureHelper.encodeHorizontalSides(this.connectedSides));
        writeOptionalBox(tag, TAG_DRY_BOX, this.dryInteriorBox);
        writeOptionalBox(tag, TAG_TOTAL_BOX, this.totalBox);
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putUUID(TAG_OUTER_SQUAD_ID, this.outerSquadId);
        tag.putUUID(TAG_INNER_SQUAD_ID, this.innerSquadId);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if (name.startsWith("turret_mount_")) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            try {
                int idx = Integer.parseInt(name.substring("turret_mount_".length()));
                if (idx >= 0 && idx < plannedTurretCount(level.getDifficulty())) {
                    var turret = spawnTurretAt(level, pos, random);
                    if (turret != null && totalBox != null) {
                        AbyssalPatrolData.guard(level.getLevel(), totalBox.getCenter(), turret.getUUID());
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        BoundingBox exclusionBox = this.totalBox != null ? this.totalBox : structBox;
        long worldSeed = level.getSeed();

        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);
        MarineStructureHelper.extendSupportPillarsToSeabed(level, chunkBox, structBox, structBox.minY(),
                MarineStructureHelper.MAX_PILLAR_EXTEND, MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD1L),
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS);
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        if (role != PieceRole.CORE_CITADEL) {
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                    worldSeed, MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, connectedSides);
        }
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.ABYSSAL_BASE, connectedSides);
        MarineStructureHelper.bindStructureContainers(level, chunkBox, structBox, random, worldSeed,
                role == PieceRole.CORE_CITADEL ? VAULT_LOOT : ARMORY_LOOT, 6000, 2001, null);

        if (role == PieceRole.CORE_CITADEL) {
            this.garrisonSpawnedMask = spawnRemainingGarrison(
                    level, exclusionBox, seaLevel, random, chunkPos, this.garrisonSpawnedMask,
                    this.outerSquadId, this.innerSquadId, null);
        }
    }

    public static int plannedTurretCount(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> 0;
            case EASY -> 2;
            case NORMAL -> 3;
            case HARD -> 4;
        };
    }

    public static @Nullable AbyssalFortressTurretEntity spawnTurretAt(ServerLevelAccessor level, BlockPos mountPos, RandomSource random) {
        AbyssalFortressTurretEntity turret = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(level.getLevel());
        if (turret == null) return null;
        turret.moveTo(mountPos.getX() + 0.5, mountPos.getY(), mountPos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
        if (!level.noCollision(turret)) return null;
        var localDiff = level.getCurrentDifficultyAt(mountPos);
        turret.finalizeSpawn(level, localDiff, MobSpawnType.STRUCTURE, null);
        AbyssalShipSpawner.applyGarrisonModel(turret, AbyssalShipSpawner.GarrisonSite.BASE,
                level.getDifficulty(), localDiff, random, false);
        turret.setPersistenceRequired();
        return level.addFreshEntity(turret) ? turret : null;
    }

    public static List<EntityType<? extends Mob>> planFleetGarrison(Difficulty difficulty, RandomSource random) {
        if (difficulty == Difficulty.PEACEFUL) return List.of();
        List<EntityType<? extends Mob>> combined = new ArrayList<>();
        combined.addAll(AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.BASE_VANGUARD_ABREAST_ID, difficulty));
        combined.addAll(AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.BASE_CORE_DIAMOND_ID, difficulty));
        return combined;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, exclusionBox, seaLevel, random, writeCenterChunk, 0,
                UUID.randomUUID(), UUID.randomUUID(), spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                              RandomSource spotRng, @Nullable ChunkPos writeCenterChunk,
                                              int spawnedMask, UUID outerSquadId, UUID innerSquadId,
                                              @Nullable List<Mob> outSpawned) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return spawnedMask;
        AbyssalFleetTemplate outerTpl = AbyssalFleetCatalog.requireOrBuiltin(AbyssalFleetCatalog.BASE_VANGUARD_ABREAST_ID);
        AbyssalFleetTemplate innerTpl = AbyssalFleetCatalog.requireOrBuiltin(AbyssalFleetCatalog.BASE_CORE_DIAMOND_ID);
        List<AbyssalFleetMemberSpec> outerMembers = outerTpl.membersForDifficulty(level.getDifficulty().getId());
        List<AbyssalFleetMemberSpec> innerMembers = innerTpl.membersForDifficulty(level.getDifficulty().getId());
        int outerCount = Math.min(16, outerMembers.size());
        int innerCount = Math.min(15, innerMembers.size());
        int total = outerCount + innerCount;
        if (total == 0) return spawnedMask;
        int allMask = (outerCount == 0 ? 0 : ((1 << outerCount) - 1))
                | (innerCount == 0 ? 0 : (((1 << innerCount) - 1) << 16));
        if ((spawnedMask & allMask) == allMask) return spawnedMask;

        BlockPos anchor = new BlockPos(exclusionBox.getCenter().getX(), seaLevel, exclusionBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int outerFlagIdx = AbyssalShipSpawner.selectFlagshipIndex(outerMembers);
        int innerFlagIdx = AbyssalShipSpawner.selectFlagshipIndex(innerMembers);
        int updatedMask = spawnedMask;

        for (int idx = 0; idx < total; idx++) {
            boolean isOuter = idx < outerCount;
            int localIdx = isOuter ? idx : (idx - outerCount);
            int bit = isOuter ? (1 << localIdx) : (1 << (16 + localIdx));
            if ((updatedMask & bit) != 0) continue;
            AbyssalFleetTemplate tpl = isOuter ? outerTpl : innerTpl;
            AbyssalFleetMemberSpec member = isOuter ? outerMembers.get(localIdx) : innerMembers.get(localIdx);
            boolean isSub = member.hullClass() == AbyssalHullClass.SUBMARINE;
            double angle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.45;
            BlockPos spot = findDeepWaterSpot(level, exclusionBox, anchor, seaLevel, angle, isSub, spotRng, writeCenterChunk, occupied);
            if (spot == null) continue;
            Vec3 spawnPos = new Vec3(spot.getX() + 0.5, isSub ? (seaLevel - 3.5) : (seaLevel - 0.02), spot.getZ() + 0.5);
            AbstractAbyssalShipEntity ship = AbyssalShipSpawner.spawnTemplateMemberAt(
                    level, tpl, member, localIdx, localIdx == (isOuter ? outerFlagIdx : innerFlagIdx),
                    isOuter ? outerSquadId : innerSquadId, null, spawnPos, anchor, MobSpawnType.STRUCTURE, spotRng, true);
            if (ship != null) {
                if (outSpawned == null) AbyssalPatrolData.guard(level.getLevel(), anchor, ship.getUUID());
                updatedMask |= bit;
                occupied.add(spot);
                if (outSpawned != null) outSpawned.add(ship);
            }
        }
        return updatedMask;
    }

    private static @Nullable BlockPos findDeepWaterSpot(ServerLevelAccessor level, BoundingBox exclusionBox, BlockPos anchor,
                                                        int seaLevel, double baseAngle, boolean submerged,
                                                        RandomSource random, @Nullable ChunkPos writeCenterChunk,
                                                        List<BlockPos> occupied) {
        for (int r : DEEP_RADII) {
            for (int attempt = 0; attempt < 12; attempt++) {
                double ang = attempt < 4
                        ? baseAngle + (attempt == 0 ? 0.0 : (random.nextDouble() - 0.5) * 0.70)
                        : baseAngle + ((attempt - 3) * (Math.PI * 2.0 / 8.0)) + (random.nextDouble() - 0.5) * 0.25;
                int wx = anchor.getX() + (int) Math.round(Math.cos(ang) * r);
                int wz = anchor.getZ() + (int) Math.round(Math.sin(ang) * r);
                if (isValidGarrisonSpot(level, exclusionBox, wx, wz, seaLevel, submerged, writeCenterChunk, occupied)) {
                    return new BlockPos(wx, seaLevel, wz);
                }
            }
        }
        return null;
    }
}
