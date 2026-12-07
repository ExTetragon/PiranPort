package com.lex0v0.piranport.content.worldgen.biome;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.3 零外部前置主世界深渊海域（piranport:abyssal_waters）群系运行时绑定与大尺度低频深海切分场。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalBiomeInjection {
    public static final ResourceKey<Biome> ABYSSAL_WATERS = ResourceKey.create(
            Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_waters"));

    // 104 quart = 416 格大尺度蜂窝海域盆地 + 域扭曲边界：单盆地直径保底 ~315–410 格（彻底消除极小碎斑），全图海洋覆盖率约 14%–16%。
    private static final float CELL_QUARTS = 104.0F;
    private static final float WARP_SCALE = 32.0F;
    private static final float WARP_AMPLITUDE = 10.0F;
    private static final float ACTIVE_CELL_CHANCE = 0.27F;
    private static final float MIN_BASIN_RADIUS = 0.39F;
    private static final float MAX_BASIN_RADIUS = 0.49F;
    private static final float REGION_THRESHOLD = 0.50F;

    private static final long SALT_WARP_X = 0x1A2B3C4D5E6F7081L;
    private static final long SALT_WARP_Z = 0x70816F5E4D3C2B1AL;
    private static final long SALT_OFFSET_X = 0x243F6A8885A308D3L;
    private static final long SALT_OFFSET_Z = 0x13198A2E03707344L;
    private static final long SALT_RADIUS = 0xA4093822299F31D0L;

    private static volatile @Nullable Holder<Biome> activeHolder;
    private static volatile long activeSeedSalt = 0x5EED_AB75_A10BL;
    // 16×16 直接映射 2D quart 缓存（覆盖 4×4 连续区块零哈希冲突，消除同一 (qx,qz) 在 96 层 quartY 上的重复计算）。
    private static final ThreadLocal<Quart2DCache> QUART_CACHE = ThreadLocal.withInitial(Quart2DCache::new);

    private static final class Quart2DCache {
        long seedSalt;
        final long[] keys = new long[256];
        final byte[] vals = new byte[256]; // 0=empty, 1=false, 2=true

        boolean getOrCompute(int quartX, int quartZ, long salt) {
            if (this.seedSalt != salt) {
                this.seedSalt = salt;
                java.util.Arrays.fill(this.vals, (byte) 0);
            }
            int slot = ((quartX & 15) << 4) | (quartZ & 15);
            long key = ((long) quartX << 32) | (quartZ & 0xFFFFFFFFL);
            byte cached = this.vals[slot];
            if (cached != 0 && this.keys[slot] == key) {
                return cached == 2;
            }
            boolean hit = isAbyssalRegion(quartX, quartZ, salt);
            this.keys[slot] = key;
            this.vals[slot] = hit ? (byte) 2 : (byte) 1;
            return hit;
        }
    }

    private AbyssalBiomeInjection() {}

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        var registry = event.getServer().registryAccess().registryOrThrow(Registries.BIOME);
        activeHolder = registry.getHolder(ABYSSAL_WATERS).orElse(null);
        long seed = event.getServer().getWorldData().worldGenOptions().seed();
        activeSeedSalt = mix64(seed ^ 0x41B7_55A1_9F23_7C1DL);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        activeHolder = null;
        activeSeedSalt = 0x5EED_AB75_A10BL;
    }

    public record PossibleBiomesCache(
            java.util.Set<Holder<Biome>> orig,
            Holder<Biome> abyssal,
            java.util.Set<Holder<Biome>> augmented) {}

    public static @Nullable Holder<Biome> activeHolder() {
        return activeHolder;
    }

    public static boolean shouldInjectAtQuart(int quartX, int quartZ) {
        return activeHolder != null && shouldInjectAtQuartUnchecked(quartX, quartZ);
    }

    // 调用方已持有非空 activeHolder 时直接采样，经 ThreadLocal 2D 缓存复用 96 层 quartY 结果。
    public static boolean shouldInjectAtQuartUnchecked(int quartX, int quartZ) {
        return QUART_CACHE.get().getOrCompute(quartX, quartZ, activeSeedSalt);
    }

    // 纯数学 2D 蜂窝大海域盆地 + 域扭曲场：保证任意激活盆地均达到数百格连片尺度（不产生 10–25 格碎斑），同时保持 O(1) 无堆分配采样与完全确定性。
    public static float sampleRegionNoise(int quartX, int quartZ, long seedSalt) {
        float wx = quartX + (sampleSmoothValueNoise(quartX, quartZ, WARP_SCALE, seedSalt ^ SALT_WARP_X) - 0.5F)
                * 2.0F * WARP_AMPLITUDE;
        float wz = quartZ + (sampleSmoothValueNoise(quartX, quartZ, WARP_SCALE, seedSalt ^ SALT_WARP_Z) - 0.5F)
                * 2.0F * WARP_AMPLITUDE;

        float gx = wx / CELL_QUARTS;
        float gz = wz / CELL_QUARTS;
        int cx = Mth.floor(gx);
        int cz = Mth.floor(gz);

        float bestScore = 0.0F;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int nx = cx + dx;
                int nz = cz + dz;
                if (hash2d(nx, nz, seedSalt) >= ACTIVE_CELL_CHANCE) {
                    continue;
                }
                float ox = 0.22F + hash2d(nx, nz, seedSalt ^ SALT_OFFSET_X) * 0.56F;
                float oz = 0.22F + hash2d(nx, nz, seedSalt ^ SALT_OFFSET_Z) * 0.56F;
                float radius = MIN_BASIN_RADIUS
                        + hash2d(nx, nz, seedSalt ^ SALT_RADIUS) * (MAX_BASIN_RADIUS - MIN_BASIN_RADIUS);
                float ddx = gx - (nx + ox);
                float ddz = gz - (nz + oz);
                float normDist = (float) Math.sqrt(ddx * ddx + ddz * ddz) / radius;
                if (normDist < 2.0F) {
                    float score = 1.0F - 0.5F * normDist;
                    if (score > bestScore) {
                        bestScore = score;
                    }
                }
            }
        }
        return Mth.clamp(bestScore, 0.0F, 1.0F);
    }

    private static float sampleSmoothValueNoise(int quartX, int quartZ, float scale, long salt) {
        float fx = quartX / scale;
        float fz = quartZ / scale;
        int ix = Mth.floor(fx);
        int iz = Mth.floor(fz);
        float tx = smoothstep(fx - ix);
        float tz = smoothstep(fz - iz);

        float v00 = hash2d(ix, iz, salt);
        float v10 = hash2d(ix + 1, iz, salt);
        float v01 = hash2d(ix, iz + 1, salt);
        float v11 = hash2d(ix + 1, iz + 1, salt);

        float x0 = Mth.lerp(tx, v00, v10);
        float x1 = Mth.lerp(tx, v01, v11);
        return Mth.lerp(tz, x0, x1);
    }

    // REGION_THRESHOLD=0.50F 时 score=1-0.5*normDist >= 0.50F 等价于 ddx²+ddz² <= radius²，省去 Math.sqrt 并命中即早退。
    public static boolean isAbyssalRegion(int quartX, int quartZ, long seedSalt) {
        float wx = quartX + (sampleSmoothValueNoise(quartX, quartZ, WARP_SCALE, seedSalt ^ SALT_WARP_X) - 0.5F)
                * 2.0F * WARP_AMPLITUDE;
        float wz = quartZ + (sampleSmoothValueNoise(quartX, quartZ, WARP_SCALE, seedSalt ^ SALT_WARP_Z) - 0.5F)
                * 2.0F * WARP_AMPLITUDE;

        float gx = wx / CELL_QUARTS;
        float gz = wz / CELL_QUARTS;
        int cx = Mth.floor(gx);
        int cz = Mth.floor(gz);

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int nx = cx + dx;
                int nz = cz + dz;
                if (hash2d(nx, nz, seedSalt) >= ACTIVE_CELL_CHANCE) {
                    continue;
                }
                float ox = 0.22F + hash2d(nx, nz, seedSalt ^ SALT_OFFSET_X) * 0.56F;
                float oz = 0.22F + hash2d(nx, nz, seedSalt ^ SALT_OFFSET_Z) * 0.56F;
                float radius = MIN_BASIN_RADIUS
                        + hash2d(nx, nz, seedSalt ^ SALT_RADIUS) * (MAX_BASIN_RADIUS - MIN_BASIN_RADIUS);
                float ddx = gx - (nx + ox);
                float ddz = gz - (nz + oz);
                if (ddx * ddx + ddz * ddz <= radius * radius) {
                    return true;
                }
            }
        }
        return false;
    }

    private static float smoothstep(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    private static float hash2d(int x, int z, long salt) {
        long h = mix64(x * 341873128712L + z * 132897987541L + salt);
        return (h & 0xFFFFL) / 65535.0F;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
