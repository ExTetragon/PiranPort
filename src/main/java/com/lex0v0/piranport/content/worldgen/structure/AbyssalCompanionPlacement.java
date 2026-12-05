package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.domain.world.StructureDensityMath;
import com.lex0v0.piranport.registry.ModStructurePlacementTypes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import org.jetbrains.annotations.Nullable;

// 零 Mixin 伴生副岛放置器：纯数学反算相邻 3×3 主岛网格单元，零区块加载、零幽灵副岛。
public final class AbyssalCompanionPlacement extends StructurePlacement {
    public static final MapCodec<AbyssalCompanionPlacement> CODEC = RecordCodecBuilder.<AbyssalCompanionPlacement>mapCodec(
            instance -> {
                var base = placementCodec(instance);
                return instance.group(
                        base.t1(),
                        base.t2(),
                        base.t3(),
                        base.t4(),
                        base.t5(),
                        Codec.intRange(4, 4096).fieldOf("main_spacing").forGetter(AbyssalCompanionPlacement::mainSpacing),
                        Codec.intRange(1, 4096).fieldOf("main_separation").forGetter(AbyssalCompanionPlacement::mainSeparation),
                        Codec.INT.fieldOf("main_salt").forGetter(AbyssalCompanionPlacement::mainSalt),
                        Codec.STRING.fieldOf("config_key").forGetter(AbyssalCompanionPlacement::configKey),
                        Codec.intRange(2, 64).fieldOf("ring_min_chunks").forGetter(AbyssalCompanionPlacement::ringMinChunks),
                        Codec.intRange(2, 64).fieldOf("ring_max_chunks").forGetter(AbyssalCompanionPlacement::ringMaxChunks)
                ).apply(instance, AbyssalCompanionPlacement::new);
            }
    ).validate(AbyssalCompanionPlacement::validate);

    private final int mainSpacing;
    private final int mainSeparation;
    private final int mainSalt;
    private final String configKey;
    private final int ringMinChunks;
    private final int ringMaxChunks;

    public AbyssalCompanionPlacement(Vec3i locateOffset,
                                     FrequencyReductionMethod frequencyReductionMethod,
                                     float frequency,
                                     int salt,
                                     Optional<ExclusionZone> exclusionZone,
                                     int mainSpacing,
                                     int mainSeparation,
                                     int mainSalt,
                                     String configKey,
                                     int ringMinChunks,
                                     int ringMaxChunks) {
        super(locateOffset, frequencyReductionMethod, frequency, salt, exclusionZone);
        this.mainSpacing = mainSpacing;
        this.mainSeparation = mainSeparation;
        this.mainSalt = mainSalt;
        this.configKey = configKey;
        this.ringMinChunks = ringMinChunks;
        this.ringMaxChunks = ringMaxChunks;
    }

    private static DataResult<AbyssalCompanionPlacement> validate(AbyssalCompanionPlacement p) {
        if (p.mainSpacing <= p.mainSeparation) {
            return DataResult.error(() -> "main_spacing must exceed main_separation");
        }
        if (p.ringMaxChunks < p.ringMinChunks) {
            return DataResult.error(() -> "ring_max_chunks must be >= ring_min_chunks");
        }
        if (p.configKey == null || p.configKey.isBlank()) {
            return DataResult.error(() -> "config_key must not be blank");
        }
        return DataResult.success(p);
    }

    public int mainSpacing() { return mainSpacing; }
    public int mainSeparation() { return mainSeparation; }
    public int mainSalt() { return mainSalt; }
    public String configKey() { return configKey; }
    public int ringMinChunks() { return ringMinChunks; }
    public int ringMaxChunks() { return ringMaxChunks; }

    public static final ResourceLocation SUB_ISLAND_SET_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_decisive_sub_island");

    public static @Nullable AbyssalCompanionPlacement findRegistered(RegistryAccess access) {
        if (access == null) return null;
        return access.registry(Registries.STRUCTURE_SET)
                .map(reg -> reg.get(SUB_ISLAND_SET_ID))
                .map(StructureSet::placement)
                .filter(AbyssalCompanionPlacement.class::isInstance)
                .map(AbyssalCompanionPlacement.class::cast)
                .orElse(null);
    }

    public static Optional<DecisiveClusterMath.SubIslandAnchor> resolveAnchor(
            long seed, int chunkX, int chunkZ,
            int mainSpacing, int mainSeparation, int mainSalt,
            String configKey, int ringMinChunks, int ringMaxChunks) {
        StructureDensityMath.EffectiveGrid grid = DecisiveClusterMath.effectiveMainGrid(
                mainSpacing, mainSeparation, Config.densityForConfigKey(configKey));
        if (!grid.enabled()) {
            return Optional.empty();
        }
        int effSpacing = grid.spacing();
        int effSeparation = grid.separation();
        int range = Math.max(1, effSpacing - effSeparation);
        int baseCellX = Math.floorDiv(chunkX, effSpacing);
        int baseCellZ = Math.floorDiv(chunkZ, effSpacing);

        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                int cellX = baseCellX + ox;
                int cellZ = baseCellZ + oz;
                ChunkPos mainAnchor = mainChunkForCell(seed, cellX, cellZ, effSpacing, range, mainSalt);
                var matched = DecisiveClusterMath.matchSubIsland(
                        seed, mainAnchor.x, mainAnchor.z, chunkX, chunkZ, ringMinChunks, ringMaxChunks);
                if (matched.isPresent()) {
                    return matched;
                }
            }
        }
        return Optional.empty();
    }

    public static ChunkPos mainChunkForCell(long seed, int cellX, int cellZ, int effSpacing, int range, int mainSalt) {
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureWithSalt(seed, cellX, cellZ, mainSalt);
        int dx = RandomSpreadType.LINEAR.evaluate(random, range);
        int dz = RandomSpreadType.LINEAR.evaluate(random, range);
        return new ChunkPos(cellX * effSpacing + dx, cellZ * effSpacing + dz);
    }

    @Override
    protected boolean isPlacementChunk(ChunkGeneratorStructureState structureState, int chunkX, int chunkZ) {
        return resolveAnchor(
                structureState.getLevelSeed(), chunkX, chunkZ,
                mainSpacing, mainSeparation, mainSalt,
                configKey, ringMinChunks, ringMaxChunks).isPresent();
    }

    @Override
    public StructurePlacementType<?> type() {
        return ModStructurePlacementTypes.ABYSSAL_COMPANION.get();
    }
}
