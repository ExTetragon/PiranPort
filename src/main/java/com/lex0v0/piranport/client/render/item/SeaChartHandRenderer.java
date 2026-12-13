package com.lex0v0.piranport.client.render.item;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.render.RenderPrimitives;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.network.SeaChartClientState;
import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

// 0.3.4 纯手持雷达海图第一人称渲染器（零 Mixin、零 GUI 弹窗）：
// 底图使用 128x128 2-bit 海陆/河流/深海地形纹理 + 低对比 alpha 混合雷达测距圈；
// 玩家方向指针、指北标与 7 类遗迹图标全部脱离底图，仿原版 MapRenderer 使用独立 16x16 高清图集悬浮渲染。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class SeaChartHandRenderer {
    private static final int TEX_SIZE = 128;
    private static final int MAP_MIN = 6;
    private static final int MAP_MAX = 121;
    private static final int MAP_SPAN = MAP_MAX - MAP_MIN + 1; // 116 px
    private static final int MAP_CENTER = 64;

    private static final ResourceLocation ICON_ATLAS =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/sea_chart_icons.png");
    public static final float ATLAS_COLS = 11.0F;
    public static final float ATLAS_ROWS = 4.0F;

    private record PendingVariantPip(int argb, double pxF, double pyF, float z) {}

    enum ScanOverlayMode {
        NONE,
        SUBTLE,
        ACTIVE
    }

    static final long SHARPEN_DURATION_MS = 280L;
    private static final float MAX_SWEEP_RADIUS_PX = 58.0F;
    private static final long RADAR_SWEEP_PERIOD_MS = 1150L;
    private static final int SWEEP_TRAIL_SEGMENTS = 6;
    private static final float SWEEP_TRAIL_STEP_DEG = 6.0F;

    public static int atlasColumnForKind(byte kind) {
        if (kind == SeaChartSyncPayload.KIND_DECISIVE_SHINANO
                || kind == SeaChartSyncPayload.KIND_DECISIVE_ERIKA) {
            return SeaChartSyncPayload.KIND_DECISIVE_MAIN_ISLAND;
        }
        if (kind >= SeaChartSyncPayload.KIND_PORTAL_RUIN && kind <= SeaChartSyncPayload.KIND_HARBOR) {
            return kind;
        }
        return 0;
    }

    private static final float SIZE_PLAYER_ARROW = 0.063F;
    private static final float SIZE_NORTH_BADGE = 0.056F;
    private static final float SIZE_RELIC_ICON = 0.065F;
    private static final float SIZE_OFFMAP_PIP = 0.051F;

    // NativeImage.setPixelRGBA 使用 ABGR 小端序（0xAABBGGRR）。
    private static int abgr(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }

    private static final int COL_FRAME_OUTER = abgr(255, 20, 28, 42);
    private static final int COL_FRAME_BEVEL = abgr(255, 58, 78, 102);
    private static final int COL_FRAME_RIVET = abgr(255, 118, 152, 186);
    private static final int COL_UNSCANNED_BG = abgr(255, 6, 13, 22);     // #060D16 未扫描暗底（区分于真实海水）
    private static final int COL_UNSCANNED_GRID = abgr(255, 16, 36, 54);  // #102436 未扫描雷达经纬网格
    private static final int COL_DEEP_SEA = abgr(255, 7, 16, 28);       // #07101C 深海（最暗深海军蓝）
    private static final int COL_SEA = abgr(255, 12, 28, 46);           // #0C1C2E 浅海/海湾
    private static final int COL_RIVER = abgr(255, 17, 40, 62);         // #11283E 河道（深水域蓝，与陆地拉开明度差）
    private static final int COL_LAND = abgr(255, 56, 78, 98);          // #384E62 陆地（冷灰钢蓝，清晰高于所有水域）
    private static final int COL_COAST = abgr(255, 134, 212, 245);      // #86D4F5 海洋/海湾海岸线
    private static final int COL_RIVER_BANK = abgr(255, 106, 184, 220); // #6AB8DC 河岸封口边线（与海岸线无缝衔接）

    // 深海意志世界专用暗渊色板（56 格深渊海沟 / 浅礁陆架 / 荒芜暗礁 / 紫青海岸线）。
    private static final int COL_ABYSSAL_FRAME_BEVEL = abgr(255, 86, 66, 122);
    private static final int COL_ABYSSAL_UNSCANNED_BG = abgr(255, 7, 5, 16);
    private static final int COL_ABYSSAL_UNSCANNED_GRID = abgr(255, 34, 24, 54);
    private static final int COL_ABYSSAL_DEEP_SEA = abgr(255, 8, 6, 20);
    private static final int COL_ABYSSAL_SEA = abgr(255, 18, 14, 38);
    private static final int COL_ABYSSAL_LAND = abgr(255, 70, 60, 90);
    private static final int COL_ABYSSAL_COAST = abgr(255, 176, 120, 240);
    private static final int ABYSSAL_RING_R = 132, ABYSSAL_RING_G = 104, ABYSSAL_RING_B = 186;
    private static final int ABYSSAL_SWEEP_R = 192, ABYSSAL_SWEEP_G = 132, ABYSSAL_SWEEP_B = 255;

    // 雷达测距圈与十字轴线改用柔和 alpha 叠加色（RGB），不与玩家指针或海岸线争抢视线。
    private static final int RING_R = 78, RING_G = 124, RING_B = 156;
    private static final int SWEEP_R = 110, SWEEP_G = 224, SWEEP_B = 255;
    private static final float RING_ALPHA = 0.24F;
    private static final float AXIS_ALPHA = 0.14F;

    private record RedrawKey(long snapRevision, String dimId, int scaleBlocks, boolean headingUp,
                             int quantX, int quantZ, int quantYaw, int sharpenBucket) {}

    private static final class HandTextureSlot {
        @Nullable DynamicTexture texture;
        @Nullable ResourceLocation textureId;
        @Nullable RedrawKey lastKey;
        @Nullable SeaChartSyncPayload lastObservedSnap;
        @Nullable SeaChartSyncPayload previousCoarseSnap;
        long sharpenStartMs;
        boolean lastRenderHadUnscanned;

        void reset() {
            lastKey = null;
            lastObservedSnap = null;
            previousCoarseSnap = null;
            sharpenStartMs = 0L;
            lastRenderHadUnscanned = false;
        }
    }

    private static final HandTextureSlot MAIN_HAND_SLOT = new HandTextureSlot();
    private static final HandTextureSlot OFF_HAND_SLOT = new HandTextureSlot();
    // -1 = 越界未知, 0 = 海洋, 1 = 陆地, 2 = 河流, 3 = 深海
    private static final byte[] CELL_STATE_BUF = new byte[MAP_SPAN * MAP_SPAN];

    private SeaChartHandRenderer() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SeaChartClientState.clear();
        MAIN_HAND_SLOT.reset();
        OFF_HAND_SLOT.reset();
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null) return;
        // 射控激活态维持无手持物视野，避免遮挡炮术准星。
        if (ClientRiggingCache.self().fireControlActive()) return;

        ItemStack stack = event.getItemStack();
        if (!stack.is(ModItems.SEA_CHART_LOCATOR.get())) return;

        // 取消原版平面物品绘制，改为第一人称手持战术海图平面（仿原版藏宝图姿态与分层悬浮图标）。
        event.setCanceled(true);
        SeaChartSettings settings = SeaChartLocatorItem.getSettings(stack);
        boolean isMainHand = event.getHand() == InteractionHand.MAIN_HAND;
        HandTextureSlot slot = isMainHand ? MAIN_HAND_SLOT : OFF_HAND_SLOT;
        String dimId = player.level().dimension().location().toString();
        SeaChartSyncPayload snap = SeaChartClientState.latestForDimension(dimId);
        long nowMs = Util.getMillis();
        updateChartTextureIfNeeded(mc, player, dimId, settings, snap, slot, isMainHand ? "main" : "off", nowMs);
        if (slot.textureId == null) return;

        HumanoidArm arm = isMainHand ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean twoHanded = isMainHand && player.getOffhandItem().isEmpty();

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        int packedLight = event.getPackedLight();
        int chartLight = Math.max(packedLight, 0x00E000E0);

        poseStack.pushPose();
        try {
            float equip = event.getEquipProgress();
            float swing = event.getSwingProgress();
            float pitch = event.getInterpolatedPitch();

            if (twoHanded) {
                // 双手居中端图姿态（对齐原版 ItemInHandRenderer 两手 2:1 缩放占比与俯视倾角）。
                float tilt = Mth.clamp(1.0F - (pitch / 45.0F) + 0.1F, 0.0F, 1.0F);
                tilt = -Mth.cos(tilt * Mth.PI) * 0.5F + 0.5F;
                poseStack.translate(0.0F, 0.04F - equip * 1.2F - tilt * 0.42F, -0.72F);
                poseStack.mulPose(Axis.XP.rotationDegrees(tilt * -64.0F));
                poseStack.scale(0.76F, 0.76F, 0.76F);
                poseStack.translate(-0.5F, -0.5F, 0.0F);
            } else {
                // 单手（主手副手同时持物或副手持图）贴边端图姿态（严格按原版 0.38 缩放 = 双手的 1/2）。
                float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
                poseStack.translate(side * 0.48F, -0.20F - equip * 1.2F, -0.75F);
                poseStack.mulPose(Axis.YP.rotationDegrees(side * -12.0F));
                if (swing > 0.0F) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * -Mth.sin(swing * Mth.PI) * 18.0F));
                }
                poseStack.scale(0.38F, 0.38F, 0.38F);
                poseStack.translate(-0.5F, -0.5F, 0.0F);
            }

            // 1. 底层 128x128 地形底图与低对比测距圈（z = 0）
            VertexConsumer baseVc = buffer.getBuffer(RenderType.text(slot.textureId));
            Matrix4f mat = poseStack.last().pose();
            baseVc.addVertex(mat, 0.0F, 0.0F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F).setLight(chartLight);
            baseVc.addVertex(mat, 1.0F, 0.0F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F).setLight(chartLight);
            baseVc.addVertex(mat, 1.0F, 1.0F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F).setLight(chartLight);
            baseVc.addVertex(mat, 0.0F, 1.0F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F).setLight(chartLight);

            // 2. 独立高清悬浮图标层与雷达扫频层（z > 0，仿原版 MapRenderer 分层渲染，亚像素精确坐标与平滑旋转）
            ScanOverlayMode scanMode = resolveScanOverlayMode(snap, settings, slot.lastRenderHadUnscanned);
            renderFloatingIcons(poseStack, buffer, player, dimId, settings, snap, scanMode, nowMs, chartLight);
        } finally {
            poseStack.popPose();
        }
    }

    static ScanOverlayMode resolveScanOverlayMode(@Nullable SeaChartSyncPayload snap,
                                                  SeaChartSettings settings,
                                                  boolean hadUnscanned) {
        if (snap == null || snap.isCoarse() || snap.scaleBlocks() != settings.scaleBlocks()) {
            return ScanOverlayMode.ACTIVE;
        }
        if (snap.isScanning() || hadUnscanned) {
            return ScanOverlayMode.SUBTLE;
        }
        return ScanOverlayMode.NONE;
    }

    static float computeSharpenRadiusPx(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= SHARPEN_DURATION_MS) {
            return -1.0F;
        }
        float t = (float) elapsedMs / (float) SHARPEN_DURATION_MS;
        float inv = 1.0F - t;
        return MAX_SWEEP_RADIUS_PX * (1.0F - inv * inv);
    }

    private static void renderFloatingIcons(PoseStack poseStack, MultiBufferSource buffer,
                                            AbstractClientPlayer player, String dimId, SeaChartSettings settings,
                                            @Nullable SeaChartSyncPayload snap, ScanOverlayMode scanMode,
                                            long nowMs, int chartLight) {
        renderFloatingIcons(
                poseStack,
                tex -> buffer.getBuffer(RenderType.text(tex)),
                player.getX(),
                player.getZ(),
                player.getYRot(),
                dimId,
                settings,
                snap,
                scanMode,
                nowMs,
                chartLight);
    }

    static void renderFloatingIcons(PoseStack poseStack, Function<ResourceLocation, VertexConsumer> bufferProvider,
                                    double playerX, double playerZ, float yawDeg,
                                    SeaChartSettings settings, @Nullable SeaChartSyncPayload snap, int chartLight) {
        String dimId = snap != null ? snap.dimensionId() : "";
        ScanOverlayMode mode = resolveScanOverlayMode(snap, settings, false);
        renderFloatingIcons(poseStack, bufferProvider, playerX, playerZ, yawDeg, dimId, settings, snap, mode, 0L, chartLight);
    }

    static void renderFloatingIcons(PoseStack poseStack, Function<ResourceLocation, VertexConsumer> bufferProvider,
                                    double playerX, double playerZ, float yawDeg, String dimId,
                                    SeaChartSettings settings, @Nullable SeaChartSyncPayload snap,
                                    ScanOverlayMode scanMode, long nowMs, int chartLight) {
        VertexConsumer iconVc = bufferProvider.apply(ICON_ATLAS);

        double yawRad = Math.toRadians(yawDeg);
        boolean headingUp = settings.headingUp();
        double rotAngle = headingUp ? (Math.PI - yawRad) : 0.0;
        double cosA = Math.cos(rotAngle);
        double sinA = Math.sin(rotAngle);
        double blocksPerPx = (settings.scaleBlocks() * 2.0) / MAP_SPAN;

        // 2a. 指北标 'N'（悬浮在外圈正北方向，不随图旋转倒置）
        double nxPx = Mth.clamp(MAP_CENTER + 53.5 * sinA, MAP_MIN + 3.5, MAP_MAX - 3.5);
        double nyPx = Mth.clamp(MAP_CENTER - 53.5 * cosA, MAP_MIN + 3.5, MAP_MAX - 3.5);
        drawFloatingSprite(poseStack, iconVc, nxPx, nyPx, 0.0020F, SIZE_NORTH_BADGE, 0.0F, 1, 0, chartLight);

        // 2b. 海上遗迹高清图标与图外边缘指示点（先集中用完 ICON_ATLAS 缓冲，暂存决战变体角标到第二批绘制，
        // 避免中途切换 WHITE_TEX 导致 MultiBufferSource.BufferSource 刷出并关闭共享 BufferBuilder）
        @Nullable List<PendingVariantPip> pendingPips = null;
        if (snap != null) {
            List<SeaChartSyncPayload.MarkerEntry> markers = snap.markers();
            float offMapZ = 0.0030F;
            float inMapVanillaZ = 0.0055F;
            float inMapModZ = 0.0085F;

            for (SeaChartSyncPayload.MarkerEntry m : markers) {
                double dx = m.worldX() - playerX;
                double dz = m.worldZ() - playerZ;
                double rx = dx * cosA - dz * sinA;
                double rz = dx * sinA + dz * cosA;
                double pxF = MAP_CENTER + rx / blocksPerPx;
                double pyF = MAP_CENTER + rz / blocksPerPx;

                int colIdx = atlasColumnForKind(m.kind());
                boolean inside = pxF >= MAP_MIN + 3.0 && pxF <= MAP_MAX - 3.0
                        && pyF >= MAP_MIN + 3.0 && pyF <= MAP_MAX - 3.0;
                if (inside) {
                    boolean isModRelic = m.kind() <= SeaChartSyncPayload.KIND_ABYSSAL_BASE
                            || m.kind() >= SeaChartSyncPayload.KIND_ACTIVE_PORTAL;
                    float z = isModRelic ? inMapModZ : inMapVanillaZ;
                    if (isModRelic) inMapModZ += 0.00035F;
                    else inMapVanillaZ += 0.00035F;
                    drawFloatingSprite(poseStack, iconVc, pxF, pyF, z, SIZE_RELIC_ICON, 0.0F, colIdx, 1, chartLight);
                    PendingVariantPip pip = createVariantPip(m.kind(), pxF, pyF, z + 0.00012F);
                    if (pip != null) {
                        if (pendingPips == null) pendingPips = new ArrayList<>(4);
                        pendingPips.add(pip);
                    }
                } else {
                    double vx = pxF - MAP_CENTER;
                    double vy = pyF - MAP_CENTER;
                    double maxComp = Math.max(Math.abs(vx), Math.abs(vy));
                    double halfLimit = (MAP_SPAN * 0.5) - 2.2;
                    double ex = MAP_CENTER + (vx / Math.max(1.0E-4, maxComp)) * halfLimit;
                    double ey = MAP_CENTER + (vy / Math.max(1.0E-4, maxComp)) * halfLimit;
                    drawFloatingSprite(poseStack, iconVc, ex, ey, offMapZ, SIZE_OFFMAP_PIP, 0.0F, colIdx, 2, chartLight);
                    PendingVariantPip pip = createVariantPip(m.kind(), ex, ey, offMapZ + 0.00012F);
                    if (pip != null) {
                        if (pendingPips == null) pendingPips = new ArrayList<>(4);
                        pendingPips.add(pip);
                    }
                    offMapZ += 0.00025F;
                }
            }
        }

        // 2c. 最顶层玩家高清方向指针（白底深边，360° 浮点平滑旋转，无碍眼蓝环）
        float arrowRotDeg = headingUp ? 0.0F : (180.0F - yawDeg);
        drawFloatingSprite(poseStack, iconVc, MAP_CENTER, MAP_CENTER, 0.0140F, SIZE_PLAYER_ARROW, arrowRotDeg, 0, 0, chartLight);

        // 2d. 雷达扫描扇形余辉 / 扫描指示灯 + 决战变体色菱形角标统一并入单次 WHITE_TEX 批次，
        // 在 iconVc 写入完毕后再切换 WHITE_TEX，避免共享 BufferBuilder 提前刷出导致 Not building!。
        if (scanMode != ScanOverlayMode.NONE || pendingPips != null) {
            VertexConsumer whiteVc = bufferProvider.apply(RenderPrimitives.WHITE_TEX);
            if (scanMode != ScanOverlayMode.NONE) {
                drawRadarScanOverlay(poseStack, whiteVc, dimId, scanMode, nowMs, chartLight);
            }
            if (pendingPips != null) {
                for (PendingVariantPip pip : pendingPips) {
                    drawDecisiveVariantPip(poseStack, whiteVc, pip, chartLight);
                }
            }
        }
    }

    // 60 FPS 悬浮层顺时针雷达扫描扇形 + 扫描射线 + 右上角呼吸指示灯（零底图纹理重传，alpha 严格高于 text 着色器 0.1 裁剪阈值）。
    private static void drawRadarScanOverlay(PoseStack poseStack, VertexConsumer whiteVc, String dimId,
                                             ScanOverlayMode scanMode, long nowMs, int light) {
        boolean abyssal = AbyssalDimensionConstants.DIMENSION_ID.equals(dimId);
        int sr = abyssal ? ABYSSAL_SWEEP_R : SWEEP_R;
        int sg = abyssal ? ABYSSAL_SWEEP_G : SWEEP_G;
        int sb = abyssal ? ABYSSAL_SWEEP_B : SWEEP_B;

        double phase = (Math.floorMod(nowMs, RADAR_SWEEP_PERIOD_MS)) / (double) RADAR_SWEEP_PERIOD_MS;
        double leadRad = phase * (Math.PI * 2.0);
        float radius = 55.5F / TEX_SIZE;
        float cx = 0.5F;
        float cy = 0.5F;
        float sweepZ = 0.0012F;

        int maxTrailAlpha = scanMode == ScanOverlayMode.ACTIVE ? 112 : 68;
        int minTrailAlpha = scanMode == ScanOverlayMode.ACTIVE ? 32 : 28;
        int beamAlpha = scanMode == ScanOverlayMode.ACTIVE ? 188 : 118;

        Matrix4f m = poseStack.last().pose();
        for (int i = 0; i < SWEEP_TRAIL_SEGMENTS; i++) {
            double aLead = leadRad - Math.toRadians(i * SWEEP_TRAIL_STEP_DEG);
            double aTrail = leadRad - Math.toRadians((i + 1) * SWEEP_TRAIL_STEP_DEG);
            float t = (float) i / (float) SWEEP_TRAIL_SEGMENTS;
            int alpha = Math.round(Mth.lerp(t, maxTrailAlpha, minTrailAlpha));
            emitRadarWedge(whiteVc, m, cx, cy, sweepZ, radius, aLead, aTrail, sr, sg, sb, alpha, light);
        }
        // 前端高光扫描主射线（1.6° 窄楔）
        emitRadarWedge(whiteVc, m, cx, cy, sweepZ + 0.00015F, radius,
                leadRad, leadRad - Math.toRadians(1.6), sr, sg, sb, beamAlpha, light);

        // 右上角脉冲呼吸指示灯（位于内框右上角外沿，不遮挡地图中心与四角铆钉）
        float pulse = 0.55F + 0.45F * Mth.sin((float) (nowMs * 0.011));
        int lampAlpha = Math.max(48, Math.round((scanMode == ScanOverlayMode.ACTIVE ? 235 : 155) * pulse));
        float lampX = 117.5F / TEX_SIZE;
        float lampY = 1.0F - (10.5F / TEX_SIZE);
        float lampHalf = 0.013F;
        poseStack.pushPose();
        poseStack.translate(lampX, lampY, 0.0145F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        Matrix4f lm = poseStack.last().pose();
        whiteVc.addVertex(lm, -lampHalf, -lampHalf, 0.0F).setColor(sr, sg, sb, lampAlpha).setUv(0.0F, 1.0F).setLight(light);
        whiteVc.addVertex(lm, lampHalf, -lampHalf, 0.0F).setColor(sr, sg, sb, lampAlpha).setUv(1.0F, 1.0F).setLight(light);
        whiteVc.addVertex(lm, lampHalf, lampHalf, 0.0F).setColor(sr, sg, sb, lampAlpha).setUv(1.0F, 0.0F).setLight(light);
        whiteVc.addVertex(lm, -lampHalf, lampHalf, 0.0F).setColor(sr, sg, sb, lampAlpha).setUv(0.0F, 0.0F).setLight(light);
        poseStack.popPose();
    }

    private static void emitRadarWedge(VertexConsumer vc, Matrix4f m, float cx, float cy, float z, float radius,
                                       double aLead, double aTrail, int r, int g, int b, int a, int light) {
        float xLead = cx + (float) Math.sin(aLead) * radius;
        float yLead = cy + (float) Math.cos(aLead) * radius;
        float xTrail = cx + (float) Math.sin(aTrail) * radius;
        float yTrail = cy + (float) Math.cos(aTrail) * radius;
        // CCW 绕序（正面朝 +Z）：圆心 -> 前端点 -> 拖尾点 -> 圆心
        vc.addVertex(m, cx, cy, z).setColor(r, g, b, a).setUv(0.0F, 0.0F).setLight(light);
        vc.addVertex(m, xLead, yLead, z).setColor(r, g, b, a).setUv(1.0F, 0.0F).setLight(light);
        vc.addVertex(m, xTrail, yTrail, z).setColor(r, g, b, a).setUv(1.0F, 1.0F).setLight(light);
        vc.addVertex(m, cx, cy, z).setColor(r, g, b, a).setUv(0.0F, 1.0F).setLight(light);
    }

    private static @Nullable PendingVariantPip createVariantPip(byte kind, double pxF, double pyF, float z) {
        DecisiveBossVariant variant = DecisiveBossVariant.byChartKind(kind);
        if (variant == null || variant == DecisiveBossVariant.PACHINA) {
            return null;
        }
        return new PendingVariantPip(variant.iconTintArgb(), pxF, pyF, z);
    }

    private static void drawDecisiveVariantPip(PoseStack poseStack, VertexConsumer pipVc,
                                               PendingVariantPip pip, int light) {
        int argb = pip.argb();
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        float qx = (float) (pip.pxF() / TEX_SIZE);
        float qy = (float) (1.0 - (pip.pyF() / TEX_SIZE));
        float half = 0.011F;
        poseStack.pushPose();
        poseStack.translate(qx, qy, pip.z());
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        Matrix4f m = poseStack.last().pose();
        pipVc.addVertex(m, -half, -half, 0.0F).setColor(r, g, b, 255).setUv(0.0F, 1.0F).setLight(light);
        pipVc.addVertex(m, half, -half, 0.0F).setColor(r, g, b, 255).setUv(1.0F, 1.0F).setLight(light);
        pipVc.addVertex(m, half, half, 0.0F).setColor(r, g, b, 255).setUv(1.0F, 0.0F).setLight(light);
        pipVc.addVertex(m, -half, half, 0.0F).setColor(r, g, b, 255).setUv(0.0F, 0.0F).setLight(light);
        poseStack.popPose();
    }

    private static void drawFloatingSprite(PoseStack poseStack, VertexConsumer vc,
                                           double pxF, double pyF, float z, float size, float rotDeg,
                                           int col, int row, int light) {
        float qx = (float) (pxF / TEX_SIZE);
        float qy = (float) (1.0 - (pyF / TEX_SIZE));
        float half = size * 0.5F;
        float u0 = col / ATLAS_COLS;
        float u1 = (col + 1) / ATLAS_COLS;
        float v0 = row / ATLAS_ROWS;
        float v1 = (row + 1) / ATLAS_ROWS;

        poseStack.pushPose();
        poseStack.translate(qx, qy, z);
        if (rotDeg != 0.0F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(rotDeg));
        }
        Matrix4f m = poseStack.last().pose();
        vc.addVertex(m, -half, -half, 0.0F).setColor(255, 255, 255, 255).setUv(u0, v1).setLight(light);
        vc.addVertex(m, half, -half, 0.0F).setColor(255, 255, 255, 255).setUv(u1, v1).setLight(light);
        vc.addVertex(m, half, half, 0.0F).setColor(255, 255, 255, 255).setUv(u1, v0).setLight(light);
        vc.addVertex(m, -half, half, 0.0F).setColor(255, 255, 255, 255).setUv(u0, v0).setLight(light);
        poseStack.popPose();
    }

    private static void updateChartTextureIfNeeded(Minecraft mc, AbstractClientPlayer player, String dimId,
                                                   SeaChartSettings settings, @Nullable SeaChartSyncPayload snap,
                                                   HandTextureSlot slot, String suffix, long nowMs) {
        if (snap != slot.lastObservedSnap) {
            SeaChartSyncPayload prev = slot.lastObservedSnap;
            if (prev != null && prev.isCoarse()
                    && snap != null && !snap.isCoarse()
                    && prev.dimensionId().equals(snap.dimensionId())
                    && prev.scaleBlocks() == snap.scaleBlocks()) {
                slot.previousCoarseSnap = prev;
                slot.sharpenStartMs = nowMs;
            } else if (snap == null || snap.isCoarse()
                    || (slot.previousCoarseSnap != null
                    && (!slot.previousCoarseSnap.dimensionId().equals(dimId)
                    || slot.previousCoarseSnap.scaleBlocks() != snap.scaleBlocks()))) {
                slot.previousCoarseSnap = null;
                slot.sharpenStartMs = 0L;
            }
            slot.lastObservedSnap = snap;
        }

        float sharpenRadiusPx = -1.0F;
        int sharpenBucket = -1;
        if (slot.previousCoarseSnap != null) {
            long elapsed = nowMs - slot.sharpenStartMs;
            sharpenRadiusPx = computeSharpenRadiusPx(elapsed);
            if (sharpenRadiusPx < 0.0F) {
                slot.previousCoarseSnap = null;
                slot.sharpenStartMs = 0L;
            } else {
                sharpenBucket = (int) (elapsed / 33L);
            }
        }

        int quantPos = Math.max(1, settings.scaleBlocks() / 128);
        int qX = Mth.floor(player.getX() / quantPos);
        int qZ = Mth.floor(player.getZ() / quantPos);
        // 北向上模式下底图不随视角旋转，原地转头无需重绘底图或上传纹理，仅由悬浮玩家箭头每帧平滑旋转。
        int qYaw = settings.headingUp() ? Math.floorMod(Math.round(player.getYRot() / 2.0F), 180) : 0;
        RedrawKey key = new RedrawKey(SeaChartClientState.revision(), dimId, settings.scaleBlocks(),
                settings.headingUp(), qX, qZ, qYaw, sharpenBucket);

        if (slot.texture != null && key.equals(slot.lastKey)) {
            return;
        }
        slot.lastKey = key;

        if (slot.texture == null) {
            slot.texture = new DynamicTexture(TEX_SIZE, TEX_SIZE, true);
            slot.textureId = mc.getTextureManager().register(PiranPort.MODID + "_sea_chart_hand_" + suffix, slot.texture);
        }
        NativeImage img = slot.texture.getPixels();
        if (img == null) return;

        slot.lastRenderHadUnscanned = renderTerrainBaseBitmap(
                img, player.getX(), player.getZ(), player.getYRot(),
                dimId, settings, snap, slot.previousCoarseSnap, sharpenRadiusPx);
        slot.texture.upload();
    }

    private static boolean renderTerrainBaseBitmap(NativeImage img, double playerX, double playerZ, float yawDeg,
                                                   String dimId, SeaChartSettings settings,
                                                   @Nullable SeaChartSyncPayload snap,
                                                   @Nullable SeaChartSyncPayload coarseSnap,
                                                   float sharpenRadiusPx) {
        boolean abyssalPalette = AbyssalDimensionConstants.DIMENSION_ID.equals(dimId);
        int colBevel = abyssalPalette ? COL_ABYSSAL_FRAME_BEVEL : COL_FRAME_BEVEL;
        int colUnscannedBg = abyssalPalette ? COL_ABYSSAL_UNSCANNED_BG : COL_UNSCANNED_BG;
        int colUnscannedGrid = abyssalPalette ? COL_ABYSSAL_UNSCANNED_GRID : COL_UNSCANNED_GRID;
        int colDeepSea = abyssalPalette ? COL_ABYSSAL_DEEP_SEA : COL_DEEP_SEA;
        int colSea = abyssalPalette ? COL_ABYSSAL_SEA : COL_SEA;
        int colLand = abyssalPalette ? COL_ABYSSAL_LAND : COL_LAND;
        int colCoast = abyssalPalette ? COL_ABYSSAL_COAST : COL_COAST;
        int ringR = abyssalPalette ? ABYSSAL_RING_R : RING_R;
        int ringG = abyssalPalette ? ABYSSAL_RING_G : RING_G;
        int ringB = abyssalPalette ? ABYSSAL_RING_B : RING_B;
        int sweepR = abyssalPalette ? ABYSSAL_SWEEP_R : SWEEP_R;
        int sweepG = abyssalPalette ? ABYSSAL_SWEEP_G : SWEEP_G;
        int sweepB = abyssalPalette ? ABYSSAL_SWEEP_B : SWEEP_B;

        // 1. 外框与未扫描暗经纬网格底（明确区分“正在扫描/未覆盖区域”与“真实海水”）
        for (int y = 0; y < TEX_SIZE; y++) {
            for (int x = 0; x < TEX_SIZE; x++) {
                boolean outer = x < 3 || x >= TEX_SIZE - 3 || y < 3 || y >= TEX_SIZE - 3;
                boolean bevel = x < MAP_MIN || x > MAP_MAX || y < MAP_MIN || y > MAP_MAX;
                if (outer) {
                    img.setPixelRGBA(x, y, COL_FRAME_OUTER);
                } else if (bevel) {
                    img.setPixelRGBA(x, y, (x == 3 || y == 3 || x == TEX_SIZE - 4 || y == TEX_SIZE - 4)
                            ? colBevel : COL_FRAME_OUTER);
                } else {
                    boolean gridLine = ((x - MAP_MIN) & 7) == 0 || ((y - MAP_MIN) & 7) == 0;
                    img.setPixelRGBA(x, y, gridLine ? colUnscannedGrid : colUnscannedBg);
                }
            }
        }
        // 四角金属铆钉
        int[] rivets = {4, TEX_SIZE - 5};
        for (int rx : rivets) {
            for (int ry : rivets) {
                img.setPixelRGBA(rx, ry, COL_FRAME_RIVET);
            }
        }

        double yawRad = Math.toRadians(yawDeg);
        double rotAngle = settings.headingUp() ? (Math.PI - yawRad) : 0.0;
        double cosA = Math.cos(rotAngle);
        double sinA = Math.sin(rotAngle);
        double blocksPerPx = (settings.scaleBlocks() * 2.0) / MAP_SPAN;
        boolean hadUnscanned = snap == null;

        // 2. 绘制 128x128 2-bit 海陆/深海/河流底图；若处于粗->精锐化窗口，按径向锁波半径无缝过渡
        if (snap != null) {
            byte[] cellState = CELL_STATE_BUF;
            double snapStep = (snap.scaleBlocks() * 2.0) / SeaChartSyncPayload.GRID_SIZE;
            double snapOriginX = snap.centerX() - snap.scaleBlocks();
            double snapOriginZ = snap.centerZ() - snap.scaleBlocks();

            boolean blendingSharpen = sharpenRadiusPx >= 0.0F && coarseSnap != null;
            double coarseStep = blendingSharpen ? (coarseSnap.scaleBlocks() * 2.0) / SeaChartSyncPayload.GRID_SIZE : 0.0;
            double coarseOriginX = blendingSharpen ? coarseSnap.centerX() - coarseSnap.scaleBlocks() : 0.0;
            double coarseOriginZ = blendingSharpen ? coarseSnap.centerZ() - coarseSnap.scaleBlocks() : 0.0;
            float sharpenRadiusSqr = sharpenRadiusPx * sharpenRadiusPx;

            for (int py = 0; py < MAP_SPAN; py++) {
                double dyCenter = py + MAP_MIN - MAP_CENTER;
                double sy = dyCenter * blocksPerPx;
                int rowOff = py * MAP_SPAN;
                for (int px = 0; px < MAP_SPAN; px++) {
                    double dxCenter = px + MAP_MIN - MAP_CENTER;
                    double sx = dxCenter * blocksPerPx;
                    double wx = playerX + sx * cosA + sy * sinA;
                    double wz = playerZ - sx * sinA + sy * cosA;

                    byte sampled = -1;
                    if (blendingSharpen && (dxCenter * dxCenter + dyCenter * dyCenter) > sharpenRadiusSqr) {
                        int cgx = Mth.floor((wx - coarseOriginX) / coarseStep);
                        int cgz = Mth.floor((wz - coarseOriginZ) / coarseStep);
                        if (coarseSnap.isCellInBounds(cgx, cgz)) {
                            sampled = coarseSnap.cellAt(cgx, cgz);
                        }
                    }
                    if (sampled < 0) {
                        int gx = Mth.floor((wx - snapOriginX) / snapStep);
                        int gz = Mth.floor((wz - snapOriginZ) / snapStep);
                        if (snap.isCellInBounds(gx, gz)) {
                            sampled = snap.cellAt(gx, gz);
                        }
                    }

                    if (sampled < 0) {
                        cellState[rowOff + px] = -1;
                        hadUnscanned = true;
                    } else {
                        cellState[rowOff + px] = sampled;
                        int col = switch (sampled) {
                            case SeaChartSyncPayload.CELL_LAND -> colLand;
                            case SeaChartSyncPayload.CELL_RIVER -> COL_RIVER;
                            case SeaChartSyncPayload.CELL_DEEP_OCEAN -> colDeepSea;
                            default -> colSea;
                        };
                        img.setPixelRGBA(px + MAP_MIN, py + MAP_MIN, col);
                    }
                }
            }
            // 在所有「陆地(1) 邻接 已知水域(海洋0/深海3/河流2)」处完整封口描 1px 边线（越界 -1 不描边）：
            // 邻海用亮青海岸线，邻河用柔和青蓝河岸线，确保海湾与河口无缝衔接且绝不断口。
            for (int py = 0; py < MAP_SPAN; py++) {
                int rowOff = py * MAP_SPAN;
                for (int px = 0; px < MAP_SPAN; px++) {
                    if (cellState[rowOff + px] != SeaChartSyncPayload.CELL_LAND) continue;
                    byte left = px > 0 ? cellState[rowOff + px - 1] : -1;
                    byte right = px < MAP_SPAN - 1 ? cellState[rowOff + px + 1] : -1;
                    byte up = py > 0 ? cellState[rowOff - MAP_SPAN + px] : -1;
                    byte down = py < MAP_SPAN - 1 ? cellState[rowOff + MAP_SPAN + px] : -1;
                    boolean touchesOcean = isOceanState(left) || isOceanState(right) || isOceanState(up) || isOceanState(down);
                    if (touchesOcean) {
                        img.setPixelRGBA(px + MAP_MIN, py + MAP_MIN, colCoast);
                    } else if (left == SeaChartSyncPayload.CELL_RIVER || right == SeaChartSyncPayload.CELL_RIVER
                            || up == SeaChartSyncPayload.CELL_RIVER || down == SeaChartSyncPayload.CELL_RIVER) {
                        img.setPixelRGBA(px + MAP_MIN, py + MAP_MIN, COL_RIVER_BANK);
                    }
                }
            }
        }

        // 3. 克制的低对比 alpha 混合雷达测距圈（3 圈）与淡色虚线十字轴（无中心干扰蓝环）
        for (int i = MAP_MIN; i <= MAP_MAX; i++) {
            if ((i & 1) == 0) {
                blendAlpha(img, i, MAP_CENTER, ringR, ringG, ringB, AXIS_ALPHA, colCoast);
                blendAlpha(img, MAP_CENTER, i, ringR, ringG, ringB, AXIS_ALPHA, colCoast);
            }
        }
        drawCircle(img, MAP_CENTER, MAP_CENTER, 19, ringR, ringG, ringB, RING_ALPHA, colCoast);
        drawCircle(img, MAP_CENTER, MAP_CENTER, 38, ringR, ringG, ringB, RING_ALPHA, colCoast);
        drawCircle(img, MAP_CENTER, MAP_CENTER, 56, ringR, ringG, ringB, RING_ALPHA, colCoast);

        // 4. 粗->精径向雷达锁波高光环（波前扫过时清晰点亮，凸显从模糊轮廓锁入高清海岸线的瞬间）
        if (sharpenRadiusPx >= 1.0F && coarseSnap != null && snap != null) {
            int outerR = Math.min(58, Mth.ceil(sharpenRadiusPx + 1.0F));
            int minY = Math.max(MAP_MIN, MAP_CENTER - outerR);
            int maxY = Math.min(MAP_MAX, MAP_CENTER + outerR);
            int minX = Math.max(MAP_MIN, MAP_CENTER - outerR);
            int maxX = Math.min(MAP_MAX, MAP_CENTER + outerR);
            for (int y = minY; y <= maxY; y++) {
                float dy = y - MAP_CENTER;
                for (int x = minX; x <= maxX; x++) {
                    float dx = x - MAP_CENTER;
                    float dist = Mth.sqrt(dx * dx + dy * dy);
                    float delta = sharpenRadiusPx - dist;
                    if (delta >= -0.8F && delta <= 3.2F) {
                        float waveAlpha = delta <= 0.8F ? 0.62F : 0.42F * (1.0F - (delta - 0.8F) / 2.4F);
                        blendAlphaUnconditional(img, x, y, sweepR, sweepG, sweepB, waveAlpha);
                    }
                }
            }
        }

        return hadUnscanned;
    }

    private static void blendAlphaUnconditional(NativeImage img, int x, int y, int sr, int sg, int sb, float alpha) {
        if (x < MAP_MIN || x > MAP_MAX || y < MAP_MIN || y > MAP_MAX) return;
        int bg = img.getPixelRGBA(x, y);
        int br = bg & 0xFF;
        int bgG = (bg >> 8) & 0xFF;
        int bb = (bg >> 16) & 0xFF;
        float inv = 1.0F - alpha;
        int r = Math.min(255, Math.round(br * inv + sr * alpha));
        int g = Math.min(255, Math.round(bgG * inv + sg * alpha));
        int b = Math.min(255, Math.round(bb * inv + sb * alpha));
        img.setPixelRGBA(x, y, abgr(255, r, g, b));
    }

    private static boolean isOceanState(byte state) {
        return state == SeaChartSyncPayload.CELL_OCEAN || state == SeaChartSyncPayload.CELL_DEEP_OCEAN;
    }

    private static void drawCircle(NativeImage img, int cx, int cy, int r,
                                   int sr, int sg, int sb, float alpha, int colCoast) {
        int x = r;
        int y = 0;
        int err = 1 - x;
        while (x >= y) {
            blendAlpha(img, cx + x, cy + y, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx + y, cy + x, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx - y, cy + x, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx - x, cy + y, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx - x, cy - y, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx - y, cy - x, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx + y, cy - x, sr, sg, sb, alpha, colCoast);
            blendAlpha(img, cx + x, cy - y, sr, sg, sb, alpha, colCoast);
            y++;
            if (err < 0) {
                err += 2 * y + 1;
            } else {
                x--;
                err += 2 * (y - x + 1);
            }
        }
    }

    private static void blendAlpha(NativeImage img, int x, int y, int sr, int sg, int sb, float alpha, int colCoast) {
        if (x < MAP_MIN || x > MAP_MAX || y < MAP_MIN || y > MAP_MAX) return;
        int bg = img.getPixelRGBA(x, y);
        // 避免测距圈盖暗海岸线与河岸封口线。
        if (bg == colCoast || bg == COL_RIVER_BANK) return;
        int br = bg & 0xFF;
        int bgG = (bg >> 8) & 0xFF;
        int bb = (bg >> 16) & 0xFF;
        float inv = 1.0F - alpha;
        int r = Math.min(255, Math.round(br * inv + sr * alpha));
        int g = Math.min(255, Math.round(bgG * inv + sg * alpha));
        int b = Math.min(255, Math.round(bb * inv + sb * alpha));
        img.setPixelRGBA(x, y, abgr(255, r, g, b));
    }
}
