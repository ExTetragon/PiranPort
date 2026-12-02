package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalGunshipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSupplyShipEntity;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

// 0.3.1 深海补给站模板片：负责水线风化、支撑柱延伸、冰洋破冰、战利品箱绑定、单格燃料桶注油与按难度分级持久化初始驻军刷出。
public final class AbyssalSupplyStationPiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> SUPPLY_STATION_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_supply_station"));

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_FUEL_DEPOT = "FuelDepot";
    private static final String TAG_GARRISON_SPAWNED = "GarrisonSpawned";

    private final boolean fuelDepot;
    private boolean garrisonSpawned;

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                     BlockPos pos, Rotation rotation, boolean fuelDepot) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation), pos);
        this.fuelDepot = fuelDepot;
        this.garrisonSpawned = false;
    }

    public AbyssalSupplyStationPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_SUPPLY_STATION.get(), tag, manager,
                id -> makeSettings(Rotation.valueOf(tag.getString(TAG_ROTATION))));
        this.fuelDepot = tag.getBoolean(TAG_FUEL_DEPOT);
        this.garrisonSpawned = tag.getBoolean(TAG_GARRISON_SPAWNED);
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
        tag.putBoolean(TAG_GARRISON_SPAWNED, this.garrisonSpawned);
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
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;

        MarineStructureHelper.extendSupportPillarsToSeabed(
                level, chunkBox, structBox, structBox.minY(), MarineStructureHelper.MAX_PILLAR_EXTEND, random);
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, random,
                MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY);
        MarineStructureHelper.scatterFloatingDebris(level, chunkBox, structBox, seaLevel, random,
                MarineStructureHelper.DecayProfile.WAR_TORN_SUPPLY.debrisClusterAttempts);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int y = Math.max(structBox.minY(), chunkBox.minY()); y <= Math.min(structBox.maxY(), chunkBox.maxY()); y++) {
                for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(Blocks.CHEST)) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, cursor, SUPPLY_STATION_LOOT);
                    } else if (level.getBlockEntity(cursor) instanceof FuelBarrelBlockEntity barrel) {
                        int minMb = fuelDepot ? 6000 : 4000;
                        int span = 2001;
                        int amount = minMb + random.nextInt(span);
                        barrel.seedWorldgenFuel(new FluidStack(ModFluids.FUEL_OIL.get(), amount));
                    }
                }
            }
        }

        // 仅在包含结构中心水平坐标的区块执行一次初始驻军刷新，防止跨区块重复刷怪。
        int centerX = structBox.getCenter().getX();
        int centerZ = structBox.getCenter().getZ();
        if (!garrisonSpawned
                && centerX >= chunkBox.minX() && centerX <= chunkBox.maxX()
                && centerZ >= chunkBox.minZ() && centerZ <= chunkBox.maxZ()) {
            garrisonSpawned = true;
            spawnGarrison(level, structBox, seaLevel, random, chunkPos);
        }
    }

    // 按当前世界难度计算初始驻军编队，便于世界生成与自动化验收共源调用。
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
            // HARD
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
        }
        return roster;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox structBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<EntityType<? extends Mob>> roster = planGarrison(level.getDifficulty(), random);
        if (roster.isEmpty()) {
            return List.of();
        }
        BlockPos anchor = new BlockPos(structBox.getCenter().getX(), seaLevel, structBox.getCenter().getZ());
        List<Mob> spawned = new ArrayList<>();
        int total = roster.size();
        for (int idx = 0; idx < total; idx++) {
            EntityType<? extends Mob> type = roster.get(idx);
            double baseAngle = (Math.PI * 2.0 * idx) / total + random.nextDouble() * 0.6;
            BlockPos waterPos = findGarrisonWaterSpot(level, structBox, anchor, seaLevel, baseAngle, random, writeCenterChunk);
            if (waterPos == null) {
                continue;
            }
            Mob mob = type.create(level.getLevel());
            if (mob == null) {
                continue;
            }
            mob.moveTo(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos), MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof AbyssalSupplyShipEntity supply) {
                supply.setHomeAnchor(anchor);
            } else if (mob instanceof AbstractAbyssalGunshipEntity gunship) {
                gunship.setHomeAnchor(anchor);
            } else if (mob instanceof com.lex0v0.piranport.content.entity.abyssal.AbyssalCruiserEntity cruiser) {
                cruiser.setHomeAnchor(anchor);
            }
            if (level.addFreshEntity(mob)) {
                spawned.add(mob);
            }
        }
        return spawned;
    }

    private static @Nullable BlockPos findGarrisonWaterSpot(ServerLevelAccessor level, BoundingBox structBox,
                                                          BlockPos anchor, int seaLevel, double baseAngle,
                                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        double minRadius = Math.max(10.0, Math.hypot(structBox.getXSpan(), structBox.getZSpan()) * 0.5 + 2.5);
        double maxRadius = writeCenterChunk != null ? 18.0 : 24.0;
        if (maxRadius < minRadius + 1.0) {
            maxRadius = minRadius + 3.0;
        }
        BlockPos.MutableBlockPos waterCheck = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos airCheck1 = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos airCheck2 = new BlockPos.MutableBlockPos();

        for (int attempt = 0; attempt < 20; attempt++) {
            double angle = baseAngle + (attempt * 0.45) + (random.nextDouble() - 0.5) * 0.3;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (writeCenterChunk != null) {
                if (Math.abs((x >> 4) - writeCenterChunk.x) > 1 || Math.abs((z >> 4) - writeCenterChunk.z) > 1) {
                    continue;
                }
            }
            if (x >= structBox.minX() - 1 && x <= structBox.maxX() + 1
                    && z >= structBox.minZ() - 1 && z <= structBox.maxZ() + 1) {
                continue;
            }
            waterCheck.set(x, seaLevel - 1, z);
            airCheck1.set(x, seaLevel, z);
            airCheck2.set(x, seaLevel + 1, z);
            if (!level.getFluidState(waterCheck).is(FluidTags.WATER)) {
                continue;
            }
            if (!level.getBlockState(airCheck1).isAir() || !level.getBlockState(airCheck2).isAir()) {
                continue;
            }
            return waterCheck.above().immutable();
        }
        return null;
    }
}
