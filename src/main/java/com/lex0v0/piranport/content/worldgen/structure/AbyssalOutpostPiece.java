package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalGunshipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalCruiserEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCarrierEntity;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

// 0.3.2 前哨站多片拼装模板片（海上版与沿海版共用）：
// 按角色分配塔台核心箱/普通机库箱、单座随机新旧斑块风化、沿海护岸托底与净空清理，以及向海扇区五舰种持久化驻军。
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

    private final PieceRole role;
    private final boolean coastal;
    private final Direction seawardDirection;
    private final float weatheringStrength;
    private boolean garrisonSpawned;

    public AbyssalOutpostPiece(StructureTemplateManager manager, ResourceLocation templateId,
                               BlockPos pos, Rotation rotation, PieceRole role,
                               boolean coastal, Direction seawardDirection, float weatheringStrength) {
        super(ModStructurePieceTypes.ABYSSAL_OUTPOST.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, weatheringStrength), pos);
        this.role = role;
        this.coastal = coastal;
        this.seawardDirection = seawardDirection.getAxis().isHorizontal() ? seawardDirection : Direction.SOUTH;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.70F);
        this.garrisonSpawned = false;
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
        this.garrisonSpawned = tag.getBoolean(TAG_GARRISON);
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, float weatheringStrength) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.of(weatheringStrength));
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
        tag.putBoolean(TAG_GARRISON, this.garrisonSpawned);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // 宝箱绑定在 postProcess 统一按 PieceRole 分配，避免数据标记遗留。
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;

        // 沿海版在落块前先清理侵占跑道/机库/塔台空间的自然沙土与树叶，再铺设建筑块，防止沙子灌进内部。
        if (coastal) {
            MarineStructureHelper.clearCoastalHeadroom(level, chunkBox, structBox, seaLevel + 1, 10);
        }

        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        if (coastal && role == PieceRole.LAND_GATE) {
            MarineStructureHelper.extendLandFoundation(level, chunkBox, structBox, structBox.minY(),
                    MarineStructureHelper.MAX_LAND_FOUNDATION_EXTEND, random);
        } else {
            MarineStructureHelper.extendSupportPillarsToSeabed(level, chunkBox, structBox, structBox.minY(),
                    MarineStructureHelper.MAX_PILLAR_EXTEND, random);
        }
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);

        // 仅在机库、泊位、塔台与跑道边缘施加现役前哨站级克制战损（绝不挖塌跑道主干）。
        MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, random,
                MarineStructureHelper.DecayProfile.ACTIVE_OUTPOST);
        if (role == PieceRole.CORE_RUNWAY || role == PieceRole.BERTH) {
            MarineStructureHelper.scatterFloatingDebris(level, chunkBox, structBox, seaLevel, random, 3);
        }

        ResourceKey<LootTable> chestLoot = (role == PieceRole.COMMAND_TOWER) ? COMMAND_LOOT : SUPPLY_LOOT;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int y = Math.max(structBox.minY(), chunkBox.minY()); y <= Math.min(structBox.maxY(), chunkBox.maxY()); y++) {
                for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(Blocks.CHEST)) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, cursor, chestLoot);
                    } else if (level.getBlockEntity(cursor) instanceof FuelBarrelBlockEntity barrel) {
                        int amount = 6000 + random.nextInt(2001);
                        barrel.seedWorldgenFuel(new FluidStack(ModFluids.FUEL_OIL.get(), amount));
                    }
                }
            }
        }

        // 仅核心跑道片在包含其水平中心的区块执行一次初始驻军刷新。
        if (role == PieceRole.CORE_RUNWAY && !garrisonSpawned) {
            int centerX = structBox.getCenter().getX();
            int centerZ = structBox.getCenter().getZ();
            if (centerX >= chunkBox.minX() && centerX <= chunkBox.maxX()
                    && centerZ >= chunkBox.minZ() && centerZ <= chunkBox.maxZ()) {
                garrisonSpawned = true;
                spawnGarrison(level, structBox, seaLevel, coastal ? seawardDirection : null, random, chunkPos);
            }
        }
    }

    // 0.3.2 前哨站按难度分级五舰种编队规划（驱逐 / 轻巡 / 重巡 / 战巡 / 轻母）。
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
            // HARD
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

    // 刷出持久化前哨站守军：沿海版限定在向海方向 ±75° 开阔深水扇区刷出，杜绝沙滩搁浅。
    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox coreBox, int seaLevel,
                                          @Nullable Direction coastalSeaward, RandomSource random,
                                          @Nullable ChunkPos writeCenterChunk) {
        List<EntityType<? extends Mob>> roster = planGarrison(level.getDifficulty(), random);
        if (roster.isEmpty()) {
            return List.of();
        }
        BlockPos anchor = new BlockPos(coreBox.getCenter().getX(), seaLevel, coreBox.getCenter().getZ());
        List<Mob> spawned = new ArrayList<>();
        int total = roster.size();
        double centerAngle = coastalSeaward != null
                ? Math.atan2(coastalSeaward.getStepZ(), coastalSeaward.getStepX())
                : 0.0;

        for (int idx = 0; idx < total; idx++) {
            EntityType<? extends Mob> type = roster.get(idx);
            double baseAngle;
            if (coastalSeaward != null) {
                double frac = total <= 1 ? 0.0 : ((double) idx / (total - 1)) * 2.0 - 1.0;
                baseAngle = centerAngle + frac * Math.toRadians(70.0) + (random.nextDouble() - 0.5) * 0.25;
            } else {
                baseAngle = (Math.PI * 2.0 * idx) / total + random.nextDouble() * 0.5;
            }
            BlockPos waterPos = findWaterSpot(level, coreBox, anchor, seaLevel, baseAngle, coastalSeaward, random, writeCenterChunk);
            if (waterPos == null) continue;
            Mob mob = type.create(level.getLevel());
            if (mob == null) continue;
            mob.moveTo(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos), MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof AbstractAbyssalGunshipEntity gunship) {
                gunship.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalCruiserEntity cruiser) {
                cruiser.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalLightCarrierEntity carrier) {
                carrier.setHomeAnchor(anchor);
            }
            if (level.addFreshEntity(mob)) {
                spawned.add(mob);
            }
        }
        return spawned;
    }

    private static @Nullable BlockPos findWaterSpot(ServerLevelAccessor level, BoundingBox coreBox,
                                                    BlockPos anchor, int seaLevel, double baseAngle,
                                                    @Nullable Direction coastalSeaward, RandomSource random,
                                                    @Nullable ChunkPos writeCenterChunk) {
        double minRadius = 12.0;
        double maxRadius = writeCenterChunk != null ? 20.0 : 28.0;
        BlockPos.MutableBlockPos waterCheck = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos air1 = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos air2 = new BlockPos.MutableBlockPos();
        double centerAngle = coastalSeaward != null
                ? Math.atan2(coastalSeaward.getStepZ(), coastalSeaward.getStepX())
                : 0.0;

        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = coastalSeaward != null
                    ? centerAngle + (random.nextDouble() * 2.0 - 1.0) * Math.toRadians(75.0)
                    : baseAngle + attempt * 0.38 + (random.nextDouble() - 0.5) * 0.25;
            if (attempt == 0) angle = baseAngle;
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * radius);
            if (writeCenterChunk != null) {
                if (Math.abs((x >> 4) - writeCenterChunk.x) > 1 || Math.abs((z >> 4) - writeCenterChunk.z) > 1) {
                    continue;
                }
            }
            if (x >= coreBox.minX() - 1 && x <= coreBox.maxX() + 1
                    && z >= coreBox.minZ() - 1 && z <= coreBox.maxZ() + 1) {
                continue;
            }
            waterCheck.set(x, seaLevel - 1, z);
            air1.set(x, seaLevel, z);
            air2.set(x, seaLevel + 1, z);
            if (!level.getFluidState(waterCheck).is(FluidTags.WATER)) continue;
            if (!level.getBlockState(air1).isAir() || !level.getBlockState(air2).isAir()) continue;
            return waterCheck.above().immutable();
        }
        return null;
    }
}
