package com.lex0v0.piranport.client.render.model;

import com.lex0v0.piranport.client.ClientConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

// 零外部前置原生客户端连接材质包装器：基于 NeoForge BakedModelWrapper + ModelData 在区块烘焙期生成缓存 Quad，
// 零 BlockEntity、零 BlockState 膨胀、100% 保留原版 AO，未就绪 CTM 图集或关闭开关时平滑回退原版单块模型。
public final class ConnectedTextureModel extends BakedModelWrapper<BakedModel> {
    public static final ModelProperty<Long> CTM_PACKED_DATA = new ModelProperty<>();

    private static final int VERTEX_STRIDE = 8; // DefaultVertexFormat.BLOCK: x,y,z,color,u,v,light,normal
    private static final float FULL_FACE_EPS = 0.02F;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Object NULL_RENDER_TYPE_KEY = new Object();

    // 预计算 6 面局部方向索引与 12 条无序棱对角共享索引，COMPACT_47 单方块最多查 18 次（6 正交 + <=12 棱）且零 BlockPos 分配。
    private static final int[] DIR_STEP_X = new int[6];
    private static final int[] DIR_STEP_Y = new int[6];
    private static final int[] DIR_STEP_Z = new int[6];
    private static final int[] FACE_UP = new int[6];
    private static final int[] FACE_DOWN = new int[6];
    private static final int[] FACE_LEFT = new int[6];
    private static final int[] FACE_RIGHT = new int[6];
    private static final int[] FACE_EDGE_UL = new int[6];
    private static final int[] FACE_EDGE_UR = new int[6];
    private static final int[] FACE_EDGE_DL = new int[6];
    private static final int[] FACE_EDGE_DR = new int[6];

    static {
        int[][] edgeIndex = new int[6][6];
        int nextEdge = 0;
        for (int a = 0; a < 6; a++) {
            Direction da = Direction.from3DDataValue(a);
            DIR_STEP_X[a] = da.getStepX();
            DIR_STEP_Y[a] = da.getStepY();
            DIR_STEP_Z[a] = da.getStepZ();
            for (int b = 0; b < 6; b++) {
                edgeIndex[a][b] = -1;
            }
        }
        for (int a = 0; a < 6; a++) {
            Direction da = Direction.from3DDataValue(a);
            for (int b = a + 1; b < 6; b++) {
                Direction db = Direction.from3DDataValue(b);
                if (da.getAxis() != db.getAxis()) {
                    edgeIndex[a][b] = nextEdge;
                    edgeIndex[b][a] = nextEdge;
                    nextEdge++;
                }
            }
        }
        for (int f = 0; f < 6; f++) {
            Direction face = Direction.from3DDataValue(f);
            Direction right = ConnectedTextureMath.rightAxis(face);
            Direction down = ConnectedTextureMath.downAxis(face);
            int up = down.getOpposite().get3DDataValue();
            int dn = down.get3DDataValue();
            int lt = right.getOpposite().get3DDataValue();
            int rt = right.get3DDataValue();
            FACE_UP[f] = up;
            FACE_DOWN[f] = dn;
            FACE_LEFT[f] = lt;
            FACE_RIGHT[f] = rt;
            FACE_EDGE_UL[f] = edgeIndex[up][lt];
            FACE_EDGE_UR[f] = edgeIndex[up][rt];
            FACE_EDGE_DL[f] = edgeIndex[dn][lt];
            FACE_EDGE_DR[f] = edgeIndex[dn][rt];
        }
    }

    private static volatile boolean cachedEnabled = true;
    private static volatile boolean configCacheInitialized;

    private final ConnectedTextureSpec spec;
    private final int sideStateStride;
    private final List<BakedQuad>[] primarySideQuads;
    private volatile @Nullable Object primaryRenderTypeKey;
    private volatile @Nullable Map<Long, List<BakedQuad>> fallbackSideQuadCache;
    private final Map<Long, List<BakedQuad>> uncullableQuadCache = new ConcurrentHashMap<>();
    private volatile @Nullable TextureAtlasSprite cachedCtmSprite;
    private volatile boolean spriteResolved;

    @SuppressWarnings("unchecked")
    public ConnectedTextureModel(BakedModel originalModel, ConnectedTextureSpec spec) {
        super(originalModel);
        this.spec = spec;
        this.sideStateStride = switch (spec.mode()) {
            case COMPACT_47 -> ConnectedTextureMath.COMPACT_47_STATE_COUNT;
            case VERTICAL_1D -> 16;
            case REPEAT_2X2 -> 4;
        };
        this.primarySideQuads = (List<BakedQuad>[]) new List[6 * this.sideStateStride];
    }

    public static void setCachedEnabled(boolean enabled) {
        cachedEnabled = enabled;
        configCacheInitialized = true;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        if (!isEnabled() || resolveCtmSprite() == null) {
            return modelData;
        }
        long packed = computePackedData(level, pos, state);
        return modelData.derive().with(CTM_PACKED_DATA, packed).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData extraData, @Nullable RenderType renderType) {
        List<BakedQuad> baseQuads = originalModel.getQuads(state, side, rand, extraData, renderType);
        if (baseQuads.isEmpty() || !isEnabled() || !extraData.has(CTM_PACKED_DATA)) {
            return baseQuads;
        }
        TextureAtlasSprite ctmSprite = resolveCtmSprite();
        if (ctmSprite == null) {
            return baseQuads;
        }
        Long packedObj = extraData.get(CTM_PACKED_DATA);
        if (packedObj == null) {
            return baseQuads;
        }
        if (side != null) {
            int faceBits = ConnectedTextureMath.getFaceBits(packedObj, side);
            int stateIdx = sideStateIndex(faceBits);
            Object rtKey = renderType != null ? renderType : NULL_RENDER_TYPE_KEY;
            Object primary = primaryRenderTypeKey;
            if (primary == null) {
                primaryRenderTypeKey = rtKey;
                primary = rtKey;
            }
            if (primary == rtKey && stateIdx >= 0 && stateIdx < sideStateStride) {
                int flatIdx = side.get3DDataValue() * sideStateStride + stateIdx;
                List<BakedQuad> cached = primarySideQuads[flatIdx];
                if (cached == null) {
                    cached = buildSideConnectedQuads(baseQuads, faceBits, ctmSprite);
                    primarySideQuads[flatIdx] = cached;
                }
                return cached;
            }
            long rtTag = renderType != null ? (renderType.name.hashCode() & 0xFFFFL) : 0L;
            long cacheKey = (rtTag << 24) | (((long) side.get3DDataValue()) << 8) | (faceBits & 0xFFL);
            return fallbackSideCache().computeIfAbsent(cacheKey, k -> buildSideConnectedQuads(baseQuads, faceBits, ctmSprite));
        }
        long rtTag = renderType != null ? (renderType.name.hashCode() & 0xFFFFL) : 0L;
        // 非剔除面（如深海传送门薄片等未声明 cullface 的 Quad）按各自 quad.getDirection() 查表并按涉及面位掩码缓存。
        long dirMask = 0L;
        boolean anyTarget = false;
        for (BakedQuad quad : baseQuads) {
            if (matchesTargetFace(quad)) {
                anyTarget = true;
                dirMask |= (0xFFL << (quad.getDirection().get3DDataValue() * 8));
            }
        }
        if (!anyTarget) {
            return baseQuads;
        }
        long masked = packedObj & dirMask;
        long cacheKey = (rtTag << 48) | masked;
        return uncullableQuadCache.computeIfAbsent(cacheKey, k -> buildUncullableConnectedQuads(baseQuads, masked, ctmSprite));
    }

    private int sideStateIndex(int faceBits) {
        return switch (spec.mode()) {
            case COMPACT_47 -> ConnectedTextureMath.compactMaskToIndex(faceBits);
            case VERTICAL_1D -> faceBits & 0x0F;
            case REPEAT_2X2 -> faceBits & 0x03;
        };
    }

    private Map<Long, List<BakedQuad>> fallbackSideCache() {
        Map<Long, List<BakedQuad>> map = fallbackSideQuadCache;
        if (map == null) {
            map = new ConcurrentHashMap<>();
            fallbackSideQuadCache = map;
        }
        return map;
    }

    private static boolean isEnabled() {
        if (configCacheInitialized) {
            return cachedEnabled;
        }
        try {
            boolean val = ClientConfig.ENABLE_CONNECTED_TEXTURES.get();
            cachedEnabled = val;
            configCacheInitialized = true;
            return val;
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    private @Nullable TextureAtlasSprite resolveCtmSprite() {
        if (spriteResolved) {
            return cachedCtmSprite;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }
        TextureAtlasSprite sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(spec.ctmTexture());
        if (sprite == null || MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
            cachedCtmSprite = null;
        } else {
            cachedCtmSprite = sprite;
        }
        spriteResolved = true;
        return cachedCtmSprite;
    }

    private long computePackedData(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        long packed = 0L;
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        switch (spec.mode()) {
            case VERTICAL_1D -> {
                Direction.Axis axis = state.hasProperty(RotatedPillarBlock.AXIS)
                        ? state.getValue(RotatedPillarBlock.AXIS)
                        : Direction.Axis.Y;
                Direction posDir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
                Direction negDir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
                BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                cursor.set(px + posDir.getStepX(), py + posDir.getStepY(), pz + posDir.getStepZ());
                boolean connPos = connects(level, cursor, state);
                cursor.set(px + negDir.getStepX(), py + negDir.getStepY(), pz + negDir.getStepZ());
                boolean connNeg = connects(level, cursor, state);
                // 打包正负端邻接与旋转轴序号（4 bit），由烘焙阶段根据实际顶点 UV 方向精准绑定柱头/柱础。
                int axisBits = (connPos ? 1 : 0) | (connNeg ? 2 : 0) | (axis.ordinal() << 2);
                for (Direction face : DIRECTIONS) {
                    if (face.getAxis() != axis) {
                        packed = ConnectedTextureMath.setFaceBits(packed, face, axisBits);
                    }
                }
            }
            case REPEAT_2X2 -> {
                for (Direction face : DIRECTIONS) {
                    int cell = ConnectedTextureMath.selectRepeat2x2Cell(face, px, py, pz);
                    packed = ConnectedTextureMath.setFaceBits(packed, face, cell);
                }
            }
            case COMPACT_47 -> {
                BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                int orthoMask = 0;
                for (int d = 0; d < 6; d++) {
                    cursor.set(px + DIR_STEP_X[d], py + DIR_STEP_Y[d], pz + DIR_STEP_Z[d]);
                    if (connects(level, cursor, state)) {
                        orthoMask |= (1 << d);
                    }
                }
                if (orthoMask == 0) {
                    return 0L;
                }
                // 每条棱占 2 bit（0=未查、1=不连、2=连通），12 条棱共 24 bit，零堆分配且相邻两面复用同一查询。
                int edgeState = 0;
                for (int f = 0; f < 6; f++) {
                    int up = FACE_UP[f];
                    int dn = FACE_DOWN[f];
                    int lt = FACE_LEFT[f];
                    int rt = FACE_RIGHT[f];
                    boolean cUp = (orthoMask & (1 << up)) != 0;
                    boolean cDown = (orthoMask & (1 << dn)) != 0;
                    boolean cLeft = (orthoMask & (1 << lt)) != 0;
                    boolean cRight = (orthoMask & (1 << rt)) != 0;
                    int mask = 0;
                    if (cUp) mask |= ConnectedTextureMath.BIT_UP;
                    if (cDown) mask |= ConnectedTextureMath.BIT_DOWN;
                    if (cLeft) mask |= ConnectedTextureMath.BIT_LEFT;
                    if (cRight) mask |= ConnectedTextureMath.BIT_RIGHT;
                    if (cUp && cLeft) {
                        int shift = FACE_EDGE_UL[f] << 1;
                        int st = (edgeState >>> shift) & 3;
                        if (st == 0) {
                            cursor.set(px + DIR_STEP_X[up] + DIR_STEP_X[lt], py + DIR_STEP_Y[up] + DIR_STEP_Y[lt], pz + DIR_STEP_Z[up] + DIR_STEP_Z[lt]);
                            st = connects(level, cursor, state) ? 2 : 1;
                            edgeState |= (st << shift);
                        }
                        if (st == 2) mask |= ConnectedTextureMath.BIT_UP_LEFT;
                    }
                    if (cUp && cRight) {
                        int shift = FACE_EDGE_UR[f] << 1;
                        int st = (edgeState >>> shift) & 3;
                        if (st == 0) {
                            cursor.set(px + DIR_STEP_X[up] + DIR_STEP_X[rt], py + DIR_STEP_Y[up] + DIR_STEP_Y[rt], pz + DIR_STEP_Z[up] + DIR_STEP_Z[rt]);
                            st = connects(level, cursor, state) ? 2 : 1;
                            edgeState |= (st << shift);
                        }
                        if (st == 2) mask |= ConnectedTextureMath.BIT_UP_RIGHT;
                    }
                    if (cDown && cLeft) {
                        int shift = FACE_EDGE_DL[f] << 1;
                        int st = (edgeState >>> shift) & 3;
                        if (st == 0) {
                            cursor.set(px + DIR_STEP_X[dn] + DIR_STEP_X[lt], py + DIR_STEP_Y[dn] + DIR_STEP_Y[lt], pz + DIR_STEP_Z[dn] + DIR_STEP_Z[lt]);
                            st = connects(level, cursor, state) ? 2 : 1;
                            edgeState |= (st << shift);
                        }
                        if (st == 2) mask |= ConnectedTextureMath.BIT_DOWN_LEFT;
                    }
                    if (cDown && cRight) {
                        int shift = FACE_EDGE_DR[f] << 1;
                        int st = (edgeState >>> shift) & 3;
                        if (st == 0) {
                            cursor.set(px + DIR_STEP_X[dn] + DIR_STEP_X[rt], py + DIR_STEP_Y[dn] + DIR_STEP_Y[rt], pz + DIR_STEP_Z[dn] + DIR_STEP_Z[rt]);
                            st = connects(level, cursor, state) ? 2 : 1;
                            edgeState |= (st << shift);
                        }
                        if (st == 2) mask |= ConnectedTextureMath.BIT_DOWN_RIGHT;
                    }
                    packed |= ((mask & 0xFFL) << (f * 8));
                }
            }
        }
        return packed;
    }

    private boolean connects(BlockAndTintGetter level, BlockPos neighborPos, BlockState selfState) {
        return spec.connectsTo().test(selfState, level.getBlockState(neighborPos));
    }

    private List<BakedQuad> buildSideConnectedQuads(List<BakedQuad> baseQuads, int faceBits, TextureAtlasSprite ctmSprite) {
        List<BakedQuad> out = new ArrayList<>(baseQuads.size() * (spec.mode() == ConnectedTextureMath.Mode.COMPACT_47 ? 4 : 1));
        for (BakedQuad quad : baseQuads) {
            appendConnectedQuad(quad, faceBits, ctmSprite, out);
        }
        return List.copyOf(out);
    }

    private List<BakedQuad> buildUncullableConnectedQuads(List<BakedQuad> baseQuads, long packed, TextureAtlasSprite ctmSprite) {
        List<BakedQuad> out = new ArrayList<>(baseQuads.size() * (spec.mode() == ConnectedTextureMath.Mode.COMPACT_47 ? 4 : 1));
        for (BakedQuad quad : baseQuads) {
            int faceBits = ConnectedTextureMath.getFaceBits(packed, quad.getDirection());
            appendConnectedQuad(quad, faceBits, ctmSprite, out);
        }
        return List.copyOf(out);
    }

    private void appendConnectedQuad(BakedQuad quad, int faceBits, TextureAtlasSprite ctmSprite, List<BakedQuad> out) {
        if (!matchesTargetFace(quad)) {
            out.add(quad);
            return;
        }
        switch (spec.mode()) {
            case VERTICAL_1D -> out.add(remapVertical1DQuad(quad, faceBits, ctmSprite));
            case REPEAT_2X2 -> out.add(remapQuadToGridCell(quad, ctmSprite, faceBits & 1, (faceBits >>> 1) & 1, 2, 2));
            case COMPACT_47 -> emitCompact47Quads(quad, faceBits, ctmSprite, out);
        }
    }

    /** 依据柱体实际顶点 vNorm=0 端在旋转轴上的空间坐标判定该端对应 +axis 还是 -axis，确保横置柱头/柱础零反向。 */
    private static BakedQuad remapVertical1DQuad(BakedQuad quad, int axisBits, TextureAtlasSprite ctmSprite) {
        boolean connPos = (axisBits & 1) != 0;
        boolean connNeg = (axisBits & 2) != 0;
        Direction.Axis axis = Direction.Axis.values()[(axisBits >>> 2) & 3];
        int[] src = quad.getVertices();
        TextureAtlasSprite orig = quad.getSprite();
        float vSpan = orig.getV1() - orig.getV0();
        boolean vZeroIsPositiveEnd = true;
        if (Math.abs(vSpan) >= 1e-6F) {
            int axisOffset = axis.ordinal(); // X=0, Y=1, Z=2 精确对应顶点 x/y/z 槽位
            float v0Sum = 0F;
            float v1Sum = 0F;
            for (int v = 0; v < 4; v++) {
                int base = v * VERTEX_STRIDE;
                float vNorm = (Float.intBitsToFloat(src[base + 5]) - orig.getV0()) / vSpan;
                float coord = Float.intBitsToFloat(src[base + axisOffset]);
                if (vNorm < 0.5F) {
                    v0Sum += coord;
                } else {
                    v1Sum += coord;
                }
            }
            vZeroIsPositiveEnd = v0Sum >= v1Sum;
        }
        int cell = vZeroIsPositiveEnd
                ? ConnectedTextureMath.selectVertical1DCell(connPos, connNeg)
                : ConnectedTextureMath.selectVertical1DCell(connNeg, connPos);
        return remapQuadToGridCell(quad, ctmSprite, cell, 0, 4, 1);
    }

    private boolean matchesTargetFace(BakedQuad quad) {
        ResourceLocation target = spec.targetFaceTexture();
        if (target == null) {
            return true;
        }
        return target.equals(quad.getSprite().contents().name());
    }

    private static BakedQuad remapQuadToGridCell(
            BakedQuad quad, TextureAtlasSprite ctmSprite, int col, int row, int cols, int rows) {
        int[] src = quad.getVertices();
        int[] dst = src.clone();
        TextureAtlasSprite orig = quad.getSprite();
        float uSpan = orig.getU1() - orig.getU0();
        float vSpan = orig.getV1() - orig.getV0();
        if (Math.abs(uSpan) < 1e-6F || Math.abs(vSpan) < 1e-6F) {
            return quad;
        }
        for (int v = 0; v < 4; v++) {
            int base = v * VERTEX_STRIDE;
            float uNorm = (Float.intBitsToFloat(src[base + 4]) - orig.getU0()) / uSpan;
            float vNorm = (Float.intBitsToFloat(src[base + 5]) - orig.getV0()) / vSpan;
            float mappedU = ctmSprite.getU((col + uNorm) / cols);
            float mappedV = ctmSprite.getV((row + vNorm) / rows);
            dst[base + 4] = Float.floatToRawIntBits(mappedU);
            dst[base + 5] = Float.floatToRawIntBits(mappedV);
        }
        return new BakedQuad(dst, quad.getTintIndex(), quad.getDirection(), ctmSprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    private static void emitCompact47Quads(
            BakedQuad quad, int faceMask, TextureAtlasSprite ctmSprite, List<BakedQuad> out) {
        int[] src = quad.getVertices();
        TextureAtlasSprite orig = quad.getSprite();
        float uSpan = orig.getU1() - orig.getU0();
        float vSpan = orig.getV1() - orig.getV0();
        if (Math.abs(uSpan) < 1e-6F || Math.abs(vSpan) < 1e-6F) {
            out.add(quad);
            return;
        }

        // 识别原 Quad 四个顶点对应的四角角色（TL/TR/BL/BR）并记录原始绕序，保证任意面绕序与法线零翻转。
        int[] roleToVert = {-1, -1, -1, -1};
        int[] vertToRole = new int[4];
        float[] xs = new float[4];
        float[] ys = new float[4];
        float[] zs = new float[4];
        float minU = 1F, maxU = 0F, minV = 1F, maxV = 0F;

        for (int v = 0; v < 4; v++) {
            int base = v * VERTEX_STRIDE;
            xs[v] = Float.intBitsToFloat(src[base]);
            ys[v] = Float.intBitsToFloat(src[base + 1]);
            zs[v] = Float.intBitsToFloat(src[base + 2]);
            float uNorm = (Float.intBitsToFloat(src[base + 4]) - orig.getU0()) / uSpan;
            float vNorm = (Float.intBitsToFloat(src[base + 5]) - orig.getV0()) / vSpan;
            minU = Math.min(minU, uNorm);
            maxU = Math.max(maxU, uNorm);
            minV = Math.min(minV, vNorm);
            maxV = Math.max(maxV, vNorm);
            int role = (uNorm >= 0.5F ? 1 : 0) | (vNorm >= 0.5F ? 2 : 0);
            roleToVert[role] = v;
            vertToRole[v] = role;
        }

        // 非完整 [0..1]×[0..1] 局部面（如楼梯/台阶子面）安全映射回 Cell 0，避免裁切畸变。
        boolean isFullUnitFace = minU <= FULL_FACE_EPS && maxU >= 1F - FULL_FACE_EPS
                && minV <= FULL_FACE_EPS && maxV >= 1F - FULL_FACE_EPS
                && roleToVert[0] >= 0 && roleToVert[1] >= 0 && roleToVert[2] >= 0 && roleToVert[3] >= 0;
        if (!isFullUnitFace) {
            out.add(remapQuadToGridCell(quad, ctmSprite, 0, 0, 4, 2));
            return;
        }

        int iTL = roleToVert[ConnectedTextureMath.QUAD_TL];
        int iTR = roleToVert[ConnectedTextureMath.QUAD_TR];
        int iBL = roleToVert[ConnectedTextureMath.QUAD_BL];
        int iBR = roleToVert[ConnectedTextureMath.QUAD_BR];

        // 3×3 空间插值格点（0..2 × 0..2）
        float[][] gx = {
                {xs[iTL], 0.5F * (xs[iTL] + xs[iTR]), xs[iTR]},
                {0.5F * (xs[iTL] + xs[iBL]), 0.25F * (xs[iTL] + xs[iTR] + xs[iBL] + xs[iBR]), 0.5F * (xs[iTR] + xs[iBR])},
                {xs[iBL], 0.5F * (xs[iBL] + xs[iBR]), xs[iBR]}
        };
        float[][] gy = {
                {ys[iTL], 0.5F * (ys[iTL] + ys[iTR]), ys[iTR]},
                {0.5F * (ys[iTL] + ys[iBL]), 0.25F * (ys[iTL] + ys[iTR] + ys[iBL] + ys[iBR]), 0.5F * (ys[iTR] + ys[iBR])},
                {ys[iBL], 0.5F * (ys[iBL] + ys[iBR]), ys[iBR]}
        };
        float[][] gz = {
                {zs[iTL], 0.5F * (zs[iTL] + zs[iTR]), zs[iTR]},
                {0.5F * (zs[iTL] + zs[iBL]), 0.25F * (zs[iTL] + zs[iTR] + zs[iBL] + zs[iBR]), 0.5F * (zs[iTR] + zs[iBR])},
                {zs[iBL], 0.5F * (zs[iBL] + zs[iBR]), zs[iBR]}
        };

        for (int q = 0; q < 4; q++) {
            int qCol = q & 1;         // 0=左, 1=右
            int qRow = (q >>> 1) & 1; // 0=上, 1=下
            int cell = ConnectedTextureMath.selectCompactCell(faceMask, q);
            int cellCol = cell & 3;
            int cellRow = cell >>> 2;

            int[] dst = src.clone();
            for (int v = 0; v < 4; v++) {
                int base = v * VERTEX_STRIDE;
                int role = vertToRole[v];
                int rCol = role & 1;
                int rRow = (role >>> 1) & 1;
                int ix = qCol + rCol;
                int iy = qRow + rRow;
                float uLocal = 0.5F * (qCol + rCol);
                float vLocal = 0.5F * (qRow + rRow);
                dst[base] = Float.floatToRawIntBits(gx[iy][ix]);
                dst[base + 1] = Float.floatToRawIntBits(gy[iy][ix]);
                dst[base + 2] = Float.floatToRawIntBits(gz[iy][ix]);
                dst[base + 4] = Float.floatToRawIntBits(ctmSprite.getU((cellCol + uLocal) / 4.0F));
                dst[base + 5] = Float.floatToRawIntBits(ctmSprite.getV((cellRow + vLocal) / 2.0F));
            }
            out.add(new BakedQuad(dst, quad.getTintIndex(), quad.getDirection(), ctmSprite, quad.isShade(), quad.hasAmbientOcclusion()));
        }
    }
}
