package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

// 深海决战主岛（深海要塞环湾）：5 片程序化开放环湾（中心 11×11 信标台 + 四斜角 22×22 防波堤炮台基座，四正 16 格航道，半径 26 格开阔内湾）。
public final class DecisiveMainIslandStructure extends Structure {
    public static final MapCodec<DecisiveMainIslandStructure> CODEC = simpleCodec(DecisiveMainIslandStructure::new);

    public DecisiveMainIslandStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int cx = context.chunkPos().getMiddleBlockX();
        int cz = context.chunkPos().getMiddleBlockZ();
        int seaLevel = context.chunkGenerator().getSeaLevel();

        // 中心 56x56 开阔深水校验（水深 >= 8 格），确保 42 格环湾与四向深水航道无地形截断。
        if (!MarineStructureHelper.checkOpenSurfaceWater(context, cx - 28, cz - 28, 56, 56, 8)) {
            return Optional.empty();
        }

        long clusterKey = DecisiveClusterMath.packClusterKey(context.chunkPos().x, context.chunkPos().z);
        int commandQuad = Math.floorMod(Long.hashCode(context.seed() ^ clusterKey), 4);
        BlockPos origin = new BlockPos(cx, seaLevel - 3, cz);
        var manager = context.structureTemplateManager();
        return Optional.of(new GenerationStub(origin, builder -> {
            builder.addPiece(DecisiveMainIslandPiece.hub(manager, origin, clusterKey));
            for (int quad = 0; quad < 4; quad++) {
                builder.addPiece(DecisiveMainIslandPiece.breakwater(
                        manager, origin, clusterKey, quad, quad == commandQuad));
            }
        }));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.DECISIVE_MAIN_ISLAND.get();
    }
}
