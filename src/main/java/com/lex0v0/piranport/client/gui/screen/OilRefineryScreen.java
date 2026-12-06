package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.OilRefineryMenu;
import com.lex0v0.piranport.domain.expedition.OilRefineryMath;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload;
import com.lex0v0.piranport.network.payload.ExpeditionDeskSyncPayload.NodeSummary;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import com.lex0v0.piranport.network.payload.OilRefinerySyncPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class OilRefineryScreen extends AbstractContainerScreen<OilRefineryMenu> {
    private static final int WIN_W = 252;
    private static final int WIN_H = 212;
    private static final int BTN_X = 92;
    private static final int BTN_Y = 96;
    private static final int BTN_W = 148;
    private static final int BTN_H = 18;

    public OilRefineryScreen(OilRefineryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    private OilRefinerySyncPayload sync() {
        OilRefinerySyncPayload p = ExpeditionNetworking.clientOilSync();
        if (p != null && p.pos().equals(menu.pos())) return p;
        return new OilRefinerySyncPayload(menu.pos(), 0, 0, 0, false, 0, List.of());
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W,
                Component.translatable("gui.piranport.oil_refinery.title"));

        OilRefinerySyncPayload s = sync();
        g.drawString(font, Component.translatable("gui.piranport.oil_refinery.ratio"),
                x + 12, y + 26, NavalGuiTheme.TEXT_MUTED, false);

        // 双竖向储罐：原油(左) / 燃油(右)
        drawTank(g, x + 22, y + 40, 22, 66, s.crudeMb(), OilRefineryMath.CRUDE_TANK_CAPACITY, 0xFF282D38, 0xFF475063);
        drawTank(g, x + 58, y + 40, 22, 66, s.fuelMb(), OilRefineryMath.FUEL_TANK_CAPACITY, 0xFFD99528, 0xFFF2BE54);

        // 精炼进度条
        int barX = x + 92;
        int barY = y + 48;
        int barW = 148;
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, barX, barY, barW, 12);
        int fill = Math.round((barW - 4) * (s.progress() / (float) OilRefineryMath.TICKS_PER_CYCLE));
        if (fill > 0) {
            g.fill(barX + 2, barY + 2, barX + 2 + fill, barY + 10, 0xFFE5A93B);
        }

        String crudeText = Component.translatable("gui.piranport.oil_refinery.crude").getString()
                + ": " + s.crudeMb() + " / " + OilRefineryMath.CRUDE_TANK_CAPACITY + " mB";
        String fuelText = Component.translatable("gui.piranport.oil_refinery.fuel").getString()
                + ": " + s.fuelMb() + " / " + OilRefineryMath.FUEL_TANK_CAPACITY + " mB";
        g.drawString(font, crudeText, x + 92, y + 64, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, fuelText, x + 92, y + 74, 0xFFF2C96B, false);

        Component status = Component.translatable(s.harborOnline()
                ? "gui.piranport.oil_refinery.status_harbor"
                : "gui.piranport.oil_refinery.status_wild");
        g.drawString(font, status, x + 92, y + 85, s.harborOnline() ? 0xFF66E0A3 : 0xFFE6B85C, false);

        boolean hover = mouseX >= x + BTN_X && mouseX < x + BTN_X + BTN_W
                && mouseY >= y + BTN_Y && mouseY < y + BTN_Y + BTN_H;
        NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY,
                x + BTN_X, y + BTN_Y, BTN_W, BTN_H, formatNodeLabel(s), hover, s.harborOnline(), false);

        // 玩家物品栏凹槽
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                NavalGuiTheme.drawSlot(g, x + 45 + col * 18, y + 127 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            NavalGuiTheme.drawSlot(g, x + 45 + col * 18, y + 185);
        }
    }

    private Component formatNodeLabel(OilRefinerySyncPayload s) {
        if (s.overflowNodeId() <= 0) {
            return Component.translatable("gui.piranport.oil_refinery.route_auto");
        }
        for (NodeSummary n : s.fluidNodes()) {
            if (n.nodeId() == s.overflowNodeId()) {
                String suffix = n.status() == HarborOverlaySyncPayload.STATUS_OFFLINE
                        ? " " + Component.translatable("gui.piranport.expedition_desk.route_offline").getString()
                        : (n.status() == HarborOverlaySyncPayload.STATUS_OOR
                        ? " " + Component.translatable("gui.piranport.expedition_desk.route_oor").getString() : "");
                return Component.literal("#" + n.nodeId() + " " + n.label() + suffix);
            }
        }
        return Component.literal("#" + s.overflowNodeId());
    }

    private static void drawTank(GuiGraphics g, int x, int y, int w, int h, int amount, int cap, int colBot, int colTop) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x, y, w, h);
        if (amount > 0 && cap > 0) {
            int innerH = h - 4;
            int fillH = Math.max(1, Math.min(innerH, Math.round(innerH * (amount / (float) cap))));
            g.fillGradient(x + 2, y + h - 2 - fillH, x + w - 2, y + h - 2, colTop, colBot);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // 标题已绘制在蓝色斜切带中
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = leftPos;
        int y = topPos;
        if (mouseX >= x + BTN_X && mouseX < x + BTN_X + BTN_W
                && mouseY >= y + BTN_Y && mouseY < y + BTN_Y + BTN_H) {
            OilRefinerySyncPayload s = sync();
            if (s.harborOnline()) {
                int next = 0;
                if (button == 0 && !s.fluidNodes().isEmpty()) {
                    int cur = s.overflowNodeId();
                    if (cur <= 0) {
                        next = s.fluidNodes().getFirst().nodeId();
                    } else {
                        for (int i = 0; i < s.fluidNodes().size(); i++) {
                            if (s.fluidNodes().get(i).nodeId() == cur) {
                                next = (i + 1 < s.fluidNodes().size()) ? s.fluidNodes().get(i + 1).nodeId() : 0;
                                break;
                            }
                        }
                    }
                }
                ExpeditionNetworking.sendAction(menu.containerId,
                        ExpeditionDeskActionPayload.Action.SET_OIL_OVERFLOW, 0, next, null);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
