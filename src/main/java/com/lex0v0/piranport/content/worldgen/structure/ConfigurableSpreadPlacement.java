package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.world.StructureDensityMath;
import com.lex0v0.piranport.registry.ModStructurePlacementTypes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

// 零 Mixin 可配置二维密度结构放置器：继承 RandomSpreadStructurePlacement，支持 0.0 禁用与 0.25–4.0 面积反比缩放。
public final class ConfigurableSpreadPlacement extends RandomSpreadStructurePlacement {
    public static final MapCodec<ConfigurableSpreadPlacement> CODEC = RecordCodecBuilder.<ConfigurableSpreadPlacement>mapCodec(
            instance -> {
                var base = placementCodec(instance);
                return instance.group(
                        base.t1(),
                        base.t2(),
                        base.t3(),
                        base.t4(),
                        base.t5(),
                        Codec.intRange(0, 4096).fieldOf("spacing").forGetter(ConfigurableSpreadPlacement::baseSpacing),
                        Codec.intRange(0, 4096).fieldOf("separation").forGetter(ConfigurableSpreadPlacement::baseSeparation),
                        RandomSpreadType.CODEC.optionalFieldOf("spread_type", RandomSpreadType.LINEAR).forGetter(RandomSpreadStructurePlacement::spreadType),
                        Codec.STRING.fieldOf("config_key").forGetter(ConfigurableSpreadPlacement::configKey)
                ).apply(instance, ConfigurableSpreadPlacement::new);
            }
    ).validate(ConfigurableSpreadPlacement::validate);

    private final int baseSpacing;
    private final int baseSeparation;
    private final String configKey;

    public ConfigurableSpreadPlacement(Vec3i locateOffset,
                                       FrequencyReductionMethod frequencyReductionMethod,
                                       float frequency,
                                       int salt,
                                       Optional<ExclusionZone> exclusionZone,
                                       int spacing,
                                       int separation,
                                       RandomSpreadType spreadType,
                                       String configKey) {
        super(locateOffset, frequencyReductionMethod, frequency, salt, exclusionZone, spacing, separation, spreadType);
        this.baseSpacing = spacing;
        this.baseSeparation = separation;
        this.configKey = configKey;
    }

    private static DataResult<ConfigurableSpreadPlacement> validate(ConfigurableSpreadPlacement placement) {
        if (placement.baseSpacing <= placement.baseSeparation) {
            return DataResult.error(() -> "Spacing has to be larger than separation");
        }
        if (placement.configKey == null || placement.configKey.isBlank()) {
            return DataResult.error(() -> "config_key must not be blank");
        }
        return DataResult.success(placement);
    }

    public int baseSpacing() {
        return baseSpacing;
    }

    public int baseSeparation() {
        return baseSeparation;
    }

    public String configKey() {
        return configKey;
    }

    public StructureDensityMath.EffectiveGrid effectiveGrid() {
        return StructureDensityMath.computeEffectiveGrid(
                baseSpacing, baseSeparation, Config.densityForConfigKey(configKey));
    }

    public boolean isDensityEnabled() {
        return effectiveGrid().enabled();
    }

    public boolean hasExclusionZone() {
        return this.exclusionZone().isPresent();
    }

    @Override
    public int spacing() {
        return effectiveGrid().spacing();
    }

    @Override
    public int separation() {
        return effectiveGrid().separation();
    }

    @Override
    public ChunkPos getPotentialStructureChunk(long seed, int chunkX, int chunkZ) {
        StructureDensityMath.EffectiveGrid grid = effectiveGrid();
        int effSpacing = grid.spacing();
        int effSeparation = grid.separation();
        int cellX = Math.floorDiv(chunkX, effSpacing);
        int cellZ = Math.floorDiv(chunkZ, effSpacing);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureWithSalt(seed, cellX, cellZ, this.salt());
        int range = effSpacing - effSeparation;
        int dx = this.spreadType().evaluate(random, range);
        int dz = this.spreadType().evaluate(random, range);
        return new ChunkPos(cellX * effSpacing + dx, cellZ * effSpacing + dz);
    }

    @Override
    protected boolean isPlacementChunk(ChunkGeneratorStructureState structureState, int chunkX, int chunkZ) {
        if (!isDensityEnabled()) {
            return false;
        }
        ChunkPos pos = getPotentialStructureChunk(structureState.getLevelSeed(), chunkX, chunkZ);
        return pos.x == chunkX && pos.z == chunkZ;
    }

    @Override
    public StructurePlacementType<?> type() {
        return ModStructurePlacementTypes.CONFIGURABLE_SPREAD.get();
    }
}
