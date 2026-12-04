package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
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

// 0.3.2 / 0.3.4 前哨站多片拼装模板片（海上版与沿海版共用）：
// 严格遵循 9 步后处理流水线：动态净空 -> 落模板+斑块风化 -> 混凝土时代桩基/陆侧护坡 -> 破冰 -> 连接边保护确定性战损 -> 群系适配 -> 避让泊位浮木 -> 箱桶绑定 -> totalBox 排斥驻军。
public final class AbyssalOutpostPiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> COMMAND_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_outpost_command"));
    public static final ResourceKey<LootTable> SUPPLY_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_outpost_supply"));

    public enum PieceRole {
        CORE_RUNWAY,
        COMMAND_TOWER,
        HANGAR,
        BERTH,
        LAND_GATE
    }

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_ROLE = "Role";
    private static final String TAG_COASTAL = "Coastal";
    private static final String TAG_SEAWARD = "Seaward";
    private static final String TAG_WEATHER = "Weather";
    private static final String TAG_GARRISON = "GarrisonSpawned";
    private static final String TAG_GARRISON_MASK = "GarrisonMask";
    private static final String TAG_CONN_MASK = "ConnMask";
    private static final String TAG_TOTAL_BOX = "TotalBox";

    private final PieceRole role;
    private final boolean coastal;
    private final Direction seawardDirection;
    private final float weatheringStrength;
    private final Set<Direction> connectedSides;
    private @Nullable BoundingBox totalBox;
    private int garrisonSpawnedMask;

    public AbyssalOutpostPiece(StructureTemplateManager manager, ResourceLocation templateId,
                               BlockPos pos, Rotation rotation, PieceRole role,
                               boolean coastal, Direction seawardDirection, float weatheringStrength) {
        this(manager, templateId, pos, rotation, role, coastal, seawardDirection, weatheringStrength, Set.of());
    }

    public AbyssalOutpostPiece(StructureTemplateManager manager, ResourceLocation templateId,
                               BlockPos pos, Rotation rotation, PieceRole role,
                               boolean coastal, Direction seawardDirection, float weatheringStrength,
                               Set<Direction> connectedSides) {
        super(ModStructurePieceTypes.ABYSSAL_OUTPOST.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, weatheringStrength), pos);
        this.role = role;
        this.coastal = coastal;
        this.seawardDirection = seawardDirection.getAxis().isHorizontal() ? seawardDirection : Direction.SOUTH;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.70F);
        this.connectedSides = Collections.unmodifiableSet(
                connectedSides.isEmpty() ? Set.of() : java.util.EnumSet.copyOf(connectedSides));
        this.garrisonSpawnedMask = 0;
    }

    public AbyssalOutpostPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_OUTPOST.get(), tag, manager,
                id -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.45F));
        this.role = tag.contains(TAG_ROLE) ? PieceRole.valueOf(tag.getString(TAG_ROLE)) : PieceRole.CORE_RUNWAY;
        this.coastal = tag.getBoolean(TAG_COASTAL);
        Direction parsed = tag.contains(TAG_SEAWARD) ? Direction.byName(tag.getString(TAG_SEAWARD)) : Direction.SOUTH;
        this.seawardDirection = (parsed != null && parsed.getAxis().isHorizontal()) ? parsed : Direction.SOUTH;
        this.weatheringStrength = tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.45F;
        this.connectedSides = Collections.unmodifiableSet(
                MarineStructureHelper.decodeHorizontalSides(tag.getInt(TAG_CONN_MASK)));
        this.totalBox = tag.contains(TAG_TOTAL_BOX)
                ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_TOTAL_BOX))
                : null;
        if (tag.contains(TAG_GARRISON_MASK)) {
            this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        } else {
            this.garrisonSpawnedMask = tag.getBoolean(TAG_GARRISON) ? ~0 : 0;
        }
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, float weatheringStrength) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.of(weatheringStrength));
    }

    public void setTotalBox(@Nullable BoundingBox totalBox) {
        this.totalBox = totalBox;
    }

    public Set<Direction> connectedSides() {
        return connectedSides;
    }

    public PieceRole role() {
        return role;
    }

    public boolean isCoastal() {
        return coastal;
    }

    public Direction seawardDirection() {
        return seawardDirection;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putString(TAG_ROLE, this.role.name());
        tag.putBoolean(TAG_COASTAL, this.coastal);
        tag.putString(TAG_SEAWARD, this.seawardDirection.getSerializedName());
        tag.putFloat(TAG_WEATHER, this.weatheringStrength);
        tag.putInt(TAG_CONN_MASK, MarineStructureHelper.encodeHorizontalSides(this.connectedSides));
        if (this.totalBox != null) {
            tag.putIntArray(TAG_TOTAL_BOX, MarineStructureHelper.encodeBox(this.totalBox));
        }
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putBoolean(TAG_GARRISON, this.garrisonSpawnedMask != 0);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // 宝箱绑定在 postProcess 统一按 PieceRole 分配。
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        BoundingBox exclusionBox = this.totalBox != null ? this.totalBox : structBox;
        long worldSeed = level.getSeed();

        // 1. 沿海落模板前动态净空清理（覆盖 18–24 格新塔台及石岸自然岩石）
        if (coastal) {
            MarineStructureHelper.clearCoastalHeadroom(level, chunkBox, structBox, seaLevel + 1, 10);
        }

        // 2. 落模板与斑块风化
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        // 3. 时代匹配桩基 / 沿海陆侧局部护坡（替代会向海上跑道垫岛的原版 beard_thin）
        RandomSource pillarRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xC1L);
        if (coastal && role == PieceRole.LAND_GATE) {
            MarineStructureHelper.extendLandEmbankment(level, chunkBox, structBox, structBox.minY(),
                    MarineStructureHelper.MAX_LAND_FOUNDATION_EXTEND, pillarRng, seawardDirection);
        } else {
            MarineStructureHelper.extendSupportPillarsToSeabed(level, chunkBox, structBox, structBox.minY(),
                    MarineStructureHelper.MAX_PILLAR_EXTEND, pillarRng, MarineStructureHelper.PillarEra.MILITARY_CONCRETE);
        }

        // 4. 航道与登岸口破冰
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);

        // 5. 片级确定性克制战损（严格跳过内部拼缝 connectedSides 与桅杆/边灯/标线）
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                worldSeed, MarineStructureHelper.DecayProfile.ACTIVE_OUTPOST, connectedSides);

        // 6. 群系变体（温暖海域保混凝土仅桩基附珊瑚 / 冰冻海域非连接桩基补浮冰与非跑道薄雪）
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.OUTPOST, connectedSides);

        // 7. 避让邻片与泊位航道的外围漂浮残骸
        if (role == PieceRole.CORE_RUNWAY || role == PieceRole.BERTH) {
            MarineStructureHelper.scatterFloatingDebris(level, chunkBox, structBox, exclusionBox, seaLevel,
                    worldSeed, 3, connectedSides);
        }

        // 8. 战利品箱与燃料桶注油绑定
        ResourceKey<LootTable> chestLoot = (role == PieceRole.COMMAND_TOWER) ? COMMAND_LOOT : SUPPLY_LOOT;
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed, chestLoot, 6000, 2001, null);

        // 9. 核心跑道片跨覆盖区块按槽位掩码以 totalBox 为排斥区刷出持久化守军
        if (role == PieceRole.CORE_RUNWAY) {
            RandomSource rosterRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xE001L);
            this.garrisonSpawnedMask = spawnRemainingGarrison(
                    level, exclusionBox, seaLevel, coastal ? seawardDirection : null,
                    rosterRng, random, chunkPos, this.garrisonSpawnedMask, null);
        }
    }

    public static List<EntityType<? extends Mob>> planGarrison(Difficulty difficulty, RandomSource random) {
        if (difficulty == Difficulty.PEACEFUL) {
            return List.of();
        }
        List<EntityType<? extends Mob>> roster = new ArrayList<>();
        if (difficulty == Difficulty.EASY) {
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(random.nextBoolean() ? ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get() : ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
        } else if (difficulty == Difficulty.NORMAL) {
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get());
        } else {
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get());
            roster.add(random.nextBoolean() ? ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get() : ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
        }
        return roster;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                          @Nullable Direction coastalSeaward, RandomSource random,
                                          @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, exclusionBox, seaLevel, coastalSeaward, random, random, writeCenterChunk, 0, spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                              @Nullable Direction coastalSeaward, RandomSource rosterRng,
                                              RandomSource spotRng, @Nullable ChunkPos writeCenterChunk,
                                              int spawnedMask, @Nullable List<Mob> outSpawned) {
        List<EntityType<? extends Mob>> roster = planGarrison(level.getDifficulty(), rosterRng);
        if (roster.isEmpty()) {
            return spawnedMask;
        }
        int allMask = roster.size() >= 31 ? ~0 : ((1 << roster.size()) - 1);
        if ((spawnedMask & allMask) == allMask) {
            return spawnedMask;
        }
        BlockPos anchor = new BlockPos(exclusionBox.getCenter().getX(), seaLevel, exclusionBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int total = roster.size();
        int updatedMask = spawnedMask;
        double centerAngle = coastalSeaward != null
                ? Math.atan2(coastalSeaward.getStepZ(), coastalSeaward.getStepX())
                : 0.0;

        for (int idx = 0; idx < total; idx++) {
            int bit = 1 << idx;
            if ((updatedMask & bit) != 0) continue;
            EntityType<? extends Mob> type = roster.get(idx);
            double baseAngle;
            if (coastalSeaward != null) {
                double frac = total <= 1 ? 0.0 : ((double) idx / (total - 1)) * 2.0 - 1.0;
                baseAngle = centerAngle + frac * Math.toRadians(70.0) + (spotRng.nextDouble() - 0.5) * 0.25;
            } else {
                baseAngle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.5;
            }
            BlockPos waterPos = findWaterSpot(level, exclusionBox, anchor, seaLevel, baseAngle, coastalSeaward, spotRng, writeCenterChunk, occupied);
            if (waterPos == null) continue;
            Mob mob = type.create(level.getLevel());
            if (mob == null) continue;
            mob.moveTo(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5, spotRng.nextFloat() * 360.0F, 0.0F);
            var localDiff = level.getCurrentDifficultyAt(waterPos);
            mob.finalizeSpawn(level, localDiff, MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof AbstractAbyssalShipEntity ship) {
                boolean flagshipCandidate = idx == total - 1;
                AbyssalShipSpawner.applyGarrisonModel(ship, AbyssalShipSpawner.GarrisonSite.OUTPOST,
                        level.getDifficulty(), localDiff, spotRng, flagshipCandidate);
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

    private static @Nullable BlockPos findWaterSpot(ServerLevelAccessor level, BoundingBox exclusionBox,
                                                    BlockPos anchor, int seaLevel, double baseAngle,
                                                    @Nullable Direction coastalSeaward, RandomSource random,
                                                    @Nullable ChunkPos writeCenterChunk, List<BlockPos> occupied) {
        double minRadius = 12.0;
        double maxRadius = writeCenterChunk != null ? 30.0 : 32.0;
        double centerAngle = coastalSeaward != null
                ? Math.atan2(coastalSeaward.getStepZ(), coastalSeaward.getStepX())
                : 0.0;

        for (int attempt = 0; attempt < 36; attempt++) {
            double angle = coastalSeaward != null
                    ? centerAngle + (random.nextDouble() * 2.0 - 1.0) * Math.toRadians(80.0)
                    : baseAngle + attempt * 0.35 + (random.nextDouble() - 0.5) * 0.25;
            if (attempt == 0) angle = baseAngle;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (writeCenterChunk != null) {
                if (Math.abs((x >> 4) - writeCenterChunk.x) > 1 || Math.abs((z >> 4) - writeCenterChunk.z) > 1) {
                    continue;
                }
            }
            if (x >= exclusionBox.minX() - 2 && x <= exclusionBox.maxX() + 2
                    && z >= exclusionBox.minZ() - 2 && z <= exclusionBox.maxZ() + 2) {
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
            if (!MarineStructureHelper.isGarrisonWaterClear(level, x, z, seaLevel, false)) continue;
            return new BlockPos(x, seaLevel, z);
        }
        return null;
    }
}
