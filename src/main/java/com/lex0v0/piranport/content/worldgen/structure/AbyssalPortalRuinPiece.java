package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;

// 0.3.0 / 0.3.4 传送门遗迹模板片：统一 9 步流水线、古代石材桩基与裙边、片级确定性战损及门框裂化（严守 3–6 块上限）、沉没变体考古绑定与群系适配。
public final class AbyssalPortalRuinPiece extends AbstractAbyssalTemplatePiece {
    public static final ResourceKey<LootTable> PORTAL_RUIN_LOOT = lootTable("chests/abyssal_portal_ruin");
    public static final ResourceKey<LootTable> ARCHAEOLOGY_LOOT = lootTable("archaeology/abyssal_ruin");

    private static final String TAG_SUBMERGED = "Submerged";
    private static final String TAG_MIN_INTACT = "MinIntact";

    private final boolean submerged;
    private final int minIntactFrames;

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                  BlockPos pos, Rotation rotation, boolean submerged, int minIntactFrames) {
        this(manager, templateId, pos, rotation, Mirror.NONE, submerged, minIntactFrames);
    }

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                  BlockPos pos, Rotation rotation, Mirror mirror, boolean submerged, int minIntactFrames) {
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), manager, templateId, pos,
                standardSettings(rotation, mirror, submerged, AbyssalMarineWeatheringProcessor.DEFAULT));
        this.submerged = submerged;
        this.minIntactFrames = minIntactFrames;
    }

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), manager, tag,
                id -> standardSettings(readRotation(tag), readMirror(tag), tag.getBoolean(TAG_SUBMERGED),
                        AbyssalMarineWeatheringProcessor.DEFAULT));
        this.submerged = tag.getBoolean(TAG_SUBMERGED);
        this.minIntactFrames = tag.contains(TAG_MIN_INTACT) ? tag.getInt(TAG_MIN_INTACT) : 3;
    }

    public boolean isSubmerged() { return submerged; }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_MIRROR, this.placeSettings.getMirror().name());
        tag.putBoolean(TAG_SUBMERGED, this.submerged);
        tag.putInt(TAG_MIN_INTACT, this.minIntactFrames);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("portal_chest".equals(name)) bindMarkerChest(level, random, pos, PORTAL_RUIN_LOOT);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        long worldSeed = level.getSeed();

        if (submerged) {
            MarineStructureHelper.fillSubmergedFoundation(level, chunkBox, structBox, structBox.minY(), 4,
                    MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xA1L), MarineStructureHelper.PillarEra.ANCIENT_STONE);
        } else {
            MarineStructureHelper.extendOffshorePillarsToSeabed(level, chunkBox, structBox, computeSurfaceDeckBox(structBox),
                    structBox.minY(), MarineStructureHelper.MAX_PILLAR_EXTEND,
                    MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xA2L),
                    MarineStructureHelper.PillarEra.ANCIENT_STONE, true);
            MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                    worldSeed, MarineStructureHelper.DecayProfile.ANCIENT_RUIN, Set.of());
        }

        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.PORTAL_RUIN, Set.of());

        RandomSource crackRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x99A1L);
        if (crackRng.nextFloat() < 0.45F) {
            StructurePlaceSettings fullSettings = new StructurePlaceSettings()
                    .setRotation(this.placeSettings.getRotation())
                    .setMirror(this.placeSettings.getMirror());
            List<StructureTemplate.StructureBlockInfo> allFrames = this.template.filterBlocks(
                    this.templatePosition, fullSettings, ModBlocks.ABYSSAL_PORTAL_FRAME.get());
            if (allFrames.size() > minIntactFrames) {
                BlockPos pick = allFrames.get(crackRng.nextInt(allFrames.size())).pos();
                if (chunkBox.isInside(pick)) {
                    BlockState pickState = level.getBlockState(pick);
                    if (pickState.is(ModBlocks.ABYSSAL_PORTAL_FRAME.get())) {
                        level.setBlock(pick, ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get().defaultBlockState()
                                .setValue(AbyssalPortalFrameBlock.SHAPE, pickState.getValue(AbyssalPortalFrameBlock.SHAPE))
                                .setValue(AbyssalPortalFrameBlock.AXIS, pickState.getValue(AbyssalPortalFrameBlock.AXIS)),
                                Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed, PORTAL_RUIN_LOOT, 0, 0, ARCHAEOLOGY_LOOT);
    }

    private BoundingBox computeSurfaceDeckBox(BoundingBox fallbackBox) {
        var size = this.template.getSize();
        if (size.getX() < 12 || size.getZ() < 8) return fallbackBox;
        BlockPos c1 = StructureTemplate.calculateRelativePosition(this.placeSettings, new BlockPos(3, 0, 6))
                .offset(this.templatePosition);
        BlockPos c2 = StructureTemplate.calculateRelativePosition(this.placeSettings, new BlockPos(11, 0, size.getZ() - 2))
                .offset(this.templatePosition);
        return BoundingBox.fromCorners(c1, c2);
    }
}
