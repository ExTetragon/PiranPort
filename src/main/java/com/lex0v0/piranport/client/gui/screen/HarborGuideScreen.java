package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.gui.guide.GuideBlockRenderer;
import com.lex0v0.piranport.client.gui.guide.GuideContent;
import com.lex0v0.piranport.client.gui.guide.GuideData;
import com.lex0v0.piranport.client.gui.guide.GuideNavigation;
import com.lex0v0.piranport.client.gui.hud.HudLayoutConfigScreen;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.menu.RiggingMenu;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.guide.GuideLocation;
import com.lex0v0.piranport.mixin.client.ClientAdvancementsAccessor;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 一次阅读一个节，目录和正文分别滚动。窗口坐标不修改 Screen 的真实尺寸。
public final class HarborGuideScreen extends Screen {
    private static final int TERM_W = 456, TERM_H = 268;
    private static final int LEFT_W = 160, RIGHT_W = 278, PANE_H = 238;
    private static final int BODY_W = 258, BODY_H = 178, NAV_H = 195;
    private static final NavalWindowStyle STYLE = NavalWindowStyle.HARBOR_NAVY;
    private static volatile @Nullable Predicate<ItemStack> jeiRecipeLookup;
    private static GuideLocation lastRead;
    private static long session;

    private final long openedIn = session;
    private final UiFrame ui = new UiFrame().withClickSound();
    private final GuideNavigation nav;
    private final Scroll directory = new Scroll(NAV_H);
    private final Scroll body = new Scroll(BODY_H);
    private final EnumMap<GuideChapterId, Progress> progress = new EnumMap<>(GuideChapterId.class);
    private @Nullable HudLayoutConfigScreen editor;
    private @Nullable Integer menuFuel;
    private EditBox searchBox;
    private GuideData data;
    private GuideContent content;
    private @Nullable GuideBlockRenderer layout;
    private GuideLocation rendered;
    private long dataRevision, resourceRevision;
    private Language language;
    private Predicate<ItemStack> lookup;
    private boolean suppressSearch, hitsValid;
    private float scale;
    private int left, top;

    public HarborGuideScreen(@Nullable GuideChapterId chapter) {
        this(chapter, null);
    }

    private HarborGuideScreen(@Nullable GuideChapterId chapter, @Nullable String sectionId) {
        super(Component.translatable("gui.piranport.guide.title"));
        GuideLocation initial;
        if (chapter == null) {
            initial = lastRead != null && GuideCatalog.section(lastRead) != null ? lastRead : GuideCatalog.order().getFirst();
        } else {
            var requested = GuideCatalog.find(chapter, sectionId);
            initial = requested == null ? GuideCatalog.first(chapter) : requested;
        }
        nav = new GuideNavigation(initial);
    }

    public static void registerJeiRecipeLookup(@Nullable Predicate<ItemStack> lookup) {
        jeiRecipeLookup = lookup;
    }

    public static boolean isJeiAvailable() { return jeiRecipeLookup != null; }

    public static void endSession() {
        lastRead = null;
        session++;
    }

    public static void openManual(@Nullable GuideChapterId preset) {
        open(preset, preset == GuideChapterId.OCEAN_EXPLORATION ? "abyssal_portal" : null);
    }

    public static void open(@Nullable GuideChapterId chapter) {
        open(chapter, null);
    }

    public static void open(@Nullable GuideChapterId chapter, @Nullable String sectionId) {
        Minecraft mc = Minecraft.getInstance();
        var screen = new HarborGuideScreen(chapter, sectionId);
        if (mc.screen instanceof HudLayoutConfigScreen editor) {
            screen.editor = editor;
        } else if (mc.screen instanceof AbstractContainerScreen<?> source && mc.player != null
                && source.getMenu() == mc.player.containerMenu) {
            if (source.getMenu() instanceof RiggingMenu menu && menu.receivedServerState()) {
                screen.menuFuel = menu.minTransformFuelMb();
            }
            mc.player.closeContainer();
        }
        mc.setScreen(screen);
    }

    public static void appendKeyHint(List<Component> tooltip) {
        if (!ModClientEvents.OPEN_GUIDE_KEY.isUnbound()) {
            tooltip.add(Component.translatable("tooltip.piranport.harbor_manual.hotkey",
                    ModClientEvents.OPEN_GUIDE_KEY.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return editor != null && openedIn == session && editor.isPauseScreen();
    }

    @Override
    public void onClose() {
        if (editor != null && openedIn == session) minecraft.setScreen(editor);
        else super.onClose();
    }

    @Override
    public void removed() {
        directory.rail.cancel();
        body.rail.cancel();
        hitsValid = false;
        super.removed();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void init() {
        scale = Math.max(0.25F, Math.min(1.0F, Math.min((width - 12f) / TERM_W, (height - 12f) / TERM_H)));
        left = ((int) (width / scale) - TERM_W) / 2;
        top = ((int) (height / scale) - TERM_H) / 2;
        boolean first = searchBox == null;
        String input = first ? "" : searchBox.getValue();
        searchBox = new EditBox(font, left + 9, top + 29, LEFT_W - 24, 15,
                Component.translatable("gui.piranport.guide.search_hint"));
        searchBox.setMaxLength(80);
        searchBox.setTextColor(NavalGuiTheme.TEXT_MAIN);
        searchBox.setValue(input);
        searchBox.setResponder(this::search);
        addRenderableWidget(searchBox);
        if (first || changed() || content.bindingsChanged()) refresh(first);
        else {
            updateHint();
            update(false, true);
        }
    }

    private void updateHint() {
        String hint = Component.translatable("gui.piranport.guide.search_hint").getString();
        searchBox.setHint(Component.literal(NavalGuiTheme.shorten(font, hint, searchBox.getInnerWidth()))
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    private boolean changed() {
        return dataRevision != GuideData.revision() || resourceRevision != GuideData.resourceRevision()
                || language != Language.getInstance() || lookup != jeiRecipeLookup;
    }

    private void refresh(boolean first) {
        if (openedIn != session) {
            editor = null;
            menuFuel = null;
        }
        if (data == null || dataRevision != GuideData.revision()) {
            data = new GuideData(menuFuel);
            dataRevision = GuideData.revision();
        }
        resourceRevision = GuideData.resourceRevision();
        language = Language.getInstance();
        lookup = jeiRecipeLookup;
        content = new GuideContent(data, lookup != null);
        updateHint();
        nav.filter(content, searchBox.getValue(), true);
        update(first || !Objects.equals(rendered, nav.current()), true);
    }

    @Override
    public void tick() {
        if (changed() || content.bindingsChanged()) refresh(false);
    }

    private void search(String input) {
        if (suppressSearch) return;
        nav.filter(content, input, false);
        update(true, false);
    }

    private void jump(GuideLocation target) {
        suppressSearch = true;
        try {
            searchBox.setValue("");
        } finally {
            suppressSearch = false;
        }
        nav.jump(target);
        body.offset = 0;
        update(true, false);
    }

    private void update(boolean reveal, boolean reflow) {
        hitsValid = false;
        if (openedIn == session) lastRead = nav.last();
        directory.rail.cancel();
        body.rail.cancel();
        directory.resize(nav.height());
        if (reveal) directory.move(nav.reveal(directory.offset, NAV_H));
        if (!Objects.equals(rendered, nav.current())) {
            body.offset = 0;
            reflow = true;
        }
        if (reflow) {
            rendered = nav.current();
            layout = rendered == null ? null : new GuideBlockRenderer(font, BODY_W, content, content.page(rendered));
        }
        body.resize(layout == null ? 0 : layout.height());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (changed()) refresh(false);
        int mx = Mth.floor(mouseX / scale), my = Mth.floor(mouseY / scale);
        renderTransparentBackground(g);
        readProgress();
        g.pose().pushPose();
        try {
            g.pose().scale(scale, scale, 1);
            ui.begin(g, font, STYLE, mx, my);
            NavalGuiTheme.drawWindow(g, STYLE, left, top, TERM_W, TERM_H);
            int titleEnd = NavalGuiTheme.drawTitleBand(g, font, STYLE, left, top, TERM_W, title);
            label(g, Component.translatable("gui.piranport.guide.subtitle").getString(),
                    left + titleEnd + 8, top + 6, TERM_W - titleEnd - 16, NavalGuiTheme.TEXT_MUTED);
            g.fill(left + 169, top + 25, left + 170, top + 261, NavalGuiTheme.DIVIDER);
            drawDirectory(g, left + 6, top + 24, mx, my);
            drawPage(g, left + 172, top + 24, mx, my);
            super.render(g, mx, my, partialTick);
            hitsValid = true;
        } finally {
            g.pose().popPose();
        }
        ui.renderTooltips(g, font, mx, my, mouseX, mouseY);
    }

    private void clip(GuiGraphics g, int x, int y, int w, int h) {
        g.enableScissor(Mth.floor(x * scale), Mth.floor(y * scale),
                Mth.ceil((x + w) * scale), Mth.ceil((y + h) * scale));
    }

    private void label(GuiGraphics g, String full, int x, int y, int w, int color) {
        String shortText = NavalGuiTheme.shorten(font, full, w);
        g.drawString(font, shortText, x, y, color, false);
        if (!shortText.equals(full)) ui.tooltip(x, y - 1, w, 11, () -> List.of(Component.literal(full)));
    }

    private void drawDirectory(GuiGraphics g, int x, int y, int mx, int my) {
        ui.button(x + LEFT_W - 17, y + 5, 14, 15, Component.literal("×"),
                !searchBox.getValue().isEmpty(), false, () -> searchBox.setValue(""));
        if (searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
            ui.tooltip(x + 3, y + 5, searchBox.getWidth(), 15,
                    () -> List.of(Component.translatable("gui.piranport.guide.search_hint")));
        }
        int start = y + 25, w = LEFT_W - 9;
        clip(g, x, start, w, NAV_H);
        try {
            for (var row : nav.rows()) {
                int ry = start + row.y() - directory.offset;
                int visibleY = Math.max(start, ry);
                int h = Math.min(start + NAV_H, ry + row.height()) - visibleY;
                if (h <= 0) continue;
                boolean active = nav.selected(row);
                boolean hover = ui.hovered(x, visibleY, w, h);
                ui.onClick(x, visibleY, w, h, nav.canSelect(row), true, () -> {
                    nav.choose(row);
                    update(true, false);
                });
                if (row.section() == null) {
                    drawChapter(g, row, x, ry, w, active, hover, visibleY, h);
                } else {
                    var page = content.page(row.section());
                    if (active || hover) {
                        g.fill(x + 12, ry, x + w, ry + row.height(), active ? 0x9C165077 : 0x561C5377);
                    }
                    if (active) g.fill(x + 12, ry, x + 14, ry + row.height(), NavalGuiTheme.ACCENT_CYAN);
                    g.drawString(font, NavalGuiTheme.shorten(font, page.nav(), w - 22), x + 18, ry + 4,
                            active || hover ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
                    ui.tooltip(x, visibleY, w, h, () -> List.of(Component.literal(page.title())));
                }
            }
        } finally {
            g.disableScissor();
        }
        directory.draw(g, x + LEFT_W - 6, start, mx, my);
        int foot = start + NAV_H;
        g.fill(x + 3, foot, x + LEFT_W - 3, foot + 1, NavalGuiTheme.DIVIDER);
        var key = ModClientEvents.OPEN_GUIDE_KEY;
        var hotkey = key.isUnbound() ? Component.translatable("gui.piranport.guide.footer.key_unbound")
                : Component.translatable("gui.piranport.guide.footer.key_bound", key.getTranslatedKeyMessage());
        label(g, hotkey.getString(), x + 4, foot + 5, LEFT_W - 8, NavalGuiTheme.TEXT_MUTED);
    }

    private void drawChapter(GuiGraphics g, GuideNavigation.Row row, int x, int y, int w,
                             boolean selected, boolean hover, int visibleY, int h) {
        var id = row.chapter();
        var chapter = content.chapter(id);
        Progress adv = progress.get(id);
        int count = nav.count(id);
        boolean muted = nav.searching() && count == 0;
        boolean expanded = nav.searching() ? count > 0 : selected;
        if (hover || selected) g.fill(x, y, x + w, y + 22, hover ? 0x85205170 : NavalGuiTheme.BAND_TINT);
        int color = muted ? NavalGuiTheme.TEXT_DISABLED : selected || hover ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED;
        for (int i = 0; i < 3; i++) {
            if (expanded) g.fill(x + 2 + i, y + 10 + i, x + 7 - i, y + 11 + i, color);
            else g.fill(x + 3 + i, y + 9 + i, x + 4 + i, y + 14 - i, color);
        }
        if (!chapter.icon().isEmpty()) g.renderItem(chapter.icon(), x + 10, y + 3);
        String badge = nav.searching() ? "(" + count + ")" : adv.badge();
        int badgeX = x + w - font.width(badge) - 2;
        int badgeColor = muted ? color : nav.searching() || adv.complete() ? NavalGuiTheme.GOLD : NavalGuiTheme.ACCENT_CYAN;
        g.drawString(font, badge, badgeX, y + 7, badgeColor, false);
        g.drawString(font, NavalGuiTheme.shorten(font, chapter.nav(), badgeX - x - 32), x + 29, y + 7, color, false);
        ui.tooltip(x, visibleY, w, h, () -> {
            Component name = Component.literal(chapter.title()).withStyle(ChatFormatting.AQUA);
            return adv.total == 0 ? List.of(name) : List.of(name, adv.label());
        });
    }

    private void drawPage(GuiGraphics g, int x, int y, int mx, int my) {
        NavalGuiTheme.drawPanel(g, STYLE, x, y, RIGHT_W, PANE_H);
        int vx = x + 6, vy = y + 34;
        drawHeader(g, vx, y + 6);
        clip(g, vx, vy, BODY_W, BODY_H);
        try {
            if (layout == null) {
                Component message = Component.translatable(nav.empty() ? "gui.piranport.guide.search_empty_all"
                        : "gui.piranport.guide.search_empty");
                int lineY = vy + 12;
                for (var line : font.split(message, BODY_W - 12)) {
                    g.drawString(font, line, vx + 6, lineY, NavalGuiTheme.TEXT_MUTED, false);
                    lineY += font.lineHeight + 1;
                }
            } else {
                layout.render(g, ui, vx, vy, BODY_H, body.offset, mx, my, this::jump, lookup);
            }
        } finally {
            g.disableScissor();
        }
        body.draw(g, vx + BODY_W + 4, vy, mx, my);
        int foot = vy + BODY_H + 5;
        g.fill(vx, foot - 3, x + RIGHT_W - 6, foot - 2, NavalGuiTheme.DIVIDER);
        GuideLocation prev = nav.neighbor(-1), next = nav.neighbor(1);
        footerButton(vx, foot, 64, "gui.piranport.guide.prev_section", prev != null, () -> turn(prev));
        footerButton(vx + 68, foot, 56, "gui.piranport.guide.scroll_top", body.offset > 0, () -> body.move(0));
        NavalGuiTheme.drawCentered(g, font, nav.position(), vx + 163, foot + 4, NavalGuiTheme.TEXT_MUTED);
        footerButton(x + RIGHT_W - 70, foot, 64, "gui.piranport.guide.next_section", next != null, () -> turn(next));
    }

    private void footerButton(int x, int y, int w, String key, boolean enabled, Runnable action) {
        var label = Component.translatable(key);
        ui.button(x, y, w, 16, label, enabled, false, action);
        if (font.width(label) > w - 4) ui.tooltip(x, y, w, 16, () -> List.of(label));
    }

    private void turn(GuideLocation target) {
        nav.select(target);
        update(true, false);
    }

    private void drawHeader(GuiGraphics g, int x, int y) {
        var id = nav.chapter();
        var adv = progress.get(id);
        int w = RIGHT_W - 12;
        g.fill(x, y, x + w, y + 24, NavalGuiTheme.BAND_TINT);
        g.fill(x, y, x + 2, y + 21, NavalGuiTheme.ACCENT_CYAN);
        String stat = nav.searching() ? Component.translatable("gui.piranport.guide.search_hits", nav.count(id)).getString()
                : adv.total == 0 ? "" : adv.label().getString();
        float small = NavalGuiTheme.FONT_SMALL;
        int available = (int) ((w - 16) / small) - font.width(stat);
        String name = content.chapter(id).title();
        String shown = NavalGuiTheme.shorten(font, name, Math.max(0, available));
        NavalGuiTheme.drawScaledString(g, font, shown, x + 6, y + 1, small, NavalGuiTheme.TEXT_MUTED, false);
        if (!shown.equals(name)) ui.tooltip(x, y, w, 9, () -> List.of(Component.literal(name)));
        NavalGuiTheme.drawScaledRight(g, font, stat, x + w - 5, y + 1, small,
                nav.searching() || adv.complete() ? NavalGuiTheme.GOLD : NavalGuiTheme.ACCENT_CYAN);
        if (rendered != null) label(g, content.page(rendered).title(), x + 6, y + 11, w - 10, NavalGuiTheme.TEXT_MAIN);
        if (adv.total > 0) {
            if (adv.complete()) UiFrame.drawProgressBar(g, x, y + 21, w, 3, 1, 0xFF0A1D2D, NavalGuiTheme.GOLD);
            else ManufacturingGuiStyle.drawGradientProgressBar(g, x, y + 21, w, 3, (float) adv.done / adv.total);
        }
    }

    private record Progress(int done, int total) {
        boolean complete() { return total > 0 && done == total; }
        String badge() { return total == 0 ? "" : complete() ? "★" : done + "/" + total; }
        Component label() {
            return Component.translatable("gui.piranport.guide.chapter_progress", done, total)
                    .withStyle(complete() ? ChatFormatting.GOLD : ChatFormatting.GRAY);
        }
    }

    private void readProgress() {
        var listener = minecraft.getConnection();
        var adv = listener == null ? null : listener.getAdvancements();
        var map = adv == null ? null : ((ClientAdvancementsAccessor) adv).piranport$progress();
        for (var chapter : GuideCatalog.all()) {
            int done = 0;
            boolean ready = false;
            if (map != null) {
                for (var id : chapter.advancementIds()) {
                    var holder = adv.get(id);
                    if (holder == null) continue;
                    ready = true;
                    var status = map.get(holder);
                    if (status != null && status.isDone()) done++;
                }
            }
            progress.put(chapter.id(), new Progress(done, ready ? chapter.advancementIds().size() : 0));
        }
    }

    private final class Scroll {
        private final UiFrame.ThinScrollbarDrag rail = new UiFrame.ThinScrollbarDrag();
        private final int viewport;
        private int offset, max;

        Scroll(int viewport) { this.viewport = viewport; }

        void resize(int height) {
            max = Math.max(0, height - viewport);
            move(offset);
        }

        void move(int next) {
            int clamped = Mth.clamp(next, 0, max);
            if (offset != clamped) hitsValid = false;
            offset = clamped;
        }

        void draw(GuiGraphics g, int x, int y, int mx, int my) {
            rail.sync(x, y, viewport, viewport, viewport + max);
            rail.render(g, mx, my, offset);
        }

        boolean click(double x, double y, int button) {
            int next = rail.mouseClicked(x, y, button, offset);
            if (next < 0) return false;
            move(next);
            return true;
        }

        boolean drag(double y, int button) {
            int next = rail.mouseDragged(y, button);
            if (next < 0) return false;
            move(next);
            return true;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = mouseX / scale, y = mouseY / scale;
        if (searchBox.isMouseOver(x, y)) return super.mouseClicked(x, y, button);
        setFocused(null);
        if (changed() || !hitsValid) return false;
        return directory.click(x, y, button) || body.click(x, y, button) || ui.click(x, y, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        double y = mouseY / scale;
        return directory.drag(y, button) || body.drag(y, button)
                || super.mouseDragged(mouseX / scale, y, button, dx / scale, dy / scale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return directory.rail.mouseReleased(button) || body.rail.mouseReleased(button)
                || super.mouseReleased(mouseX / scale, mouseY / scale, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        double x = mouseX / scale, y = mouseY / scale;
        if (UiHitRecorder.contains(x, y, left + 6, top + 49, LEFT_W, NAV_H)) {
            directory.move(directory.offset - (int) Math.signum(dy) * 16);
            return true;
        }
        if (UiHitRecorder.contains(x, y, left + 178, top + 58, BODY_W + 9, BODY_H)) {
            body.move(body.offset - (int) Math.signum(dy) * 18);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (searchBox.isFocused()) return searchBox.keyPressed(keyCode, scanCode, modifiers);
        var key = ModClientEvents.OPEN_GUIDE_KEY;
        if (!key.isUnbound() && key.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
