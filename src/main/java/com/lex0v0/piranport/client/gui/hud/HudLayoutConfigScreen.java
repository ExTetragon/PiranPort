package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.gui.screen.UiFrame;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 可视化战斗 HUD 布局拖拽编辑器：支持 5 个独立模块的九宫格锚点归属、磁吸拖移、方向键精调、滚轮独立缩放与 5 项视域开关即时预览。
public final class HudLayoutConfigScreen extends Screen {
    private static final int GRID_STEP = 4;
    private static final int GRID_DRAW_STEP = 16;
    private static final int EDGE_SNAP_MARGIN = 10;
    private static final int SNAP_THRESHOLD = 5;
    private static final double SCALE_STEP = 0.05D;
    private static final int TOOLBAR_BTN_H = 16;
    private static final int TOOLBAR_GAP = 4;
    private static final int TOOLBAR_PAD = 5;

    private final @Nullable Screen parent;
    private final Map<HudModuleId, Draft> drafts = new EnumMap<>(HudModuleId.class);
    private final List<ToolbarItem> toolbarItems = new ArrayList<>();
    private final List<int[]> toolbarRects = new ArrayList<>();
    private int toolbarBoxX, toolbarBoxY, toolbarBoxW, toolbarBoxH;

    private boolean snapToGrid;
    private boolean autoAvoidBossBar;
    private boolean showCrosshairArcs;
    private boolean showZoomScale;
    private boolean useBareIcons;

    private HudModuleId selected = HudModuleId.WEAPON_RACK;
    private @Nullable HudModuleId dragging;
    private float dragGrabX;
    private float dragGrabY;
    private int activeGuideX = -1;
    private int activeGuideY = -1;

    private static final class Draft {
        HudAnchor anchor;
        int offsetX;
        int offsetY;
        double scale;

        Draft(HudAnchor anchor, int offsetX, int offsetY, double scale) {
            this.anchor = anchor;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.scale = scale;
        }

        void reset(HudModuleId id) {
            this.anchor = id.defaultAnchor();
            this.offsetX = id.defaultOffsetX();
            this.offsetY = id.defaultOffsetY();
            this.scale = id.defaultScale();
        }
    }

    private record ToolbarItem(String labelKey, @Nullable BooleanSupplier toggleState, boolean primary, Runnable action) {}

    public HudLayoutConfigScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.piranport.hud_layout.title"));
        this.parent = parent;
        loadFromConfig();
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.snap", () -> snapToGrid, false, () -> snapToGrid = !snapToGrid));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.boss", () -> autoAvoidBossBar, false, () -> autoAvoidBossBar = !autoAvoidBossBar));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.arcs", () -> showCrosshairArcs, false, () -> showCrosshairArcs = !showCrosshairArcs));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.scale", () -> showZoomScale, false, () -> showZoomScale = !showZoomScale));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.bare", () -> useBareIcons, false, () -> useBareIcons = !useBareIcons));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.reset_one", null, false, () -> drafts.get(selected).reset(selected)));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.reset_all", null, false, this::resetAll));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.cancel", null, false, this::onClose));
        toolbarItems.add(new ToolbarItem("gui.piranport.hud_layout.btn.save", null, true, this::saveAndClose));
    }

    // NeoForge Mods 菜单配置入口包装页：同时直达原生参数配置与可视化 HUD 布局编辑，不依赖 ConfigurationScreen 内部类。
    public static Screen createConfigHub(ModContainer container, Screen parent) {
        return new ConfigHubScreen(container, parent);
    }

    private void loadFromConfig() {
        snapToGrid = ClientConfig.HUD_SNAP_TO_GRID.get();
        autoAvoidBossBar = ClientConfig.HUD_AUTO_AVOID_BOSS_BAR.get();
        showCrosshairArcs = ClientConfig.HUD_SHOW_CROSSHAIR_ARCS.get();
        showZoomScale = ClientConfig.HUD_SHOW_ZOOM_RANGEFINDER_SCALE.get();
        useBareIcons = ClientConfig.HUD_USE_BARE_ICONS.get();
        for (HudModuleId id : HudModuleId.values()) {
            ClientConfig.HudModuleConfig cfg = ClientConfig.hudModule(id);
            drafts.put(id, new Draft(cfg.anchor().get(), cfg.offsetX().get(), cfg.offsetY().get(), cfg.scale().get()));
        }
    }

    private void resetAll() {
        snapToGrid = true;
        autoAvoidBossBar = true;
        showCrosshairArcs = true;
        showZoomScale = true;
        useBareIcons = true;
        for (HudModuleId id : HudModuleId.values()) {
            drafts.get(id).reset(id);
        }
    }

    private void saveAndClose() {
        ClientConfig.HUD_SNAP_TO_GRID.set(snapToGrid);
        ClientConfig.HUD_AUTO_AVOID_BOSS_BAR.set(autoAvoidBossBar);
        ClientConfig.HUD_SHOW_CROSSHAIR_ARCS.set(showCrosshairArcs);
        ClientConfig.HUD_SHOW_ZOOM_RANGEFINDER_SCALE.set(showZoomScale);
        ClientConfig.HUD_USE_BARE_ICONS.set(useBareIcons);
        for (HudModuleId id : HudModuleId.values()) {
            Draft d = drafts.get(id);
            ClientConfig.HudModuleConfig cfg = ClientConfig.hudModule(id);
            cfg.anchor().set(d.anchor);
            cfg.offsetX().set(Math.clamp(d.offsetX, -HudAnchor.MAX_OFFSET, HudAnchor.MAX_OFFSET));
            cfg.offsetY().set(Math.clamp(d.offsetY, -HudAnchor.MAX_OFFSET, HudAnchor.MAX_OFFSET));
            cfg.scale().set(roundScale(d.scale));
        }
        ClientConfig.SPEC.save();
        onClose();
    }

    @Override
    protected void init() {
        layoutToolbar();
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null;
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 局内保留清晰无模糊实时海面背景，主菜单进入时绘深海夜幕渐变便于观察对比度。
        if (minecraft != null && minecraft.level != null) {
            g.fill(0, 0, width, height, 0x6C0A0C10);
        } else {
            g.fillGradient(0, 0, width, height / 2, 0xFF1A2D46, 0xFF2B486B);
            g.fillGradient(0, height / 2, width, height, 0xFF15304F, 0xFF0B192B);
            g.fill(0, 0, width, height, 0x480A0C10);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layoutToolbar();

        // 1. 辅助网格与屏幕中心参考线。
        if (snapToGrid) {
            for (int gx = GRID_DRAW_STEP; gx < width; gx += GRID_DRAW_STEP) {
                g.fill(gx, 0, gx + 1, height, 0x16FFFFFF);
            }
            for (int gy = GRID_DRAW_STEP; gy < height; gy += GRID_DRAW_STEP) {
                g.fill(0, gy, width, gy + 1, 0x16FFFFFF);
            }
        }
        int midX = width / 2;
        int midY = height / 2;
        g.fill(midX, 0, midX + 1, height, activeGuideX == midX ? 0xB8F2B84B : 0x3AF2B84B);
        g.fill(0, midY, width, midY + 1, activeGuideY == midY ? 0xB8F2B84B : 0x2AF2B84B);

        // 2. 固定参考区：中心准星微弧/刻尺实时预览与底部原版快捷栏安全框。
        g.fill(midX - 4, midY, midX + 5, midY + 1, 0xD8FFFFFF);
        g.fill(midX, midY - 4, midX + 1, midY + 5, 0xD8FFFFFF);
        RiggingHudOverlay.renderCrosshairPreview(g, font, midX, midY, width, showCrosshairArcs, showZoomScale);

        int hbX = midX - 91;
        int hbY = height - 22;
        CombatHudStyle.drawDashedOutline(g, hbX, hbY, 182, 22, 0x52FFFFFF, 4);
        CombatHudStyle.drawCenteredScaledString(g, font,
                Component.translatable("gui.piranport.hud_layout.hotbar_ref").getString(),
                midX, hbY + 8.0F, CombatHudStyle.FONT_MICRO, CombatHudStyle.TEXT_MUTED, false);

        // 3. 左上角精简标题与操作说明。
        g.drawString(font, title, 10, 8, CombatHudStyle.TEXT_MAIN, true);
        CombatHudStyle.drawScaledString(g, font,
                Component.translatable("gui.piranport.hud_layout.subtitle").getString(),
                10.0F, 19.0F, CombatHudStyle.FONT_SMALL, CombatHudStyle.TEXT_DIM, true);

        // 4. 渲染 5 个可拖拽实时样例模块与虚线选框。
        HudModuleId hovered = findModuleAt(mouseX, mouseY);
        for (HudModuleId id : HudModuleId.values()) {
            int[] base = RiggingHudOverlay.previewBaseSize(id, font);
            float[] box = moduleRect(id, base[0], base[1]);
            int bx = Math.round(box[0]);
            int by = Math.round(box[1]);
            int bw = Math.max(8, Math.round(box[2]));
            int bh = Math.max(8, Math.round(box[3]));
            float scale = box[4];

            g.pose().pushPose();
            g.pose().translate(bx, by, 0.0F);
            if (Math.abs(scale - 1.0F) > 0.005F) {
                g.pose().scale(scale, scale, 1.0F);
            }
            RiggingHudOverlay.renderModulePreview(g, font, id, base[0], base[1], useBareIcons);
            g.pose().popPose();

            boolean isSel = id == selected;
            boolean isHov = id == hovered;
            int borderCol = isSel ? CombatHudStyle.ACCENT
                    : (isHov ? CombatHudStyle.HAIRLINE_STRONG : 0x72FFFFFF);
            CombatHudStyle.drawDashedOutline(g, bx - 1, by - 1, bw + 2, bh + 2, borderCol, 4);
            if (isSel) {
                g.fill(bx - 2, by - 2, bx + 1, by + 1, CombatHudStyle.ACCENT);
                g.fill(bx + bw - 1, by - 2, bx + bw + 2, by + 1, CombatHudStyle.ACCENT);
                g.fill(bx - 2, by + bh - 1, bx + 1, by + bh + 2, CombatHudStyle.ACCENT);
                g.fill(bx + bw - 1, by + bh - 1, bx + bw + 2, by + bh + 2, CombatHudStyle.ACCENT);
                Draft d = drafts.get(id);
                String meta = Component.translatable(id.translationKey()).getString()
                        + " · " + Component.translatable(d.anchor.translationKey()).getString()
                        + String.format(Locale.ROOT, "(%+d,%+d) %.2fx", d.offsetX, d.offsetY, d.scale);
                int mw = Math.round(font.width(meta) * CombatHudStyle.FONT_MICRO) + 6;
                int mx = Math.clamp(bx + (bw - mw) / 2, 3, Math.max(3, width - mw - 3));
                int my = by >= 36 ? by - 12 : Math.min(height - 12, by + bh + 3);
                g.fill(mx, my, mx + mw, my + 10, CombatHudStyle.PANEL_BG_DARK);
                CombatHudStyle.outline(g, mx, my, mw, 10, CombatHudStyle.ACCENT_SOFT);
                CombatHudStyle.drawScaledString(g, font, meta, mx + 3.0F, my + 2.5F,
                        CombatHudStyle.FONT_MICRO, CombatHudStyle.ACCENT, false);
            }
        }

        // 5. 居中浮动控制底栏（自动折行适配 854×480 窄屏，避让底部快捷栏安全框上方悬浮）。
        g.fill(toolbarBoxX, toolbarBoxY, toolbarBoxX + toolbarBoxW, toolbarBoxY + toolbarBoxH, CombatHudStyle.PANEL_BG_DARK);
        CombatHudStyle.outline(g, toolbarBoxX, toolbarBoxY, toolbarBoxW, toolbarBoxH, CombatHudStyle.HAIRLINE_STRONG);
        for (int i = 0; i < toolbarItems.size(); i++) {
            ToolbarItem item = toolbarItems.get(i);
            int[] r = toolbarRects.get(i);
            boolean hov = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3];
            boolean on = item.toggleState() != null && item.toggleState().getAsBoolean();
            int fill = item.primary() ? (hov ? 0xFFF7C96A : CombatHudStyle.ACCENT)
                    : (on ? (hov ? 0x48F2B84B : CombatHudStyle.ACCENT_FILL)
                    : (hov ? 0xD82C3038 : 0xC420242A));
            int bd = item.primary() ? CombatHudStyle.ACCENT
                    : (on ? CombatHudStyle.ACCENT_SOFT : (hov ? CombatHudStyle.HAIRLINE_STRONG : CombatHudStyle.HAIRLINE));
            int tc = item.primary() ? 0xFF121417 : (on ? CombatHudStyle.ACCENT : CombatHudStyle.TEXT_MAIN);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], fill);
            CombatHudStyle.outline(g, r[0], r[1], r[2], r[3], bd);
            CombatHudStyle.drawCenteredScaledString(g, font, buttonText(item),
                    r[0] + r[2] * 0.5F, r[1] + 5.0F, CombatHudStyle.FONT_SMALL, tc, false);
        }
    }

    private String buttonText(ToolbarItem item) {
        String base = Component.translatable(item.labelKey()).getString();
        if (item.toggleState() == null) return base;
        String state = Component.translatable(item.toggleState().getAsBoolean()
                ? "gui.piranport.hud_layout.state.on"
                : "gui.piranport.hud_layout.state.off").getString();
        return base + ":" + state;
    }

    private void layoutToolbar() {
        toolbarRects.clear();
        int maxRowW = Math.max(180, width - 24 - TOOLBAR_PAD * 2);
        List<List<Integer>> rows = new ArrayList<>();
        List<Integer> rowWidths = new ArrayList<>();
        int[] itemWidths = new int[toolbarItems.size()];
        List<Integer> curRow = new ArrayList<>();
        int curW = 0;
        for (int i = 0; i < toolbarItems.size(); i++) {
            int bw = Math.round(font.width(buttonText(toolbarItems.get(i))) * CombatHudStyle.FONT_SMALL) + 10;
            itemWidths[i] = bw;
            int add = curRow.isEmpty() ? bw : TOOLBAR_GAP + bw;
            if (!curRow.isEmpty() && curW + add > maxRowW) {
                rows.add(curRow);
                rowWidths.add(curW);
                curRow = new ArrayList<>();
                curW = bw;
            } else {
                curW += add;
            }
            curRow.add(i);
            toolbarRects.add(new int[4]);
        }
        if (!curRow.isEmpty()) {
            rows.add(curRow);
            rowWidths.add(curW);
        }
        int widest = 0;
        for (int rw : rowWidths) {
            widest = Math.max(widest, rw);
        }
        toolbarBoxW = widest + TOOLBAR_PAD * 2;
        toolbarBoxH = rows.size() * TOOLBAR_BTN_H + Math.max(0, rows.size() - 1) * TOOLBAR_GAP + TOOLBAR_PAD * 2;
        toolbarBoxX = (width - toolbarBoxW) / 2;
        toolbarBoxY = Math.max(30, height - 28 - toolbarBoxH);
        for (int rIdx = 0; rIdx < rows.size(); rIdx++) {
            List<Integer> row = rows.get(rIdx);
            int x = (width - rowWidths.get(rIdx)) / 2;
            int y = toolbarBoxY + TOOLBAR_PAD + rIdx * (TOOLBAR_BTN_H + TOOLBAR_GAP);
            for (int idx : row) {
                int bw = itemWidths[idx];
                toolbarRects.set(idx, new int[]{x, y, bw, TOOLBAR_BTN_H});
                x += bw + TOOLBAR_GAP;
            }
        }
    }

    private float[] moduleRect(HudModuleId id, int baseW, int baseH) {
        Draft d = drafts.get(id);
        float scale = RiggingHudOverlay.effectiveScale(d.scale);
        float sw = baseW * scale;
        float sh = baseH * scale;
        int x = d.anchor.resolveX(width, sw, d.offsetX);
        int y = d.anchor.resolveY(height, sh, d.offsetY);
        return new float[]{x, y, sw, sh, scale};
    }

    private @Nullable HudModuleId findModuleAt(double mx, double my) {
        HudModuleId[] all = HudModuleId.values();
        for (int i = all.length - 1; i >= 0; i--) {
            HudModuleId id = all[i];
            int[] base = RiggingHudOverlay.previewBaseSize(id, font);
            float[] box = moduleRect(id, base[0], base[1]);
            if (mx >= box[0] - 2 && mx <= box[0] + box[2] + 2 && my >= box[1] - 2 && my <= box[1] + box[3] + 2) {
                return id;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (int i = 0; i < toolbarItems.size(); i++) {
            int[] r = toolbarRects.get(i);
            if (mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3]) {
                UiFrame.playClick();
                toolbarItems.get(i).action().run();
                return true;
            }
        }
        HudModuleId hit = findModuleAt(mouseX, mouseY);
        if (hit != null) {
            selected = hit;
            dragging = hit;
            int[] base = RiggingHudOverlay.previewBaseSize(hit, font);
            float[] box = moduleRect(hit, base[0], base[1]);
            dragGrabX = (float) mouseX - box[0];
            dragGrabY = (float) mouseY - box[1];
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && dragging != null) {
            int[] base = RiggingHudOverlay.previewBaseSize(dragging, font);
            Draft d = drafts.get(dragging);
            float scale = RiggingHudOverlay.effectiveScale(d.scale);
            float sw = base[0] * scale;
            float sh = base[1] * scale;
            int rawX = Math.round((float) mouseX - dragGrabX);
            int rawY = Math.round((float) mouseY - dragGrabY);
            activeGuideX = -1;
            activeGuideY = -1;
            if (snapToGrid) {
                int centerTopLeftX = Math.round((width - sw) * 0.5F);
                int rightTopLeftX = Math.round(width - sw - EDGE_SNAP_MARGIN);
                if (Math.abs(rawX - centerTopLeftX) <= SNAP_THRESHOLD) {
                    rawX = centerTopLeftX;
                    activeGuideX = width / 2;
                } else if (Math.abs(rawX - EDGE_SNAP_MARGIN) <= SNAP_THRESHOLD) {
                    rawX = EDGE_SNAP_MARGIN;
                } else if (Math.abs(rawX - rightTopLeftX) <= SNAP_THRESHOLD) {
                    rawX = rightTopLeftX;
                } else {
                    rawX = Math.round(rawX / (float) GRID_STEP) * GRID_STEP;
                }
                int centerTopLeftY = Math.round((height - sh) * 0.5F);
                int bottomTopLeftY = Math.round(height - sh - EDGE_SNAP_MARGIN);
                if (Math.abs(rawY - centerTopLeftY) <= SNAP_THRESHOLD) {
                    rawY = centerTopLeftY;
                    activeGuideY = height / 2;
                } else if (Math.abs(rawY - EDGE_SNAP_MARGIN) <= SNAP_THRESHOLD) {
                    rawY = EDGE_SNAP_MARGIN;
                } else if (Math.abs(rawY - bottomTopLeftY) <= SNAP_THRESHOLD) {
                    rawY = bottomTopLeftY;
                } else {
                    rawY = Math.round(rawY / (float) GRID_STEP) * GRID_STEP;
                }
            }
            applyTopLeft(d, rawX, rawY, sw, sh, true);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && dragging != null) {
            dragging = null;
            activeGuideX = -1;
            activeGuideY = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (Math.abs(scrollY) > 1.0E-4) {
            HudModuleId target = findModuleAt(mouseX, mouseY);
            if (target == null) target = selected;
            selected = target;
            Draft d = drafts.get(target);
            d.scale = roundScale(d.scale + Math.signum(scrollY) * SCALE_STEP);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int step = hasShiftDown() ? 8 : 1;
        int dx = keyCode == GLFW.GLFW_KEY_LEFT ? -step : (keyCode == GLFW.GLFW_KEY_RIGHT ? step : 0);
        int dy = keyCode == GLFW.GLFW_KEY_UP ? -step : (keyCode == GLFW.GLFW_KEY_DOWN ? step : 0);
        if (dx != 0 || dy != 0) {
            int[] base = RiggingHudOverlay.previewBaseSize(selected, font);
            float[] box = moduleRect(selected, base[0], base[1]);
            applyTopLeft(drafts.get(selected), Math.round(box[0]) + dx, Math.round(box[1]) + dy, box[2], box[3], false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyTopLeft(Draft d, int topLeftX, int topLeftY, float sw, float sh, boolean reanchor) {
        int maxX = Math.max(HudAnchor.VIEWPORT_MARGIN, Math.round(width - sw) - HudAnchor.VIEWPORT_MARGIN);
        int maxY = Math.max(HudAnchor.VIEWPORT_MARGIN, Math.round(height - sh) - HudAnchor.VIEWPORT_MARGIN);
        int cx = Math.clamp(topLeftX, HudAnchor.VIEWPORT_MARGIN, maxX);
        int cy = Math.clamp(topLeftY, HudAnchor.VIEWPORT_MARGIN, maxY);
        if (reanchor) {
            d.anchor = HudAnchor.nearestForCenter(cx + sw * 0.5F, cy + sh * 0.5F, width, height);
        }
        d.offsetX = d.anchor.offsetXFromTopLeft(cx, width, sw);
        d.offsetY = d.anchor.offsetYFromTopLeft(cy, height, sh);
    }

    private static double roundScale(double raw) {
        double clamped = Mth.clamp(raw, HudModuleId.MIN_SCALE, HudModuleId.MAX_SCALE);
        return Math.round(clamped * 20.0D) / 20.0D;
    }

    private static final class ConfigHubScreen extends Screen {
        private static final int WIN_W = 224;
        private static final int WIN_H = 122;
        private final ModContainer container;
        private final Screen parent;
        private final UiFrame ui = new UiFrame().withClickSound();

        private ConfigHubScreen(ModContainer container, Screen parent) {
            super(Component.translatable("piranport.configuration.title"));
            this.container = container;
            this.parent = parent;
        }

        @Override
        public void onClose() {
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (minecraft != null && minecraft.level == null) {
                g.fillGradient(0, 0, width, height, 0xFF142438, 0xFF0A1420);
            } else {
                renderTransparentBackground(g);
            }
            int x = (width - WIN_W) / 2;
            int y = (height - WIN_H) / 2;
            NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
            NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, title);
            ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
            ui.button(x + 18, y + 32, WIN_W - 36, 20,
                    Component.translatable("gui.piranport.config_hub.mod_settings"), true, false,
                    () -> {
                        if (minecraft != null) {
                            minecraft.setScreen(new ConfigurationScreen(container, this));
                        }
                    });
            ui.button(x + 18, y + 58, WIN_W - 36, 20,
                    Component.translatable("gui.piranport.config_hub.hud_layout"), true, true,
                    () -> {
                        if (minecraft != null) {
                            minecraft.setScreen(new HudLayoutConfigScreen(this));
                        }
                    });
            ui.button(x + 62, y + 88, WIN_W - 124, 18,
                    Component.translatable("gui.back"), true, false, this::onClose);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (ui.click(mouseX, mouseY, button)) {
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }
    }
}
