package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.block.AbyssalStonePillarBlock;
import com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity;
import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModFluids;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

// 主世界海洋与沿海建筑共享放置与地形后处理底座（0.3.4 美学与工程契约重构）：
// 覆盖模板局部锚点四向反推、零强载开阔水域与沿海定向、局部陆侧护坡、动态石岸净空、四级时代沉箱支柱、
// 片级确定性跨区块战损与 16 格按材落屑、连接边保护、温暖/冰冻/深渊群系覆层及避让泊位的漂浮残骸。

// 海洋结构破损演化、群系适配、漂浮残骸与战利品容器绑定模块。
final class MarineDecayAndBiomeSupport {
    private MarineDecayAndBiomeSupport() {}

    static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  RandomSource random, MarineStructureHelper.DecayProfile profile) {
        applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel, 0L, profile, Set.of());
    }

    static void applyTieredStructuralDecay(WorldGenLevel level, BoundingBox chunkBox,
                                                  BoundingBox structBox, int seaLevel,
                                                  long worldSeed, MarineStructureHelper.DecayProfile profile,
                                                  Set<Direction> connectedWorldSides) {
        RandomSource nibbleRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x11A5L);
        RandomSource breachRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x22B6L);
        RandomSource pitRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x33C7L);
        RandomSource scorchRng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x44D8L);

        applyEdgeNibbling(level, chunkBox, structBox, seaLevel, nibbleRng, profile.edgeNibbleChance, connectedWorldSides);
        applyRoofBreachAndRubble(level, chunkBox, structBox, seaLevel + 2, breachRng, profile.roofBreachCount);
        if (profile.deckPitCount > 0) {
            applyDeckCollapsePit(level, chunkBox, structBox, seaLevel, pitRng, profile.deckPitCount);
        }
        if (profile.scorchHotspotCount > 0) {
            applyScorchHotspots(level, chunkBox, structBox, seaLevel, scorchRng, profile.scorchHotspotCount);
        }
    }

    private static void applyEdgeNibbling(WorldGenLevel level, BoundingBox chunkBox,
                                          BoundingBox structBox, int seaLevel,
                                          RandomSource random, float nibbleChance,
                                          Set<Direction> connectedWorldSides) {
        if (nibbleChance <= 0.0F) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int maxY = Math.min(structBox.maxY(), seaLevel + 5);
        int minY = Math.max(seaLevel, structBox.minY() + 1);
        for (int x = structBox.minX(); x <= structBox.maxX(); x++) {
            for (int z = structBox.minZ(); z <= structBox.maxZ(); z++) {
                boolean skipEdge = (x == structBox.minX() && connectedWorldSides.contains(Direction.WEST))
                        || (x == structBox.maxX() && connectedWorldSides.contains(Direction.EAST))
                        || (z == structBox.minZ() && connectedWorldSides.contains(Direction.NORTH))
                        || (z == structBox.maxZ() && connectedWorldSides.contains(Direction.SOUTH));
                boolean onOuterEdge = (x == structBox.minX() || x == structBox.maxX()
                        || z == structBox.minZ() || z == structBox.maxZ());
                if (!onOuterEdge || skipEdge) continue;
                boolean columnInChunk = x >= chunkBox.minX() && x <= chunkBox.maxX()
                        && z >= chunkBox.minZ() && z <= chunkBox.maxZ();
                float patch = columnInChunk
                        ? AbyssalMarineWeatheringProcessor.samplePatchNoise(x, seaLevel + 1, z)
                        : 0.0F;
                for (int y = minY; y <= maxY; y++) {
                    float roll = random.nextFloat();
                    float mode = random.nextFloat();
                    if (!columnInChunk || patch < 0.56F || roll >= nibbleChance) continue;
                    if (!chunkBox.isInside(x, y, z)) continue;
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (!isNibblableOuterBlock(state) || isProtectedOrNearCritical(level, cursor, state)) continue;
                    if (!level.getBlockState(cursor.above()).isAir()) continue;
                    if (mode < 0.45F) {
                        level.setBlock(cursor, downgradeToSlab(state), Block.UPDATE_CLIENTS);
                    } else if (mode < 0.78F) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else {
                        level.setBlock(cursor, Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static void applyRoofBreachAndRubble(WorldGenLevel level, BoundingBox chunkBox,
                                                 BoundingBox structBox, int minDamageY,
                                                 RandomSource random, int breachCount) {
        int maxY = structBox.maxY();
        if (maxY < minDamageY || breachCount <= 0) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int c = 0; c < breachCount; c++) {
            int cx = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
            int cz = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            int cy = minDamageY + random.nextInt(Math.max(1, maxY - minDamageY + 1));
            double r = 1.5 + random.nextDouble() * 0.9;
            double rSq = r * r;
            int ir = (int) Math.ceil(r);
            for (int x = cx - ir; x <= cx + ir; x++) {
                for (int y = Math.max(cy - ir, minDamageY); y <= Math.min(cy + ir, maxY); y++) {
                    for (int z = cz - ir; z <= cz + ir; z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        boolean dropRubbleRoll = random.nextFloat() < 0.30F;
                        if (!chunkBox.isInside(x, y, z)) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        if (!isBreachableUpperBlock(existing) || isProtectedOrNearCritical(level, cursor, existing)) {
                            continue;
                        }
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        // 破口塌落物向下扫描扩至 16 格并按原材家族掉对应半砖，严避箱/桶/梯/门/楼梯（纯无状态骰点保持跨区块确定性）。
                        if (dropRubbleRoll) {
                            BlockPos.MutableBlockPos drop = cursor.mutable();
                            for (int dy = 1; dy <= 16; dy++) {
                                drop.set(x, y - dy, z);
                                if (drop.getY() < structBox.minY() || drop.getY() < chunkBox.minY()) break;
                                BlockState floor = level.getBlockState(drop);
                                if (!floor.isAir() && !floor.getFluidState().is(FluidTags.WATER)) {
                                    BlockPos landPos = drop.above();
                                    if (chunkBox.isInside(landPos)) {
                                        BlockState landState = level.getBlockState(landPos);
                                        if (landState.isAir() && !isProtectedOrNearCritical(level, landPos, landState)) {
                                            level.setBlock(landPos, downgradeToSlab(existing), Block.UPDATE_CLIENTS);
                                        }
                                    }
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void applyDeckCollapsePit(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, int seaLevel,
                                             RandomSource random, int pitCount) {
        if (structBox.getXSpan() < 7 || structBox.getZSpan() < 7) return;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int p = 0; p < pitCount; p++) {
            int px = structBox.minX() + 2 + random.nextInt(Math.max(1, structBox.getXSpan() - 4));
            int pz = structBox.minZ() + 2 + random.nextInt(Math.max(1, structBox.getZSpan() - 4));
            int py = seaLevel + 1;
            cursor.set(px, py, pz);
            if (chunkBox.isInside(px, py, pz)) {
                BlockState deck = level.getBlockState(cursor);
                if (isPitEligibleDeckBlock(deck) && level.getBlockState(cursor.above()).isAir()
                        && !isProtectedOrNearCritical(level, cursor, deck)) {
                    level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            BlockPos side = cursor.east();
            if (chunkBox.isInside(side)) {
                BlockState sideState = level.getBlockState(side);
                if (isPitEligibleDeckBlock(sideState) && level.getBlockState(side.above()).isAir()
                        && !isProtectedOrNearCritical(level, side, sideState)) {
                    level.setBlock(side, downgradeToSlab(sideState), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void applyScorchHotspots(WorldGenLevel level, BoundingBox chunkBox,
                                            BoundingBox structBox, int seaLevel,
                                            RandomSource random, int hotspotCount) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int h = 0; h < hotspotCount; h++) {
            int cx = structBox.minX() + random.nextInt(Math.max(1, structBox.getXSpan()));
            int cz = structBox.minZ() + random.nextInt(Math.max(1, structBox.getZSpan()));
            int cy = Math.min(structBox.maxY(), seaLevel + 1 + random.nextInt(3));
            double r = 3.2 + random.nextDouble() * 1.3;
            double rSq = r * r;
            int ir = (int) Math.ceil(r);
            for (int x = cx - ir; x <= cx + ir; x++) {
                for (int y = Math.max(cy - 2, structBox.minY()); y <= Math.min(cy + 2, structBox.maxY()); y++) {
                    for (int z = cz - ir; z <= cz + ir; z++) {
                        double dSq = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (dSq > rSq) continue;
                        float roll1 = random.nextFloat();
                        float roll2 = random.nextFloat();
                        if (!chunkBox.isInside(x, y, z)) continue;
                        cursor.set(x, y, z);
                        BlockState existing = level.getBlockState(cursor);
                        Block b = existing.getBlock();
                        if (AbyssalMarineWeatheringProcessor.isProtectedBlock(b)) continue;

                        float chance = dSq <= 3.0 ? 0.50F : 0.24F;
                        if (roll1 >= chance) continue;

                        if (b == ModBlocks.ABYSSAL_STEEL_DECK.get() || b == ModBlocks.ABYSSAL_HULL_PLATE.get()) {
                            BlockState scorch = (dSq <= 2.0 && roll2 < 0.30F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get().defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == ModBlocks.ABYSSAL_CONCRETE.get()) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : Blocks.COBBLED_DEEPSLATE.defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get() || b == ModBlocks.ABYSSAL_STONE_TILES.get()) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get().defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        } else if (b == Blocks.DEEPSLATE_BRICKS) {
                            BlockState scorch = (dSq <= 2.2 && roll2 < 0.35F)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                            level.setBlock(cursor, scorch, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    // 群系变体覆层（D11 / D15）：温暖海域砂岩/珊瑚、冰冻海域外圈浮冰/薄雪、深渊海域发光脉络。
    static void applyBiomeAdaptation(WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
                                            int seaLevel, long worldSeed, MarineStructureHelper.BiomeThemeKind kind,
                                            Set<Direction> connectedWorldSides) {
        int bx = Mth.clamp(structBox.getCenter().getX(), chunkBox.minX(), chunkBox.maxX());
        int bz = Mth.clamp(structBox.getCenter().getZ(), chunkBox.minZ(), chunkBox.maxZ());
        Holder<Biome> biome = level.getBiome(new BlockPos(bx, seaLevel, bz));

        boolean isWarm = biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN);
        boolean isFrozen = biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN) || biome.is(Biomes.SNOWY_BEACH);
        boolean isAbyssal = biome.is(AbyssalBiomeInjection.ABYSSAL_WATERS);
        if (!isWarm && !isFrozen && !isAbyssal) {
            return;
        }

        RandomSource rng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x77E1L);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());

        if (isWarm) {
            boolean sandstoneBase = (kind == MarineStructureHelper.BiomeThemeKind.PORTAL_RUIN || kind == MarineStructureHelper.BiomeThemeKind.SUPPLY_STATION);
            BlockState[] corals = {
                    Blocks.TUBE_CORAL_FAN.defaultBlockState(),
                    Blocks.BRAIN_CORAL_FAN.defaultBlockState(),
                    Blocks.BUBBLE_CORAL_FAN.defaultBlockState(),
                    Blocks.FIRE_CORAL_FAN.defaultBlockState(),
                    Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 2)
            };
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int y = structBox.minY(); y <= Math.min(structBox.maxY(), seaLevel); y++) {
                        cursor.set(x, y, z);
                        BlockState cur = level.getBlockState(cursor);
                        Block b = cur.getBlock();
                        if (sandstoneBase) {
                            if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                                    || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                                    || b == Blocks.DEEPSLATE_BRICKS) {
                                level.setBlock(cursor, (y == seaLevel ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE).defaultBlockState(), Block.UPDATE_CLIENTS);
                            } else if (b == Blocks.SUSPICIOUS_GRAVEL) {
                                level.setBlock(cursor, Blocks.SUSPICIOUS_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                        }
                        if (y < seaLevel - 1 && MarineFoundationSupport.isPillarAnchorBlock(cur) && rng.nextFloat() < 0.08F) {
                            BlockPos above = cursor.above();
                            if (chunkBox.isInside(above) && level.getFluidState(above).is(FluidTags.WATER)
                                    && level.getBlockState(above).is(Blocks.WATER)) {
                                BlockState coral = corals[rng.nextInt(corals.length)];
                                if (coral.hasProperty(SeaPickleBlock.WATERLOGGED)) {
                                    coral = coral.setValue(SeaPickleBlock.WATERLOGGED, true);
                                }
                                level.setBlock(above, coral, Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
            }
        } else if (isFrozen) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    // 非连接边外圈桩基周边补浮冰领圈（避开中心登岸主槽）。
                    boolean onOuter = (x == structBox.minX() && !connectedWorldSides.contains(Direction.WEST))
                            || (x == structBox.maxX() && !connectedWorldSides.contains(Direction.EAST))
                            || (z == structBox.minZ() && !connectedWorldSides.contains(Direction.NORTH))
                            || (z == structBox.maxZ() && !connectedWorldSides.contains(Direction.SOUTH));
                    if (onOuter) {
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            int ix = x + d.getStepX();
                            int iz = z + d.getStepZ();
                            BlockPos icePos = new BlockPos(ix, seaLevel - 1, iz);
                            if (chunkBox.isInside(icePos)
                                    && level.getBlockState(icePos).is(Blocks.WATER)
                                    && level.getBlockState(icePos.above()).isAir()
                                    && rng.nextFloat() < 0.25F) {
                                level.setBlock(icePos, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                    // 非跑道、非光源、非交互块的屋顶/外甲板铺 1–2 层薄雪。
                    for (int y = structBox.maxY(); y >= seaLevel + 2; y--) {
                        cursor.set(x, y, z);
                        BlockState st = level.getBlockState(cursor);
                        if (st.isAir() || st.getFluidState().is(FluidTags.WATER)) continue;
                        Block b = st.getBlock();
                        if (st.isFaceSturdy(level, cursor, Direction.UP)
                                && b != ModBlocks.RUNWAY_MARKING_DECK.get()
                                && b != ModBlocks.RUNWAY_THRESHOLD_DECK.get()
                                && b != ModBlocks.ABYSSAL_STEEL_GRATE.get()
                                && b != ModBlocks.ABYSSAL_WARNING_LAMP.get()
                                && b != ModBlocks.RED_ABYSSAL_DECK_LIGHT.get()
                                && b != ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get()
                                && b != ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get()
                                && b != Blocks.CHEST
                                && b != ModBlocks.FUEL_BARREL.get()
                                && chunkBox.isInside(cursor.above())
                                && level.getBlockState(cursor.above()).isAir()
                                && rng.nextFloat() < 0.55F) {
                            int layers = rng.nextFloat() < 0.25F ? 2 : 1;
                            level.setBlock(cursor.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers), Block.UPDATE_CLIENTS);
                        }
                        break;
                    }
                }
            }
        } else {
            // 深渊海域：沿基地水线/外墙结构线加密生物发光脉络点。
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if ((x + z) % 4 != 0) continue;
                    cursor.set(x, seaLevel - 1, z);
                    Block b = level.getBlockState(cursor).getBlock();
                    if ((b == ModBlocks.ABYSSAL_HULL_PLATE.get() || b == ModBlocks.ABYSSAL_CONCRETE.get()
                            || b == ModBlocks.ABYSSAL_STONE_BRICKS.get()) && rng.nextFloat() < 0.28F) {
                        level.setBlock(cursor, ModBlocks.ABYSSAL_GLOW_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    static void scatterFloatingDebris(WorldGenLevel level, BoundingBox chunkBox,
                                             BoundingBox structBox, BoundingBox exclusionBox,
                                             int seaLevel, long worldSeed, int attempts,
                                             Set<Direction> connectedWorldSides) {
        RandomSource rng = MarineStructureHelper.pieceRandom(worldSeed, structBox, 0x55E9L);
        BlockPos.MutableBlockPos waterPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < attempts; i++) {
            int side = rng.nextInt(4);
            Direction sideDir = switch (side) {
                case 0 -> Direction.WEST;
                case 1 -> Direction.EAST;
                case 2 -> Direction.NORTH;
                default -> Direction.SOUTH;
            };
            int offset = 2 + rng.nextInt(5);
            int x;
            int z;
            if (side == 0) {
                x = structBox.minX() - offset;
                z = structBox.minZ() + rng.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 1) {
                x = structBox.maxX() + offset;
                z = structBox.minZ() + rng.nextInt(Math.max(1, structBox.getZSpan()));
            } else if (side == 2) {
                x = structBox.minX() + rng.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.minZ() - offset;
            } else {
                x = structBox.minX() + rng.nextInt(Math.max(1, structBox.getXSpan()));
                z = structBox.maxZ() + offset;
            }
            boolean isRaft = rng.nextFloat() < 0.72F;
            int extra = isRaft ? (1 + rng.nextInt(2)) : 0;
            if (connectedWorldSides.contains(sideDir)) continue;
            if (exclusionBox.isInside(x, seaLevel, z)) continue;
            if (!chunkBox.isInside(x, seaLevel, z)) continue;

            waterPos.set(x, seaLevel - 1, z);
            abovePos.set(x, seaLevel, z);
            if (!level.getFluidState(waterPos).is(FluidTags.WATER)) continue;
            if (!level.getBlockState(abovePos).isAir()) continue;

            if (isRaft) {
                BlockState raft = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                int cx = x;
                int cz = z;
                for (int k = 0; k < extra; k++) {
                    Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                    cx += d.getStepX();
                    cz += d.getStepZ();
                    if (exclusionBox.isInside(cx, seaLevel, cz) || !chunkBox.isInside(cx, seaLevel, cz)) break;
                    waterPos.set(cx, seaLevel - 1, cz);
                    abovePos.set(cx, seaLevel, cz);
                    if (level.getFluidState(waterPos).is(FluidTags.WATER) && level.getBlockState(abovePos).isAir()) {
                        level.setBlock(abovePos, raft, Block.UPDATE_CLIENTS);
                    }
                }
            } else {
                level.setBlock(abovePos, Blocks.DARK_OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // 统一绑定结构内的箱子战利品表、燃料桶注油与考古方块（先按方块类型短路，绝不对空气/普通石块调 getBlockEntity）。
    static void bindStructureContainers(
            WorldGenLevel level, BoundingBox chunkBox, BoundingBox structBox,
            RandomSource random, long worldSeed,
            @Nullable ResourceKey<LootTable> chestLoot,
            int fuelMinMb, int fuelRangeMb,
            @Nullable ResourceKey<LootTable> archaeologyLoot) {
        Block fuelBarrelBlock = fuelMinMb > 0 ? ModBlocks.FUEL_BARREL.get() : null;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minX = Math.max(structBox.minX(), chunkBox.minX());
        int maxX = Math.min(structBox.maxX(), chunkBox.maxX());
        int minY = Math.max(structBox.minY(), chunkBox.minY());
        int maxY = Math.min(structBox.maxY(), chunkBox.maxY());
        int minZ = Math.max(structBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(structBox.maxZ(), chunkBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    Block block = state.getBlock();
                    if (chestLoot != null && block == Blocks.CHEST) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, cursor, chestLoot);
                    } else if (fuelBarrelBlock != null && block == fuelBarrelBlock) {
                        if (level.getBlockEntity(cursor) instanceof FuelBarrelBlockEntity barrel) {
                            int amount = fuelMinMb + (fuelRangeMb > 0 ? random.nextInt(fuelRangeMb) : 0);
                            barrel.seedWorldgenFuel(new FluidStack(ModFluids.FUEL_OIL.get(), amount));
                        }
                    } else if (archaeologyLoot != null
                            && (block == Blocks.SUSPICIOUS_SAND || block == Blocks.SUSPICIOUS_GRAVEL)) {
                        if (level.getBlockEntity(cursor) instanceof BrushableBlockEntity brushable) {
                            BlockPos below = cursor.below();
                            if (level.getBlockState(below).isAir() || !level.getFluidState(below).isEmpty()) {
                                Block support = block == Blocks.SUSPICIOUS_SAND ? Blocks.SANDSTONE : Blocks.COBBLED_DEEPSLATE;
                                level.setBlock(below, support.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                            brushable.setLootTable(archaeologyLoot, cursor.asLong() ^ worldSeed);
                            brushable.setChanged();
                        }
                    }
                }
            }
        }
    }

    private static boolean isProtectedOrNearCritical(WorldGenLevel level, BlockPos pos, BlockState here) {
        if (isProtectedBlock(here.getBlock()) || here.is(BlockTags.STAIRS)) return true;
        BlockPos.MutableBlockPos adjPos = new BlockPos.MutableBlockPos();
        for (Direction d : MarineStructureHelper.ALL_DIRECTIONS) {
            adjPos.setWithOffset(pos, d);
            BlockState adj = level.getBlockState(adjPos);
            if (isProtectedBlock(adj.getBlock()) || adj.is(BlockTags.STAIRS)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isProtectedBlock(Block b) {
        return AbyssalMarineWeatheringProcessor.isProtectedBlock(b);
    }

    private static boolean isNibblableOuterBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                || b == ModBlocks.ABYSSAL_CONCRETE.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS;
    }

    private static boolean isPitEligibleDeckBlock(BlockState state) {
        Block b = state.getBlock();
        return b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES.get()
                || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.CRACKED_DEEPSLATE_BRICKS
                || b == Blocks.DEEPSLATE_TILES
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS;
    }

    private static BlockState downgradeToSlab(BlockState state) {
        Block b = state.getBlock();
        if (b == Blocks.DARK_OAK_PLANKS || b == Blocks.SPRUCE_PLANKS) {
            return Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STEEL_DECK.get() || b == ModBlocks.ABYSSAL_HULL_PLATE.get()
                || b == ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get()) {
            return ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_CONCRETE.get()) {
            return ModBlocks.ABYSSAL_CONCRETE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STONE_TILES.get()) {
            return ModBlocks.ABYSSAL_STONE_TILES_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.POLISHED_ABYSSAL_STONE.get()) {
            return ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        if (b == ModBlocks.ABYSSAL_STONE_BRICKS.get() || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get()) {
            return ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        }
        return Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    // 严格移除了 IRON_BARS 以保护桅杆/雷达柱身不遭破口腰斩。
    private static boolean isBreachableUpperBlock(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.DEEPSLATE_BRICK_WALL
                || b == ModBlocks.ABYSSAL_STONE_BRICK_WALL.get()
                || b == Blocks.DARK_OAK_FENCE
                || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_PLANKS
                || b == Blocks.DEEPSLATE_BRICK_SLAB
                || b == Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB
                || b == Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB
                || b == ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get()
                || b == ModBlocks.ABYSSAL_STONE_TILES_SLAB.get()
                || b == ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get()
                || b == ModBlocks.ABYSSAL_CONCRETE_SLAB.get()
                || b == ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get()
                || b == ModBlocks.ABYSSAL_STONE_BRICKS.get()
                || b == ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get();
    }

    static boolean isNaturalCoastalIntrusion(BlockState state) {
        return state.is(BlockTags.SAND)
                || state.is(BlockTags.DIRT)
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.SNOW)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.SMOOTH_SANDSTONE)
                || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.CALCITE)
                || state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.SUGAR_CANE);
    }

}
