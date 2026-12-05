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

    private final ConnectedTextureSpec spec;
    private final Map<Long, List<BakedQuad>> sideQuadCache = new ConcurrentHashMap<>();
    private final Map<Long, List<BakedQuad>> uncullableQuadCache = new ConcurrentHashMap<>();
    private volatile @Nullable TextureAtlasSprite cachedCtmSprite;
    private volatile boolean spriteResolved;

    public ConnectedTextureModel(BakedModel originalModel, ConnectedTextureSpec spec) {
        super(originalModel);
        this.spec = spec;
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
        long rtTag = renderType != null ? (renderType.name.hashCode() & 0xFFFFL) : 0L;
        if (side != null) {
            int faceBits = ConnectedTextureMath.getFaceBits(packedObj, side);
            long cacheKey = (rtTag << 24) | (((long) side.get3DDataValue()) << 8) | (faceBits & 0xFFL);
            return sideQuadCache.computeIfAbsent(cacheKey, k -> buildSideConnectedQuads(baseQuads, faceBits, ctmSprite));
        }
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

    private static boolean isEnabled() {
        try {
            return ClientConfig.ENABLE_CONNECTED_TEXTURES.get();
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
        switch (spec.mode()) {
            case VERTICAL_1D -> {
                Direction.Axis axis = state.hasProperty(RotatedPillarBlock.AXIS)
                        ? state.getValue(RotatedPillarBlock.AXIS)
                        : Direction.Axis.Y;
                Direction posDir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
                Direction negDir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
                boolean connPos = spec.connectsTo().test(state, level.getBlockState(posDir == Direction.UP ? pos.above() : pos.relative(posDir)));
                boolean connNeg = spec.connectsTo().test(state, level.getBlockState(negDir == Direction.DOWN ? pos.below() : pos.relative(negDir)));
                // 打包正负端邻接与旋转轴序号（4 bit），由烘焙阶段根据实际顶点 UV 方向精准绑定柱头/柱础。
                int axisBits = (connPos ? 1 : 0) | (connNeg ? 2 : 0) | (axis.ordinal() << 2);
                for (Direction face : Direction.values()) {
                    if (face.getAxis() != axis) {
                        packed = ConnectedTextureMath.setFaceBits(packed, face, axisBits);
                    }
                }
            }
            case REPEAT_2X2 -> {
                for (Direction face : Direction.values()) {
                    int cell = ConnectedTextureMath.selectRepeat2x2Cell(face, pos.getX(), pos.getY(), pos.getZ());
                    packed = ConnectedTextureMath.setFaceBits(packed, face, cell);
                }
            }
            case COMPACT_47 -> {
                for (Direction face : Direction.values()) {
                    Direction right = ConnectedTextureMath.rightAxis(face);
                    Direction down = ConnectedTextureMath.downAxis(face);
                    Direction left = right.getOpposite();
                    Direction up = down.getOpposite();
                    boolean cUp = connects(level, pos.relative(up), state);
                    boolean cDown = connects(level, pos.relative(down), state);
                    boolean cLeft = connects(level, pos.relative(left), state);
                    boolean cRight = connects(level, pos.relative(right), state);
                    // 仅当两条相邻正交边均连通时才需查询对角邻居，减少区块烘焙期方块查询次数。
                    boolean cUL = cUp && cLeft && connects(level, pos.relative(up).relative(left), state);
                    boolean cUR = cUp && cRight && connects(level, pos.relative(up).relative(right), state);
                    boolean cDL = cDown && cLeft && connects(level, pos.relative(down).relative(left), state);
                    boolean cDR = cDown && cRight && connects(level, pos.relative(down).relative(right), state);
                    int mask = ConnectedTextureMath.packFaceMask(cUp, cDown, cLeft, cRight, cUL, cUR, cDL, cDR);
                    packed = ConnectedTextureMath.setFaceBits(packed, face, mask);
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
