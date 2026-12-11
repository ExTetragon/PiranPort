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
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

// 原油精炼机海军蓝界面：支持小窗等比缩放、统一点击音、刻度竖向燃油储罐、渐变进度条与节点坐标 Tooltip。
public final class OilRefineryScreen extends ScaledContainerScreen<OilRefineryMenu> {
    private static final int WIN_W = 252;
    private static final int WIN_H = 212;

    private final UiFrame ui = new UiFrame().withClickSound();

    public OilRefineryScreen(OilRefineryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected void init() {
        initScale(WIN_W, WIN_H);
        super.init();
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
        GuideHelpButtonSupport.drawHelpButton(ui, font,
                x + WIN_W - GuideHelpButtonSupport.OFFSET_RIGHT,
                y + GuideHelpButtonSupport.OFFSET_Y,
                GuideChapterId.MILITARY_INDUSTRY);

        OilRefinerySyncPayload s = sync();
        g.drawString(font, Component.translatable("gui.piranport.oil_refinery.ratio"),
                x + 12, y + 26, NavalGuiTheme.TEXT_MUTED, false);

        String crudeText = Component.translatable("gui.piranport.oil_refinery.crude").getString()
                + ": " + s.crudeMb() + "/" + OilRefineryMath.CRUDE_TANK_CAPACITY + "mB";
        String fuelText = Component.translatable("gui.piranport.oil_refinery.fuel").getString()
                + ": " + s.fuelMb() + "/" + OilRefineryMath.FUEL_TANK_CAPACITY + "mB";

        UiFrame.drawFluidTank(g, x + 22, y + 40, 22, 66, s.crudeMb(), OilRefineryMath.CRUDE_TANK_CAPACITY, 0xFF282D38, 0xFF475063);
        ui.tooltip(x + 22, y + 40, 22, 66, () -> List.of(Component.literal(crudeText)));
        ManufacturingGuiStyle.verticalFuel(g, x + 58, y + 40, 22, 66, s.fuelMb(), OilRefineryMath.FUEL_TANK_CAPACITY);
        ui.tooltip(x + 58, y + 40, 22, 66, () -> List.of(Component.literal(fuelText)));

        float ratio = s.progress() / (float) Math.max(1, OilRefineryMath.TICKS_PER_CYCLE);
        ManufacturingGuiStyle.drawGradientProgressBar(g, x + 92, y + 50, 148, 8, ratio);
        NavalGuiTheme.drawOutline(g, x + 91, y + 49, 150, 10,
                s.progress() > 0 ? NavalGuiTheme.ACCENT_CYAN : NavalGuiTheme.DIVIDER);

        g.drawString(font, NavalGuiTheme.shorten(font, crudeText, 148), x + 92, y + 64, NavalGuiTheme.TEXT_MAIN, false);
        g.drawString(font, NavalGuiTheme.shorten(font, fuelText, 148), x + 92, y + 74, NavalGuiTheme.GOLD, false);

        Component status = Component.translatable(s.harborOnline()
                ? "gui.piranport.oil_refinery.status_harbor"
                : "gui.piranport.oil_refinery.status_wild");
        g.drawString(font, NavalGuiTheme.shorten(font, status.getString(), 148), x + 92, y + 85,
                s.harborOnline() ? NavalGuiTheme.GREEN : NavalGuiTheme.AMBER, false);

        boolean bound = s.overflowNodeId() > 0;
        Component btnLabel = HarborRoutingUi.formatNodeLabel(s.overflowNodeId(), s.fluidNodes(), "gui.piranport.oil_refinery.route_auto");
        ui.buttonMask(x + 92, y + 96, 148, 18, btnLabel, s.harborOnline(), bound,
                UiHitRecorder.BUTTON_LEFT_RIGHT, false, button -> {
                    int next = button == 0 ? HarborRoutingUi.nextNodeId(s.overflowNodeId(), s.fluidNodes(), false) : 0;
                    ExpeditionNetworking.sendAction(menu.containerId,
                            ExpeditionDeskActionPayload.Action.SET_OIL_OVERFLOW, 0, next, null);
                });
        HarborRoutingUi.drawNodeStatusStripe(g, x + 92, y + 96, 18, s.overflowNodeId(), s.fluidNodes());
        if (bound || font.width(btnLabel) > 144) {
            ui.tooltip(x + 92, y + 96, 148, 18,
                    () -> HarborRoutingUi.buildNodeTooltip(s.overflowNodeId(), s.fluidNodes(), menu.pos(), btnLabel));
        }

        g.fill(x + 8, y + 116, x + WIN_W - 8, y + 117, NavalGuiTheme.DIVIDER);
        g.drawString(font, playerInventoryTitle, x + 45, y + 118, NavalGuiTheme.TEXT_MUTED, false);
        UiFrame.drawPlayerInventorySlots(g, x + 45, y + 127, y + 185);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        renderScaled(g, mouseX, mouseY, partialTick, () -> ui.renderTooltips(g, font, smx, smy, mouseX, mouseY));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        return ui.click(smx, smy, button) || superMouseClickedScaled(smx, smy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return superMouseDraggedScaled(mouseX / screenScale, mouseY / screenScale, button, dx / screenScale, dy / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return superMouseReleasedScaled(mouseX / screenScale, mouseY / screenScale, button);
    }
}
