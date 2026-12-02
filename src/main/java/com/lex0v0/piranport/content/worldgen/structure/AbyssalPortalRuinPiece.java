package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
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

// 0.3.0 传送门遗迹模板片：负责水线肌理风化、海床支撑柱延伸、冰洋破冰、水下无空气泡与宝箱战利品绑定。
public final class AbyssalPortalRuinPiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> PORTAL_RUIN_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_portal_ruin"));

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_SUBMERGED = "Submerged";
    private static final String TAG_MIN_INTACT = "MinIntact";

    private final boolean submerged;
    private final int minIntactFrames;

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                  BlockPos pos, Rotation rotation, boolean submerged, int minIntactFrames) {
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, submerged), pos);
        this.submerged = submerged;
        this.minIntactFrames = minIntactFrames;
    }

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), tag, manager,
                id -> makeSettings(Rotation.valueOf(tag.getString(TAG_ROTATION)), tag.getBoolean(TAG_SUBMERGED)));
        this.submerged = tag.getBoolean(TAG_SUBMERGED);
        this.minIntactFrames = tag.contains(TAG_MIN_INTACT) ? tag.getInt(TAG_MIN_INTACT) : 3;
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, boolean submerged) {
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(submerged ? LiquidSettings.APPLY_WATERLOGGING : LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(submerged ? BlockIgnoreProcessor.STRUCTURE_AND_AIR : BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.DEFAULT);
        return settings;
    }

    public boolean isSubmerged() {
        return submerged;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putBoolean(TAG_SUBMERGED, this.submerged);
        tag.putInt(TAG_MIN_INTACT, this.minIntactFrames);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("portal_chest".equals(name)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            RandomizableContainer.setBlockEntityLootTable(level, random, pos.below(), PORTAL_RUIN_LOOT);
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;

        if (submerged) {
            MarineStructureHelper.fillSubmergedFoundation(level, chunkBox, structBox, structBox.minY(), 4, random);
        } else {
            MarineStructureHelper.extendSupportPillarsToSeabed(
                    level, chunkBox, structBox, structBox.minY(), MarineStructureHelper.MAX_PILLAR_EXTEND, random);
            MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, random,
                    MarineStructureHelper.DecayProfile.ANCIENT_RUIN);
            MarineStructureHelper.scatterFloatingDebris(level, chunkBox, structBox, seaLevel, random,
                    MarineStructureHelper.DecayProfile.ANCIENT_RUIN.debrisClusterAttempts);
        }

        // 绑定所有战利品箱并随机轻微裂化 0–1 块多余门框（严守保底完好数量，增加单座门框断口多样性）。
        List<BlockPos> intactFrames = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Math.max(structBox.minX(), chunkBox.minX()); x <= Math.min(structBox.maxX(), chunkBox.maxX()); x++) {
            for (int y = Math.max(structBox.minY(), chunkBox.minY()); y <= Math.min(structBox.maxY(), chunkBox.maxY()); y++) {
                for (int z = Math.max(structBox.minZ(), chunkBox.minZ()); z <= Math.min(structBox.maxZ(), chunkBox.maxZ()); z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(Blocks.CHEST)) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, cursor, PORTAL_RUIN_LOOT);
                    } else if (state.is(ModBlocks.ABYSSAL_PORTAL_FRAME.get())) {
                        intactFrames.add(cursor.immutable());
                    }
                }
            }
        }
        if (intactFrames.size() > minIntactFrames && random.nextFloat() < 0.45F) {
            BlockPos pick = intactFrames.get(random.nextInt(intactFrames.size()));
            level.setBlock(pick, ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
