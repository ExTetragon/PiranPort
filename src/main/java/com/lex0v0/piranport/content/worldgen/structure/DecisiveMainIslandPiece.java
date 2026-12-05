package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jetbrains.annotations.Nullable;

// 深海决战主岛模块化 .nbt 模板片（Pack 4 重制）：
// partKind = -1 为中央 11×10×11 开放祭坛（main_hub.nbt，2 格悬空核心），
// 0..3 为四斜角弧形防波堤（3× main_breakwater_turret + 1× worldSeed 旋转 main_breakwater_command 战列舰宝塔雷达司令塔，IDLE 态零常驻敌对单位）。
public final class DecisiveMainIslandPiece extends TemplateStructurePiece {
    public static final int TURRET_RING_OFFSET = DecisiveClusterMath.MAIN_TURRET_RING_OFFSET;
    /** 深渊共鸣核心相对中央广场地面（baseY + 3）留出的悬空净空格数：空 2 格 → 落于 baseY + 6（seaLevel + 3）。 */
    public static final int CORE_HOVER_GAP = DecisiveClusterMath.MAIN_CORE_HOVER_GAP;

    public static final ResourceLocation MAIN_HUB_TEMPLATE = id("abyssal_decisive/main_hub");
    public static final ResourceLocation MAIN_BREAKWATER_TURRET_TEMPLATE = id("abyssal_decisive/main_breakwater_turret");
    public static final ResourceLocation MAIN_BREAKWATER_COMMAND_TEMPLATE = id("abyssal_decisive/main_breakwater_command");

    private static final int MAX_STILT_DEPTH = 112;
    private static final float WEATHERING_STRENGTH = 0.28F;
    private static final BlockPos HUB_LOCAL_PIVOT = new BlockPos(5, 0, 5);
    private static final BlockPos BREAKWATER_LOCAL_PIVOT = new BlockPos(11, 0, 11);

    // 炮座默认坐标顺序保持与历史契约一致（四斜角 ±27）。
    private static final int[][] TURRET_MOUNT_SIGNS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    // 模板旋转象限映射：SE(NONE) -> SW(CW90) -> NW(180) -> NE(CCW90)，保证背海弧墙与雷达司令塔统一朝向外海。
    private static final int[][] BREAKWATER_QUAD_SIGNS = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    private static final Rotation[] BREAKWATER_QUAD_ROTATIONS = {
            Rotation.NONE,
            Rotation.CLOCKWISE_90,
            Rotation.CLOCKWISE_180,
            Rotation.COUNTERCLOCKWISE_90
    };

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_CLUSTER_KEY = "ClusterKey";
    private static final String TAG_PART_KIND = "PartKind";
    private static final String TAG_COMMAND_TOWER = "CommandTower";
    private static final String TAG_DRY_BOX = "DryBox";

    private final long clusterKey;
    private final int partKind; // -1 = hub, 0..3 = SE/SW/NW/NE diagonal breakwater
    private final boolean commandTower;
    private final @Nullable BoundingBox dryInteriorBox;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private DecisiveMainIslandPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                    BlockPos origin, Rotation rotation,
                                    long clusterKey, int partKind, boolean commandTower,
                                    @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, dryInteriorBox), origin);
        this.clusterKey = clusterKey;
        this.partKind = partKind;
        this.commandTower = commandTower;
        this.dryInteriorBox = dryInteriorBox;
    }

    public DecisiveMainIslandPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_MAIN_ISLAND.get(), tag, manager,
                tplId -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_DRY_BOX) ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX)) : null));
        this.clusterKey = tag.getLong(TAG_CLUSTER_KEY);
        this.partKind = tag.getInt(TAG_PART_KIND);
        this.commandTower = tag.getBoolean(TAG_COMMAND_TOWER);
        this.dryInteriorBox = tag.contains(TAG_DRY_BOX)
                ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX))
                : null;
    }

    public static DecisiveMainIslandPiece hub(StructureTemplateManager manager, BlockPos hubBase, long clusterKey) {
        BlockPos origin = MarineStructureHelper.anchoredOrigin(hubBase, HUB_LOCAL_PIVOT, Rotation.NONE);
        return new DecisiveMainIslandPiece(
                manager, MAIN_HUB_TEMPLATE, origin, Rotation.NONE, clusterKey, -1, false, null);
    }

    public static DecisiveMainIslandPiece breakwater(StructureTemplateManager manager, BlockPos hubBase,
                                                     long clusterKey, int quad, boolean isCommandTower) {
        int q = quad & 3;
        int sx = BREAKWATER_QUAD_SIGNS[q][0];
        int sz = BREAKWATER_QUAD_SIGNS[q][1];
        Rotation rotation = BREAKWATER_QUAD_ROTATIONS[q];
        BlockPos worldAnchor = new BlockPos(
                hubBase.getX() + sx * TURRET_RING_OFFSET,
                hubBase.getY(),
                hubBase.getZ() + sz * TURRET_RING_OFFSET);
        BlockPos origin = MarineStructureHelper.anchoredOrigin(worldAnchor, BREAKWATER_LOCAL_PIVOT, rotation);
        ResourceLocation templateId = isCommandTower ? MAIN_BREAKWATER_COMMAND_TEMPLATE : MAIN_BREAKWATER_TURRET_TEMPLATE;
        BoundingBox dryBox = isCommandTower ? computeCommandTowerDryBox(origin, rotation) : null;
        return new DecisiveMainIslandPiece(
                manager, templateId, origin, rotation, clusterKey, q, isCommandTower, dryBox);
    }

    public static BoundingBox computeCommandTowerDryBox(BlockPos origin, Rotation rotation) {
        BlockPos c1 = origin.offset(new BlockPos(16, 5, 16).rotate(rotation));
        BlockPos c2 = origin.offset(new BlockPos(20, 13, 20).rotate(rotation));
        return BoundingBox.fromCorners(c1, c2);
    }

    public static List<BlockPos> computeDefaultTurretMounts(BlockPos beaconPos) {
        // 防波堤炮台基座顶面恒锁于 seaLevel + 2（baseY + 5），与深渊共鸣核心离地悬空高度彻底解耦。
        int mountY = DecisiveClusterMath.turretMountYFromCoreY(beaconPos.getY());
        return computeTurretMountsAtY(beaconPos.getX(), mountY, beaconPos.getZ());
    }

    public static List<BlockPos> computeTurretMountsAtY(int centerX, int mountY, int centerZ) {
        List<BlockPos> mounts = new ArrayList<>(4);
        for (int[] s : TURRET_MOUNT_SIGNS) {
            mounts.add(new BlockPos(
                    centerX + s[0] * TURRET_RING_OFFSET,
                    mountY,
                    centerZ + s[1] * TURRET_RING_OFFSET));
        }
        return List.copyOf(mounts);
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, @Nullable BoundingBox dryInteriorBox) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.of(WEATHERING_STRENGTH, dryInteriorBox));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putLong(TAG_CLUSTER_KEY, this.clusterKey);
        tag.putInt(TAG_PART_KIND, this.partKind);
        tag.putBoolean(TAG_COMMAND_TOWER, this.commandTower);
        if (this.dryInteriorBox != null) {
            tag.putIntArray(TAG_DRY_BOX, MarineStructureHelper.encodeBox(this.dryInteriorBox));
        }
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
        // 模板水线甲板恒位于局部 y=3（自然生成时 baseY = seaLevel - 3 即对齐 seaLevel，且兼容 /place 或自定义高度）
        int waterLevel = baseY + 3;
        long worldSeed = level.getSeed();

        // 1. 落模块化 .nbt 模板 + 斑块风化 + 中心 decisive_beacon_mount 原地配置中枢信标（IDLE 态零常驻敌怪）
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        // 2. 百米深海复合基座：5 格阶梯防浪裙板 + 2×2 收束承重桩 + 每 12 格含水钢格栅水平桁架
        BoundingBox deckBox = new BoundingBox(
                structBox.minX() + 1, baseY, structBox.minZ() + 1,
                structBox.maxX() - 1, baseY, structBox.maxZ() - 1);
        MarineStructureHelper.extendDeepOceanPillars(
                level, chunkBox, structBox, deckBox, baseY, waterLevel, MAX_STILT_DEPTH,
                MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD401L),
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);

        // 3. 破冰（保护四向登岸台阶与开放海域）
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, waterLevel);

        // 4. 外环防波堤叠克制现役要塞战损（中心祭坛保持整洁，塔台干室与保护方块均自动跳过）
        if (this.partKind >= 0) {
            MarineStructureHelper.applyTieredStructuralDecay(
                    level, chunkBox, structBox, waterLevel, worldSeed,
                    MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, Set.of());
        }
    }
}
