package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.Vec3;

// 决战伴生副岛单片程序化结构（Sub-A 24×24 飞行跑道 / Sub-B 22×22 岸防要塞 / Sub-C 22×26 潜艇浮坞），含物理中继塔与主题守军。
public final class DecisiveSubIslandPiece extends StructurePiece {
    private static final int MAX_STILT_DEPTH = 112;
    private static final ResourceLocation SPEC_CVL_PI_IV = ResourceLocation.fromNamespaceAndPath("piranport", "cvl_pi_iv");
    private static final ResourceLocation SPEC_CA_KAPPA_IV = ResourceLocation.fromNamespaceAndPath("piranport", "ca_kappa_iv");
    private static final ResourceLocation SPEC_DD_TAU_IV = ResourceLocation.fromNamespaceAndPath("piranport", "dd_tau_iv");
    private static final ResourceLocation SPEC_SS_CHI_IV = ResourceLocation.fromNamespaceAndPath("piranport", "ss_chi_iv");
    private static final ResourceLocation SPEC_AO_PSI_II = ResourceLocation.fromNamespaceAndPath("piranport", "ao_psi_ii");

    private final BlockPos centerBase;
    private final long clusterKey;
    private final DecisiveSubNodeType nodeType;

    public DecisiveSubIslandPiece(BlockPos centerBase, long clusterKey, DecisiveSubNodeType nodeType) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), 0, boundsFor(centerBase, nodeType));
        this.centerBase = centerBase.immutable();
        this.clusterKey = clusterKey;
        this.nodeType = nodeType != null ? nodeType : DecisiveSubNodeType.SUB_A_AIRFIELD;
    }

    private static BoundingBox boundsFor(BlockPos origin, DecisiveSubNodeType type) {
        int halfX = type == DecisiveSubNodeType.SUB_A_AIRFIELD ? 12 : 11;
        int halfZ = type == DecisiveSubNodeType.SUB_C_PORT ? 13 : (type == DecisiveSubNodeType.SUB_A_AIRFIELD ? 12 : 11);
        return new BoundingBox(
                origin.getX() - halfX, origin.getY(), origin.getZ() - halfZ,
                origin.getX() + halfX, origin.getY() + 8, origin.getZ() + halfZ);
    }

    public DecisiveSubIslandPiece(CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), tag);
        this.centerBase = new BlockPos(tag.getInt("Cx"), tag.getInt("Cy"), tag.getInt("Cz"));
        this.clusterKey = tag.getLong("ClusterKey");
        this.nodeType = DecisiveSubNodeType.fromId(tag.getString("NodeType"))
                .orElse(DecisiveSubNodeType.SUB_A_AIRFIELD);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("Cx", centerBase.getX());
        tag.putInt("Cy", centerBase.getY());
        tag.putInt("Cz", centerBase.getZ());
        tag.putLong("ClusterKey", clusterKey);
        tag.putString("NodeType", nodeType.id());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        switch (nodeType) {
            case SUB_A_AIRFIELD -> buildAirfield(level, box, random);
            case SUB_B_FORTRESS -> buildFortress(level, box, random);
            case SUB_C_PORT -> buildSubmarinePort(level, box, random);
        }
        BlockPos relayMount = new BlockPos(centerBase.getX(), centerBase.getY() + 5, centerBase.getZ());
        if (box.isInside(relayMount)) {
            spawnRelayAndGarrison(level, relayMount, random);
        }
    }

    private void buildAirfield(WorldGenLevel level, BoundingBox box, RandomSource random) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState runway = ModBlocks.RUNWAY_MARKING_DECK.get().defaultBlockState();
        BlockState threshold = ModBlocks.RUNWAY_THRESHOLD_DECK.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState greenLight = ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get().defaultBlockState();
        BlockState redLight = ModBlocks.RED_ABYSSAL_DECK_LIGHT.get().defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int cx = centerBase.getX();
        int baseY = centerBase.getY();
        int cz = centerBase.getZ();

        for (int dx = -11; dx <= 11; dx++) {
            for (int dz = -11; dz <= 11; dz++) {
                if (Math.abs(dx) == 11 && Math.abs(dz) >= 9) continue;
                boolean cornerPillar = Math.abs(dx) == 9 && Math.abs(dz) == 9;
                setIfInside(level, box, cx + dx, baseY, cz + dz, cornerPillar ? pillar : hull);
                setIfInside(level, box, cx + dx, baseY + 1, cz + dz, hull);
                setIfInside(level, box, cx + dx, baseY + 2, cz + dz, deck);

                BlockState top = deck;
                if (Math.abs(dx) <= 2) {
                    top = (Math.abs(dz) == 10 || Math.abs(dz) == 9) ? threshold : (dx == 0 ? runway : deck);
                }
                setIfInside(level, box, cx + dx, baseY + 3, cz + dz, top);
                for (int y = baseY + 4; y <= baseY + 7; y++) {
                    setIfInside(level, box, cx + dx, y, cz + dz, air);
                }
            }
        }
        // 中央航空中继塔基座
        buildCentralRelayPlinth(level, box, cx, baseY + 4, cz);
        // 跑道两侧助航灯（无顶棚）
        for (int dz = -9; dz <= 9; dz += 6) {
            setIfInside(level, box, cx - 4, baseY + 4, cz + dz, greenLight);
            setIfInside(level, box, cx + 4, baseY + 4, cz + dz, redLight);
        }
        extendStilts(level, box, random, cx - 10, cz - 10, cx + 10, cz + 10);
    }

    private void buildFortress(WorldGenLevel level, BoundingBox box, RandomSource random) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState concrete = ModBlocks.ABYSSAL_CONCRETE.get().defaultBlockState();
        BlockState stone = ModBlocks.POLISHED_ABYSSAL_STONE.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState lamp = ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get().defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int cx = centerBase.getX();
        int baseY = centerBase.getY();
        int cz = centerBase.getZ();

        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                int ax = Math.abs(dx);
                int az = Math.abs(dz);
                if (ax + az > 16) continue;
                boolean edge = ax == 10 || az == 10 || ax + az == 16;
                setIfInside(level, box, cx + dx, baseY, cz + dz, (ax == 8 && az == 8) ? pillar : hull);
                setIfInside(level, box, cx + dx, baseY + 1, cz + dz, concrete);
                setIfInside(level, box, cx + dx, baseY + 2, cz + dz, edge ? stone : concrete);
                setIfInside(level, box, cx + dx, baseY + 3, cz + dz, edge ? hazard : deck);
                for (int y = baseY + 4; y <= baseY + 7; y++) {
                    setIfInside(level, box, cx + dx, y, cz + dz, air);
                }
                if (ax <= 6 && az <= 6 && (ax == 6 || az == 6) && (ax != 0 && az != 0)) {
                    setIfInside(level, box, cx + dx, baseY + 4, cz + dz, stone);
                }
            }
        }
        buildCentralRelayPlinth(level, box, cx, baseY + 4, cz);
        for (int sx : new int[]{-6, 6}) {
            for (int sz : new int[]{-6, 6}) {
                setIfInside(level, box, cx + sx, baseY + 5, cz + sz, lamp);
            }
        }
        extendStilts(level, box, random, cx - 9, cz - 9, cx + 9, cz + 9);
    }

    private void buildSubmarinePort(WorldGenLevel level, BoundingBox box, RandomSource random) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState tiles = ModBlocks.ABYSSAL_STONE_TILES.get().defaultBlockState();
        BlockState glow = ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState();
        BlockState pillar = ModBlocks.ABYSSAL_STONE_PILLAR.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int cx = centerBase.getX();
        int baseY = centerBase.getY();
        int cz = centerBase.getZ();

        // U 形潜艇浮坞：南侧留出宽 8 格深潜直通口，中央设意志增幅塔基座
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                boolean subChannel = Math.abs(dx) <= 4 && dz >= 4;
                if (subChannel) continue;
                boolean edge = Math.abs(dx) == 10 || Math.abs(dz) == 12;
                setIfInside(level, box, cx + dx, baseY, cz + dz, (Math.abs(dx) == 8 && Math.abs(dz) == 10) ? pillar : hull);
                setIfInside(level, box, cx + dx, baseY + 1, cz + dz, tiles);
                setIfInside(level, box, cx + dx, baseY + 2, cz + dz, edge ? hazard : hull);
                setIfInside(level, box, cx + dx, baseY + 3, cz + dz, deck);
                for (int y = baseY + 4; y <= baseY + 7; y++) {
                    setIfInside(level, box, cx + dx, y, cz + dz, air);
                }
            }
        }
        buildCentralRelayPlinth(level, box, cx, baseY + 4, cz);
        // 浮坞入口双侧发光标柱
        for (int sx : new int[]{-5, 5}) {
            setIfInside(level, box, cx + sx, baseY + 4, cz + 11, pillar);
            setIfInside(level, box, cx + sx, baseY + 5, cz + 11, glow);
        }
        extendStilts(level, box, random, cx - 9, cz - 11, cx + 9, cz + 11);
    }

    private void buildCentralRelayPlinth(WorldGenLevel level, BoundingBox box, int cx, int y, int cz) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState glow = ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockState s = (dx == 0 && dz == 0) ? glow : ((Math.abs(dx) == 2 || Math.abs(dz) == 2) ? hazard : hull);
                setIfInside(level, box, cx + dx, y, cz + dz, s);
            }
        }
    }

    private void extendStilts(WorldGenLevel level, BoundingBox box, RandomSource random, int minX, int minZ, int maxX, int maxZ) {
        BoundingBox deckBox = new BoundingBox(minX, centerBase.getY(), minZ, maxX, centerBase.getY(), maxZ);
        MarineStructureHelper.extendOffshorePillarsToSeabed(
                level, box, this.boundingBox, deckBox, centerBase.getY(), MAX_STILT_DEPTH, random,
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
    }

    private void spawnRelayAndGarrison(WorldGenLevel level, BlockPos relayMount, RandomSource random) {
        AbyssalFortressTurretEntity relay = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(level.getLevel());
        if (relay != null) {
            relay.moveTo(relayMount.getX() + 0.5, relayMount.getY(), relayMount.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            relay.finalizeSpawn(level, level.getCurrentDifficultyAt(relayMount), MobSpawnType.STRUCTURE, null);
            relay.applySpec(nodeType.specId(), true);
            relay.bindDecisiveSubNode(clusterKey, nodeType);
            relay.setPersistenceRequired();
            level.addFreshEntity(relay);
        }

        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        int seaY = centerBase.getY() + 3;
        ResourceLocation[] specs = switch (nodeType) {
            case SUB_A_AIRFIELD -> new ResourceLocation[]{SPEC_CVL_PI_IV, SPEC_DD_TAU_IV, SPEC_DD_TAU_IV};
            case SUB_B_FORTRESS -> new ResourceLocation[]{SPEC_CA_KAPPA_IV, SPEC_DD_TAU_IV, SPEC_DD_TAU_IV};
            case SUB_C_PORT -> new ResourceLocation[]{SPEC_SS_CHI_IV, SPEC_SS_CHI_IV, SPEC_AO_PSI_II};
        };
        int[][] offsets = {{16, 0}, {-16, 0}, {0, 16}};
        for (int i = 0; i < specs.length; i++) {
            double sx = centerBase.getX() + offsets[i][0] + 0.5;
            double sz = centerBase.getZ() + offsets[i][1] + 0.5;
            double sy = specs[i].equals(SPEC_SS_CHI_IV) ? seaY - 3.0 : seaY + 0.1;
            AbyssalShipSpawner.spawnBySpec(level, specs[i], new Vec3(sx, sy, sz), relayMount, MobSpawnType.STRUCTURE, i == 0, true);
        }
    }

    private static void setIfInside(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        BlockPos p = new BlockPos(x, y, z);
        if (box.isInside(p)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS);
        }
    }
}
