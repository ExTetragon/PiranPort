package com.lex0v0.piranport.content.worldgen.dimension;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import org.jetbrains.annotations.Nullable;

// 深海意志世界维度键、首批 3 核心群系键与跨维合法性判定工具。
public final class AbyssalDimensions {
    public static final ResourceKey<Level> ABYSSAL_WILL = ResourceKey.create(
            Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, AbyssalDimensionConstants.DIMENSION_PATH));

    public static final ResourceKey<DimensionType> ABYSSAL_WILL_TYPE = ResourceKey.create(
            Registries.DIMENSION_TYPE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, AbyssalDimensionConstants.DIMENSION_PATH));

    public static final ResourceKey<Biome> DARKTIDE_OCEAN = ResourceKey.create(
            Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, AbyssalDimensionConstants.BIOME_DARKTIDE_OCEAN));

    public static final ResourceKey<Biome> SHROUDED_FJORD = ResourceKey.create(
            Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, AbyssalDimensionConstants.BIOME_SHROUDED_FJORD));

    public static final ResourceKey<Biome> CRIMSON_TIDE_SEA = ResourceKey.create(
            Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, AbyssalDimensionConstants.BIOME_CRIMSON_TIDE_SEA));

    private AbyssalDimensions() {}

    public static boolean isAbyssalWill(@Nullable ResourceKey<Level> dimKey) {
        return ABYSSAL_WILL.equals(dimKey);
    }

    public static boolean isAbyssalWill(@Nullable Level level) {
        return level != null && isAbyssalWill(level.dimension());
    }

    public static boolean isSupportedPortalDimension(@Nullable ResourceKey<Level> dimKey) {
        return Level.OVERWORLD.equals(dimKey) || ABYSSAL_WILL.equals(dimKey);
    }

    public static boolean isSupportedHomingBuoyDimension(@Nullable ResourceKey<Level> dimKey) {
        return Level.OVERWORLD.equals(dimKey) || ABYSSAL_WILL.equals(dimKey);
    }

    public static @Nullable ResourceKey<Level> oppositePortalDimension(@Nullable ResourceKey<Level> dimKey) {
        if (Level.OVERWORLD.equals(dimKey)) {
            return ABYSSAL_WILL;
        }
        if (ABYSSAL_WILL.equals(dimKey)) {
            return Level.OVERWORLD;
        }
        return null;
    }

    public static boolean isAbyssalDimensionBiome(@Nullable Holder<Biome> biome) {
        if (biome == null) return false;
        return biome.is(DARKTIDE_OCEAN) || biome.is(SHROUDED_FJORD) || biome.is(CRIMSON_TIDE_SEA);
    }
}
