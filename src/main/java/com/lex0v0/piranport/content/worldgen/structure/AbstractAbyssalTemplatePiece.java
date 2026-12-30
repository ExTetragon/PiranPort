package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海海域/决战结构模板片共享基类：统一放置参数、容错 NBT 读写、排斥区水面选点与单编队驻军刷新。
public abstract class AbstractAbyssalTemplatePiece extends TemplateStructurePiece {
    protected static final String TAG_ROTATION = "Rot";
    protected static final String TAG_MIRROR = "Mir";
    protected static final String TAG_ROLE = "Role";
    protected static final String TAG_WEATHER = "Weather";
    protected static final String TAG_DRY_BOX = "DryBox";
    protected static final String TAG_TOTAL_BOX = "TotalBox";
    protected static final String TAG_CONN_MASK = "ConnMask";
    protected static final String TAG_GARRISON_MASK = "GarrisonMask";
    protected static final String TAG_SQUAD_ID = "SquadId";
    protected static final String TAG_CLUSTER_KEY = "ClusterKey";

    @FunctionalInterface
    protected interface GarrisonSpotFinder {
        @Nullable BlockPos find(BlockPos anchor, int index, int total, List<BlockPos> occupied);
    }

    protected AbstractAbyssalTemplatePiece(StructurePieceType type, StructureTemplateManager manager,
                                           ResourceLocation templateId, BlockPos pos,
                                           StructurePlaceSettings settings) {
        super(type, 0, manager, templateId, templateId.toString(), settings, pos);
    }

    protected AbstractAbyssalTemplatePiece(StructurePieceType type, StructureTemplateManager manager,
                                           CompoundTag tag, Function<ResourceLocation, StructurePlaceSettings> settings) {
        super(type, tag, manager, settings);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // 默认空实现；按需由子类覆写。
    }

    protected static ResourceLocation modId(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    protected static ResourceKey<LootTable> lootTable(String path) {
        return ResourceKey.create(Registries.LOOT_TABLE, modId(path));
    }

    protected static StructurePlaceSettings standardSettings(Rotation rotation, StructureProcessor processor) {
        return standardSettings(rotation, Mirror.NONE, false, processor);
    }

    protected static StructurePlaceSettings standardSettings(Rotation rotation, Mirror mirror, boolean submerged,
                                                             StructureProcessor processor) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(mirror)
                .setLiquidSettings(submerged ? LiquidSettings.APPLY_WATERLOGGING : LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(submerged ? BlockIgnoreProcessor.STRUCTURE_AND_AIR : BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(processor);
    }

    protected static <E extends Enum<E>> E parseEnum(CompoundTag tag, String key, Class<E> enumType, E fallback) {
        if (!tag.contains(key)) return fallback;
        String raw = tag.getString(key);
        if (raw.isEmpty()) return fallback;
        try {
            return Enum.valueOf(enumType, raw);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    protected static Rotation readRotation(CompoundTag tag) {
        return parseEnum(tag, TAG_ROTATION, Rotation.class, Rotation.NONE);
    }

    protected static Mirror readMirror(CompoundTag tag) {
        return parseEnum(tag, TAG_MIRROR, Mirror.class, Mirror.NONE);
    }

    protected static @Nullable BoundingBox readOptionalBox(CompoundTag tag, String key) {
        return tag.contains(key) ? MarineStructureHelper.decodeBox(tag.getIntArray(key)) : null;
    }

    protected static void writeOptionalBox(CompoundTag tag, String key, @Nullable BoundingBox box) {
        if (box != null) tag.putIntArray(key, MarineStructureHelper.encodeBox(box));
    }

    protected static Set<Direction> copyDirections(Set<Direction> sides) {
        return Collections.unmodifiableSet(sides.isEmpty() ? Set.of() : EnumSet.copyOf(sides));
    }

    protected static Set<Direction> readConnectedSides(CompoundTag tag) {
        return Collections.unmodifiableSet(MarineStructureHelper.decodeHorizontalSides(tag.getInt(TAG_CONN_MASK)));
    }

    protected static UUID readOrCreateUuid(CompoundTag tag, String key) {
        return tag.hasUUID(key) ? tag.getUUID(key) : UUID.randomUUID();
    }

    protected static BoundingBox rotatedLocalBox(BlockPos origin, Rotation rotation,
                                                 int x1, int y1, int z1, int x2, int y2, int z2) {
        return BoundingBox.fromCorners(
                origin.offset(new BlockPos(x1, y1, z1).rotate(rotation)),
                origin.offset(new BlockPos(x2, y2, z2).rotate(rotation)));
    }

    protected static BoundingBox insetDeckBox(BoundingBox box) {
        return box.getXSpan() > 4 && box.getZSpan() > 4
                ? new BoundingBox(box.minX() + 1, box.minY(), box.minZ() + 1, box.maxX() - 1, box.maxY(), box.maxZ() - 1)
                : box;
    }

    protected static BoundingBox flatInsetDeckBox(BoundingBox box, int y) {
        return new BoundingBox(box.minX() + 1, y, box.minZ() + 1, box.maxX() - 1, y, box.maxZ() - 1);
    }

    protected static void bindMarkerChest(ServerLevelAccessor level, RandomSource random, BlockPos pos,
                                          ResourceKey<LootTable> loot) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        RandomizableContainer.setBlockEntityLootTable(level, random, pos.below(), loot);
    }

    protected static boolean isValidGarrisonSpot(ServerLevelAccessor level, BoundingBox exclusionBox,
                                                 int x, int z, int seaLevel, boolean submerged,
                                                 @Nullable ChunkPos writeCenterChunk,
                                                 @Nullable List<BlockPos> occupied) {
        if (writeCenterChunk != null
                && (Math.abs((x >> 4) - writeCenterChunk.x) > 1 || Math.abs((z >> 4) - writeCenterChunk.z) > 1)) {
            return false;
        }
        if (x >= exclusionBox.minX() - 2 && x <= exclusionBox.maxX() + 2
                && z >= exclusionBox.minZ() - 2 && z <= exclusionBox.maxZ() + 2) {
            return false;
        }
        if (occupied != null) {
            for (BlockPos p : occupied) {
                int dx = p.getX() - x;
                int dz = p.getZ() - z;
                if (dx * dx + dz * dz < 9) return false;
            }
        }
        return MarineStructureHelper.isGarrisonWaterClear(level, x, z, seaLevel, submerged);
    }

    protected static int spawnSingleSquadGarrison(ServerLevelAccessor level, ResourceLocation fleetId,
                                                  BoundingBox exclusionBox, int seaLevel, RandomSource spotRng,
                                                  int spawnedMask, UUID squadId, @Nullable List<Mob> outSpawned,
                                                  GarrisonSpotFinder spotFinder) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return spawnedMask;
        AbyssalFleetTemplate template = AbyssalFleetCatalog.requireOrBuiltin(fleetId);
        List<AbyssalFleetMemberSpec> members = template.membersForDifficulty(level.getDifficulty().getId());
        if (members.isEmpty()) return spawnedMask;
        int allMask = members.size() >= 31 ? ~0 : ((1 << members.size()) - 1);
        if ((spawnedMask & allMask) == allMask) return spawnedMask;

        BlockPos anchor = new BlockPos(exclusionBox.getCenter().getX(), seaLevel, exclusionBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int total = members.size();
        int flagshipIdx = AbyssalShipSpawner.selectFlagshipIndex(members);
        int updatedMask = spawnedMask;
        for (int idx = 0; idx < total; idx++) {
            int bit = 1 << idx;
            if ((updatedMask & bit) != 0) continue;
            BlockPos waterPos = spotFinder.find(anchor, idx, total, occupied);
            if (waterPos == null) continue;
            Vec3 spawnPos = new Vec3(waterPos.getX() + 0.5, seaLevel - 0.02, waterPos.getZ() + 0.5);
            AbstractAbyssalShipEntity ship = AbyssalShipSpawner.spawnTemplateMemberAt(
                    level, template, members.get(idx), idx, idx == flagshipIdx, squadId, null,
                    spawnPos, anchor, MobSpawnType.STRUCTURE, spotRng, true);
            if (ship != null) {
                if (outSpawned == null) AbyssalPatrolData.guard(level.getLevel(), anchor, ship.getUUID());
                updatedMask |= bit;
                occupied.add(waterPos);
                if (outSpawned != null) outSpawned.add(ship);
            }
        }
        return updatedMask;
    }
}
