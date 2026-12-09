package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.OilRefineryMenu;
import com.lex0v0.piranport.domain.expedition.OilRefineryMath;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.ExpeditionDeskActionPayload;
import com.lex0v0.piranport.network.payload.OilRefinerySyncPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class OilRefineryScreen extends AbstractContainerScreen<OilRefineryMenu> {
    private static final int WIN_W = 252;
    private static final int WIN_H = 212;

    private final UiFrame ui = new UiFrame();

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
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W,
                Component.translatable("gui.piranport.oil_refinery.title"));
        GuideHelpButtonSupport.drawHelpButton(ui, font, x + WIN_W - 18, y + 3, GuideChapterId.MILITARY_INDUSTRY);

        OilRefinerySyncPayload s = sync();
        g.drawString(font, Component.translatable("gui.piranport.oil_refinery.ratio"),
                x + 12, y + 26, NavalGuiTheme.TEXT_MUTED, false);

        UiFrame.drawFluidTank(g, x + 22, y + 40, 22, 66, s.crudeMb(), OilRefineryMath.CRUDE_TANK_CAPACITY, 0xFF282D38, 0xFF475063);
        UiFrame.drawFluidTank(g, x + 58, y + 40, 22, 66, s.fuelMb(), OilRefineryMath.FUEL_TANK_CAPACITY, 0xFFD99528, 0xFFF2BE54);

        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, x + 92, y + 48, 148, 12);
        int fill = Math.round(144 * (s.progress() / (float) OilRefineryMath.TICKS_PER_CYCLE));
        if (fill > 0) g.fill(x + 94, y + 50, x + 94 + fill, y + 58, 0xFFE5A93B);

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

        Component btnLabel = HarborRoutingUi.formatNodeLabel(s.overflowNodeId(), s.fluidNodes(), "gui.piranport.oil_refinery.route_auto");
        ui.buttonMask(x + 92, y + 96, 148, 18, btnLabel, s.harborOnline(), false,
                UiHitRecorder.BUTTON_ALL, false, button -> {
                    int next = button == 0 ? HarborRoutingUi.nextNodeId(s.overflowNodeId(), s.fluidNodes(), false) : 0;
                    ExpeditionNetworking.sendAction(menu.containerId,
                            ExpeditionDeskActionPayload.Action.SET_OIL_OVERFLOW, 0, next, null);
                });

        UiFrame.drawPlayerInventorySlots(g, x + 45, y + 127, y + 185);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        ui.renderTooltips(g, font, mouseX, mouseY, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return ui.click(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }
}
