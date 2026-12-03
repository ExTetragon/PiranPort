package com.lex0v0.piranport.client.render.item;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.content.item.SeaChartLocatorItem;
import com.lex0v0.piranport.content.item.chart.SeaChartSettings;
import com.lex0v0.piranport.network.SeaChartClientState;
import com.lex0v0.piranport.network.payload.SeaChartSyncPayload;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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

// 0.3.3 纯手持雷达海图第一人称渲染器（零 Mixin、零 GUI 弹窗）：
// 仿原版藏宝图手持姿态，绘制 128x128 深海暗底 + 亮青海陆边界线 + 居中多层雷达玩家标点 + 7 色遗迹像素图标与边缘圆点。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class SeaChartHandRenderer {
    private static final int TEX_SIZE = 128;
    private static final int MAP_MIN = 6;
    private static final int MAP_MAX = 121;
    private static final int MAP_SPAN = MAP_MAX - MAP_MIN + 1; // 116 px
    private static final int MAP_CENTER = 64;

    // NativeImage.setPixelRGBA 使用 ABGR 小端序（0xAABBGGRR）。
    private static int abgr(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }

    private static final int COL_FRAME_OUTER = abgr(255, 22, 30, 44);
    private static final int COL_FRAME_BEVEL = abgr(255, 58, 78, 102);
    private static final int COL_FRAME_RIVET = abgr(255, 118, 152, 186);
    private static final int COL_SEA = abgr(255, 11, 26, 43);          // #0B1A2B
    private static final int COL_LAND = abgr(255, 31, 53, 75);         // #1F354B
    private static final int COL_COAST = abgr(255, 124, 199, 232);     // #7CC7E8
    private static final int COL_RING = abgr(255, 34, 88, 116);
    private static final int COL_AXIS = abgr(255, 24, 58, 80);
    private static final int COL_PLAYER_RING = abgr(255, 90, 235, 248);
    private static final int COL_PLAYER_CORE = abgr(255, 242, 252, 255);
    private static final int COL_SHADOW = abgr(255, 8, 14, 24);

    // 7 类海上遗迹辨识色
    private static final int COL_PORTAL = abgr(255, 56, 232, 245);     // 青色菱形
    private static final int COL_SUPPLY = abgr(255, 244, 218, 76);     // 明黄箱标
    private static final int COL_OUTPOST = abgr(255, 246, 138, 46);    // 橙色十字跑道
    private static final int COL_BASE = abgr(255, 236, 52, 118);       // 红紫要塞
    private static final int COL_SHIPWRECK = abgr(255, 214, 194, 156); // 浅米沉船
    private static final int COL_TREASURE = abgr(255, 242, 184, 48);   // 金色 X
    private static final int COL_MONUMENT = abgr(255, 57, 196, 155);   // 海绿神殿

    private record RedrawKey(long snapRevision, String dimId, int scaleBlocks, boolean headingUp,
                             int quantX, int quantZ, int quantYaw) {}

    private static final class HandTextureSlot {
        @Nullable DynamicTexture texture;
        @Nullable ResourceLocation textureId;
        @Nullable RedrawKey lastKey;
    }

    private static final HandTextureSlot MAIN_HAND_SLOT = new HandTextureSlot();
    private static final HandTextureSlot OFF_HAND_SLOT = new HandTextureSlot();
    private static final byte[] CELL_STATE_BUF = new byte[MAP_SPAN * MAP_SPAN];

    private SeaChartHandRenderer() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SeaChartClientState.clear();
        MAIN_HAND_SLOT.lastKey = null;
        OFF_HAND_SLOT.lastKey = null;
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

        // 取消原版平面物品绘制，改为第一人称手持战术海图平面（仿原版藏宝图姿态）。
        event.setCanceled(true);
        SeaChartSettings settings = SeaChartLocatorItem.getSettings(stack);
        boolean isMainHand = event.getHand() == InteractionHand.MAIN_HAND;
        HandTextureSlot slot = isMainHand ? MAIN_HAND_SLOT : OFF_HAND_SLOT;
        updateChartTextureIfNeeded(mc, player, settings, slot, isMainHand ? "main" : "off");
        if (slot.textureId == null) return;

        HumanoidArm arm = isMainHand ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean twoHanded = isMainHand && player.getOffhandItem().isEmpty();

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        int packedLight = event.getPackedLight();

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

            RenderType renderType = RenderType.text(slot.textureId);
            VertexConsumer vc = buffer.getBuffer(renderType);
            Matrix4f mat = poseStack.last().pose();
            // 全亮战术屏幕（逆时针 CCW 朝向镜头 +Z 渲染，防止背面剔除隐形）。
            int chartLight = Math.max(packedLight, 0x00D000D0);
            vc.addVertex(mat, 0.0F, 0.0F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F).setLight(chartLight);
            vc.addVertex(mat, 1.0F, 0.0F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F).setLight(chartLight);
            vc.addVertex(mat, 1.0F, 1.0F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F).setLight(chartLight);
            vc.addVertex(mat, 0.0F, 1.0F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F).setLight(chartLight);
        } finally {
            poseStack.popPose();
        }
    }

    private static void updateChartTextureIfNeeded(Minecraft mc, AbstractClientPlayer player,
                                                   SeaChartSettings settings, HandTextureSlot slot, String suffix) {
        String dimId = player.level().dimension().location().toString();
        SeaChartSyncPayload snap = SeaChartClientState.latestForDimension(dimId);
        int quantPos = Math.max(1, settings.scaleBlocks() / 128);
        int qX = Mth.floor(player.getX() / quantPos);
        int qZ = Mth.floor(player.getZ() / quantPos);
        int qYaw = Math.floorMod(Math.round(player.getYRot() / 2.0F), 180);
        RedrawKey key = new RedrawKey(SeaChartClientState.revision(), dimId, settings.scaleBlocks(), settings.headingUp(), qX, qZ, qYaw);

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

        renderRadarBitmap(img, player, settings, snap);
        slot.texture.upload();
    }

    private static void renderRadarBitmap(NativeImage img, AbstractClientPlayer player,
                                          SeaChartSettings settings, @Nullable SeaChartSyncPayload snap) {
        // 1. 外框与深海暗底
        for (int y = 0; y < TEX_SIZE; y++) {
            for (int x = 0; x < TEX_SIZE; x++) {
                boolean outer = x < 3 || x >= TEX_SIZE - 3 || y < 3 || y >= TEX_SIZE - 3;
                boolean bevel = x < MAP_MIN || x > MAP_MAX || y < MAP_MIN || y > MAP_MAX;
                if (outer) {
                    img.setPixelRGBA(x, y, COL_FRAME_OUTER);
                } else if (bevel) {
                    img.setPixelRGBA(x, y, (x == 3 || y == 3 || x == TEX_SIZE - 4 || y == TEX_SIZE - 4)
                            ? COL_FRAME_BEVEL : COL_FRAME_OUTER);
                } else {
                    img.setPixelRGBA(x, y, COL_SEA);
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

        double playerX = player.getX();
        double playerZ = player.getZ();
        // MC 中 yRot=0 朝南(+Z), 90 朝西(-X), 180 朝北(-Z), -90 朝东(+X)
        double yawRad = Math.toRadians(player.getYRot());
        boolean headingUp = settings.headingUp();
        // 将世界偏移 (dx, dz) 映射到屏幕 (sx, sy)，屏幕 +X 为右，+Y 为下（北向上时 +X=+W_X, +Y=+W_Z）。
        double rotAngle = headingUp ? (Math.PI - yawRad) : 0.0;
        double cosA = Math.cos(rotAngle);
        double sinA = Math.sin(rotAngle);
        double scaleBlocks = settings.scaleBlocks();
        double blocksPerPx = (scaleBlocks * 2.0) / MAP_SPAN;

        // 2. 绘制陆地与 1px 浅青海陆边界线（复用静态 1D 缓冲区分越界未知区 -1 与已知海域 0，避免航向旋转角部出现假海岸）
        if (snap != null) {
            byte[] cellState = CELL_STATE_BUF; // -1 = 越界未知, 0 = 海域, 1 = 陆地
            double snapStep = (snap.scaleBlocks() * 2.0) / SeaChartSyncPayload.GRID_SIZE;
            double snapOriginX = snap.centerX() - snap.scaleBlocks();
            double snapOriginZ = snap.centerZ() - snap.scaleBlocks();

            for (int py = 0; py < MAP_SPAN; py++) {
                double sy = (py + MAP_MIN - MAP_CENTER) * blocksPerPx;
                int rowOff = py * MAP_SPAN;
                for (int px = 0; px < MAP_SPAN; px++) {
                    double sx = (px + MAP_MIN - MAP_CENTER) * blocksPerPx;
                    // 逆旋转回世界偏移
                    double wx = playerX + sx * cosA + sy * sinA;
                    double wz = playerZ - sx * sinA + sy * cosA;
                    int gx = Mth.floor((wx - snapOriginX) / snapStep);
                    int gz = Mth.floor((wz - snapOriginZ) / snapStep);
                    if (!snap.isCellInBounds(gx, gz)) {
                        cellState[rowOff + px] = -1;
                    } else if (snap.isLandAtCell(gx, gz)) {
                        cellState[rowOff + px] = 1;
                        img.setPixelRGBA(px + MAP_MIN, py + MAP_MIN, COL_LAND);
                    } else {
                        cellState[rowOff + px] = 0;
                    }
                }
            }
            // 海岸轮廓描边：仅当陆地像素(1)四邻存在已知海域像素(0)时描浅青边界线 (#7CC7E8)，越界区(-1)绝不误画假海岸。
            for (int py = 0; py < MAP_SPAN; py++) {
                int rowOff = py * MAP_SPAN;
                for (int px = 0; px < MAP_SPAN; px++) {
                    if (cellState[rowOff + px] != 1) continue;
                    boolean edge = (px > 0 && cellState[rowOff + px - 1] == 0)
                            || (px < MAP_SPAN - 1 && cellState[rowOff + px + 1] == 0)
                            || (py > 0 && cellState[rowOff - MAP_SPAN + px] == 0)
                            || (py < MAP_SPAN - 1 && cellState[rowOff + MAP_SPAN + px] == 0);
                    if (edge) {
                        img.setPixelRGBA(px + MAP_MIN, py + MAP_MIN, COL_COAST);
                    }
                }
            }
        }

        // 3. 极细同心雷达测距圈（3 圈）与淡色十字线
        for (int i = MAP_MIN; i <= MAP_MAX; i++) {
            if ((i & 1) == 0) {
                blendSoft(img, i, MAP_CENTER, COL_AXIS);
                blendSoft(img, MAP_CENTER, i, COL_AXIS);
            }
        }
        drawCircle(img, MAP_CENTER, MAP_CENTER, 18, COL_RING);
        drawCircle(img, MAP_CENTER, MAP_CENTER, 36, COL_RING);
        drawCircle(img, MAP_CENTER, MAP_CENTER, 54, COL_RING);

        // 4. 7 类海上遗迹彩色图标 + 超出图框时边缘吸附圆点
        if (snap != null) {
            for (SeaChartSyncPayload.MarkerEntry m : snap.markers()) {
                double dx = m.worldX() - playerX;
                double dz = m.worldZ() - playerZ;
                double rx = dx * cosA - dz * sinA;
                double rz = dx * sinA + dz * cosA;
                double pxF = MAP_CENTER + rx / blocksPerPx;
                double pyF = MAP_CENTER + rz / blocksPerPx;

                int color = markerColor(m.kind());
                boolean inside = pxF >= MAP_MIN + 4 && pxF <= MAP_MAX - 4
                        && pyF >= MAP_MIN + 4 && pyF <= MAP_MAX - 4;
                if (inside) {
                    drawInMapIcon(img, Mth.floor(pxF), Mth.floor(pyF), m.kind(), color);
                } else {
                    // 类似原版藏宝图：图外遗迹沿方向钳位到边框内沿并绘制亮色圆点。
                    double vx = pxF - MAP_CENTER;
                    double vy = pyF - MAP_CENTER;
                    double maxComp = Math.max(Math.abs(vx), Math.abs(vy));
                    double halfLimit = (MAP_SPAN * 0.5) - 3.5;
                    int ex = MAP_CENTER + (int) Math.round((vx / Math.max(1.0E-4, maxComp)) * halfLimit);
                    int ey = MAP_CENTER + (int) Math.round((vy / Math.max(1.0E-4, maxComp)) * halfLimit);
                    drawOffMapDot(img, ex, ey, color);
                }
            }
        }

        // 5. 始终居中的多层雷达玩家标点 + 朝向指示尖头
        drawCircle(img, MAP_CENTER, MAP_CENTER, 7, COL_PLAYER_RING);
        drawCircle(img, MAP_CENTER, MAP_CENTER, 4, COL_PLAYER_RING);
        // 箭头朝向（北向上时指向玩家实时航向；航向向上时恒朝正上方）
        double arrowAngle = headingUp ? -Math.PI * 0.5 : (yawRad + Math.PI * 0.5);
        double ax = Math.cos(arrowAngle);
        double ay = Math.sin(arrowAngle);
        for (int step = 0; step <= 6; step++) {
            int ix = MAP_CENTER + (int) Math.round(ax * step);
            int iy = MAP_CENTER + (int) Math.round(ay * step);
            setSafe(img, ix, iy, COL_PLAYER_CORE);
        }
        // 箭头两翼
        double lx = Math.cos(arrowAngle + 2.45);
        double ly = Math.sin(arrowAngle + 2.45);
        double rx2 = Math.cos(arrowAngle - 2.45);
        double ry2 = Math.sin(arrowAngle - 2.45);
        for (int step = 1; step <= 3; step++) {
            setSafe(img, MAP_CENTER + (int) Math.round(ax * 5 + lx * step), MAP_CENTER + (int) Math.round(ay * 5 + ly * step), COL_PLAYER_CORE);
            setSafe(img, MAP_CENTER + (int) Math.round(ax * 5 + rx2 * step), MAP_CENTER + (int) Math.round(ay * 5 + ry2 * step), COL_PLAYER_CORE);
        }
        // 玩家中心亮核
        for (int oy = -1; oy <= 1; oy++) {
            for (int ox = -1; ox <= 1; ox++) {
                setSafe(img, MAP_CENTER + ox, MAP_CENTER + oy, COL_PLAYER_CORE);
            }
        }

        // 6. 顶部指北标（北向上画在顶部中央；航向向上沿北方向画在外圈边缘）
        double northScreenAngle = headingUp ? (-Math.PI * 0.5 + (Math.PI - yawRad)) : (-Math.PI * 0.5);
        int nx = MAP_CENTER + (int) Math.round(Math.cos(northScreenAngle) * 51.0);
        int ny = MAP_CENTER + (int) Math.round(Math.sin(northScreenAngle) * 51.0);
        drawTinyN(img, Mth.clamp(nx, MAP_MIN + 3, MAP_MAX - 3), Mth.clamp(ny, MAP_MIN + 3, MAP_MAX - 3));
    }

    private static int markerColor(byte kind) {
        return switch (kind) {
            case SeaChartSyncPayload.KIND_PORTAL_RUIN -> COL_PORTAL;
            case SeaChartSyncPayload.KIND_SUPPLY_STATION -> COL_SUPPLY;
            case SeaChartSyncPayload.KIND_OUTPOST -> COL_OUTPOST;
            case SeaChartSyncPayload.KIND_ABYSSAL_BASE -> COL_BASE;
            case SeaChartSyncPayload.KIND_SHIPWRECK -> COL_SHIPWRECK;
            case SeaChartSyncPayload.KIND_BURIED_TREASURE -> COL_TREASURE;
            default -> COL_MONUMENT;
        };
    }

    private static void drawOffMapDot(NativeImage img, int cx, int cy, int col) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int d2 = dx * dx + dy * dy;
                if (d2 <= 2) {
                    setSafe(img, cx + dx, cy + dy, col);
                } else if (d2 <= 5) {
                    setSafe(img, cx + dx, cy + dy, COL_SHADOW);
                }
            }
        }
    }

    private static void drawInMapIcon(NativeImage img, int cx, int cy, byte kind, int col) {
        // 先画 1px 暗影底垫增强对比度
        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                if (Math.abs(dx) + Math.abs(dy) <= 4) {
                    setSafe(img, cx + dx, cy + dy, COL_SHADOW);
                }
            }
        }
        switch (kind) {
            case SeaChartSyncPayload.KIND_PORTAL_RUIN -> {
                // 青色菱形传送门徽记
                for (int dy = -3; dy <= 3; dy++) {
                    for (int dx = -3; dx <= 3; dx++) {
                        int m = Math.abs(dx) + Math.abs(dy);
                        if (m == 2 || m == 3) setSafe(img, cx + dx, cy + dy, col);
                        else if (m == 0) setSafe(img, cx + dx, cy + dy, COL_PLAYER_CORE);
                    }
                }
            }
            case SeaChartSyncPayload.KIND_SUPPLY_STATION -> {
                // 明黄色补给箱方块
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        boolean border = Math.abs(dx) == 2 || Math.abs(dy) == 2 || dx == 0;
                        setSafe(img, cx + dx, cy + dy, border ? col : COL_SHADOW);
                    }
                }
            }
            case SeaChartSyncPayload.KIND_OUTPOST -> {
                // 橙色双跑道十字星
                for (int i = -3; i <= 3; i++) {
                    setSafe(img, cx + i, cy, col);
                    setSafe(img, cx, cy + i, col);
                }
                setSafe(img, cx - 1, cy - 1, col);
                setSafe(img, cx + 1, cy + 1, col);
            }
            case SeaChartSyncPayload.KIND_ABYSSAL_BASE -> {
                // 红紫色重型要塞堡垒（3x3 主体 + 四角堡垒尖端）
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        setSafe(img, cx + dx, cy + dy, col);
                    }
                }
                setSafe(img, cx - 3, cy - 3, col);
                setSafe(img, cx + 3, cy - 3, col);
                setSafe(img, cx - 3, cy + 3, col);
                setSafe(img, cx + 3, cy + 3, col);
                setSafe(img, cx, cy, COL_PLAYER_CORE);
            }
            case SeaChartSyncPayload.KIND_BURIED_TREASURE -> {
                // 原版藏宝图同款金色 X
                for (int i = -2; i <= 2; i++) {
                    setSafe(img, cx + i, cy + i, col);
                    setSafe(img, cx + i, cy - i, col);
                }
            }
            case SeaChartSyncPayload.KIND_SHIPWRECK -> {
                // 浅米色沉船船体 + 桅杆
                for (int dx = -2; dx <= 2; dx++) setSafe(img, cx + dx, cy + 1, col);
                for (int dx = -1; dx <= 1; dx++) setSafe(img, cx + dx, cy + 2, col);
                for (int dy = -2; dy <= 0; dy++) setSafe(img, cx, cy + dy, col);
                setSafe(img, cx + 1, cy - 1, col);
            }
            default -> {
                // 海绿色海底神殿三角尖顶
                for (int dx = -2; dx <= 2; dx++) setSafe(img, cx + dx, cy + 1, col);
                for (int dx = -1; dx <= 1; dx++) setSafe(img, cx + dx, cy, col);
                setSafe(img, cx, cy - 2, col);
                setSafe(img, cx, cy - 1, col);
            }
        }
    }

    private static void drawTinyN(NativeImage img, int cx, int cy) {
        // 3x5 迷你像素字母 N
        int c = COL_COAST;
        for (int dy = -2; dy <= 2; dy++) {
            setSafe(img, cx - 1, cy + dy, c);
            setSafe(img, cx + 1, cy + dy, c);
        }
        setSafe(img, cx, cy - 1, c);
        setSafe(img, cx, cy, c);
    }

    private static void drawCircle(NativeImage img, int cx, int cy, int r, int col) {
        int x = r;
        int y = 0;
        int err = 1 - x;
        while (x >= y) {
            blendSoft(img, cx + x, cy + y, col);
            blendSoft(img, cx + y, cy + x, col);
            blendSoft(img, cx - y, cy + x, col);
            blendSoft(img, cx - x, cy + y, col);
            blendSoft(img, cx - x, cy - y, col);
            blendSoft(img, cx - y, cy - x, col);
            blendSoft(img, cx + y, cy - x, col);
            blendSoft(img, cx + x, cy - y, col);
            y++;
            if (err < 0) {
                err += 2 * y + 1;
            } else {
                x--;
                err += 2 * (y - x + 1);
            }
        }
    }

    private static void blendSoft(NativeImage img, int x, int y, int col) {
        if (x < MAP_MIN || x > MAP_MAX || y < MAP_MIN || y > MAP_MAX) return;
        int bg = img.getPixelRGBA(x, y);
        // 仅在海域与陆地上柔和叠加雷达线，避免盖掉海岸高光线。
        if (bg == COL_COAST) return;
        img.setPixelRGBA(x, y, col);
    }

    private static void setSafe(NativeImage img, int x, int y, int col) {
        if (x >= MAP_MIN && x <= MAP_MAX && y >= MAP_MIN && y <= MAP_MAX) {
            img.setPixelRGBA(x, y, col);
        }
    }
}
