package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

// 0.3.2 海上前哨站结构：轻量化多片拼装（2 套 4x32 跑道核心主片 × 塔台/机库/泊位双变体侧翼），9 点开阔深水预检。
public final class AbyssalOutpostStructure extends Structure {
    public static final MapCodec<AbyssalOutpostStructure> CODEC = simpleCodec(AbyssalOutpostStructure::new);

    public static final ResourceLocation CORE_PIER = id("abyssal_outpost/runway_pier");
    public static final ResourceLocation CORE_QUAY = id("abyssal_outpost/runway_quay");
    public static final List<ResourceLocation> TOWER_WINGS = List.of(
            id("abyssal_outpost/wing_tower_a"), id("abyssal_outpost/wing_tower_b"));
    public static final List<ResourceLocation> HANGAR_WINGS = List.of(
            id("abyssal_outpost/wing_hangar_a"), id("abyssal_outpost/wing_hangar_b"));
    public static final List<ResourceLocation> BERTH_WINGS = List.of(
            id("abyssal_outpost/wing_berth_a"), id("abyssal_outpost/wing_berth_b"));
    public static final List<ResourceLocation> LANDGATE_WINGS = List.of(
            id("abyssal_outpost/wing_landgate_a"), id("abyssal_outpost/wing_landgate_b"));

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public AbyssalOutpostStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        boolean pierLayout = random.nextBoolean();
        Rotation rotation = Rotation.getRandom(random);
        int checkSpan = 36;
        int minX = context.chunkPos().getMiddleBlockX() - checkSpan / 2;
        int minZ = context.chunkPos().getMiddleBlockZ() - checkSpan / 2;
        if (!MarineStructureHelper.checkOpenSurfaceWater9Point(context, minX, minZ, checkSpan, checkSpan, 3)) {
            return Optional.empty();
        }

        int seaLevel = context.chunkGenerator().getSeaLevel();
        BlockPos coreOrigin = new BlockPos(context.chunkPos().getMiddleBlockX(), seaLevel - 1, context.chunkPos().getMiddleBlockZ());
        Direction seaward = rotation.rotate(Direction.SOUTH);
        // 单座前哨站随机新旧度（0.45 ± 0.15 -> 0.30..0.60），打破千篇一律的统一磨损感。
        float ageStrength = 0.30F + random.nextFloat() * 0.30F;

        return Optional.of(new GenerationStub(coreOrigin, builder ->
                assembleModularOutpost(builder, context.structureTemplateManager(), coreOrigin, rotation,
                        pierLayout, false, seaward, ageStrength, random)));
    }

    // 海上版与沿海版共享的多片拼装核心：所有侧翼均用 BlockPos#rotate(rotation) 严格对齐主片拼缝。
    public static void assembleModularOutpost(StructurePiecesBuilder builder,
                                              StructureTemplateManager manager,
                                              BlockPos coreOrigin,
                                              Rotation rotation,
                                              boolean pierLayout,
                                              boolean coastal,
                                              Direction seaward,
                                              float ageStrength,
                                              RandomSource random) {
        ResourceLocation coreId = pierLayout ? CORE_PIER : CORE_QUAY;
        ResourceLocation towerId = TOWER_WINGS.get(random.nextInt(TOWER_WINGS.size()));
        ResourceLocation hangarId = HANGAR_WINGS.get(random.nextInt(HANGAR_WINGS.size()));
        ResourceLocation berthId = BERTH_WINGS.get(random.nextInt(BERTH_WINGS.size()));

        builder.addPiece(new AbyssalOutpostPiece(
                manager, coreId, coreOrigin, rotation,
                AbyssalOutpostPiece.PieceRole.CORE_RUNWAY, coastal, seaward, ageStrength));

        if (pierLayout) {
            // 突堤直伸型（core: 10x8x34）：西接塔台、东接机库、东海侧接登岸泊位、沿海北背侧接陆路大门。
            addWing(builder, manager, towerId, coreOrigin, new BlockPos(-9, 0, 1), rotation,
                    AbyssalOutpostPiece.PieceRole.COMMAND_TOWER, coastal, seaward, ageStrength);
            addWing(builder, manager, hangarId, coreOrigin, new BlockPos(10, 0, 1), rotation,
                    AbyssalOutpostPiece.PieceRole.HANGAR, coastal, seaward, ageStrength);
            addWing(builder, manager, berthId, coreOrigin, new BlockPos(10, 0, 15), rotation,
                    AbyssalOutpostPiece.PieceRole.BERTH, coastal, seaward, ageStrength);
            if (coastal) {
                ResourceLocation gateId = LANDGATE_WINGS.get(random.nextInt(LANDGATE_WINGS.size()));
                addWing(builder, manager, gateId, coreOrigin, new BlockPos(-1, 0, -6), rotation,
                        AbyssalOutpostPiece.PieceRole.LAND_GATE, true, seaward, ageStrength);
            }
        } else {
            // 平行海堤型（core: 34x8x10）：北接塔台与机库、南海侧接登岸泊位、沿海东北侧接陆路大门。
            addWing(builder, manager, towerId, coreOrigin, new BlockPos(3, 0, -9), rotation,
                    AbyssalOutpostPiece.PieceRole.COMMAND_TOWER, coastal, seaward, ageStrength);
            addWing(builder, manager, hangarId, coreOrigin, new BlockPos(14, 0, -11), rotation,
                    AbyssalOutpostPiece.PieceRole.HANGAR, coastal, seaward, ageStrength);
            addWing(builder, manager, berthId, coreOrigin, new BlockPos(12, 0, 10), rotation,
                    AbyssalOutpostPiece.PieceRole.BERTH, coastal, seaward, ageStrength);
            if (coastal) {
                ResourceLocation gateId = LANDGATE_WINGS.get(random.nextInt(LANDGATE_WINGS.size()));
                addWing(builder, manager, gateId, coreOrigin, new BlockPos(25, 0, -6), rotation,
                        AbyssalOutpostPiece.PieceRole.LAND_GATE, true, seaward, ageStrength);
            }
        }
    }

    private static void addWing(StructurePiecesBuilder builder, StructureTemplateManager manager,
                                ResourceLocation templateId, BlockPos coreOrigin, BlockPos localOffset,
                                Rotation rotation, AbyssalOutpostPiece.PieceRole role,
                                boolean coastal, Direction seaward, float ageStrength) {
        BlockPos wingOrigin = coreOrigin.offset(localOffset.rotate(rotation));
        builder.addPiece(new AbyssalOutpostPiece(
                manager, templateId, wingOrigin, rotation, role, coastal, seaward, ageStrength));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_OUTPOST.get();
    }
}
