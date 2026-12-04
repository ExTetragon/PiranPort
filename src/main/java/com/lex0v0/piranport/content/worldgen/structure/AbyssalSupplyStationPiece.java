package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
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
    private static final String TAG_SQUAD_ID = "SquadId";

    private final boolean fuelDepot;
    private int garrisonSpawnedMask;
    private UUID squadId;

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                     BlockPos pos, Rotation rotation, boolean fuelDepot) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation), pos);
        this.fuelDepot = fuelDepot;
        this.garrisonSpawnedMask = 0;
        this.squadId = UUID.randomUUID();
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
        this.squadId = tag.hasUUID(TAG_SQUAD_ID) ? tag.getUUID(TAG_SQUAD_ID) : UUID.randomUUID();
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
        tag.putUUID(TAG_SQUAD_ID, this.squadId);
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

        // 3. 打捞拼凑时代高脚柱基（三套模板 y=0 平台均向内缩进 1 格）
        BoundingBox deckBox = structBox.getXSpan() > 4 && structBox.getZSpan() > 4
                ? new BoundingBox(structBox.minX() + 1, structBox.minY(), structBox.minZ() + 1,
                structBox.maxX() - 1, structBox.maxY(), structBox.maxZ() - 1)
                : structBox;
        MarineStructureHelper.extendOffshorePillarsToSeabed(
                level, chunkBox, structBox, deckBox, structBox.minY(), MarineStructureHelper.MAX_PILLAR_EXTEND,
                MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xB1L),
                MarineStructureHelper.PillarEra.SALVAGED_SUPPLY, false);
        // 4. 破冰
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        // 5. 片级确定性战损
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY, Set.of());
        // 6. 群系变体（温暖砂岩与可疑沙子 / 冰冻浮冰薄雪）
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.SUPPLY_STATION, Set.of());

        // 8. 宝箱、燃料桶注油与搁浅驳船考古方块绑定
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed,
                SUPPLY_STATION_LOOT, fuelDepot ? 6000 : 4000, 2001, AbyssalPortalRuinPiece.ARCHAEOLOGY_LOOT);

        // 9. 跨覆盖区块按槽位掩码刷出初始轮型护航编队（共享持久化 SquadId）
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
                                              RandomSource spotRng,
                                              @Nullable ChunkPos writeCenterChunk, int spawnedMask,
                                              UUID squadId,
                                              @Nullable List<Mob> outSpawned) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return spawnedMask;
        AbyssalFleetTemplate template = AbyssalFleetCatalog.requireOrBuiltin(AbyssalFleetCatalog.SUPPLY_ESCORT_DIAMOND_ID);
        List<AbyssalFleetMemberSpec> members = template.membersForDifficulty(level.getDifficulty().getId());
        if (members.isEmpty()) return spawnedMask;
        int allMask = members.size() >= 31 ? ~0 : ((1 << members.size()) - 1);
        if ((spawnedMask & allMask) == allMask) return spawnedMask;

        BlockPos anchor = new BlockPos(structBox.getCenter().getX(), seaLevel, structBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int total = members.size();
        int flagshipIdx = AbyssalShipSpawner.selectFlagshipIndex(members);
        int updatedMask = spawnedMask;
        for (int idx = 0; idx < total; idx++) {
            int bit = 1 << idx;
            if ((updatedMask & bit) != 0) continue;
            AbyssalFleetMemberSpec member = members.get(idx);
            double baseAngle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.6;
            BlockPos waterPos = findGarrisonWaterSpot(level, structBox, anchor, seaLevel, baseAngle, spotRng, writeCenterChunk, occupied);
            if (waterPos == null) continue;
            Vec3 spawnPos = new Vec3(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5);
            AbstractAbyssalShipEntity ship = AbyssalShipSpawner.spawnTemplateMemberAt(
                    level, template, member, idx, idx == flagshipIdx, squadId, null,
                    spawnPos, anchor, MobSpawnType.STRUCTURE, spotRng, true);
            if (ship != null) {
                updatedMask |= bit;
                occupied.add(waterPos);
                if (outSpawned != null) {
                    outSpawned.add(ship);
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
