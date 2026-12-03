package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

// 0.3.2 / 0.3.4 海上前哨站结构：轻量化多片拼装（2 套跑道核心 × 塔台/机库/泊位双变体侧翼），四向居中锚点与显式连接边掩码。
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
        int midX = context.chunkPos().getMiddleBlockX();
        int midZ = context.chunkPos().getMiddleBlockZ();
        int minX = midX - checkSpan / 2;
        int minZ = midZ - checkSpan / 2;
        if (MarineStructureHelper.isNearStructureSet(context, id("abyssal_portal_ruin"), 2)) {
            return Optional.empty();
        }
        if (!MarineStructureHelper.checkOpenSurfaceWater9Point(context, minX, minZ, checkSpan, checkSpan, 3)) {
            return Optional.empty();
        }

        int seaLevel = context.chunkGenerator().getSeaLevel();
        BlockPos stubPos = new BlockPos(midX, seaLevel - 1, midZ);
        BlockPos localCenter = pierLayout ? new BlockPos(5, 0, 17) : new BlockPos(17, 0, 5);
        BlockPos coreOrigin = MarineStructureHelper.anchoredOrigin(stubPos, localCenter, rotation);
        Direction seaward = rotation.rotate(Direction.SOUTH);
        float ageStrength = 0.30F + random.nextFloat() * 0.30F;

        return Optional.of(new GenerationStub(stubPos, builder ->
                assembleModularOutpost(builder, context.structureTemplateManager(), coreOrigin, rotation,
                        pierLayout, false, seaward, ageStrength, random)));
    }

    // 海上版与沿海版共享的多片拼装核心：所有侧翼精确贴缝并写入显式连接边掩码及全结构总外包盒 totalBox。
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
        ResourceLocation hangarId = HANGAR_WINGS.get(pierLayout ? 0 : 1);
        ResourceLocation berthId = BERTH_WINGS.get(random.nextInt(BERTH_WINGS.size()));

        List<AbyssalOutpostPiece> pieces = new ArrayList<>(5);

        if (pierLayout) {
            Set<Direction> coreConn = coastal
                    ? MarineStructureHelper.rotatedHorizontalSides(rotation, Direction.WEST, Direction.EAST, Direction.NORTH)
                    : MarineStructureHelper.rotatedHorizontalSides(rotation, Direction.WEST, Direction.EAST);
            pieces.add(new AbyssalOutpostPiece(
                    manager, coreId, coreOrigin, rotation,
                    AbyssalOutpostPiece.PieceRole.CORE_RUNWAY, coastal, seaward, ageStrength, coreConn));
            pieces.add(makeWing(manager, towerId, coreOrigin, new BlockPos(-9, 0, 1), rotation,
                    AbyssalOutpostPiece.PieceRole.COMMAND_TOWER, coastal, seaward, ageStrength, Direction.EAST));
            pieces.add(makeWing(manager, hangarId, coreOrigin, new BlockPos(10, 0, 1), rotation,
                    AbyssalOutpostPiece.PieceRole.HANGAR, coastal, seaward, ageStrength, Direction.WEST));
            pieces.add(makeWing(manager, berthId, coreOrigin, new BlockPos(10, 0, 15), rotation,
                    AbyssalOutpostPiece.PieceRole.BERTH, coastal, seaward, ageStrength, Direction.WEST));
            if (coastal) {
                ResourceLocation gateId = LANDGATE_WINGS.get(random.nextInt(LANDGATE_WINGS.size()));
                pieces.add(makeWing(manager, gateId, coreOrigin, new BlockPos(-1, 0, -6), rotation,
                        AbyssalOutpostPiece.PieceRole.LAND_GATE, true, seaward, ageStrength, Direction.SOUTH));
            }
        } else {
            Set<Direction> coreConn = MarineStructureHelper.rotatedHorizontalSides(rotation, Direction.NORTH, Direction.SOUTH);
            pieces.add(new AbyssalOutpostPiece(
                    manager, coreId, coreOrigin, rotation,
                    AbyssalOutpostPiece.PieceRole.CORE_RUNWAY, coastal, seaward, ageStrength, coreConn));
            pieces.add(makeWing(manager, towerId, coreOrigin, new BlockPos(3, 0, -9), rotation,
                    AbyssalOutpostPiece.PieceRole.COMMAND_TOWER, coastal, seaward, ageStrength, Direction.SOUTH));
            if (coastal) {
                pieces.add(makeWing(manager, hangarId, coreOrigin, new BlockPos(14, 0, -11), rotation,
                        AbyssalOutpostPiece.PieceRole.HANGAR, true, seaward, ageStrength, Direction.SOUTH, Direction.EAST));
            } else {
                pieces.add(makeWing(manager, hangarId, coreOrigin, new BlockPos(14, 0, -11), rotation,
                        AbyssalOutpostPiece.PieceRole.HANGAR, false, seaward, ageStrength, Direction.SOUTH));
            }
            pieces.add(makeWing(manager, berthId, coreOrigin, new BlockPos(12, 0, 10), rotation,
                    AbyssalOutpostPiece.PieceRole.BERTH, coastal, seaward, ageStrength, Direction.NORTH));
            if (coastal) {
                ResourceLocation gateId = LANDGATE_WINGS.get(random.nextInt(LANDGATE_WINGS.size()));
                pieces.add(makeWing(manager, gateId, coreOrigin, new BlockPos(25, 0, -6), rotation,
                        AbyssalOutpostPiece.PieceRole.LAND_GATE, true, seaward, ageStrength, Direction.SOUTH, Direction.WEST));
            }
        }

        BoundingBox totalBox = BoundingBox.encapsulatingBoxes(pieces.stream().map(AbyssalOutpostPiece::getBoundingBox).toList())
                .orElse(pieces.getFirst().getBoundingBox());
        for (AbyssalOutpostPiece piece : pieces) {
            piece.setTotalBox(totalBox);
            builder.addPiece(piece);
        }
    }

    private static AbyssalOutpostPiece makeWing(StructureTemplateManager manager, ResourceLocation templateId,
                                              BlockPos coreOrigin, BlockPos localOffset, Rotation rotation,
                                              AbyssalOutpostPiece.PieceRole role, boolean coastal, Direction seaward,
                                              float ageStrength, Direction... localConnectedSides) {
        BlockPos wingOrigin = coreOrigin.offset(localOffset.rotate(rotation));
        Set<Direction> conn = MarineStructureHelper.rotatedHorizontalSides(rotation, localConnectedSides);
        return new AbyssalOutpostPiece(manager, templateId, wingOrigin, rotation, role, coastal, seaward, ageStrength, conn);
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_OUTPOST.get();
    }
}
