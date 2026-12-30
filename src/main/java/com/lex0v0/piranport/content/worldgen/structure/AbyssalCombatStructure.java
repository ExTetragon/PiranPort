package com.lex0v0.piranport.content.worldgen.structure;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;

/** All pieces for this chunk have run, including any failed placements and turret markers. */
abstract class AbyssalCombatStructure extends Structure {
    protected AbyssalCombatStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    public void afterPlace(WorldGenLevel level, StructureManager manager, ChunkGenerator generator, RandomSource random,
                           BoundingBox box, ChunkPos chunk, PiecesContainer pieces) {
        AbyssalPatrolData.placed(level.getLevel(), pieces.calculateBoundingBox(), chunk);
    }
}
