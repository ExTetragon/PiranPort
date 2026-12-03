package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

// 0.3.2 / 0.3.4 沿海前哨站结构：扩大近岸候选带 + 局部贴岸锚点反推四向旋转对称 + 陆侧护坡与向海扇区驻军。
public final class AbyssalCoastalOutpostStructure extends Structure {
    public static final MapCodec<AbyssalCoastalOutpostStructure> CODEC = simpleCodec(AbyssalCoastalOutpostStructure::new);
    private static final ResourceLocation SET_SUPPLY_STATION = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_supply_station");
    private static final ResourceLocation SET_PORTAL_RUIN = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_portal_ruin");

    public AbyssalCoastalOutpostStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (MarineStructureHelper.isNearStructureSet(context, SET_SUPPLY_STATION, 2)
                || MarineStructureHelper.isNearStructureSet(context, SET_PORTAL_RUIN, 2)) {
            return Optional.empty();
        }
        RandomSource random = context.random();
        boolean pierLayout = random.nextBoolean();
        int fpX = pierLayout ? 28 : 34;
        int fpZ = pierLayout ? 34 : 20;

        Optional<MarineStructureHelper.CoastalPlacement> placementOpt = MarineStructureHelper.findCoastalPlacement(
                context,
                context.chunkPos().getMiddleBlockX(),
                context.chunkPos().getMiddleBlockZ(),
                fpX,
                fpZ);
        if (placementOpt.isEmpty()) {
            return Optional.empty();
        }

        MarineStructureHelper.CoastalPlacement placement = placementOpt.get();
        // 统一按模板局部水陆交界锚点反推世界原点，确保四向旋转下突堤 4 格上岸、30 格笔直探海，平行型居中贴岸。
        BlockPos localAnchor = pierLayout ? new BlockPos(5, 0, 4) : new BlockPos(17, 0, 5);
        BlockPos coreOrigin = MarineStructureHelper.anchoredOrigin(placement.origin(), localAnchor, placement.rotation());
        float ageStrength = 0.30F + random.nextFloat() * 0.30F;

        return Optional.of(new GenerationStub(placement.origin(), builder ->
                AbyssalOutpostStructure.assembleModularOutpost(
                        builder,
                        context.structureTemplateManager(),
                        coreOrigin,
                        placement.rotation(),
                        pierLayout,
                        true,
                        placement.seawardDirection(),
                        ageStrength,
                        random)));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_COASTAL_OUTPOST.get();
    }
}
