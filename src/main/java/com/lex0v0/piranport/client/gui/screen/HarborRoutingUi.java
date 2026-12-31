package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

// 港区无线物流路由共享 UI 辅助：收口节点标签、离线/越界状态条、坐标与测距 Tooltip 及大类路由行绘制。
public final class HarborRoutingUi {
    private HarborRoutingUi() {}

    static final String[] ICON_SUPPLY = {
            "..##..........", ".######.......", "..####........", ".######.......",
            "..####........", ".######.......", "..####.#######", "..####.#.....#",
            ".#####.##...##", "..####.#.#.#.#", "..####.#..#..#", ".#####.#.#.#.#",
            "..####.#.....#", ".......#######"
    };
    static final String[] ICON_RADIO = {
            "......##......", "..#..####..#..", ".#..######..#.", "#..#..##..#..#",
            "#..#..##..#..#", ".#..######..#.", "..#..####..#..", ".....####.....",
            "....##..##....", "....######....", "...##....##...", "...########...",
            "..##......##..", ".##........##."
    };

    public static @Nullable NodeSummary findNode(int nodeId, @Nullable List<NodeSummary> nodes) {
        if (nodeId <= 0 || nodes == null) return null;
        for (NodeSummary n : nodes) {
            if (n.nodeId() == nodeId) return n;
        }
        return null;
    }

    public static Component formatNodeLabel(int nodeId, @Nullable List<NodeSummary> nodes, String emptyKey) {
        if (nodeId <= 0) return Component.translatable(emptyKey);
        NodeSummary n = findNode(nodeId, nodes);
        if (n != null) {
            String suffix = n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE
                    ? " " + Component.translatable("gui.piranport.expedition_desk.route_offline").getString()
                    : (n.status() == HarborOverlaySyncPayload.STATUS_OOR
                    ? " " + Component.translatable("gui.piranport.expedition_desk.route_oor").getString() : "");
            return Component.literal("#" + n.nodeId() + " " + n.label() + suffix);
        }
        return Component.literal("#" + nodeId);
    }

    public static void drawNodeStatusStripe(
            GuiGraphics g, int btnX, int btnY, int btnH, int nodeId, @Nullable List<NodeSummary> nodes) {
        NodeSummary n = findNode(nodeId, nodes);
        if (n == null) return;
        int col = n.status() == HarborOverlaySyncPayload.STATUS_OOR ? NavalGuiTheme.RED
                : (n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE ? NavalGuiTheme.AMBER : 0);
        if (col != 0 && btnH > 4) {
            g.fill(btnX + 1, btnY + 2, btnX + 3, btnY + btnH - 2, col);
        }
    }

    public static List<Component> buildNodeTooltip(
            int nodeId, @Nullable List<NodeSummary> nodes, @Nullable BlockPos origin, Component fullLabel) {
        List<Component> lines = new ArrayList<>(2);
        NodeSummary n = findNode(nodeId, nodes);
        ChatFormatting titleColor = n == null ? ChatFormatting.WHITE
                : n.status() == HarborOverlaySyncPayload.STATUS_OOR ? ChatFormatting.RED
                : n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE ? ChatFormatting.GOLD
                : ChatFormatting.AQUA;
        lines.add(fullLabel.copy().withStyle(titleColor));
        if (n != null && n.pos() != null) {
            BlockPos p = n.pos();
            String coords = p.getX() + "," + p.getY() + "," + p.getZ();
            if (origin != null) {
                int dist = (int) Math.round(Math.sqrt(origin.distSqr(p)));
                coords += " (" + Component.translatable("gui.piranport.logistics.distance", dist).getString() + ")";
            }
            lines.add(Component.literal(coords).withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    public static int nextNodeId(int currentId, List<NodeSummary> nodes, boolean wrapMissingToFirst) {
        if (nodes.isEmpty()) return 0;
        if (currentId <= 0) return nodes.getFirst().nodeId();
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).nodeId() == currentId) {
                return (i + 1 < nodes.size()) ? nodes.get(i + 1).nodeId() : 0;
            }
        }
        return wrapMissingToFirst ? nodes.getFirst().nodeId() : 0;
    }

    public static int nextCompatibleNodeId(RouteCategory cat, int currentId, List<NodeSummary> nodes) {
        List<NodeSummary> compat = nodes.stream().filter(n -> cat.isFluid()
                ? (n.kindOrdinal() == NodeKind.FLUID.ordinal() || n.kindOrdinal() == NodeKind.BOTH.ordinal())
                : (n.kindOrdinal() == NodeKind.ITEM.ordinal() || n.kindOrdinal() == NodeKind.BOTH.ordinal())).toList();
        return nextNodeId(currentId, compat, true);
    }

    static void addRoutingHints(List<Component> lines, RouteCategory cat, boolean online, boolean missing) {
        if (online) {
            if (missing) lines.add(Component.translatable("gui.piranport.expedition_desk.coord_missing").withStyle(ChatFormatting.RED));
            String key = cat == RouteCategory.CRUDE_OIL
                    ? (missing ? "gui.piranport.expedition_desk.routing_oil_replace" : "gui.piranport.expedition_desk.routing_oil")
                    : (missing ? "gui.piranport.expedition_desk.routing_replace" : "gui.piranport.expedition_desk.routing_hint");
            lines.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        if (cat == RouteCategory.DEFAULT_OVERFLOW) {
            lines.add(Component.translatable("gui.piranport.logistics.overflow_hint").withStyle(ChatFormatting.GOLD));
        }
    }

    public static void renderCategoryRows(
            GuiGraphics g, UiFrame ui, Font font, int labelX, int startY, int rowStep, int labelMaxW,
            int btnX, int btnW, List<RouteCategory> categories, ToIntFunction<RouteCategory> targetGetter,
            @Nullable List<NodeSummary> nodes, @Nullable BlockPos origin, boolean online, boolean filterByKind,
            BiConsumer<RouteCategory, Integer> onSelect) {
        for (int i = 0; i < categories.size(); i++) {
            RouteCategory cat = categories.get(i);
            int ry = startY + i * rowStep;
            Component label = Component.translatable(cat.translationKey());
            if (labelMaxW > 0) {
                String clipped = NavalGuiTheme.shorten(font, label.getString(), labelMaxW);
                g.drawString(font, clipped, labelX, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
                if (cat == RouteCategory.DEFAULT_OVERFLOW) {
                    ui.tooltip(labelX, ry + 3, labelMaxW, 12, () -> List.of(label,
                            Component.translatable("gui.piranport.logistics.overflow_hint").withStyle(ChatFormatting.GOLD)));
                } else if (!clipped.equals(label.getString())) {
                    ui.tooltip(labelX, ry + 3, labelMaxW, 12, () -> List.of(label));
                }
            } else {
                g.drawString(font, label, labelX, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
            }
            int targetId = targetGetter.applyAsInt(cat);
            String emptyKey = cat == RouteCategory.CRUDE_OIL
                    ? "gui.piranport.expedition_desk.route_auto_oil"
                    : "gui.piranport.expedition_desk.route_none";
            Component btnLabel = formatNodeLabel(targetId, nodes, emptyKey);
            ui.buttonMask(btnX, ry, btnW, 18, btnLabel, online, targetId > 0,
                    UiHitRecorder.BUTTON_LEFT_RIGHT, false, button -> {
                        if (nodes == null) return;
                        int next = button == 1 ? 0
                                : (filterByKind ? nextCompatibleNodeId(cat, targetId, nodes)
                                        : nextNodeId(targetId, nodes, true));
                        onSelect.accept(cat, next);
                    });
            drawNodeStatusStripe(g, btnX, ry, 18, targetId, nodes);
            if (online || targetId > 0 || cat == RouteCategory.DEFAULT_OVERFLOW || font.width(btnLabel) > btnW - 4) {
                ui.tooltip(btnX, ry, btnW, 18, () -> {
                    boolean missing = targetId > 0 && findNode(targetId, nodes) == null;
                    List<Component> lines = online && missing ? new ArrayList<>() : buildNodeTooltip(targetId, nodes, origin, btnLabel);
                    addRoutingHints(lines, cat, online, missing);
                    return lines;
                });
            }
        }
    }
}
