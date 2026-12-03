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

// 0.3.3 / 0.3.4 深海基地（深渊海域专属大型海陆空潜一体化要塞）：
// 四向居中锚定、紧凑 38x45 退台式重装堡垒 + 50% 第二平行跑道 + 水下干室护罩 + 显式连接边掩码与炮台数据标记。
public final class AbyssalBaseStructure extends Structure {
    public static final MapCodec<AbyssalBaseStructure> CODEC = simpleCodec(AbyssalBaseStructure::new);

    public static final ResourceLocation CORE_CITADEL = id("abyssal_base/core_citadel");
    public static final ResourceLocation WING_RUNWAY_B = id("abyssal_base/wing_runway_b");
    public static final ResourceLocation WING_HEAVY_HANGAR = id("abyssal_base/wing_heavy_hangar");
    public static final ResourceLocation WING_BERTH_HEAVY = id("abyssal_base/wing_berth_heavy");
    public static final List<ResourceLocation> SUB_PEN_WINGS = List.of(
            id("abyssal_base/wing_sub_pen_a"), id("abyssal_base/wing_sub_pen_b"));
    public static final List<ResourceLocation> BAFFLE_WINGS = List.of(
            id("abyssal_base/wing_baffle_a"), id("abyssal_base/wing_baffle_b"));

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public AbyssalBaseStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        Rotation rotation = Rotation.getRandom(random);
        int checkSpan = 48;
        int midX = context.chunkPos().getMiddleBlockX();
        int midZ = context.chunkPos().getMiddleBlockZ();
        int minX = midX - checkSpan / 2;
        int minZ = midZ - checkSpan / 2;
        // 要求 9 点水深 >= 10 格，确保水下密闭干室核心库完整悬立于深水。
        if (!MarineStructureHelper.checkOpenSurfaceWater9Point(context, minX, minZ, checkSpan, checkSpan, 10)) {
            return Optional.empty();
        }

        int seaLevel = context.chunkGenerator().getSeaLevel();
        BlockPos stubPos = new BlockPos(midX, seaLevel - 10, midZ);
        BlockPos coreOrigin = MarineStructureHelper.anchoredOrigin(
                stubPos, new BlockPos(6, 0, 16), rotation);
        float weathering = 0.28F + random.nextFloat() * 0.10F;

        return Optional.of(new GenerationStub(stubPos, builder ->
                assembleModularBase(builder, context.structureTemplateManager(), coreOrigin, rotation, weathering, random)));
    }

    public static void assembleModularBase(StructurePiecesBuilder builder,
                                           StructureTemplateManager manager,
                                           BlockPos coreOrigin,
                                           Rotation rotation,
                                           float weathering,
                                           RandomSource random) {
        boolean hasRunwayB = random.nextBoolean();
        List<AbyssalBasePiece> pieces = new ArrayList<>(6);

        Set<Direction> citadelConn = hasRunwayB
                ? MarineStructureHelper.rotatedHorizontalSides(rotation, Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH)
                : MarineStructureHelper.rotatedHorizontalSides(rotation, Direction.WEST, Direction.NORTH, Direction.SOUTH);
        pieces.add(new AbyssalBasePiece(
                manager, CORE_CITADEL, coreOrigin, rotation, AbyssalBasePiece.PieceRole.CORE_CITADEL, weathering, citadelConn));

        if (hasRunwayB) {
            pieces.add(makeWing(manager, WING_RUNWAY_B, coreOrigin, new BlockPos(18, 0, 0),
                    rotation, AbyssalBasePiece.PieceRole.RUNWAY_B, weathering, Direction.WEST));
        }

        pieces.add(makeWing(manager, WING_HEAVY_HANGAR, coreOrigin, new BlockPos(-12, 0, 0),
                rotation, AbyssalBasePiece.PieceRole.HEAVY_HANGAR, weathering, Direction.EAST));

        ResourceLocation subPenId = SUB_PEN_WINGS.get(random.nextInt(SUB_PEN_WINGS.size()));
        pieces.add(makeWing(manager, subPenId, coreOrigin, new BlockPos(-12, 0, 17),
                rotation, AbyssalBasePiece.PieceRole.SUB_PEN, weathering, Direction.EAST, Direction.WEST));

        pieces.add(makeWing(manager, WING_BERTH_HEAVY, coreOrigin, new BlockPos(1, 0, -6),
                rotation, AbyssalBasePiece.PieceRole.HEAVY_BERTH, weathering, Direction.SOUTH));

        ResourceLocation baffleId = BAFFLE_WINGS.get(random.nextInt(BAFFLE_WINGS.size()));
        pieces.add(makeWing(manager, baffleId, coreOrigin, new BlockPos(1, 0, 34),
                rotation, AbyssalBasePiece.PieceRole.BAFFLE, weathering, Direction.NORTH));

        BoundingBox totalBox = BoundingBox.encapsulatingBoxes(pieces.stream().map(AbyssalBasePiece::getBoundingBox).toList())
                .orElse(pieces.getFirst().getBoundingBox());
        for (AbyssalBasePiece piece : pieces) {
            piece.setTotalBox(totalBox);
            builder.addPiece(piece);
        }
    }

    private static AbyssalBasePiece makeWing(StructureTemplateManager manager, ResourceLocation templateId,
                                           BlockPos coreOrigin, BlockPos localOffset, Rotation rotation,
                                           AbyssalBasePiece.PieceRole role, float weathering,
                                           Direction... localConnectedSides) {
        BlockPos wingOrigin = coreOrigin.offset(localOffset.rotate(rotation));
        Set<Direction> conn = MarineStructureHelper.rotatedHorizontalSides(rotation, localConnectedSides);
        return new AbyssalBasePiece(manager, templateId, wingOrigin, rotation, role, weathering, conn);
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_BASE.get();
    }
}
