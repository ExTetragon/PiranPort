package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jetbrains.annotations.Nullable;

// 深海决战主岛模块化 .nbt 模板片（Pack 4 重制）：partKind = -1 为中央祭坛，0..3 为四斜角弧形防波堤。
public final class DecisiveMainIslandPiece extends AbstractAbyssalTemplatePiece {
    public static final int TURRET_RING_OFFSET = DecisiveClusterMath.MAIN_TURRET_RING_OFFSET;
    public static final int CORE_HOVER_GAP = DecisiveClusterMath.MAIN_CORE_HOVER_GAP;

    public static final ResourceLocation MAIN_HUB_TEMPLATE = modId("abyssal_decisive/main_hub");
    public static final ResourceLocation MAIN_BREAKWATER_TURRET_TEMPLATE = modId("abyssal_decisive/main_breakwater_turret");
    public static final ResourceLocation MAIN_BREAKWATER_COMMAND_TEMPLATE = modId("abyssal_decisive/main_breakwater_command");

    private static final int MAX_STILT_DEPTH = 112;
    private static final float WEATHERING_STRENGTH = 0.28F;
    private static final BlockPos HUB_LOCAL_PIVOT = new BlockPos(5, 0, 5);
    private static final BlockPos BREAKWATER_LOCAL_PIVOT = new BlockPos(11, 0, 11);
    private static final int[][] TURRET_MOUNT_SIGNS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int[][] BREAKWATER_QUAD_SIGNS = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    private static final Rotation[] BREAKWATER_QUAD_ROTATIONS = {
            Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90
    };

    private static final String TAG_PART_KIND = "PartKind";
    private static final String TAG_COMMAND_TOWER = "CommandTower";

    private final long clusterKey;
    private final int partKind;
    private final boolean commandTower;
    private final @Nullable BoundingBox dryInteriorBox;

    private DecisiveMainIslandPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                    BlockPos origin, Rotation rotation,
                                    long clusterKey, int partKind, boolean commandTower,
                                    @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), manager, templateId, origin,
                standardSettings(rotation, AbyssalMarineWeatheringProcessor.of(WEATHERING_STRENGTH, dryInteriorBox)));
        this.clusterKey = clusterKey;
        this.partKind = partKind;
        this.commandTower = commandTower;
        this.dryInteriorBox = dryInteriorBox;
    }

    public DecisiveMainIslandPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), manager, tag,
                tplId -> standardSettings(readRotation(tag),
                        AbyssalMarineWeatheringProcessor.of(WEATHERING_STRENGTH, readOptionalBox(tag, TAG_DRY_BOX))));
        this.clusterKey = tag.getLong(TAG_CLUSTER_KEY);
        this.partKind = tag.getInt(TAG_PART_KIND);
        this.commandTower = tag.getBoolean(TAG_COMMAND_TOWER);
        this.dryInteriorBox = readOptionalBox(tag, TAG_DRY_BOX);
    }

    public static DecisiveMainIslandPiece hub(StructureTemplateManager manager, BlockPos hubBase, long clusterKey) {
        BlockPos origin = MarineStructureHelper.anchoredOrigin(hubBase, HUB_LOCAL_PIVOT, Rotation.NONE);
        return new DecisiveMainIslandPiece(manager, MAIN_HUB_TEMPLATE, origin, Rotation.NONE, clusterKey, -1, false, null);
    }

    public static DecisiveMainIslandPiece breakwater(StructureTemplateManager manager, BlockPos hubBase,
                                                     long clusterKey, int quad, boolean isCommandTower) {
        int q = quad & 3;
        Rotation rotation = BREAKWATER_QUAD_ROTATIONS[q];
        BlockPos worldAnchor = new BlockPos(
                hubBase.getX() + BREAKWATER_QUAD_SIGNS[q][0] * TURRET_RING_OFFSET,
                hubBase.getY(),
                hubBase.getZ() + BREAKWATER_QUAD_SIGNS[q][1] * TURRET_RING_OFFSET);
        BlockPos origin = MarineStructureHelper.anchoredOrigin(worldAnchor, BREAKWATER_LOCAL_PIVOT, rotation);
        ResourceLocation templateId = isCommandTower ? MAIN_BREAKWATER_COMMAND_TEMPLATE : MAIN_BREAKWATER_TURRET_TEMPLATE;
        BoundingBox dryBox = isCommandTower ? computeCommandTowerDryBox(origin, rotation) : null;
        return new DecisiveMainIslandPiece(manager, templateId, origin, rotation, clusterKey, q, isCommandTower, dryBox);
    }

    public static BoundingBox computeCommandTowerDryBox(BlockPos origin, Rotation rotation) {
        return rotatedLocalBox(origin, rotation, 16, 5, 16, 20, 13, 20);
    }

    public static List<BlockPos> computeDefaultTurretMounts(BlockPos beaconPos) {
        return computeTurretMountsAtY(beaconPos.getX(), DecisiveClusterMath.turretMountYFromCoreY(beaconPos.getY()), beaconPos.getZ());
    }

    public static List<BlockPos> computeTurretMountsAtY(int centerX, int mountY, int centerZ) {
        List<BlockPos> mounts = new ArrayList<>(4);
        for (int[] s : TURRET_MOUNT_SIGNS) {
            mounts.add(new BlockPos(centerX + s[0] * TURRET_RING_OFFSET, mountY, centerZ + s[1] * TURRET_RING_OFFSET));
        }
        return List.copyOf(mounts);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putLong(TAG_CLUSTER_KEY, this.clusterKey);
        tag.putInt(TAG_PART_KIND, this.partKind);
        tag.putBoolean(TAG_COMMAND_TOWER, this.commandTower);
        writeOptionalBox(tag, TAG_DRY_BOX, this.dryInteriorBox);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("decisive_beacon_mount".equals(name)) {
            level.setBlock(pos, ModBlocks.DECISIVE_COMMAND_BEACON.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(pos) instanceof DecisiveCommandBeaconBlockEntity be) {
                be.configureCluster(this.clusterKey, computeDefaultTurretMounts(pos));
            }
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox structBox = this.boundingBox;
        int baseY = this.templatePosition.getY();
        int waterLevel = baseY + 3;
        long worldSeed = level.getSeed();

        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);
        MarineStructureHelper.extendDeepOceanPillars(
                level, chunkBox, structBox, flatInsetDeckBox(structBox, baseY), baseY, waterLevel, MAX_STILT_DEPTH,
                MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD401L),
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, waterLevel);
        if (this.partKind >= 0) {
            MarineStructureHelper.applyTieredStructuralDecay(
                    level, chunkBox, structBox, waterLevel, worldSeed,
                    MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, Set.of());
        }
    }
}
