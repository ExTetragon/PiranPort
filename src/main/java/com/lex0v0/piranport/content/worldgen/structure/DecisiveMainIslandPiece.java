package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

// 深海决战主岛程序化结构片：partKind = -1 为中央 11×11 中枢信标台，0..3 为四斜角 22×22 弧形防波堤与空置炮台基座（IDLE 态零常驻敌对单位）。
public final class DecisiveMainIslandPiece extends StructurePiece {
    public static final int TURRET_RING_OFFSET = DecisiveClusterMath.MAIN_TURRET_RING_OFFSET;
    /** 深渊共鸣核心相对中央广场地面（baseY + 3）留出的悬空净空格数：空 2 格 → 落于 baseY + 6（seaLevel + 3）。 */
    public static final int CORE_HOVER_GAP = DecisiveClusterMath.MAIN_CORE_HOVER_GAP;
    private static final int[][] QUAD_SIGNS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int MAX_STILT_DEPTH = 112;

    private final BlockPos hubBase;
    private final long clusterKey;
    private final int partKind; // -1 = hub, 0..3 = NE/SE/NW/SW diagonal breakwater

    private DecisiveMainIslandPiece(BlockPos hubBase, long clusterKey, int partKind, BoundingBox box) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), 0, box);
        this.hubBase = hubBase.immutable();
        this.clusterKey = clusterKey;
        this.partKind = partKind;
    }

    public static DecisiveMainIslandPiece hub(BlockPos hubBase, long clusterKey) {
        BoundingBox box = new BoundingBox(
                hubBase.getX() - 5, hubBase.getY(), hubBase.getZ() - 5,
                hubBase.getX() + 5, hubBase.getY() + 9, hubBase.getZ() + 5);
        return new DecisiveMainIslandPiece(hubBase, clusterKey, -1, box);
    }

    public static DecisiveMainIslandPiece breakwater(BlockPos hubBase, long clusterKey, int quad) {
        int sx = QUAD_SIGNS[quad & 3][0];
        int sz = QUAD_SIGNS[quad & 3][1];
        int cx = hubBase.getX() + sx * TURRET_RING_OFFSET;
        int cz = hubBase.getZ() + sz * TURRET_RING_OFFSET;
        BoundingBox box = new BoundingBox(
                cx - 11, hubBase.getY(), cz - 11,
                cx + 11, hubBase.getY() + 7, cz + 11);
        return new DecisiveMainIslandPiece(hubBase, clusterKey, quad & 3, box);
    }

    public static List<BlockPos> computeDefaultTurretMounts(BlockPos beaconPos) {
        // 防波堤炮台基座顶面恒锁于 seaLevel + 2（baseY + 5），与深渊共鸣核心离地悬空高度彻底解耦。
        int mountY = DecisiveClusterMath.turretMountYFromCoreY(beaconPos.getY());
        return computeTurretMountsAtY(beaconPos.getX(), mountY, beaconPos.getZ());
    }

    public static List<BlockPos> computeTurretMountsAtY(int centerX, int mountY, int centerZ) {
        List<BlockPos> mounts = new ArrayList<>(4);
        for (int[] s : QUAD_SIGNS) {
            mounts.add(new BlockPos(
                    centerX + s[0] * TURRET_RING_OFFSET,
                    mountY,
                    centerZ + s[1] * TURRET_RING_OFFSET));
        }
        return List.copyOf(mounts);
    }

    public DecisiveMainIslandPiece(CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), tag);
        this.hubBase = new BlockPos(tag.getInt("Hx"), tag.getInt("Hy"), tag.getInt("Hz"));
        this.clusterKey = tag.getLong("ClusterKey");
        this.partKind = tag.getInt("PartKind");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("Hx", hubBase.getX());
        tag.putInt("Hy", hubBase.getY());
        tag.putInt("Hz", hubBase.getZ());
        tag.putLong("ClusterKey", clusterKey);
        tag.putInt("PartKind", partKind);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        if (partKind < 0) {
            buildHub(level, box, random);
        } else {
            buildBreakwater(level, box, random, partKind);
        }
    }

    private void buildHub(WorldGenLevel level, BoundingBox box, RandomSource random) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState stone = ModBlocks.POLISHED_ABYSSAL_STONE.get().defaultBlockState();
        BlockState chiseled = ModBlocks.CHISELED_ABYSSAL_STONE.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState glow = ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState();
        BlockState slab = ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get().defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState air = Blocks.AIR.defaultBlockState();

        int cx = hubBase.getX();
        int baseY = hubBase.getY();
        int cz = hubBase.getZ();

        // 11×11 八角形半潜中枢平台（baseY = seaLevel - 3 .. baseY + 3 = seaLevel）
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                int ax = Math.abs(dx);
                int az = Math.abs(dz);
                if (ax + az > 8) continue;
                boolean edge = ax == 5 || az == 5 || ax + az == 8;
                setIfInside(level, box, cx + dx, baseY, cz + dz, (ax == 4 && az == 4) ? pillar : hull);
                setIfInside(level, box, cx + dx, baseY + 1, cz + dz, edge ? stone : hull);
                setIfInside(level, box, cx + dx, baseY + 2, cz + dz, edge ? hazard : deck);
                if (ax <= 3 && az <= 3) {
                    BlockState centerTile = (ax == 0 && az == 0) ? chiseled
                            : ((ax + az == 1) ? stone
                            : ((ax == 3 && az == 3) ? glow : deck));
                    setIfInside(level, box, cx + dx, baseY + 3, cz + dz, centerTile);
                } else if (edge) {
                    setIfInside(level, box, cx + dx, baseY + 3, cz + dz, slab);
                } else {
                    setIfInside(level, box, cx + dx, baseY + 3, cz + dz, deck);
                }
                for (int y = baseY + 4; y <= baseY + 8; y++) {
                    setIfInside(level, box, cx + dx, y, cz + dz, air);
                }
            }
        }

        // 四角低矮灯塔柱（无顶棚，完全开放海空）
        for (int[] s : QUAD_SIGNS) {
            int px = cx + s[0] * 3;
            int pz = cz + s[1] * 3;
            setIfInside(level, box, px, baseY + 4, pz, pillar);
            setIfInside(level, box, px, baseY + 5, pz, ModBlocks.RED_ABYSSAL_DECK_LIGHT.get().defaultBlockState());
        }

        // 中心深渊共鸣核心：离中央广场地面（baseY + 3）悬空 2 格（baseY + 6 = seaLevel + 3），四炮座 Y 恒锁防波堤顶面 baseY + 5。
        BlockPos beaconPos = new BlockPos(cx, baseY + 4 + CORE_HOVER_GAP, cz);
        if (box.isInside(beaconPos)) {
            level.setBlock(beaconPos, ModBlocks.DECISIVE_COMMAND_BEACON.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(beaconPos) instanceof DecisiveCommandBeaconBlockEntity be) {
                be.configureCluster(clusterKey, computeTurretMountsAtY(cx, baseY + 5, cz));
            }
        }

        BoundingBox deckBox = new BoundingBox(cx - 4, baseY, cz - 4, cx + 4, baseY, cz + 4);
        MarineStructureHelper.extendOffshorePillarsToSeabed(
                level, box, this.boundingBox, deckBox, baseY, MAX_STILT_DEPTH, random,
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
    }

    private void buildBreakwater(WorldGenLevel level, BoundingBox box, RandomSource random, int quad) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState concrete = ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
        BlockState stone = ModBlocks.ABYSSAL_STONE_TILES.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState lamp = ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get().defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int sx = QUAD_SIGNS[quad][0];
        int sz = QUAD_SIGNS[quad][1];
        int cx = hubBase.getX() + sx * TURRET_RING_OFFSET;
        int cz = hubBase.getZ() + sz * TURRET_RING_OFFSET;
        int baseY = hubBase.getY();

        // 弧形防波堤与中央 7×7 抬升炮台基座（留宽敞 16 格正交航道与半径 26 格纯深水内湾）
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                int wx = cx + dx;
                int wz = cz + dz;
                double distFromHub = Math.hypot(wx - hubBase.getX(), wz - hubBase.getZ());
                int absFromHubX = Math.abs(wx - hubBase.getX());
                int absFromHubZ = Math.abs(wz - hubBase.getZ());
                // 四正方向严格留出 16 格宽深水航道（|x-hx| <= 8 或 |z-hz| <= 8 不落方块）
                if (absFromHubX <= 8 || absFromHubZ <= 8) continue;
                boolean inArc = distFromHub >= 31.0 && distFromHub <= 42.0;
                boolean inTurretPad = Math.abs(dx) <= 3 && Math.abs(dz) <= 3;
                if (!inArc && !inTurretPad) continue;

                boolean outerRim = distFromHub >= 39.5;
                setIfInside(level, box, wx, baseY, wz, (Math.abs(dx) == 3 && Math.abs(dz) == 3) ? pillar : hull);
                setIfInside(level, box, wx, baseY + 1, wz, concrete);
                setIfInside(level, box, wx, baseY + 2, wz, outerRim ? stone : deck);
                setIfInside(level, box, wx, baseY + 3, wz, outerRim ? concrete : (inTurretPad ? hazard : deck));

                if (inTurretPad) {
                    boolean centerMount = Math.abs(dx) <= 2 && Math.abs(dz) <= 2;
                    setIfInside(level, box, wx, baseY + 4, wz, centerMount ? hull : deck);
                    for (int y = baseY + 5; y <= baseY + 7; y++) {
                        setIfInside(level, box, wx, y, wz, air);
                    }
                } else {
                    if (outerRim) {
                        setIfInside(level, box, wx, baseY + 4, wz, concrete);
                        setIfInside(level, box, wx, baseY + 5, wz, air);
                    } else {
                        setIfInside(level, box, wx, baseY + 4, wz, air);
                    }
                }
            }
        }
        // 炮台基座四角警示灯（开战前保持空置基座，零敌对实体）
        for (int[] s : QUAD_SIGNS) {
            setIfInside(level, box, cx + s[0] * 3, baseY + 4, cz + s[1] * 3, lamp);
        }

        BoundingBox deckBox = new BoundingBox(cx - 8, baseY, cz - 8, cx + 8, baseY, cz + 8);
        MarineStructureHelper.extendOffshorePillarsToSeabed(
                level, box, this.boundingBox, deckBox, baseY, MAX_STILT_DEPTH, random,
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
    }

    private static void setIfInside(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        BlockPos p = new BlockPos(x, y, z);
        if (box.isInside(p)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS);
        }
    }
}
