package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

// 0.3.2 沿海前哨站结构：扩大近岸候选带 + 零强载海岸线局部贴岸吸附 + 自动朝海定向，并挂载陆侧岗亭挡土墙与向海扇区驻军。
public final class AbyssalCoastalOutpostStructure extends Structure {
    public static final MapCodec<AbyssalCoastalOutpostStructure> CODEC = simpleCodec(AbyssalCoastalOutpostStructure::new);

    public AbyssalCoastalOutpostStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        boolean pierLayout = random.nextBoolean();
        int fpX = pierLayout ? 10 : 34;
        int fpZ = pierLayout ? 34 : 10;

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
        // 突堤型让陆侧端贴近海岸锚点并把 32 格跑道笔直探入深海；平行型直接沿水陆交界线铺开。
        BlockPos coreOrigin = pierLayout
                ? placement.origin().offset(new BlockPos(0, 0, -4).rotate(placement.rotation()))
                : placement.origin();
        float ageStrength = 0.30F + random.nextFloat() * 0.30F;

        return Optional.of(new GenerationStub(coreOrigin, builder ->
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
