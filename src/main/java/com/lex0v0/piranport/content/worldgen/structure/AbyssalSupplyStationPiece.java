package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

// 0.3.1 / 0.3.4 深海补给站模板片：统一 9 步流水线、打捞风桩基、片级确定性战损、搁浅驳船考古绑定、群系适配与持久化驻军。
public final class AbyssalSupplyStationPiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> SUPPLY_STATION_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_supply_station"));

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_FUEL_DEPOT = "FuelDepot";
    private static final String TAG_GARRISON_SPAWNED = "GarrisonSpawned";
    private static final String TAG_GARRISON_MASK = "GarrisonMask";

    private final boolean fuelDepot;
    private int garrisonSpawnedMask;

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                     BlockPos pos, Rotation rotation, boolean fuelDepot) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation), pos);
        this.fuelDepot = fuelDepot;
        this.garrisonSpawnedMask = 0;
    }

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), tag, manager,
                id -> makeSettings(Rotation.valueOf(tag.getString(TAG_ROTATION))));
        this.fuelDepot = tag.getBoolean(TAG_FUEL_DEPOT);
        if (tag.contains(TAG_GARRISON_MASK)) {
            this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        } else {
            this.garrisonSpawnedMask = tag.getBoolean(TAG_GARRISON_SPAWNED) ? ~0 : 0;
        }
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.SUPPLY_STATION);
    }

    public boolean isFuelDepot() {
        return fuelDepot;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putBoolean(TAG_FUEL_DEPOT, this.fuelDepot);
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putBoolean(TAG_GARRISON_SPAWNED, this.garrisonSpawnedMask != 0);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("supply_chest".equals(name)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            RandomizableContainer.setBlockEntityLootTable(level, random, pos.below(), SUPPLY_STATION_LOOT);
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        // 1 & 2. 落模板与分族斑块风化
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        long worldSeed = level.getSeed();

        // 3. 打捞拼凑时代桩基
        MarineStructureHelper.extendSupportPillarsToSeabed(
                level, chunkBox, structBox, structBox.minY(), MarineStructureHelper.MAX_PILLAR_EXTEND,
                MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xB1L), MarineStructureHelper.PillarEra.SALVAGED_SUPPLY);
        // 4. 破冰
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        // 5. 片级确定性战损
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY, Set.of());
        // 6. 群系变体（温暖砂岩与可疑沙子 / 冰冻浮冰薄雪）
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.SUPPLY_STATION, Set.of());
        // 7. 漂浮残骸
        MarineStructureHelper.scatterFloatingDebris(level, chunkBox, structBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY.debrisClusterAttempts, Set.of());

        // 8. 宝箱、燃料桶注油与搁浅驳船考古方块绑定
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed,
                SUPPLY_STATION_LOOT, fuelDepot ? 6000 : 4000, 2001, AbyssalPortalRuinPiece.ARCHAEOLOGY_LOOT);

        // 9. 跨覆盖区块按槽位掩码刷出初始驻军（全船宽 + 2 格水深校验）
        RandomSource rosterRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD001L);
        this.garrisonSpawnedMask = spawnRemainingGarrison(
                level, structBox, seaLevel, rosterRng, random, chunkPos, this.garrisonSpawnedMask, null);
    }

    public static List<EntityType<? extends Mob>> planGarrison(Difficulty difficulty, RandomSource random) {
        if (difficulty == Difficulty.PEACEFUL) {
            return List.of();
        }
        List<EntityType<? extends Mob>> roster = new ArrayList<>();
        roster.add(ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get());
        if (difficulty == Difficulty.EASY) {
            int ddCount = 1 + random.nextInt(2);
            for (int i = 0; i < ddCount; i++) {
                roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            }
        } else if (difficulty == Difficulty.NORMAL) {
            int ddCount = 1 + random.nextInt(2);
            for (int i = 0; i < ddCount; i++) {
                roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            }
            if (random.nextFloat() < 0.15F) {
                roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            } else {
                roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            }
        } else {
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
        }
        return roster;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox structBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, structBox, seaLevel, random, random, writeCenterChunk, 0, spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox structBox, int seaLevel,
                                              RandomSource rosterRng, RandomSource spotRng,
                                              @Nullable ChunkPos writeCenterChunk, int spawnedMask,
                                              @Nullable List<Mob> outSpawned) {
        List<EntityType<? extends Mob>> roster = planGarrison(level.getDifficulty(), rosterRng);
        if (roster.isEmpty()) {
            return spawnedMask;
        }
        int allMask = roster.size() >= 31 ? ~0 : ((1 << roster.size()) - 1);
        if ((spawnedMask & allMask) == allMask) {
            return spawnedMask;
        }
        BlockPos anchor = new BlockPos(structBox.getCenter().getX(), seaLevel, structBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int total = roster.size();
        int updatedMask = spawnedMask;
        for (int idx = 0; idx < total; idx++) {
            int bit = 1 << idx;
            if ((updatedMask & bit) != 0) continue;
            EntityType<? extends Mob> type = roster.get(idx);
            double baseAngle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.6;
            BlockPos waterPos = findGarrisonWaterSpot(level, structBox, anchor, seaLevel, baseAngle, spotRng, writeCenterChunk, occupied);
            if (waterPos == null) {
                continue;
            }
            Mob mob = type.create(level.getLevel());
            if (mob == null) {
                continue;
            }
            mob.moveTo(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5, spotRng.nextFloat() * 360.0F, 0.0F);
            var localDiff = level.getCurrentDifficultyAt(waterPos);
            mob.finalizeSpawn(level, localDiff, MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof AbstractAbyssalShipEntity ship) {
                AbyssalShipSpawner.applyGarrisonModel(ship, AbyssalShipSpawner.GarrisonSite.SUPPLY_STATION,
                        level.getDifficulty(), localDiff, spotRng, false);
                ship.setHomeAnchor(anchor);
            }
            if (level.addFreshEntity(mob)) {
                updatedMask |= bit;
                occupied.add(waterPos);
                if (outSpawned != null) {
                    outSpawned.add(mob);
                }
            }
        }
        return updatedMask;
    }

    private static @Nullable BlockPos findGarrisonWaterSpot(ServerLevelAccessor level, BoundingBox structBox,
                                                          BlockPos anchor, int seaLevel, double baseAngle,
                                                          RandomSource random, @Nullable ChunkPos writeCenterChunk,
                                                          List<BlockPos> occupied) {
        double minRadius = Math.max(11.0, Math.hypot(structBox.getXSpan(), structBox.getZSpan()) * 0.5 + 2.5);
        double maxRadius = writeCenterChunk != null ? 24.0 : 26.0;
        if (maxRadius < minRadius + 1.0) {
            maxRadius = minRadius + 4.0;
        }

        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = baseAngle + (attempt * 0.40) + (random.nextDouble() - 0.5) * 0.3;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (writeCenterChunk != null) {
                if (Math.abs((x >> 4) - writeCenterChunk.x) > 1 || Math.abs((z >> 4) - writeCenterChunk.z) > 1) {
                    continue;
                }
            }
            if (x >= structBox.minX() - 2 && x <= structBox.maxX() + 2
                    && z >= structBox.minZ() - 2 && z <= structBox.maxZ() + 2) {
                continue;
            }
            boolean tooClose = false;
            for (BlockPos p : occupied) {
                int dx = p.getX() - x;
                int dz = p.getZ() - z;
                if (dx * dx + dz * dz < 9) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;
            if (!MarineStructureHelper.isGarrisonWaterClear(level, x, z, seaLevel, false)) {
                continue;
            }
            return new BlockPos(x, seaLevel, z);
        }
        return null;
    }
}
