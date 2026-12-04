package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.List;
import java.util.Set;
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
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;

// 0.3.0 / 0.3.4 传送门遗迹模板片：统一 9 步流水线、古代石材桩基与裙边、片级确定性战损及门框裂化（严守 3–6 块上限）、沉没变体考古绑定与群系适配。
public final class AbyssalPortalRuinPiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> PORTAL_RUIN_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_portal_ruin"));
    public static final ResourceKey<LootTable> ARCHAEOLOGY_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "archaeology/abyssal_ruin"));

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_MIRROR = "Mir";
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
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, mirror, submerged), pos);
        this.submerged = submerged;
        this.minIntactFrames = minIntactFrames;
    }

    public AbyssalPortalRuinPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_PORTAL_RUIN.get(), tag, manager,
                id -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_MIRROR) ? Mirror.valueOf(tag.getString(TAG_MIRROR)) : Mirror.NONE,
                        tag.getBoolean(TAG_SUBMERGED)));
        this.submerged = tag.getBoolean(TAG_SUBMERGED);
        this.minIntactFrames = tag.contains(TAG_MIN_INTACT) ? tag.getInt(TAG_MIN_INTACT) : 3;
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, Mirror mirror, boolean submerged) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(mirror)
                .setLiquidSettings(submerged ? LiquidSettings.APPLY_WATERLOGGING : LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(submerged ? BlockIgnoreProcessor.STRUCTURE_AND_AIR : BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.DEFAULT);
    }

    public boolean isSubmerged() {
        return submerged;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putString(TAG_MIRROR, this.placeSettings.getMirror().name());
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
        // 1 & 2. 落模板与 0.3.4 同色系斑块风化
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        long worldSeed = level.getSeed();

        // 3–5. 时代匹配桩基延伸 / 冰洋破冰 / 片级确定性战损与 16 格落屑
        if (submerged) {
            MarineStructureHelper.fillSubmergedFoundation(level, chunkBox, structBox, structBox.minY(), 4,
                    MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xA1L), MarineStructureHelper.PillarEra.ANCIENT_STONE);
        } else {
            BoundingBox deckBox = computeSurfaceDeckBox(structBox);
            MarineStructureHelper.extendOffshorePillarsToSeabed(level, chunkBox, structBox, deckBox, structBox.minY(),
                    MarineStructureHelper.MAX_PILLAR_EXTEND, MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xA2L),
                    MarineStructureHelper.PillarEra.ANCIENT_STONE, true);
            MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                    worldSeed, MarineStructureHelper.DecayProfile.ANCIENT_RUIN, Set.of());
        }

        // 6. 群系变体（温暖海域砂岩基座与可疑沙子 / 冰冻薄雪浮冰）
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.PORTAL_RUIN, Set.of());

        // 片级确定性随机轻微裂化多余门框（全片最多 1 块，严格保证 3–6 块产出节奏）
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
                        AbyssalPortalFrameBlock.FrameShape shape = pickState.getValue(AbyssalPortalFrameBlock.SHAPE);
                        level.setBlock(pick, ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get().defaultBlockState()
                                .setValue(AbyssalPortalFrameBlock.SHAPE, shape)
                                .setValue(AbyssalPortalFrameBlock.AXIS, pickState.getValue(AbyssalPortalFrameBlock.AXIS)),
                                Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        // 8. 战利品箱与沉没变体考古方块绑定（并保证可疑沙砾/沙子底部垫实防坠落）
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed, PORTAL_RUIN_LOOT, 0, 0, ARCHAEOLOGY_LOOT);
    }

    private BoundingBox computeSurfaceDeckBox(BoundingBox fallbackBox) {
        var size = this.template.getSize();
        if (size.getX() < 12 || size.getZ() < 8) {
            return fallbackBox;
        }
        // 水面三套模板（surface_arch/surface_pier/surface_pillar）主甲板均位于局部 x[3..11], z[6..sizeZ-2]。
        BlockPos c1 = StructureTemplate.calculateRelativePosition(this.placeSettings, new BlockPos(3, 0, 6))
                .offset(this.templatePosition);
        BlockPos c2 = StructureTemplate.calculateRelativePosition(this.placeSettings, new BlockPos(11, 0, size.getZ() - 2))
                .offset(this.templatePosition);
        return BoundingBox.fromCorners(c1, c2);
    }
}
