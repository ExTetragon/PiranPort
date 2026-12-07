package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

// 港区无线物流路由共享 UI 辅助：收口节点标签格式化、在线/离线/越界后缀、兼容节点循环与大类路由行绘制。
public final class HarborRoutingUi {
    private HarborRoutingUi() {}

    public static Component formatNodeLabel(int nodeId, @Nullable List<NodeSummary> nodes, String emptyKey) {
        if (nodeId <= 0) return Component.translatable(emptyKey);
        if (nodes != null) {
            for (NodeSummary n : nodes) {
                if (n.nodeId() == nodeId) {
                    String suffix = n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE
                            ? " " + Component.translatable("gui.piranport.expedition_desk.route_offline").getString()
                            : (n.status() == HarborOverlaySyncPayload.STATUS_OOR
                            ? " " + Component.translatable("gui.piranport.expedition_desk.route_oor").getString() : "");
                    return Component.literal("#" + n.nodeId() + " " + n.label() + suffix);
                }
            }
        }
        return Component.literal("#" + nodeId);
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

    public static void renderCategoryRows(
            GuiGraphics g, UiFrame ui, Font font, int labelX, int startY, int rowStep, int labelMaxW,
            int btnX, int btnW, List<RouteCategory> categories, ToIntFunction<RouteCategory> targetGetter,
            @Nullable List<NodeSummary> nodes, boolean online, boolean filterByKind,
            BiConsumer<RouteCategory, Integer> onSelect) {
        for (int i = 0; i < categories.size(); i++) {
            RouteCategory cat = categories.get(i);
            int ry = startY + i * rowStep;
            Component label = Component.translatable(cat.translationKey());
            if (labelMaxW > 0) {
                g.drawString(font, font.plainSubstrByWidth(label.getString(), labelMaxW),
                        labelX, ry + 5, NavalGuiTheme.TEXT_MAIN, false);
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
        }
    }
}
