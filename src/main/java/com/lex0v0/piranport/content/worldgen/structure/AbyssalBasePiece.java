package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalGunshipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalCruiserEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalLightCarrierEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSubmarineEntity;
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

// 0.3.3 深海基地多片拼装模板片：
// 含水下密闭干室核心库（Vault 箱）、湿式潜艇洞库、重型沉箱支柱延展、克制斑块风化（0.28..0.38）、四角高平两用固定炮台与全舰种深海驻军。
public final class AbyssalBasePiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> VAULT_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_base_vault"));
    public static final ResourceKey<LootTable> ARMORY_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_base_armory"));

    public enum PieceRole {
        CORE_CITADEL,
        RUNWAY_B,
        HEAVY_HANGAR,
        SUB_PEN,
        HEAVY_BERTH,
        BAFFLE
    }

    // 核心要塞（20x24x34）上 4 个固定高平两用炮台甲板基座的局部坐标（相对 templatePosition，经 Rotation 旋转对齐）。
    private static final List<BlockPos> TURRET_LOCAL_MOUNTS = List.of(
            new BlockPos(3, 18, 9),
            new BlockPos(3, 18, 23),
            new BlockPos(10, 18, 9),
            new BlockPos(10, 18, 23)
    );

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_ROLE = "Role";
    private static final String TAG_WEATHER = "Weather";
    private static final String TAG_GARRISON = "GarrisonSpawned";

    private final PieceRole role;
    private final float weatheringStrength;
    private boolean garrisonSpawned;

    public AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                            BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, weatheringStrength), pos);
        this.role = role;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.45F);
        this.garrisonSpawned = false;
    }

    public AbyssalBasePiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), tag, manager,
                id -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F));
        this.role = tag.contains(TAG_ROLE) ? PieceRole.valueOf(tag.getString(TAG_ROLE)) : PieceRole.CORE_CITADEL;
        this.weatheringStrength = tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F;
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

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putString(TAG_ROLE, this.role.name());
        tag.putFloat(TAG_WEATHER, this.weatheringStrength);
        tag.putBoolean(TAG_GARRISON, this.garrisonSpawned);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // 宝箱按 PieceRole 在 postProcess 统一绑定。
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;

        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        // 重型深海沉箱支柱向下延展至海底岩床。
        MarineStructureHelper.extendSupportPillarsToSeabed(level, chunkBox, structBox, structBox.minY(),
                MarineStructureHelper.MAX_PILLAR_EXTEND, random);
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);

        // 现役重装堡垒级极克制战损（仅在非核心干室区域轻微破损护墙与边缘，绝不穿透水下密封核心室）。
        if (role != PieceRole.CORE_CITADEL) {
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, random,
                    MarineStructureHelper.DecayProfile.ACTIVE_OUTPOST);
        }

        ResourceKey<LootTable> chestLoot = (role == PieceRole.CORE_CITADEL) ? VAULT_LOOT : ARMORY_LOOT;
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

        if (role == PieceRole.CORE_CITADEL && !garrisonSpawned) {
            int centerX = structBox.getCenter().getX();
            int centerZ = structBox.getCenter().getZ();
            if (centerX >= chunkBox.minX() && centerX <= chunkBox.maxX()
                    && centerZ >= chunkBox.minZ() && centerZ <= chunkBox.maxZ()) {
                garrisonSpawned = true;
                spawnTurrets(level, this.templatePosition, this.placeSettings.getRotation(), random);
                spawnGarrison(level, structBox, seaLevel, random, chunkPos);
            }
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

    // 0.3.3 深海基地按难度分级全舰种编队规划（潜艇 / 驱逐 / 轻巡 / 重巡 / 战巡 / 轻母 / 战列 / 正航）。
    public static List<EntityType<? extends Mob>> planFleetGarrison(Difficulty difficulty, RandomSource random) {
        if (difficulty == Difficulty.PEACEFUL) {
            return List.of();
        }
        List<EntityType<? extends Mob>> roster = new ArrayList<>();
        if (difficulty == Difficulty.EASY) {
            roster.add(ModEntityTypes.ABYSSAL_SUBMARINE.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(random.nextBoolean() ? ModEntityTypes.ABYSSAL_BATTLESHIP.get() : ModEntityTypes.ABYSSAL_CARRIER.get());
        } else if (difficulty == Difficulty.NORMAL) {
            roster.add(ModEntityTypes.ABYSSAL_SUBMARINE.get());
            roster.add(ModEntityTypes.ABYSSAL_SUBMARINE.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLESHIP.get());
            roster.add(ModEntityTypes.ABYSSAL_CARRIER.get());
        } else {
            // HARD
            roster.add(ModEntityTypes.ABYSSAL_SUBMARINE.get());
            roster.add(ModEntityTypes.ABYSSAL_SUBMARINE.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_DESTROYER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_CRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLECRUISER.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLESHIP.get());
            roster.add(ModEntityTypes.ABYSSAL_BATTLESHIP.get());
            roster.add(ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get());
            roster.add(ModEntityTypes.ABYSSAL_CARRIER.get());
        }
        return roster;
    }

    public static List<AbyssalFortressTurretEntity> spawnTurrets(ServerLevelAccessor level, BlockPos origin,
                                                                 Rotation rotation, RandomSource random) {
        int count = plannedTurretCount(level.getDifficulty());
        if (count <= 0) return List.of();
        List<AbyssalFortressTurretEntity> spawned = new ArrayList<>(count);
        for (int i = 0; i < Math.min(count, TURRET_LOCAL_MOUNTS.size()); i++) {
            BlockPos worldMount = origin.offset(TURRET_LOCAL_MOUNTS.get(i).rotate(rotation));
            AbyssalFortressTurretEntity turret = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(level.getLevel());
            if (turret == null) continue;
            turret.moveTo(worldMount.getX() + 0.5, worldMount.getY(), worldMount.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            turret.finalizeSpawn(level, level.getCurrentDifficultyAt(worldMount), MobSpawnType.STRUCTURE, null);
            turret.setPersistenceRequired();
            if (level.addFreshEntity(turret)) {
                spawned.add(turret);
            }
        }
        return spawned;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox coreBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<EntityType<? extends Mob>> roster = planFleetGarrison(level.getDifficulty(), random);
        if (roster.isEmpty()) return List.of();
        BlockPos anchor = new BlockPos(coreBox.getCenter().getX(), seaLevel, coreBox.getCenter().getZ());
        List<Mob> spawned = new ArrayList<>();
        int total = roster.size();
        for (int idx = 0; idx < total; idx++) {
            EntityType<? extends Mob> type = roster.get(idx);
            boolean isSub = type == ModEntityTypes.ABYSSAL_SUBMARINE.get();
            double angle = (Math.PI * 2.0 * idx) / total + random.nextDouble() * 0.45;
            BlockPos spot = findDeepWaterSpot(level, coreBox, anchor, seaLevel, angle, isSub, random, writeCenterChunk);
            if (spot == null) continue;
            Mob mob = type.create(level.getLevel());
            if (mob == null) continue;
            double spawnY = isSub ? (seaLevel - 3.5) : (seaLevel - 0.02);
            mob.moveTo(spot.getX() + 0.5, spawnY, spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.STRUCTURE, null);
            mob.setPersistenceRequired();
            if (mob instanceof AbstractAbyssalGunshipEntity gunship) {
                gunship.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalCruiserEntity cruiser) {
                cruiser.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalLightCarrierEntity cvl) {
                cvl.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalCarrierEntity cv) {
                cv.setHomeAnchor(anchor);
            } else if (mob instanceof AbyssalSubmarineEntity sub) {
                sub.setHomeAnchor(anchor);
            }
            if (level.addFreshEntity(mob)) {
                spawned.add(mob);
            }
        }
        return spawned;
    }

    private static @Nullable BlockPos findDeepWaterSpot(ServerLevelAccessor level, BoundingBox coreBox, BlockPos anchor,
                                                        int seaLevel, double baseAngle, boolean submerged,
                                                        RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        int[] radii = {26, 30, 34, 22};
        for (int r : radii) {
            for (int attempt = 0; attempt < 6; attempt++) {
                double ang = baseAngle + (attempt == 0 ? 0.0 : (random.nextDouble() - 0.5) * 0.65);
                int wx = anchor.getX() + (int) Math.round(Math.cos(ang) * r);
                int wz = anchor.getZ() + (int) Math.round(Math.sin(ang) * r);
                if (writeCenterChunk != null) {
                    if (Math.abs((wx >> 4) - writeCenterChunk.x) > 1 || Math.abs((wz >> 4) - writeCenterChunk.z) > 1) {
                        continue;
                    }
                }
                if (wx >= coreBox.minX() - 4 && wx <= coreBox.maxX() + 4
                        && wz >= coreBox.minZ() - 4 && wz <= coreBox.maxZ() + 4) {
                    continue;
                }
                int checkY = submerged ? seaLevel - 4 : seaLevel - 1;
                BlockPos water = new BlockPos(wx, checkY, wz);
                if (!level.getFluidState(water).is(FluidTags.WATER)) continue;
                if (!level.getFluidState(new BlockPos(wx, seaLevel - 1, wz)).is(FluidTags.WATER)) continue;
                if (!level.getFluidState(new BlockPos(wx, seaLevel - 2, wz)).is(FluidTags.WATER)) continue;
                if (submerged) {
                    if (!level.getFluidState(water.above()).is(FluidTags.WATER)
                            || level.getBlockState(water).blocksMotion()) continue;
                } else {
                    BlockPos air = new BlockPos(wx, seaLevel, wz);
                    if (level.getBlockState(air).blocksMotion() || level.getBlockState(air.above()).blocksMotion()) {
                        continue;
                    }
                }
                return water;
            }
        }
        return null;
    }
}
