package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 决战伴生副岛模块化 .nbt 模板片（Pack 4 重制）：
// Sub-A 深海机场（25×21×25 外悬飞行甲板 + 5 格净空跑道 + 西侧舰岛与偏置中继塔）、
// Sub-B 岸防要塞（23×20×23 三阶八角堡垒 + 双非对称光学测距塔）、
// Sub-C 潜艇浮坞（23×18×27 半潜 U 形浮坞，零海底长桩豁免 + 9 格潜航通道 + 双箱型龙门吊）。
public final class DecisiveSubIslandPiece extends TemplateStructurePiece {
    public static final ResourceLocation SUB_A_TEMPLATE = id("abyssal_decisive/sub_a_airfield");
    public static final ResourceLocation SUB_B_TEMPLATE = id("abyssal_decisive/sub_b_fortress");
    public static final ResourceLocation SUB_C_TEMPLATE = id("abyssal_decisive/sub_c_port");

    private static final int MAX_STILT_DEPTH = 112;
    private static final float WEATHERING_STRENGTH = 0.28F;

    private static final ResourceLocation SPEC_CVL_PI_IV = id("cvl_pi_iv");
    private static final ResourceLocation SPEC_CA_KAPPA_IV = id("ca_kappa_iv");
    private static final ResourceLocation SPEC_DD_TAU_IV = id("dd_tau_iv");
    private static final ResourceLocation SPEC_SS_CHI_IV = id("ss_chi_iv");
    private static final ResourceLocation SPEC_AO_PSI_II = id("ao_psi_ii");

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_CLUSTER_KEY = "ClusterKey";
    private static final String TAG_NODE_TYPE = "NodeType";
    private static final String TAG_DRY_BOX = "DryBox";

    private final long clusterKey;
    private final DecisiveSubNodeType nodeType;
    private final @Nullable BoundingBox dryInteriorBox;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    private DecisiveSubIslandPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                   BlockPos origin, Rotation rotation,
                                   long clusterKey, DecisiveSubNodeType nodeType,
                                   @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, dryInteriorBox), origin);
        this.clusterKey = clusterKey;
        this.nodeType = nodeType;
        this.dryInteriorBox = dryInteriorBox;
    }

    public DecisiveSubIslandPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), tag, manager,
                tplId -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_DRY_BOX) ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX)) : null));
        this.clusterKey = tag.getLong(TAG_CLUSTER_KEY);
        this.nodeType = DecisiveSubNodeType.fromId(tag.getString(TAG_NODE_TYPE))
                .orElse(DecisiveSubNodeType.SUB_A_AIRFIELD);
        this.dryInteriorBox = tag.contains(TAG_DRY_BOX)
                ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX))
                : null;
    }

    public static DecisiveSubIslandPiece create(StructureTemplateManager manager, BlockPos centerBase,
                                                Rotation rotation, long clusterKey, DecisiveSubNodeType rawType) {
        DecisiveSubNodeType type = rawType != null ? rawType : DecisiveSubNodeType.SUB_A_AIRFIELD;
        ResourceLocation templateId = templateFor(type);
        BlockPos localPivot = pivotFor(type);
        BlockPos origin = MarineStructureHelper.anchoredOrigin(centerBase, localPivot, rotation);
        BoundingBox dryBox = computeDryInteriorBox(type, origin, rotation);
        return new DecisiveSubIslandPiece(manager, templateId, origin, rotation, clusterKey, type, dryBox);
    }

    public static ResourceLocation templateFor(DecisiveSubNodeType type) {
        return switch (type) {
            case SUB_A_AIRFIELD -> SUB_A_TEMPLATE;
            case SUB_B_FORTRESS -> SUB_B_TEMPLATE;
            case SUB_C_PORT -> SUB_C_TEMPLATE;
        };
    }

    public static BlockPos pivotFor(DecisiveSubNodeType type) {
        return switch (type) {
            case SUB_A_AIRFIELD -> new BlockPos(12, 0, 12);
            case SUB_B_FORTRESS -> new BlockPos(11, 0, 11);
            case SUB_C_PORT -> new BlockPos(11, 0, 13);
        };
    }

    private static @Nullable BoundingBox computeDryInteriorBox(DecisiveSubNodeType type, BlockPos origin, Rotation rotation) {
        if (type != DecisiveSubNodeType.SUB_A_AIRFIELD) {
            return null;
        }
        // Sub-A 西侧航空管制舰岛干室（含制图桌观测室）
        BlockPos c1 = origin.offset(new BlockPos(4, 4, 13).rotate(rotation));
        BlockPos c2 = origin.offset(new BlockPos(6, 11, 17).rotate(rotation));
        return BoundingBox.fromCorners(c1, c2);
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
        tag.putString(TAG_NODE_TYPE, this.nodeType.id());
        if (this.dryInteriorBox != null) {
            tag.putIntArray(TAG_DRY_BOX, MarineStructureHelper.encodeBox(this.dryInteriorBox));
        }
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        if ("decisive_relay_mount".equals(name)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            spawnRelayAndGarrison(level, pos, random);
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox structBox = this.boundingBox;
        int baseY = this.templatePosition.getY();
        int waterLevel = baseY + 3;
        long worldSeed = level.getSeed();

        // 1. 落副岛 .nbt 模板 + 斑块风化 + decisive_relay_mount 同源数据标记原地刷中继塔与守军
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        // 2. 百米深海复合基础：Sub-A / Sub-B 启用阶梯裙板 + 2×2 桩 + 12 格水平桁架；Sub-C 潜艇浮坞严守零海底长桩豁免！
        if (this.nodeType != DecisiveSubNodeType.SUB_C_PORT) {
            BoundingBox deckBox = new BoundingBox(
                    structBox.minX() + 1, baseY, structBox.minZ() + 1,
                    structBox.maxX() - 1, baseY, structBox.maxZ() - 1);
            MarineStructureHelper.extendDeepOceanPillars(
                    level, chunkBox, structBox, deckBox, baseY, waterLevel, MAX_STILT_DEPTH,
                    MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD402L),
                    MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
        }

        // 3. 破冰（保护登岸台阶与 Sub-C 9 格深潜入口）
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, waterLevel);

        // 4. 现役要塞克制战损（跑道、航标灯、钢格栅、石柱、光学测距横杆均受保护）
        MarineStructureHelper.applyTieredStructuralDecay(
                level, chunkBox, structBox, waterLevel, worldSeed,
                MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, Set.of());
    }

    private void spawnRelayAndGarrison(ServerLevelAccessor level, BlockPos relayMount, RandomSource random) {
        // 物理中继塔在和平模式下同样保留（DB05 契约）
        AbyssalFortressTurretEntity relay = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(level.getLevel());
        if (relay != null) {
            relay.moveTo(relayMount.getX() + 0.5, relayMount.getY(), relayMount.getZ() + 0.5,
                    random.nextFloat() * 360.0F, 0.0F);
            relay.finalizeSpawn(level, level.getCurrentDifficultyAt(relayMount), MobSpawnType.STRUCTURE, null);
            relay.applySpec(this.nodeType.specId(), true);
            relay.bindDecisiveSubNode(this.clusterKey, this.nodeType);
            relay.setPersistenceRequired();
            level.addFreshEntity(relay);
        }

        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        int seaY = this.templatePosition.getY() + 3;
        ResourceLocation[] specs = switch (this.nodeType) {
            case SUB_A_AIRFIELD -> new ResourceLocation[]{SPEC_CVL_PI_IV, SPEC_DD_TAU_IV, SPEC_DD_TAU_IV};
            case SUB_B_FORTRESS -> new ResourceLocation[]{SPEC_CA_KAPPA_IV, SPEC_DD_TAU_IV, SPEC_DD_TAU_IV};
            case SUB_C_PORT -> new ResourceLocation[]{SPEC_SS_CHI_IV, SPEC_SS_CHI_IV, SPEC_AO_PSI_II};
        };

        ChunkPos writeChunk = new ChunkPos(relayMount);
        int centerX = this.boundingBox.getCenter().getX();
        int centerZ = this.boundingBox.getCenter().getZ();
        int[][] fallbackDirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        for (int i = 0; i < specs.length; i++) {
            boolean isSub = specs[i].equals(SPEC_SS_CHI_IV);
            BlockPos spot = findClearGarrisonSpot(level, centerX, centerZ, seaY, isSub, writeChunk, i, random);
            double sx;
            double sz;
            if (spot != null) {
                sx = spot.getX() + 0.5;
                sz = spot.getZ() + 0.5;
            } else {
                int[] d = fallbackDirs[i % fallbackDirs.length];
                int rx = Math.max(15, this.boundingBox.getXSpan() / 2 + 3);
                int rz = Math.max(15, this.boundingBox.getZSpan() / 2 + 3);
                int candX = centerX + d[0] * rx;
                int candZ = centerZ + d[1] * rz;
                // 限制在当前可写 3×3 区块内，绝不越界写未加载区块
                int minWriteX = (writeChunk.x - 1) << 4;
                int maxWriteX = ((writeChunk.x + 2) << 4) - 1;
                int minWriteZ = (writeChunk.z - 1) << 4;
                int maxWriteZ = ((writeChunk.z + 2) << 4) - 1;
                sx = Math.clamp(candX, minWriteX + 1, maxWriteX - 1) + 0.5;
                sz = Math.clamp(candZ, minWriteZ + 1, maxWriteZ - 1) + 0.5;
            }
            double sy = isSub ? (seaY - 3.0) : (seaY + 0.1);
            AbyssalShipSpawner.spawnBySpec(
                    level, specs[i], new Vec3(sx, sy, sz), relayMount, MobSpawnType.STRUCTURE, i == 0, true);
        }
    }

    private @Nullable BlockPos findClearGarrisonSpot(ServerLevelAccessor level, int centerX, int centerZ,
                                                     int seaY, boolean submerged, ChunkPos writeChunk,
                                                     int index, RandomSource random) {
        double baseAngle = (Math.PI * 2.0 * index) / 3.0 + random.nextDouble() * 0.4;
        int[] radii = {16, 18, 20, 22};
        for (int r : radii) {
            for (int attempt = 0; attempt < 8; attempt++) {
                double ang = baseAngle + attempt * (Math.PI / 4.0);
                int wx = centerX + (int) Math.round(Math.cos(ang) * r);
                int wz = centerZ + (int) Math.round(Math.sin(ang) * r);
                if (Math.abs((wx >> 4) - writeChunk.x) > 1 || Math.abs((wz >> 4) - writeChunk.z) > 1) {
                    continue;
                }
                if (wx >= this.boundingBox.minX() - 2 && wx <= this.boundingBox.maxX() + 2
                        && wz >= this.boundingBox.minZ() - 2 && wz <= this.boundingBox.maxZ() + 2) {
                    continue;
                }
                if (MarineStructureHelper.isGarrisonWaterClear(level, wx, wz, seaY, submerged)) {
                    return new BlockPos(wx, seaY, wz);
                }
            }
        }
        return null;
    }
}
