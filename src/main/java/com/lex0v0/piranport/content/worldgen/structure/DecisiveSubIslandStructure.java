package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.domain.world.StructureDensityMath;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

// 深海决战伴生副岛（Sub-A 深海机场 / Sub-B 深海要塞 / Sub-C 深海港口）：零跨结构扫描，与主岛共用轻量深海开阔水面判定。
public final class DecisiveSubIslandStructure extends Structure {
    public static final MapCodec<DecisiveSubIslandStructure> CODEC = simpleCodec(DecisiveSubIslandStructure::new);

    public DecisiveSubIslandStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        AbyssalCompanionPlacement cfg = AbyssalCompanionPlacement.findRegistered(context.registryAccess());
        Optional<DecisiveClusterMath.SubIslandAnchor> anchorOpt = AbyssalCompanionPlacement.resolveAnchor(
                context.seed(),
                context.chunkPos().x,
                context.chunkPos().z,
                cfg != null ? cfg.mainSpacing() : DecisiveClusterMath.DEFAULT_MAIN_SPACING,
                cfg != null ? cfg.mainSeparation() : DecisiveClusterMath.DEFAULT_MAIN_SEPARATION,
                cfg != null ? cfg.mainSalt() : DecisiveClusterMath.DEFAULT_MAIN_SALT,
                cfg != null ? cfg.configKey() : StructureDensityMath.KEY_DECISIVE_MAIN_ISLAND,
                cfg != null ? cfg.ringMinChunks() : DecisiveClusterMath.DEFAULT_RING_MIN_CHUNKS,
                cfg != null ? cfg.ringMaxChunks() : DecisiveClusterMath.DEFAULT_RING_MAX_CHUNKS);
        if (anchorOpt.isEmpty()) {
            return Optional.empty();
        }
        int cx = context.chunkPos().getMiddleBlockX();
        int cz = context.chunkPos().getMiddleBlockZ();
        int seaLevel = context.chunkGenerator().getSeaLevel();
        if (!MarineStructureHelper.checkOpenSurfaceWater(context, cx - 14, cz - 14, 28, 28, 6)) {
            return Optional.empty();
        }
        DecisiveClusterMath.SubIslandAnchor anchor = anchorOpt.get();
        BlockPos origin = new BlockPos(cx, seaLevel - 3, cz);
        Rotation rotation = Rotation.getRandom(context.random());
        var manager = context.structureTemplateManager();
        return Optional.of(new GenerationStub(origin, builder ->
                builder.addPiece(DecisiveSubIslandPiece.create(
                        manager, origin, rotation, anchor.clusterKey(), anchor.nodeType()))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.DECISIVE_SUB_ISLAND.get();
    }
}
