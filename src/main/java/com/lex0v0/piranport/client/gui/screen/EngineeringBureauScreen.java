package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.gui.screen.EngineeringTreeRenderer.FrameShape;
import com.lex0v0.piranport.client.gui.screen.EngineeringTreeRenderer.NodePalette;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.EngineeringBranch;
import com.lex0v0.piranport.domain.npc.EngineeringNodeDefinition;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 工程局纯科技树界面（v2.1 · 316×304 蒲公英 21 节点辐射树 / 融合图标）：隐藏底部 36 格背包槽位，图纸余额与升级扣除仍合并玩家背包与舰舱。
public final class EngineeringBureauScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final ResourceLocation YUBARI_AVATAR =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/npc_avatar/yubari.png");
    private static final float MIN_ZOOM = 0.85F;
    private static final float MAX_ZOOM = 1.50F;
    private static final float MAX_PAN_X = 130.0F;
    private static final float MAX_PAN_Y = 100.0F;
    private static final int DETAIL_X = 8;
    private static final int DETAIL_Y = 252;
    private static final int DETAIL_W = 300;
    private static final int DETAIL_H = 44;
    private static final int COLOR_DESC = 0xFFC0D2E0;
    private static final int COLOR_NUM = 0xFF4BD2EF;
    private static final Pattern NUMBER_TOKEN =
            Pattern.compile("[+-]?\\d+(?:\\.\\d+)?%?(?:/[+-]?\\d+(?:\\.\\d+)?%?)*[ms]?");
    private static final float[][] LABEL_POS = {
            {0.0F, -112.0F},    // 通用战备（正上，居中）
            {142.0F, -52.0F},   // 港区后勤（右上，右对齐）
            {64.0F, 93.0F},     // 大型舰（右下，居中）
            {-64.0F, 93.0F},    // 中型舰（左下，居中）
            {-142.0F, -52.0F}   // 小型舰（左上，左对齐）
    };
    private static final int[] LABEL_ALIGN = {0, 1, 0, 0, -1}; // -1左 0中 1右

    private final EngineeringTreeRenderer tree = new EngineeringTreeRenderer();
    private final ItemStack blueprintIcon = new ItemStack(ModItems.OUTFITTING_BLUEPRINT.get());
    private @Nullable ResourceLocation selectedNodeId = null; // null 表示中心默认解锁总节点「工程研发」
    private float panX = 0.0F;
    private float panY = 0.0F;
    private float zoom = 1.0F;
    private boolean dragging = false;
    private boolean draggedMoved = false;
    private double dragStartX = 0.0;
    private double dragStartY = 0.0;
    private @Nullable ResourceLocation lastNodeClickId;
    private long lastNodeClickMs = 0L;
    private int lastMouseX;
    private int lastMouseY;
    private final List<NodeHit> frameHits = new ArrayList<>(21);

    private record NodeHit(@Nullable EngineeringNodeDefinition node, float wx, float wy, float halfHit,
                           boolean quickUpgradable) {}

    private record EdgeSpec(float x0, float y0, float x1, float y1, int core, int pulse, boolean dashed) {}

    private record GateSpec(EngineeringBranch branch, float wx, float wy, int totalLv, int reqLv, boolean maxed) {}

    public EngineeringBureauScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = EngineeringTreeRenderer.WIN_W;
        this.imageHeight = EngineeringTreeRenderer.WIN_H;
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.engineering_bureau.title");
    }

    @Override
    public void removed() {
        super.removed();
        tree.close();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        var catalog = NpcCatalog.allEngineeringNodes();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean actionsAllowed = liveCooldownSec == 0 && !isRemoteReadOnly(snap);

        Item bpItem = ModItems.OUTFITTING_BLUEPRINT.get();
        int invBp = countInventoryOnly(bpItem);
        int cargoBp = countCargoOnly(bpItem, snap);
        int bpTotal = (int) Math.min(Integer.MAX_VALUE, (long) invBp + cargoBp);

        EngineeringNodeDefinition selectedNode = selectedNodeId == null ? null : NpcCatalog.engineeringNode(selectedNodeId).orElse(null);
        if (selectedNodeId != null && selectedNode == null) {
            selectedNodeId = null;
        }
        int focusBranch = selectedNode == null ? -1 : EngineeringTreeRenderer.branchOrderIndex(selectedNode.branch());

        renderHarborChrome(g, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY, snap);
        renderViewport(g, x + EngineeringTreeRenderer.VIEW_X, y + EngineeringTreeRenderer.VIEW_Y,
                mouseX, mouseY, snap, catalog, focusBranch, actionsAllowed, invBp, cargoBp, bpTotal, liveCooldownSec);
        renderDetailPanel(g, x + DETAIL_X, y + DETAIL_Y, snap, catalog, selectedNode, actionsAllowed, bpTotal, liveCooldownSec);
    }

    private void renderViewport(
            GuiGraphics g, int vx, int vy, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, List<EngineeringNodeDefinition> catalog,
            int focusBranch, boolean actionsAllowed, int invBp, int cargoBp, int bpTotal, int liveCooldownSec) {
        tree.drawViewportBackdrop(g, vx, vy, focusBranch);
        frameHits.clear();

        List<EdgeSpec> edges = new ArrayList<>(30);
        List<GateSpec> gates = new ArrayList<>(5);
        List<PlacedNode> placed = new ArrayList<>(20);
        int totalLevelAll = 0;
        int maxLevelAll = 0;

        for (int k = 0; k < EngineeringTreeRenderer.BRANCH_ORDER.length; k++) {
            EngineeringBranch branch = EngineeringTreeRenderer.BRANCH_ORDER[k];
            List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(branch);
            EngineeringNodeDefinition[] slots = new EngineeringNodeDefinition[4];
            for (EngineeringNodeDefinition n : nodes) {
                totalLevelAll += snap.engineeringLevel(n.id());
                maxLevelAll += n.maxLevel();
                if (n.slotIndex() >= 0 && n.slotIndex() < 4 && slots[n.slotIndex()] == null) {
                    slots[n.slotIndex()] = n;
                }
            }
            int branchTotal = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
            float baseDeg = EngineeringTreeRenderer.branchBaseDeg(k);
            float p0x = EngineeringTreeRenderer.polarX(EngineeringTreeRenderer.R1, baseDeg);
            float p0y = EngineeringTreeRenderer.polarY(EngineeringTreeRenderer.R1, baseDeg);
            float p1x = EngineeringTreeRenderer.polarX(EngineeringTreeRenderer.R2, baseDeg - EngineeringTreeRenderer.SPREAD_DEG);
            float p1y = EngineeringTreeRenderer.polarY(EngineeringTreeRenderer.R2, baseDeg - EngineeringTreeRenderer.SPREAD_DEG);
            float p2x = EngineeringTreeRenderer.polarX(EngineeringTreeRenderer.R2, baseDeg + EngineeringTreeRenderer.SPREAD_DEG);
            float p2y = EngineeringTreeRenderer.polarY(EngineeringTreeRenderer.R2, baseDeg + EngineeringTreeRenderer.SPREAD_DEG);
            float pgx = EngineeringTreeRenderer.polarX(EngineeringTreeRenderer.R_GATE, baseDeg);
            float pgy = EngineeringTreeRenderer.polarY(EngineeringTreeRenderer.R_GATE, baseDeg);
            float p3x = EngineeringTreeRenderer.polarX(EngineeringTreeRenderer.R3, baseDeg);
            float p3y = EngineeringTreeRenderer.polarY(EngineeringTreeRenderer.R3, baseDeg);

            int l0 = levelOf(slots[0], snap), m0 = maxOf(slots[0]);
            int l1 = levelOf(slots[1], snap), m1 = maxOf(slots[1]);
            int l2 = levelOf(slots[2], snap), m2 = maxOf(slots[2]);
            int l3 = levelOf(slots[3], snap), m3 = maxOf(slots[3]);
            boolean focus = (k == focusBranch);
            int reqLv = slots[3] != null && slots[3].minBranchTotalLevel() > 0 ? slots[3].minBranchTotalLevel() : 4;
            boolean gateMet = branchTotal >= reqLv;
            boolean s3Unlocked = slots[3] != null && (l3 > 0 || EngineeringTechMath.canUpgrade(slots[3], snap.engineeringLevels(), catalog));

            edges.add(edge(0, 0, p0x, p0y, m0, m0, l0, m0, true, focus));
            edges.add(edge(p0x, p0y, p1x, p1y, l0, m0, l1, m1, l0 > 0, focus));
            edges.add(edge(p0x, p0y, p2x, p2y, l0, m0, l2, m2, l0 > 0, focus));
            edges.add(edge(p1x, p1y, pgx, pgy, l1, m1, l3, m3, l1 > 0, focus));
            edges.add(edge(p2x, p2y, pgx, pgy, l2, m2, l3, m3, l2 > 0, focus));
            boolean allUpperMax = l1 >= m1 && l2 >= m2;
            edges.add(edge(pgx, pgy, p3x, p3y, allUpperMax ? m3 : (s3Unlocked ? 1 : 0), m3, l3, m3, s3Unlocked, focus));
            gates.add(new GateSpec(branch, pgx, pgy, branchTotal, reqLv, allUpperMax && l3 >= m3));

            float[] xs = {p0x, p1x, p2x, p3x};
            float[] ys = {p0y, p1y, p2y, p3y};
            FrameShape[] shapes = {FrameShape.TASK, FrameShape.OCT, FrameShape.OCT, FrameShape.CHALLENGE};
            for (int s = 0; s < 4; s++) {
                if (slots[s] != null) {
                    placed.add(new PlacedNode(slots[s], k, xs[s], ys[s], shapes[s]));
                }
            }
        }

        // 视口裁剪严格乘 screenScale，匹配 ScaledContainerScreen 的 pose 缩放。
        float scale = screenScale();
        int sx1 = Mth.floor((vx + 1) * scale);
        int sy1 = Mth.floor((vy + 1) * scale);
        int sx2 = Mth.ceil((vx + EngineeringTreeRenderer.VIEW_W - 1) * scale);
        int sy2 = Mth.ceil((vy + EngineeringTreeRenderer.VIEW_H - 1) * scale);
        boolean inViewport = inRect(mouseX, mouseY, vx + 1, vy + 1,
                EngineeringTreeRenderer.VIEW_W - 2, EngineeringTreeRenderer.VIEW_H - 2);
        boolean overCornerHud = isOverCornerHud(vx, vy, mouseX, mouseY, bpTotal);
        float pulseBase = (Util.getMillis() % 140000L) / 120.0F;

        g.enableScissor(sx1, sy1, sx2, sy2);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(vx + EngineeringTreeRenderer.CENTER_OX + panX,
                vy + EngineeringTreeRenderer.CENTER_OY + panY, 0.0F);
        pose.scale(zoom, zoom, 1.0F);

        for (EdgeSpec e : edges) {
            EngineeringTreeRenderer.drawConduit(g, e.x0, e.y0, e.x1, e.y1, e.core, e.pulse, e.dashed, 0.0F, true);
        }
        for (int i = 0; i < edges.size(); i++) {
            EdgeSpec e = edges.get(i);
            EngineeringTreeRenderer.drawConduit(g, e.x0, e.y0, e.x1, e.y1, e.core, e.pulse, e.dashed,
                    pulseBase + i * 3.5F, false);
        }
        for (GateSpec gate : gates) {
            int gx = Math.round(gate.wx);
            int gy = Math.round(gate.wy);
            EngineeringTreeRenderer.drawGateJewel(g, gx, gy, gate.totalLv >= gate.reqLv, gate.maxed);
            if (inViewport && !overCornerHud) {
                int screenGx = Math.round(worldToScreenX(vx, gate.wx));
                int screenGy = Math.round(worldToScreenY(vy, gate.wy));
                int r = Math.max(4, Math.round(5 * zoom));
                ui.tooltip(screenGx - r, screenGy - r, r * 2, r * 2, () -> List.of(
                        Component.translatable(gate.branch.translationKey()).withStyle(ChatFormatting.AQUA),
                        Component.translatable("gui.piranport.engineering_bureau.gate_tooltip", gate.totalLv, gate.reqLv)
                                .withStyle(gate.totalLv >= gate.reqLv ? ChatFormatting.GREEN : ChatFormatting.RED)));
            }
        }

        // 中心默认解锁总节点「工程研发」
        float worldMx = screenToWorldX(vx, mouseX);
        float worldMy = screenToWorldY(vy, mouseY);
        EngineeringTreeRenderer.drawNodeFrame(g, 0, 0, FrameShape.ROOT, EngineeringTreeRenderer.PAL_ROOT);
        EngineeringTreeRenderer.drawIcon(g, 0, 5, -8, -8, true,
                EngineeringTreeRenderer.PAL_ROOT.iconRgb(), EngineeringTreeRenderer.PAL_ROOT.shadowAlpha());
        boolean rootSelected = selectedNodeId == null;
        boolean rootHovered = inViewport && !overCornerHud && Math.abs(worldMx) <= 13 && Math.abs(worldMy) <= 13;
        if (rootSelected) {
            EngineeringTreeRenderer.drawCornerBrackets(g, 0, 0, 15, 0xFFFFFFFF);
        } else if (rootHovered) {
            EngineeringTreeRenderer.drawCornerBrackets(g, 0, 0, 15, 0x9978E4FF);
        }
        frameHits.add(new NodeHit(null, 0.0F, 0.0F, 14.0F, false));
        if (rootHovered) {
            final int tl = totalLevelAll, ml = maxLevelAll;
            ui.tooltip(mouseX - 1, mouseY - 1, 2, 2, () -> buildRootTooltip(snap, catalog, tl, ml));
        }

        // 20 枚科技节点
        for (PlacedNode pn : placed) {
            EngineeringNodeDefinition node = pn.node;
            int nx = Math.round(pn.wx);
            int ny = Math.round(pn.wy);
            int lv = snap.engineeringLevel(node.id());
            boolean maxed = lv >= node.maxLevel();
            boolean unlocked = !maxed && EngineeringTechMath.canUpgrade(node, snap.engineeringLevels(), catalog);
            int cost = EngineeringTechMath.upgradeCost(node, lv);
            boolean canUpgrade = actionsAllowed && unlocked && cost > 0 && bpTotal >= cost;
            NodePalette pal = maxed ? EngineeringTreeRenderer.PAL_MAXED
                    : (canUpgrade ? EngineeringTreeRenderer.PAL_READY
                    : ((unlocked || lv > 0) ? EngineeringTreeRenderer.PAL_UNAFFORDABLE : EngineeringTreeRenderer.PAL_LOCKED));
            EngineeringTreeRenderer.drawNodeFrame(g, nx, ny, pn.shape, pal);
            int iconCol = Math.clamp(node.slotIndex(), 0, 3);
            EngineeringTreeRenderer.drawIcon(g, iconCol, EngineeringTreeRenderer.branchIconRow(node.branch()),
                    nx - 7, ny - 7, false, pal.iconRgb(), pal.shadowAlpha());
            EngineeringTreeRenderer.drawPips(g, nx, ny + pn.shape.pipOffsetY(), lv, node.maxLevel());
            if (canUpgrade) {
                EngineeringTreeRenderer.drawUpgradeBadge(g, nx, ny);
            } else if (!unlocked && !maxed) {
                EngineeringTreeRenderer.drawLockBadge(g, nx, ny);
            }
            boolean selected = node.id().equals(selectedNodeId);
            int hitR = pn.shape == FrameShape.CHALLENGE ? 12 : 11;
            boolean hovered = inViewport && !overCornerHud
                    && Math.abs(worldMx - pn.wx) <= hitR && Math.abs(worldMy - pn.wy) <= hitR;
            if (selected) {
                EngineeringTreeRenderer.drawCornerBrackets(g, nx, ny, hitR + 1, 0xFFFFFFFF);
            } else if (hovered) {
                EngineeringTreeRenderer.drawCornerBrackets(g, nx, ny, hitR + 1, 0x9978E4FF);
            }
            frameHits.add(new NodeHit(node, pn.wx, pn.wy, hitR + 1.0F, canUpgrade));
            if (hovered) {
                ui.tooltip(mouseX - 1, mouseY - 1, 2, 2,
                        () -> buildNodeTooltip(node, lv, snap, catalog, bpTotal, selected && canUpgrade, false));
            }
        }

        // 五瓣分支标签「分支名·x/12」
        for (int k = 0; k < EngineeringTreeRenderer.BRANCH_ORDER.length; k++) {
            EngineeringBranch branch = EngineeringTreeRenderer.BRANCH_ORDER[k];
            List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(branch);
            int bTotal = EngineeringTechMath.branchTotalLevel(branch, snap.engineeringLevels(), catalog);
            int bMax = 0;
            for (EngineeringNodeDefinition n : nodes) bMax += n.maxLevel();
            String text = Component.translatable(branch.translationKey()).getString() + "·" + bTotal + "/" + bMax;
            int col = (bMax > 0 && bTotal >= bMax) ? 0xFFF6DA80 : (k == focusBranch ? 0xFF6CE2FF : NavalGuiTheme.TEXT_MUTED);
            drawScaledString(g, text, LABEL_POS[k][0], LABEL_POS[k][1], NavalGuiTheme.FONT_SMALL, col, LABEL_ALIGN[k], true);
        }

        pose.popPose();
        g.disableScissor();
        EngineeringTreeRenderer.drawViewportFrame(g, vx, vy);
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        renderCornerHud(g, vx, vy, invBp, cargoBp, bpTotal, totalLevelAll, maxLevelAll, liveCooldownSec);
    }

    private void renderCornerHud(
            GuiGraphics g, int vx, int vy, int invBp, int cargoBp, int bpTotal,
            int totalLevelAll, int maxLevelAll, int liveCooldownSec) {
        // 左上角舾装图纸计数胶囊（统一 14px 锚点高度与悬停描边提亮）
        String bpText = String.valueOf(bpTotal);
        int pillW = blueprintPillWidth(bpText);
        int px = vx + 5, py = vy + 5;
        boolean pillHover = ui.hovered(px, py, pillW, NavalGuiTheme.HEADER_BTN_H);
        NavalGuiTheme.drawAnchorPill(g, font, px, py, pillW, NavalGuiTheme.HEADER_BTN_H,
                bpText, NavalGuiTheme.PILL_BG, 0xFF2E7BA3, COLOR_CYAN, NavalGuiTheme.TEXT_MAIN, pillHover);
        renderScaledItem(g, blueprintIcon, px + 2.5F, py + 1.5F, 0.6875F, false);
        ui.tooltip(px, py, pillW, NavalGuiTheme.HEADER_BTN_H, () -> List.of(
                blueprintIcon.getHoverName().copy().withStyle(ChatFormatting.AQUA),
                Component.translatable("gui.piranport.engineering_bureau.bp_tooltip_breakdown", invBp, cargoBp)
                        .withStyle(ChatFormatting.GRAY)));

        // 右上角 18×18 边框迷你夕张头像（复用基类：深海底 + 悬停亮边 + Z=250 + 20 码点换行）
        int avX = vx + EngineeringTreeRenderer.VIEW_W - 23;
        int avY = vy + 5;
        drawMiniNpcAvatar(g, avX, avY, lastMouseX, lastMouseY, YUBARI_AVATAR);
        ui.tooltip(avX - 1, avY - 1, 18, 18, () -> buildNpcGreetingTooltip(
                "entity.piranport.port_yubari", NpcCatalog.YUBARI_PROFILE_ID,
                "npc.piranport.yubari.greeting.default", null, null, liveCooldownSec));

        // 右下角总进度与偏离复位按钮
        String totalText = totalLevelAll + "/" + maxLevelAll;
        int tw = font.width(totalText);
        int tx = vx + EngineeringTreeRenderer.VIEW_W - tw - 6;
        int ty = vy + EngineeringTreeRenderer.VIEW_H - 12;
        g.drawString(font, totalText, tx, ty, 0xFF7DA2BC, false);
        if (isViewOffset()) {
            Component resetLabel = Component.translatable("gui.piranport.engineering_bureau.reset_view");
            int rw = Math.max(24, font.width(resetLabel) + 8);
            ui.button(tx - rw - 4, vy + EngineeringTreeRenderer.VIEW_H - 15, rw, 12, resetLabel, true, false, () -> {
                panX = 0.0F;
                panY = 0.0F;
                zoom = 1.0F;
            });
        }
    }

    private void renderDetailPanel(
            GuiGraphics g, int dx, int dy, PlayerNpcLedgerData.Snapshot snap,
            List<EngineeringNodeDefinition> catalog, @Nullable EngineeringNodeDefinition node,
            boolean actionsAllowed, int bpTotal, int liveCooldownSec) {
        ManufacturingGuiStyle.frame(g, dx, dy, DETAIL_W, DETAIL_H);

        // 左侧 28×28 选中节点剪影框
        int ix = dx + 7, iy = dy + 8;
        g.fillGradient(ix, iy, ix + 28, iy + 28, 0xFF112C40, 0xFF0B1E2D);
        ManufacturingGuiStyle.outline(g, ix, iy, 28, 28, 0xFF3B7394);
        int rightX = dx + 230;
        g.fill(rightX, dy + 6, rightX + 1, dy + DETAIL_H - 6, NavalGuiTheme.DIVIDER);
        int rightMidX = rightX + (DETAIL_W - 230) / 2;

        if (node == null) {
            EngineeringTreeRenderer.drawIcon(g, 0, 5, ix + 6, iy + 6, true,
                    EngineeringTreeRenderer.PAL_ROOT.iconRgb(), EngineeringTreeRenderer.PAL_ROOT.shadowAlpha());
            Component title = Component.translatable("engineering.piranport.node.root");
            g.drawString(font, title, dx + 42, dy + 6, NavalGuiTheme.TEXT_MAIN, false);
            int[] stats = summarizeTree(snap, catalog);
            String desc = Component.translatable("gui.piranport.engineering_bureau.root_summary",
                    stats[0], stats[1], stats[2], stats[3], stats[4], EngineeringTreeRenderer.BRANCH_ORDER.length).getString();
            drawHighlightedDesc(g, desc, dx + 42, dy + 19, 182, 2);
            Component unlocked = Component.translatable("gui.piranport.engineering_bureau.root_unlocked");
            g.drawString(font, unlocked, rightMidX - font.width(unlocked) / 2, dy + 18, COLOR_NUM, false);
            return;
        }

        int lv = snap.engineeringLevel(node.id());
        boolean maxed = lv >= node.maxLevel();
        boolean unlocked = !maxed && EngineeringTechMath.canUpgrade(node, snap.engineeringLevels(), catalog);
        int cost = EngineeringTechMath.upgradeCost(node, lv);
        boolean canAfford = cost > 0 && bpTotal >= cost;
        boolean canUpgrade = actionsAllowed && unlocked && canAfford;
        NodePalette pal = maxed ? EngineeringTreeRenderer.PAL_MAXED
                : (canUpgrade ? EngineeringTreeRenderer.PAL_READY
                : ((unlocked || lv > 0) ? EngineeringTreeRenderer.PAL_UNAFFORDABLE : EngineeringTreeRenderer.PAL_LOCKED));
        EngineeringTreeRenderer.drawIcon(g, Math.clamp(node.slotIndex(), 0, 3),
                EngineeringTreeRenderer.branchIconRow(node.branch()), ix + 6, iy + 6, true, pal.iconRgb(), pal.shadowAlpha());

        Component title = Component.translatable(node.titleKey());
        g.drawString(font, title, dx + 42, dy + 6, NavalGuiTheme.TEXT_MAIN, false);
        int lvX = dx + 42 + font.width(title) + 5;
        String lvText = "Lv." + lv + "/" + node.maxLevel();
        g.drawString(font, lvText, lvX, dy + 6, maxed ? 0xFFF6DA80 : COLOR_NUM, false);
        if (liveCooldownSec > 0) {
            Component cd = Component.translatable("gui.piranport.port_ella.status_cooldown", liveCooldownSec);
            int cdX = lvX + font.width(lvText) + 4;
            if (cdX + font.width(cd) < rightX - 2) {
                g.drawString(font, cd, cdX, dy + 6, COLOR_ORANGE, false);
            }
        }
        String desc = effect(node, Math.max(1, lv), lv == 0).getString();
        drawHighlightedDesc(g, desc, dx + 42, dy + 19, 182, 2);

        if (maxed) {
            Component done = Component.translatable("gui.piranport.engineering_bureau.node_maxed");
            g.drawString(font, done, rightMidX - font.width(done) / 2, dy + 18, COLOR_NUM, false);
        } else {
            ui.button(rightX + 8, dy + 13, 54, 17, Component.translatable("gui.piranport.engineering_bureau.btn_upgrade"),
                    canUpgrade, canUpgrade, () -> sendAction(ActionType.UPGRADE_ENGINEERING_NODE, node.id()));
            ui.tooltip(rightX + 8, dy + 13, 54, 17, () -> buildNodeTooltip(node, lv, snap, catalog, bpTotal, false, true));
        }
    }

    @Override
    protected boolean handleHarborMouseClicked(double smx, double smy, int button) {
        if (button != 0) return false;
        int vx = leftPos + EngineeringTreeRenderer.VIEW_X;
        int vy = topPos + EngineeringTreeRenderer.VIEW_Y;
        if (!inRect(smx, smy, vx + 1, vy + 1, EngineeringTreeRenderer.VIEW_W - 2, EngineeringTreeRenderer.VIEW_H - 2)) {
            return false;
        }
        dragging = true;
        draggedMoved = false;
        dragStartX = smx;
        dragStartY = smy;
        return true;
    }

    @Override
    protected boolean handleHarborMouseDragged(double smx, double smy, int button, double dx, double dy) {
        if (!dragging || button != 0) return false;
        if (!draggedMoved && Math.hypot(smx - dragStartX, smy - dragStartY) > 3.0) {
            draggedMoved = true;
        }
        if (draggedMoved) {
            panX = Mth.clamp(panX + (float) dx, -MAX_PAN_X, MAX_PAN_X);
            panY = Mth.clamp(panY + (float) dy, -MAX_PAN_Y, MAX_PAN_Y);
        }
        return true;
    }

    @Override
    protected boolean handleHarborMouseReleased(double smx, double smy, int button) {
        if (!dragging || button != 0) return false;
        boolean wasDrag = draggedMoved;
        dragging = false;
        draggedMoved = false;
        if (wasDrag) return true;

        int vx = leftPos + EngineeringTreeRenderer.VIEW_X;
        int vy = topPos + EngineeringTreeRenderer.VIEW_Y;
        float wx = screenToWorldX(vx, smx);
        float wy = screenToWorldY(vy, smy);
        for (NodeHit hit : frameHits) {
            if (Math.abs(wx - hit.wx) <= hit.halfHit && Math.abs(wy - hit.wy) <= hit.halfHit) {
                playClick();
                long nowMs = Util.getMillis();
                if (hit.node == null) {
                    selectedNodeId = null;
                    lastNodeClickId = null;
                    lastNodeClickMs = 0L;
                } else if (hit.node.id().equals(selectedNodeId) && hit.node.id().equals(lastNodeClickId)
                        && (nowMs - lastNodeClickMs) <= NavalGuiTheme.DOUBLE_CLICK_MS && hit.quickUpgradable) {
                    lastNodeClickMs = 0L;
                    sendAction(ActionType.UPGRADE_ENGINEERING_NODE, hit.node.id());
                } else {
                    selectedNodeId = hit.node.id();
                    lastNodeClickId = hit.node.id();
                    lastNodeClickMs = nowMs;
                }
                return true;
            }
        }
        return true;
    }

    @Override
    protected boolean handleHarborMouseScrolled(double smx, double smy, double scrollY) {
        int vx = leftPos + EngineeringTreeRenderer.VIEW_X;
        int vy = topPos + EngineeringTreeRenderer.VIEW_Y;
        if (!inRect(smx, smy, vx + 1, vy + 1, EngineeringTreeRenderer.VIEW_W - 2, EngineeringTreeRenderer.VIEW_H - 2)) {
            return false;
        }
        float nextZoom = Mth.clamp(zoom + (scrollY > 0 ? 0.12F : -0.12F), MIN_ZOOM, MAX_ZOOM);
        if (Math.abs(nextZoom - zoom) < 1.0E-4F) return true;
        float wx = screenToWorldX(vx, smx);
        float wy = screenToWorldY(vy, smy);
        zoom = nextZoom;
        panX = Mth.clamp((float) smx - vx - EngineeringTreeRenderer.CENTER_OX - wx * zoom, -MAX_PAN_X, MAX_PAN_X);
        panY = Mth.clamp((float) smy - vy - EngineeringTreeRenderer.CENTER_OY - wy * zoom, -MAX_PAN_Y, MAX_PAN_Y);
        return true;
    }

    private void drawHighlightedDesc(GuiGraphics g, String text, int x, int y, int maxWidth, int maxLines) {
        float scale = NavalGuiTheme.FONT_SMALL;
        float scaledLimit = maxWidth / scale;
        List<ColoredSeg> segs = tokenizeNumbers(text);
        List<List<ColoredSeg>> lines = new ArrayList<>();
        List<ColoredSeg> cur = new ArrayList<>();
        float curW = 0.0F;
        for (ColoredSeg seg : segs) {
            if (seg.isNumber) {
                int w = font.width(seg.text);
                if (curW > 0.0F && curW + w > scaledLimit) {
                    lines.add(cur);
                    cur = new ArrayList<>();
                    curW = 0.0F;
                }
                cur.add(seg);
                curW += w;
            } else {
                StringBuilder buf = new StringBuilder();
                int i = 0;
                while (i < seg.text.length()) {
                    int cp = seg.text.codePointAt(i);
                    String ch = new String(Character.toChars(cp));
                    int cw = font.width(ch);
                    if (curW > 0.0F && curW + cw > scaledLimit && "，。、；：,.;:".indexOf(cp) < 0) {
                        if (!buf.isEmpty()) {
                            cur.add(new ColoredSeg(buf.toString(), seg.color, false));
                            buf.setLength(0);
                        }
                        lines.add(cur);
                        cur = new ArrayList<>();
                        curW = 0.0F;
                    }
                    buf.append(ch);
                    curW += cw;
                    i += Character.charCount(cp);
                }
                if (!buf.isEmpty()) {
                    cur.add(new ColoredSeg(buf.toString(), seg.color, false));
                }
            }
        }
        if (!cur.isEmpty()) lines.add(cur);

        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        int count = Math.min(maxLines, lines.size());
        for (int li = 0; li < count; li++) {
            float penX = 0.0F;
            int ly = li * 11;
            List<ColoredSeg> row = lines.get(li);
            boolean truncate = li == count - 1 && lines.size() > maxLines;
            float limit = truncate ? scaledLimit - font.width("…") : scaledLimit;
            for (ColoredSeg s : row) {
                int sw = font.width(s.text);
                if (truncate && penX + sw > limit) {
                    String clipped = font.plainSubstrByWidth(s.text, Math.max(0, (int) (limit - penX)));
                    g.drawString(font, clipped + "…", Math.round(penX), ly, s.color, false);
                    penX = limit;
                    break;
                }
                g.drawString(font, s.text, Math.round(penX), ly, s.color, false);
                penX += sw;
            }
        }
        pose.popPose();
    }

    private static List<ColoredSeg> tokenizeNumbers(String text) {
        List<ColoredSeg> out = new ArrayList<>();
        Matcher m = NUMBER_TOKEN.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) out.add(new ColoredSeg(text.substring(last, m.start()), COLOR_DESC, false));
            out.add(new ColoredSeg(m.group(), COLOR_NUM, true));
            last = m.end();
        }
        if (last < text.length()) out.add(new ColoredSeg(text.substring(last), COLOR_DESC, false));
        return out;
    }

    private record ColoredSeg(String text, int color, boolean isNumber) {}

    private record PlacedNode(EngineeringNodeDefinition node, int branchOrder, float wx, float wy, FrameShape shape) {}

    private void drawScaledString(GuiGraphics g, String text, float x, float y, float scale, int color, int align, boolean shadow) {
        float w = font.width(text) * scale;
        float drawX = align == 0 ? x - w * 0.5F : (align > 0 ? x - w : x);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(drawX, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        g.drawString(font, text, 0, 0, color, shadow);
        pose.popPose();
    }

    private void renderMiniBlueprint(GuiGraphics g, int x, int y) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(0.75F, 0.75F, 1.0F);
        g.renderItem(blueprintIcon, 0, 0);
        pose.popPose();
    }

    private boolean isOverCornerHud(int vx, int vy, int mouseX, int mouseY, int bpTotal) {
        int pillW = blueprintPillWidth(String.valueOf(bpTotal));
        if (inRect(mouseX, mouseY, vx + 5, vy + 5, pillW, 16)) return true;
        if (inRect(mouseX, mouseY, vx + EngineeringTreeRenderer.VIEW_W - 24, vy + 4, 18, 18)) return true;
        return isViewOffset() && inRect(mouseX, mouseY, vx + EngineeringTreeRenderer.VIEW_W - 76, vy + EngineeringTreeRenderer.VIEW_H - 16, 72, 14);
    }

    private int blueprintPillWidth(String bpText) {
        return Math.max(45, 22 + font.width(bpText));
    }

    private boolean isViewOffset() {
        return Math.abs(panX) > 0.5F || Math.abs(panY) > 0.5F || Math.abs(zoom - 1.0F) > 0.01F;
    }

    private float worldToScreenX(int vx, float wx) {
        return vx + EngineeringTreeRenderer.CENTER_OX + panX + wx * zoom;
    }

    private float worldToScreenY(int vy, float wy) {
        return vy + EngineeringTreeRenderer.CENTER_OY + panY + wy * zoom;
    }

    private float screenToWorldX(int vx, double sx) {
        return (float) (sx - vx - EngineeringTreeRenderer.CENTER_OX - panX) / zoom;
    }

    private float screenToWorldY(int vy, double sy) {
        return (float) (sy - vy - EngineeringTreeRenderer.CENTER_OY - panY) / zoom;
    }

    private static int levelOf(@Nullable EngineeringNodeDefinition node, PlayerNpcLedgerData.Snapshot snap) {
        return node == null ? 0 : snap.engineeringLevel(node.id());
    }

    private static int maxOf(@Nullable EngineeringNodeDefinition node) {
        return node == null ? 3 : Math.max(1, node.maxLevel());
    }

    private static EdgeSpec edge(float x0, float y0, float x1, float y1,
                                 int srcLv, int srcMax, int dstLv, int dstMax, boolean unlocked, boolean focus) {
        if (srcLv >= srcMax && dstLv >= dstMax) {
            return new EdgeSpec(x0, y0, x1, y1, 0xFFE4B949, 0xFFFFF1AA, false);
        }
        if (srcLv > 0 && dstLv > 0) {
            return new EdgeSpec(x0, y0, x1, y1, 0xFF3BCBEC, 0xFFBDF6FF, false);
        }
        if (unlocked) {
            return new EdgeSpec(x0, y0, x1, y1, focus ? 0xFF2E8EB8 : 0xFF267499, 0, false);
        }
        return new EdgeSpec(x0, y0, x1, y1, focus ? 0xFF2B4358 : 0xFF223648, 0, true);
    }

    private static int[] summarizeTree(PlayerNpcLedgerData.Snapshot snap, List<EngineeringNodeDefinition> catalog) {
        int totalLv = 0, maxLv = 0, unlockedNodes = 0, maxedBranches = 0;
        for (EngineeringNodeDefinition n : catalog) {
            int lv = snap.engineeringLevel(n.id());
            totalLv += lv;
            maxLv += n.maxLevel();
            if (lv > 0) unlockedNodes++;
        }
        for (EngineeringBranch b : EngineeringTreeRenderer.BRANCH_ORDER) {
            List<EngineeringNodeDefinition> nodes = NpcCatalog.engineeringNodesForBranch(b);
            if (!nodes.isEmpty() && nodes.stream().allMatch(n -> snap.engineeringLevel(n.id()) >= n.maxLevel())) {
                maxedBranches++;
            }
        }
        return new int[]{totalLv, maxLv, unlockedNodes, catalog.size(), maxedBranches};
    }

    private static List<Component> buildRootTooltip(
            PlayerNpcLedgerData.Snapshot snap, List<EngineeringNodeDefinition> catalog, int totalLv, int maxLv) {
        int[] stats = summarizeTree(snap, catalog);
        return List.of(
                Component.translatable("engineering.piranport.node.root").withStyle(ChatFormatting.GOLD),
                Component.translatable("gui.piranport.engineering_bureau.root_summary",
                        totalLv, maxLv, stats[2], stats[3], stats[4], EngineeringTreeRenderer.BRANCH_ORDER.length)
                        .withStyle(ChatFormatting.AQUA));
    }

    private List<Component> buildNodeTooltip(
            EngineeringNodeDefinition node, int lv, PlayerNpcLedgerData.Snapshot snap,
            List<EngineeringNodeDefinition> catalog, int bpTotal, boolean quick, boolean button) {
        var unavailable = blockedActionTip(snap);
        if (unavailable != null) return unavailable;
        List<Component> lines = new ArrayList<>();
        if (!button) {
            lines.add(Component.translatable(node.titleKey()).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_level", lv, node.maxLevel()));
        }
        if (lv >= node.maxLevel()) {
            lines.add(Component.translatable("gui.piranport.engineering_bureau.node_maxed"));
            lines.add(effect(node, lv, false));
            return lines;
        }
        boolean blocked = false;
        for (ResourceLocation pre : node.prerequisiteNodes()) {
            if (snap.engineeringLevel(pre) > 0) continue;
            Component name = NpcCatalog.engineeringNode(pre).map(n -> (Component) Component.translatable(n.titleKey())).orElse(Component.literal(pre.toString()));
            lines.add(Component.translatable("gui.piranport.engineering_bureau.tooltip_prereq", name).withStyle(ChatFormatting.RED));
            blocked = true;
        }
        int gap = node.minBranchTotalLevel() - EngineeringTechMath.branchTotalLevel(node.branch(), snap.engineeringLevels(), catalog);
        if (gap > 0) lines.add(Component.translatable("gui.piranport.engineering_bureau.lock_branch", gap).withStyle(ChatFormatting.RED));
        if (blocked || gap > 0) return lines;
        int cost = EngineeringTechMath.upgradeCost(node, lv);
        if (bpTotal < cost) {
            lines.add(UiAmounts.missing(UiAmounts.amount(cost - bpTotal, ModItems.OUTFITTING_BLUEPRINT.get())));
            return lines;
        }
        if (quick) lines.add(Component.translatable("gui.piranport.engineering_bureau.quick_upgrade_hint", lv + 1));
        lines.add(UiAmounts.cost(UiAmounts.amount(cost, ModItems.OUTFITTING_BLUEPRINT.get())));
        if (button) lines.add(Component.translatable("gui.piranport.engineering_bureau.upgrade", Component.translatable(node.titleKey()), lv + 1));
        lines.add(effect(node, lv + 1, true));
        if (node.id().equals(EngineeringTechMath.PRODUCTION_SCHEDULING)) lines.add(Component.translatable("gui.piranport.engineering_bureau.new_only"));
        return lines;
    }

    private static Component effect(EngineeringNodeDefinition node, int level, boolean next) {
        var name = node.id();
        String key = node.descKey();
        Component text;
        if (name.equals(EngineeringTechMath.PHYSICAL_CONDITIONING)) {
            text = Component.translatable(key, value(node, "max_health", level), percent(node, "movement_speed", level));
        } else if (name.equals(EngineeringTechMath.CBRN_DAMAGE_CONTROL)) {
            text = Component.translatable(key, percent(node, "burning_time", level), percent(node, "explosion_knockback_resistance", level),
                    percent(node, "explosion_damage", level));
        } else if (name.equals(EngineeringTechMath.COMPOSITE_IMPACT_RIG)) {
            text = Component.translatable(key, value(node, "armor_toughness", level), percent(node, "knockback_resistance", level));
        } else if (name.equals(EngineeringTechMath.AMPHIBIOUS_ASSAULT)) {
            text = Component.translatable(key, value(node, "oxygen_bonus", level), value(node, "water_movement_efficiency", level),
                    value(node, "safe_fall_distance", level));
        } else if (name.equals(EngineeringTechMath.PRODUCTION_SCHEDULING)) {
            return Component.translatable(key, percent(node, "production_ticks", level));
        } else if (name.equals(EngineeringTechMath.PRECISION_MAINTENANCE)) {
            return Component.translatable(key, percent(node, "repair_cost", level));
        } else if (name.equals(EngineeringTechMath.COMBAT_SPOILS)) {
            String trophy = combatPercent(node, EngineeringTechMath.EFFECT_COMBAT_TROPHY_BONUS, level);
            String tickets = combatPercent(node, EngineeringTechMath.EFFECT_COMBAT_TICKET_BONUS, level);
            String merit = combatPercent(node, EngineeringTechMath.EFFECT_COMBAT_MERIT_BONUS, level);
            return trophy.equals(tickets) && trophy.equals(merit)
                    ? Component.translatable(key, trophy)
                    : Component.translatable("engineering.piranport.node.combat_spoils.split", trophy, tickets, merit);
        } else if (name.equals(EngineeringTechMath.FIELD_SUPPLY_AND_MINING)) {
            return Component.translatable(key, percent(node, "block_break_speed", level), value(node, "submerged_mining_speed", level),
                    value(node, "food_saturation", level), percent(node, "food_effect_duration", level), percent(node, "general_fuel", level));
        } else if (name.equals(EngineeringTechMath.SMALL_PROPULSION_TUNING)) {
            return Component.translatable(key, percent(node, "water_speed", level), percent(node, "ship_fuel", level));
        } else if (name.equals(EngineeringTechMath.SUBMARINE_BALLAST)) {
            return Component.translatable(key, value(node, "submerged_seconds", level), percent(node, "submerged_recharge", level));
        } else if (name.equals(EngineeringTechMath.ASW_TORPEDO_CALIBRATION)) {
            return Component.translatable(key, percent(node, "asw_reload", level), percent(node, "asw_dispersion", level));
        } else if (name.equals(EngineeringTechMath.EVASIVE_DAMAGE_CONTROL)) {
            return Component.translatable(key, value(node, "transformed_health", level), percent(node, "quick_repair_cooldown", level),
                    percent(node, "flooding_decay", level));
        } else if (name.equals(EngineeringTechMath.MEDIUM_BALANCED_DRIVE)) {
            return Component.translatable(key, percent(node, "water_speed", level), percent(node, "ship_fuel", level));
        } else if (name.equals(EngineeringTechMath.FIRE_CONTROL_STABILIZER)) {
            return Component.translatable(key, percent(node, "fire_control_convergence", level));
        } else if (name.equals(EngineeringTechMath.WIDE_AREA_SENSORS)) {
            return Component.translatable(key, percent(node, "sensor_range", level));
        } else if (name.equals(EngineeringTechMath.AA_FLEET_COORDINATION)) {
            return Component.translatable(key, percent(node, "secondary_reload", level), percent(node, "aa_proximity_radius", level),
                    value(node, "transformed_health", level));
        } else if (name.equals(EngineeringTechMath.HEAVY_BOILER_BOOST)) {
            return Component.translatable(key, percent(node, "ship_fuel", level), percent(node, "water_speed", level));
        } else if (name.equals(EngineeringTechMath.REINFORCED_BULKHEAD)) {
            return Component.translatable(key, value(node, "transformed_health", level), percent(node, "anti_shock", level));
        } else if (name.equals(EngineeringTechMath.HEAVY_SALVO_DIRECTOR)) {
            return Component.translatable(key, percent(node, "heavy_gun_dispersion", level), percent(node, "heavy_gun_reload", level));
        } else if (name.equals(EngineeringTechMath.FLIGHT_DECK_LAUNCH)) {
            return Component.translatable(key, percent(node, "aircraft_ready_cooldown", level), percent(node, "aircraft_fuel", level),
                    percent(node, "quick_repair_cooldown", level));
        } else {
            return Component.translatable(key);
        }
        return Component.translatable(next ? "gui.piranport.engineering_bureau.after" : "gui.piranport.engineering_bureau.always", text);
    }

    // 战斗奖励只结算正加成，三项可由数据包分别设定。
    private static String combatPercent(EngineeringNodeDefinition node, String effect, int level) {
        return java.math.BigDecimal.valueOf(Math.max(0, node.effectValue(effect, level)))
                .movePointRight(2).stripTrailingZeros().toPlainString();
    }

    private static long percent(EngineeringNodeDefinition node, String effect, int level) {
        return Math.round(Math.abs(node.effectValue(effect, level)) * 100);
    }

    private static String value(EngineeringNodeDefinition node, String effect, int level) {
        return java.math.BigDecimal.valueOf(node.effectValue(effect, level)).stripTrailingZeros().toPlainString();
    }

    private static int countInventoryOnly(Item item) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        return (int) Math.min(Integer.MAX_VALUE, InventoryUtil.countMatching(player.getInventory(), s -> s.is(item)));
    }

    private static int countCargoOnly(Item item, PlayerNpcLedgerData.Snapshot snap) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        return Math.max(0, snap.harbor().cargoItemCounts().getOrDefault(itemId, 0));
    }
}
