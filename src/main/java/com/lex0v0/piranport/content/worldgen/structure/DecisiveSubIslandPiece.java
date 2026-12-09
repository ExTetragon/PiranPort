package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 决战伴生副岛模块化 .nbt 模板片（Pack 4 重制）：Sub-A 深海机场、Sub-B 岸防要塞、Sub-C 潜艇浮坞（零海底长桩豁免）。
public final class DecisiveSubIslandPiece extends AbstractAbyssalTemplatePiece {
    public static final ResourceLocation SUB_A_TEMPLATE = modId("abyssal_decisive/sub_a_airfield");
    public static final ResourceLocation SUB_B_TEMPLATE = modId("abyssal_decisive/sub_b_fortress");
    public static final ResourceLocation SUB_C_TEMPLATE = modId("abyssal_decisive/sub_c_port");

    private static final int MAX_STILT_DEPTH = 112;
    private static final float WEATHERING_STRENGTH = 0.28F;
    private static final ResourceLocation SPEC_CVL_PI_IV = modId("cvl_pi_iv");
    private static final ResourceLocation SPEC_CA_KAPPA_IV = modId("ca_kappa_iv");
    private static final ResourceLocation SPEC_DD_TAU_IV = modId("dd_tau_iv");
    private static final ResourceLocation SPEC_SS_CHI_IV = modId("ss_chi_iv");
    private static final ResourceLocation SPEC_AO_PSI_II = modId("ao_psi_ii");
    private static final String TAG_NODE_TYPE = "NodeType";
    private static final int[][] FALLBACK_DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[] GARRISON_RADII = {16, 18, 20, 22};

    private final long clusterKey;
    private final DecisiveSubNodeType nodeType;
    private final @Nullable BoundingBox dryInteriorBox;

    private DecisiveSubIslandPiece(StructureTemplateManager manager, ResourceLocation templateId,
                                   BlockPos origin, Rotation rotation,
                                   long clusterKey, DecisiveSubNodeType nodeType,
                                   @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), manager, templateId, origin,
                standardSettings(rotation, AbyssalMarineWeatheringProcessor.of(WEATHERING_STRENGTH, dryInteriorBox)));
        this.clusterKey = clusterKey;
        this.nodeType = nodeType;
        this.dryInteriorBox = dryInteriorBox;
    }

    public DecisiveSubIslandPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.DECISIVE_SUB_ISLAND.get(), manager, tag,
                tplId -> standardSettings(readRotation(tag),
                        AbyssalMarineWeatheringProcessor.of(WEATHERING_STRENGTH, readOptionalBox(tag, TAG_DRY_BOX))));
        this.clusterKey = tag.getLong(TAG_CLUSTER_KEY);
        this.nodeType = DecisiveSubNodeType.fromId(tag.getString(TAG_NODE_TYPE))
                .orElse(DecisiveSubNodeType.SUB_A_AIRFIELD);
        this.dryInteriorBox = readOptionalBox(tag, TAG_DRY_BOX);
    }

    public static DecisiveSubIslandPiece create(StructureTemplateManager manager, BlockPos centerBase,
                                                Rotation rotation, long clusterKey, DecisiveSubNodeType rawType) {
        DecisiveSubNodeType type = rawType != null ? rawType : DecisiveSubNodeType.SUB_A_AIRFIELD;
        BlockPos origin = MarineStructureHelper.anchoredOrigin(centerBase, pivotFor(type), rotation);
        BoundingBox dryBox = type == DecisiveSubNodeType.SUB_A_AIRFIELD
                ? rotatedLocalBox(origin, rotation, 4, 4, 13, 6, 11, 17)
                : null;
        return new DecisiveSubIslandPiece(manager, templateFor(type), origin, rotation, clusterKey, type, dryBox);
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

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putLong(TAG_CLUSTER_KEY, this.clusterKey);
        tag.putString(TAG_NODE_TYPE, this.nodeType.id());
        writeOptionalBox(tag, TAG_DRY_BOX, this.dryInteriorBox);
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

        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);
        if (this.nodeType != DecisiveSubNodeType.SUB_C_PORT) {
            MarineStructureHelper.extendDeepOceanPillars(
                    level, chunkBox, structBox, flatInsetDeckBox(structBox, baseY), baseY, waterLevel, MAX_STILT_DEPTH,
                    MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD402L),
                    MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS, true);
        }
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, waterLevel);
        MarineStructureHelper.applyTieredStructuralDecay(
                level, chunkBox, structBox, waterLevel, worldSeed,
                MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, Set.of());
    }

    private void spawnRelayAndGarrison(ServerLevelAccessor level, BlockPos relayMount, RandomSource random) {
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
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;

        int seaY = this.templatePosition.getY() + 3;
        DecisiveBossVariant variant = DecisiveBossVariant.forCluster(level.getLevel().getSeed(), this.clusterKey);
        ResourceLocation[] specs = switch (variant) {
            case PACHINA -> switch (this.nodeType) {
                case SUB_A_AIRFIELD -> new ResourceLocation[]{SPEC_CVL_PI_IV, modId("cl_eta_iii"), modId("dd_beta_iii")};
                case SUB_B_FORTRESS -> new ResourceLocation[]{SPEC_CA_KAPPA_IV, modId("dd_beta_iv"), SPEC_DD_TAU_IV};
                case SUB_C_PORT -> new ResourceLocation[]{SPEC_SS_CHI_IV, modId("dd_delta_iii"), SPEC_AO_PSI_II};
            };
            case SHINANO -> switch (this.nodeType) {
                case SUB_A_AIRFIELD -> new ResourceLocation[]{SPEC_CVL_PI_IV, modId("cl_eta_iv"), SPEC_DD_TAU_IV};
                case SUB_B_FORTRESS -> new ResourceLocation[]{SPEC_CA_KAPPA_IV, modId("cl_eta_iii"), modId("dd_beta_iii")};
                case SUB_C_PORT -> new ResourceLocation[]{modId("cl_eta_iii"), SPEC_SS_CHI_IV, SPEC_AO_PSI_II};
            };
            case ERIKA -> switch (this.nodeType) {
                case SUB_A_AIRFIELD -> new ResourceLocation[]{modId("cvl_omicron_iii"), modId("dd_delta_iv"), SPEC_SS_CHI_IV};
                case SUB_B_FORTRESS -> new ResourceLocation[]{modId("cl_zeta_iii"), modId("dd_delta_iv"), modId("dd_beta_iii")};
                case SUB_C_PORT -> new ResourceLocation[]{SPEC_SS_CHI_IV, SPEC_SS_CHI_IV, SPEC_AO_PSI_II};
            };
        };

        ChunkPos writeChunk = new ChunkPos(relayMount);
        int centerX = this.boundingBox.getCenter().getX();
        int centerZ = this.boundingBox.getCenter().getZ();
        int minWriteX = ((writeChunk.x - 1) << 4) + 1;
        int maxWriteX = ((writeChunk.x + 2) << 4) - 2;
        int minWriteZ = ((writeChunk.z - 1) << 4) + 1;
        int maxWriteZ = ((writeChunk.z + 2) << 4) - 2;

        for (int i = 0; i < specs.length; i++) {
            boolean isSub = specs[i].getPath().startsWith("ss_");
            BlockPos spot = findClearGarrisonSpot(level, centerX, centerZ, seaY, isSub, writeChunk, i, random);
            double sx;
            double sz;
            if (spot != null) {
                sx = spot.getX() + 0.5;
                sz = spot.getZ() + 0.5;
            } else {
                int[] d = FALLBACK_DIRS[i % FALLBACK_DIRS.length];
                int rx = Math.max(15, this.boundingBox.getXSpan() / 2 + 3);
                int rz = Math.max(15, this.boundingBox.getZSpan() / 2 + 3);
                sx = Math.clamp(centerX + d[0] * rx, minWriteX, maxWriteX) + 0.5;
                sz = Math.clamp(centerZ + d[1] * rz, minWriteZ, maxWriteZ) + 0.5;
            }
            AbyssalShipSpawner.spawnBySpec(level, specs[i],
                    new Vec3(sx, isSub ? (seaY - 3.0) : (seaY + 0.1), sz),
                    relayMount, MobSpawnType.STRUCTURE, i == 0, true);
        }
    }

    private @Nullable BlockPos findClearGarrisonSpot(ServerLevelAccessor level, int centerX, int centerZ,
                                                     int seaY, boolean submerged, ChunkPos writeChunk,
                                                     int index, RandomSource random) {
        double baseAngle = (Math.PI * 2.0 * index) / 3.0 + random.nextDouble() * 0.4;
        for (int r : GARRISON_RADII) {
            for (int attempt = 0; attempt < 8; attempt++) {
                double ang = baseAngle + attempt * (Math.PI / 4.0);
                int wx = centerX + (int) Math.round(Math.cos(ang) * r);
                int wz = centerZ + (int) Math.round(Math.sin(ang) * r);
                if (isValidGarrisonSpot(level, this.boundingBox, wx, wz, seaY, submerged, writeChunk, null)) {
                    return new BlockPos(wx, seaY, wz);
                }
            }
        }
        return null;
    }
}
