package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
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

// 极简 5x5 海上指挥浮标塔结构片：吃水 3 格自然半潜漂浮、总高 7 格、顶部中心安置指挥浮标核心方块且四周留空。
public final class SeaCampaignSitePiece extends StructurePiece {
    private final BlockPos centerBase;
    private final ResourceLocation campaignId;

    public SeaCampaignSitePiece(BlockPos centerBase, ResourceLocation campaignId) {
        super(ModStructurePieceTypes.SEA_CAMPAIGN_SITE.get(), 0, new BoundingBox(
                centerBase.getX() - 2, centerBase.getY(), centerBase.getZ() - 2,
                centerBase.getX() + 2, centerBase.getY() + 6, centerBase.getZ() + 2));
        this.centerBase = centerBase.immutable();
        this.campaignId = campaignId != null ? campaignId : CampaignCommandBuoyBlockEntity.DEFAULT_OVERWORLD_CAMPAIGN;
    }

    public SeaCampaignSitePiece(CompoundTag tag) {
        super(ModStructurePieceTypes.SEA_CAMPAIGN_SITE.get(), tag);
        this.centerBase = new BlockPos(tag.getInt("Cx"), tag.getInt("Cy"), tag.getInt("Cz"));
        ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("CampaignId"));
        this.campaignId = parsed != null ? parsed : CampaignCommandBuoyBlockEntity.DEFAULT_OVERWORLD_CAMPAIGN;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("Cx", centerBase.getX());
        tag.putInt("Cy", centerBase.getY());
        tag.putInt("Cz", centerBase.getZ());
        tag.putString("CampaignId", campaignId.toString());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        BlockState hull = ModBlocks.ABYSSAL_HULL_PLATE.get().defaultBlockState();
        BlockState deck = ModBlocks.ABYSSAL_STEEL_DECK.get().defaultBlockState();
        BlockState hazard = ModBlocks.HAZARD_STRIPE_BLOCK.get().defaultBlockState();
        BlockState grate = ModBlocks.ABYSSAL_STEEL_GRATE.get().defaultBlockState();
        BlockState deckSlab = ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get().defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState glow = ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState();
        BlockState bars = Blocks.IRON_BARS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int cx = centerBase.getX();
        int baseY = centerBase.getY();
        int cz = centerBase.getZ();

        // Layer 0 (seaLevel - 3): 3x3 水下压载底舱。
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                setIfInside(level, box, cx + dx, baseY, cz + dz, hull);
            }
        }

        // Layer 1 (seaLevel - 2): 八角浮筒框。
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                setIfInside(level, box, cx + dx, baseY + 1, cz + dz, edge ? hull : deck);
            }
        }

        // Layer 2 (seaLevel - 1): 水面吃水甲板 + 警示条纹护舷。
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                setIfInside(level, box, cx + dx, baseY + 2, cz + dz, edge ? hazard : deck);
            }
        }

        // Layer 3 (seaLevel): 水上登台、四向示位灯与净空。
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                int y = baseY + 3;
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    setIfInside(level, box, cx + dx, y, cz + dz, (dx == 0 && dz == 0) ? hull : deck);
                } else if (dx == 0 || dz == 0) {
                    setIfInside(level, box, cx + dx, y, cz + dz, glow);
                } else {
                    setIfInside(level, box, cx + dx, y, cz + dz, deckSlab);
                }
            }
        }

        // Layer 4 (seaLevel + 1): 中心指挥浮标核心方块 + 四斜角格栅天线基座。
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int y = baseY + 4;
                if (dx == 0 && dz == 0) {
                    BlockPos buoyPos = new BlockPos(cx, y, cz);
                    if (box.isInside(buoyPos)) {
                        level.setBlock(buoyPos, ModBlocks.CAMPAIGN_COMMAND_BUOY.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                        if (level.getBlockEntity(buoyPos) instanceof CampaignCommandBuoyBlockEntity be) {
                            be.setCampaignId(campaignId);
                        }
                    }
                } else if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                    setIfInside(level, box, cx + dx, y, cz + dz, bars);
                } else {
                    setIfInside(level, box, cx + dx, y, cz + dz, air);
                }
            }
        }

        // Layer 5–6 (seaLevel + 2..3): 对角双天线柱，正中留空供光柱与标签穿出。
        setIfInside(level, box, cx - 1, baseY + 5, cz - 1, bars);
        setIfInside(level, box, cx + 1, baseY + 5, cz + 1, bars);
        setIfInside(level, box, cx - 1, baseY + 6, cz - 1, grate);
        setIfInside(level, box, cx, baseY + 5, cz, air);
        setIfInside(level, box, cx, baseY + 6, cz, air);
    }

    private static void setIfInside(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        BlockPos p = new BlockPos(x, y, z);
        if (box.isInside(p)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS);
        }
    }
}
