package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

// 0.3.3 深海基地（深渊海域专属大型海陆空潜一体化要塞）：
// 核心堡垒（含水下密闭干室核心库 + 1 号 5x32 跑道 + 4 座固定高平两用炮位）+ 50% 第 2 平行跑道翼 + 重型机库 + 水下潜艇湿式洞库 + 重型泊位 + 水下反鱼雷防波堤。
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
        int minX = context.chunkPos().getMiddleBlockX() - checkSpan / 2;
        int minZ = context.chunkPos().getMiddleBlockZ() - checkSpan / 2;
        // 要求 9 点水深 >= 10 格，确保水下密闭干室核心库（seaLevel - 10 .. seaLevel - 3）完整悬立于深水而非埋进浅滩。
        if (!MarineStructureHelper.checkOpenSurfaceWater9Point(context, minX, minZ, checkSpan, checkSpan, 10)) {
            return Optional.empty();
        }

        int seaLevel = context.chunkGenerator().getSeaLevel();
        BlockPos coreOrigin = new BlockPos(context.chunkPos().getMiddleBlockX(), seaLevel - 10, context.chunkPos().getMiddleBlockZ());
        // 深海基地为活跃核心要塞，风化严格收敛在 0.28..0.38。
        float weathering = 0.28F + random.nextFloat() * 0.10F;

        return Optional.of(new GenerationStub(coreOrigin, builder ->
                assembleModularBase(builder, context.structureTemplateManager(), coreOrigin, rotation, weathering, random)));
    }

    public static void assembleModularBase(StructurePiecesBuilder builder,
                                           StructureTemplateManager manager,
                                           BlockPos coreOrigin,
                                           Rotation rotation,
                                           float weathering,
                                           RandomSource random) {
        builder.addPiece(new AbyssalBasePiece(
                manager, CORE_CITADEL, coreOrigin, rotation, AbyssalBasePiece.PieceRole.CORE_CITADEL, weathering));

        // 50% 概率启用第二条 5x32 平行跑道翼，实现 1-2 条大跑道的基地布局差异。
        if (random.nextBoolean()) {
            addWing(builder, manager, WING_RUNWAY_B, coreOrigin, new BlockPos(20, 0, 0),
                    rotation, AbyssalBasePiece.PieceRole.RUNWAY_B, weathering);
        }

        addWing(builder, manager, WING_HEAVY_HANGAR, coreOrigin, new BlockPos(-14, 0, 2),
                rotation, AbyssalBasePiece.PieceRole.HEAVY_HANGAR, weathering);

        ResourceLocation subPenId = SUB_PEN_WINGS.get(random.nextInt(SUB_PEN_WINGS.size()));
        addWing(builder, manager, subPenId, coreOrigin, new BlockPos(-14, 0, 18),
                rotation, AbyssalBasePiece.PieceRole.SUB_PEN, weathering);

        addWing(builder, manager, WING_BERTH_HEAVY, coreOrigin, new BlockPos(2, 0, -10),
                rotation, AbyssalBasePiece.PieceRole.HEAVY_BERTH, weathering);

        ResourceLocation baffleId = BAFFLE_WINGS.get(random.nextInt(BAFFLE_WINGS.size()));
        addWing(builder, manager, baffleId, coreOrigin, new BlockPos(2, 0, 34),
                rotation, AbyssalBasePiece.PieceRole.BAFFLE, weathering);
    }

    private static void addWing(StructurePiecesBuilder builder, StructureTemplateManager manager,
                                ResourceLocation templateId, BlockPos coreOrigin, BlockPos localOffset,
                                Rotation rotation, AbyssalBasePiece.PieceRole role, float weathering) {
        BlockPos wingOrigin = coreOrigin.offset(localOffset.rotate(rotation));
        builder.addPiece(new AbyssalBasePiece(manager, templateId, wingOrigin, rotation, role, weathering));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_BASE.get();
    }
}
