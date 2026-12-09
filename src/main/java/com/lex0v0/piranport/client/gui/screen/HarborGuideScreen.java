package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.client.event.ModClientEvents;
import com.lex0v0.piranport.client.gui.guide.GuideBlockRenderer;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.domain.guide.GuideBlock;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.domain.guide.GuideChapterSpecs;
import com.lex0v0.piranport.mixin.client.ClientAdvancementsAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

// 《港区指南》客户端纯海军终端界面：420×252 自适应双栏终端，无额外 PNG 底图、全章节无锁、实时进度与 JEI 直达。
public final class HarborGuideScreen extends Screen {
    private static final int TERM_W = 420;
    private static final int TERM_H = 252;
    private static final int LEFT_W = 138;
    private static final int RIGHT_W = 264;
    private static final int PANE_H = 222;
    private static final int NAV_ROW_H = 24;
    private static final int NAV_ROW_GAP = 2;

    private static volatile @Nullable Predicate<ItemStack> jeiRecipeLookup;
    private static GuideChapterId lastOpenedChapter = GuideChapterId.GETTING_STARTED;

    private final UiFrame ui = new UiFrame().withClickSound();
    private final GuideBlockRenderer blockRenderer = new GuideBlockRenderer();
    private final GuideBlockRenderer.RenderState contentHits = new GuideBlockRenderer.RenderState();

    private GuideChapterId currentChapter;
    private EditBox searchBox;
    private String searchQuery = "";
    private int scrollOffset;
    private int maxScroll;
    private boolean draggingScrollbar;

    private float screenScale = 1.0F;
    private int scaledWidth;
    private int scaledHeight;
    private int leftPos;
    private int topPos;

    public HarborGuideScreen(@Nullable GuideChapterId initialChapter) {
        super(Component.translatable("gui.piranport.guide.title"));
        this.currentChapter = initialChapter != null ? initialChapter : lastOpenedChapter;
        lastOpenedChapter = this.currentChapter;
    }

    public static void registerJeiRecipeLookup(@Nullable Predicate<ItemStack> lookup) {
        jeiRecipeLookup = lookup;
    }

    public static boolean isJeiAvailable() {
        return jeiRecipeLookup != null;
    }

    public static void open(@Nullable GuideChapterId initialChapter) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreen(new HarborGuideScreen(initialChapter));
        }
    }

    public static void appendKeyHint(List<Component> tooltip) {
        if (!ModClientEvents.OPEN_GUIDE_KEY.isUnbound()) {
            tooltip.add(Component.translatable("tooltip.piranport.harbor_manual.hotkey",
                            ModClientEvents.OPEN_GUIDE_KEY.getTranslatedKeyMessage().copy()
                                    .withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 使用自定义半透明深海暗幕，避免 Vanilla blur 在 scissor 与缩放下冲突。
    }

    @Override
    protected void init() {
        screenScale = Math.max(0.25F, Math.min(1.0F,
                Math.min((width - 12) / (float) TERM_W, (height - 12) / (float) TERM_H)));
        scaledWidth = (int) (width / screenScale);
        scaledHeight = (int) (height / screenScale);
        this.width = scaledWidth;
        this.height = scaledHeight;
        leftPos = (scaledWidth - TERM_W) / 2;
        topPos = (scaledHeight - TERM_H) / 2;

        int paneY = topPos + 24;
        int leftX = leftPos + 6;
        int boxW = LEFT_W - 12;
        String previousText = searchBox != null ? searchBox.getValue() : searchQuery;
        searchBox = new EditBox(font, leftX + 6, paneY + 6, boxW - 14, 14,
                Component.translatable("gui.piranport.guide.search_hint"));
        searchBox.setMaxLength(40);
        searchBox.setBordered(true);
        searchBox.setTextColor(NavalGuiTheme.TEXT_MAIN);
        searchBox.setHint(Component.translatable("gui.piranport.guide.search_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(previousText);
        searchBox.setResponder(this::onSearchChanged);
        addRenderableWidget(searchBox);
    }

    private void onSearchChanged(String raw) {
        searchQuery = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        scrollOffset = 0;
        if (!searchQuery.isEmpty() && countSectionMatches(GuideCatalog.get(currentChapter), searchQuery) == 0) {
            for (GuideChapterSpecs.Chapter chapter : GuideCatalog.all()) {
                if (countSectionMatches(chapter, searchQuery) > 0) {
                    selectChapter(chapter.id());
                    break;
                }
            }
        }
    }

    private void selectChapter(GuideChapterId id) {
        if (id != null && currentChapter != id) {
            currentChapter = id;
            lastOpenedChapter = id;
            scrollOffset = 0;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int smx = (int) (mouseX / screenScale);
        int smy = (int) (mouseY / screenScale);
        contentHits.clear();

        g.pose().pushPose();
        try {
            if (screenScale < 1.0F) {
                g.pose().scale(screenScale, screenScale, 1.0F);
            }
            g.fillGradient(0, 0, scaledWidth, scaledHeight, 0x90060F1A, 0xAC03080F);

            ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, smx, smy);
            NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, leftPos, topPos, TERM_W, TERM_H);
            int titleEnd = NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY,
                    leftPos, topPos, TERM_W, Component.translatable("gui.piranport.guide.title"));
            g.drawString(font, Component.translatable("gui.piranport.guide.subtitle"),
                    Math.min(leftPos + TERM_W - 120, leftPos + titleEnd + 8), topPos + 6,
                    NavalGuiTheme.TEXT_MUTED, false);

            ui.button(leftPos + TERM_W - 18, topPos + 3, 14, 14, Component.literal("×"),
                    true, false, this::onClose);

            int paneY = topPos + 24;
            int leftX = leftPos + 6;
            int rightX = leftPos + 150;
            renderLeftNav(ui, g, leftX, paneY, smx, smy);
            renderRightContent(ui, g, rightX, paneY, smx, smy);

            super.render(g, smx, smy, partialTick);
            renderDeferredTooltips(ui, g, smx, smy);
        } finally {
            g.pose().popPose();
        }
    }

    private void renderLeftNav(UiFrame ui, GuiGraphics g, int leftX, int paneY, int smx, int smy) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, leftX, paneY, LEFT_W, PANE_H);

        // 搜索框右侧清除按钮
        boolean hasQuery = !searchQuery.isEmpty();
        ui.button(leftX + LEFT_W - 18, paneY + 6, 12, 14, Component.literal("×"),
                hasQuery, false, () -> searchBox.setValue(""));

        List<GuideChapterSpecs.Chapter> chapters = GuideCatalog.all();
        int navStartY = paneY + 25;
        for (int i = 0; i < chapters.size(); i++) {
            GuideChapterSpecs.Chapter chapter = chapters.get(i);
            int ry = navStartY + i * (NAV_ROW_H + NAV_ROW_GAP);
            int rx = leftX + 5;
            int rw = LEFT_W - 10;
            boolean selected = chapter.id() == currentChapter;
            int matches = hasQuery ? countSectionMatches(chapter, searchQuery) : -1;
            boolean available = !hasQuery || matches > 0 || selected;

            ui.row(rx, ry, rw, NAV_ROW_H, available, selected, true, false,
                    () -> selectChapter(chapter.id()));

            ItemStack icon = blockRenderer.resolveItemStack(chapter.iconItemId());
            if (!icon.isEmpty()) {
                g.renderItem(icon, rx + 3, ry + 4);
            }

            AdvancementStats adv = readChapterProgress(chapter);
            String badgeText = hasQuery && matches > 0
                    ? "(" + matches + ")"
                    : adv.total > 0 ? (adv.done >= adv.total ? "★" : adv.done + "/" + adv.total) : "";
            int badgeCol = hasQuery && matches > 0
                    ? 0xFFE6C25A
                    : (adv.total > 0 && adv.done >= adv.total ? 0xFFE6C25A : NavalGuiTheme.ACCENT_CYAN);
            int badgeW = badgeText.isEmpty() ? 0 : font.width(badgeText) + 4;
            int textMaxW = Math.max(24, rw - 26 - badgeW);
            String navLabel = font.plainSubstrByWidth(
                    Component.translatable(chapter.id().navTitleKey()).getString(), textMaxW);
            g.drawString(font, navLabel, rx + 21, ry + 8,
                    available ? (selected ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED) : 0xFF5D7283, false);

            if (!badgeText.isEmpty()) {
                g.drawString(font, badgeText, rx + rw - badgeW, ry + 8, badgeCol, false);
            }

            ui.tooltip(rx, ry, rw, NAV_ROW_H, () -> buildChapterTooltip(chapter, adv));
        }

        // 左栏底部状态条：快捷键绑定 + JEI 联动状态
        int footY = paneY + PANE_H - 27;
        g.fill(leftX + 5, footY - 3, leftX + LEFT_W - 5, footY - 2, NavalGuiTheme.DIVIDER);
        Component keyLine = ModClientEvents.OPEN_GUIDE_KEY.isUnbound()
                ? Component.translatable("gui.piranport.guide.footer.key_unbound")
                : Component.translatable("gui.piranport.guide.footer.key_bound",
                        ModClientEvents.OPEN_GUIDE_KEY.getTranslatedKeyMessage());
        g.drawString(font, font.plainSubstrByWidth(keyLine.getString(), LEFT_W - 12),
                leftX + 6, footY, NavalGuiTheme.TEXT_MUTED, false);

        Component jeiLine = Component.translatable(isJeiAvailable()
                ? "gui.piranport.guide.footer.jei_ready"
                : "gui.piranport.guide.footer.jei_missing");
        g.drawString(font, font.plainSubstrByWidth(jeiLine.getString(), LEFT_W - 12),
                leftX + 6, footY + 11, isJeiAvailable() ? 0xFF4EE896 : 0xFF6B8194, false);
    }

    private void renderRightContent(UiFrame ui, GuiGraphics g, int rightX, int paneY, int smx, int smy) {
        NavalGuiTheme.drawPanel(g, NavalWindowStyle.HARBOR_NAVY, rightX, paneY, RIGHT_W, PANE_H);

        GuideChapterSpecs.Chapter chapter = GuideCatalog.get(currentChapter);
        int vx = rightX + 6;
        int vy = paneY + 6;
        int vw = RIGHT_W - 18;
        int vh = PANE_H - 32;

        List<GuideChapterSpecs.Section> visibleSections = collectVisibleSections(chapter, searchQuery);
        int totalH = measureContentHeight(chapter, visibleSections, vw);
        maxScroll = Math.max(0, totalH - vh);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);

        ui.onScroll(rightX, paneY, RIGHT_W, PANE_H - 22, dy -> {
            if (maxScroll > 0) {
                scrollOffset = Mth.clamp(scrollOffset - (int) Math.signum(dy) * 18, 0, maxScroll);
            }
        });

        boolean mouseInView = smx >= vx && smx < vx + vw && smy >= vy && smy < vy + vh;
        int clipMouseX = mouseInView ? smx : -9999;
        int clipMouseY = mouseInView ? smy : -9999;

        g.enableScissor(vx, vy, vx + vw, vy + vh);
        try {
            int cy = vy - scrollOffset;
            cy += renderChapterHeader(g, chapter, visibleSections.size(), vx, cy, vw);

            if (visibleSections.isEmpty()) {
                String emptyMsg = Component.translatable("gui.piranport.guide.search_empty").getString();
                g.drawString(font, emptyMsg, vx + 4, cy + 8, NavalGuiTheme.TEXT_MUTED, false);
            } else {
                for (GuideChapterSpecs.Section section : visibleSections) {
                    boolean sectionMatched = !searchQuery.isEmpty();
                    for (GuideBlock block : section.blocks()) {
                        int bh = blockRenderer.measureAndRender(g, font, block,
                                vx, cy, vw, clipMouseX, clipMouseY, contentHits, sectionMatched);
                        cy += bh;
                    }
                    cy += 4;
                }
            }
        } finally {
            g.disableScissor();
        }

        // 右侧垂直滚动条
        int sbX = vx + vw + 4;
        g.fill(sbX, vy, sbX + 5, vy + vh, 0xFF0B1826);
        NavalGuiTheme.drawOutline(g, sbX, vy, 5, vh, 0xFF234863);
        if (maxScroll > 0) {
            int thumbH = Math.max(18, Math.round(vh * (vh / (float) totalH)));
            int track = Math.max(1, vh - thumbH);
            int thumbY = vy + Math.round((scrollOffset / (float) maxScroll) * track);
            g.fill(sbX + 1, thumbY, sbX + 4, thumbY + thumbH, NavalGuiTheme.ACCENT_CYAN);
        }

        // 底部导航条
        int footY = vy + vh + 4;
        g.fill(rightX + 5, footY - 3, rightX + RIGHT_W - 5, footY - 2, NavalGuiTheme.DIVIDER);
        GuideChapterId prev = currentChapter.previous();
        GuideChapterId next = currentChapter.next();
        ui.button(rightX + 6, footY, 64, 16, Component.translatable("gui.piranport.guide.prev_chapter"),
                prev != null, false, () -> selectChapter(prev));
        ui.button(rightX + 74, footY, 58, 16, Component.translatable("gui.piranport.guide.scroll_top"),
                scrollOffset > 0, false, () -> scrollOffset = 0);

        String pageIndicator = (currentChapter.ordinal() + 1) + " / " + GuideChapterId.values().length;
        g.drawString(font, pageIndicator,
                rightX + 134 + (58 - font.width(pageIndicator)) / 2, footY + 4, NavalGuiTheme.TEXT_MUTED, false);

        ui.button(rightX + RIGHT_W - 70, footY, 64, 16, Component.translatable("gui.piranport.guide.next_chapter"),
                next != null, false, () -> selectChapter(next));
    }

    private int measureContentHeight(GuideChapterSpecs.Chapter chapter,
                                     List<GuideChapterSpecs.Section> visibleSections, int vw) {
        int h = renderChapterHeader(null, chapter, visibleSections.size(), 0, 0, vw);
        if (visibleSections.isEmpty()) {
            return h + 24;
        }
        for (GuideChapterSpecs.Section section : visibleSections) {
            for (GuideBlock block : section.blocks()) {
                h += blockRenderer.measureAndRender(null, font, block, 0, 0, vw, -9999, -9999, null, false);
            }
            h += 4;
        }
        return h;
    }

    private int renderChapterHeader(@Nullable GuiGraphics g, GuideChapterSpecs.Chapter chapter,
                                    int matchedSectionCount, int x, int y, int width) {
        AdvancementStats adv = readChapterProgress(chapter);
        int headerH = 24;
        if (g != null) {
            g.fill(x, y, x + width, y + headerH, 0xAA0E2538);
            NavalGuiTheme.drawOutline(g, x, y, width, headerH, 0xFF285B80);
            String title = Component.translatable(chapter.id().titleKey()).getString();
            g.drawString(font, font.plainSubstrByWidth(title, width - 90), x + 6, y + 4, NavalGuiTheme.TEXT_MAIN, false);

            String rightStat = !searchQuery.isEmpty()
                    ? Component.translatable("gui.piranport.guide.search_hits", matchedSectionCount).getString()
                    : Component.translatable("gui.piranport.guide.chapter_progress", adv.done, adv.total).getString();
            g.drawString(font, rightStat, x + width - font.width(rightStat) - 6, y + 4,
                    !searchQuery.isEmpty() ? 0xFFE6C25A : NavalGuiTheme.ACCENT_CYAN, false);

            float ratio = adv.total > 0 ? adv.done / (float) adv.total : 1.0F;
            UiFrame.drawProgressBar(g, x + 6, y + 16, width - 12, 3, ratio, 0xFF102436,
                    adv.done >= adv.total ? 0xFFE6C25A : NavalGuiTheme.ACCENT_CYAN);
        }
        return headerH + 6;
    }

    private void renderDeferredTooltips(UiFrame ui, GuiGraphics g, int smx, int smy) {
        for (GuideBlockRenderer.ItemHit hit : contentHits.itemHits) {
            if (smx >= hit.x() && smx < hit.x() + hit.w() && smy >= hit.y() && smy < hit.y() + hit.h()) {
                GuideBlockRenderer.renderItemHoverTooltip(g, font, hit.stack(), smx, smy, isJeiAvailable());
                return;
            }
        }
        ui.renderTooltips(g, font, smx, smy, smx, smy);
    }

    private List<GuideChapterSpecs.Section> collectVisibleSections(GuideChapterSpecs.Chapter chapter, String query) {
        if (query.isEmpty()) {
            return chapter.sections();
        }
        List<GuideChapterSpecs.Section> out = new ArrayList<>();
        for (GuideChapterSpecs.Section section : chapter.sections()) {
            if (sectionMatches(section, query)) {
                out.add(section);
            }
        }
        return out;
    }

    private int countSectionMatches(GuideChapterSpecs.Chapter chapter, String query) {
        int count = 0;
        for (GuideChapterSpecs.Section section : chapter.sections()) {
            if (sectionMatches(section, query)) {
                count++;
            }
        }
        return count;
    }

    private boolean sectionMatches(GuideChapterSpecs.Section section, String query) {
        String title = Component.translatable(section.titleKey()).getString().toLowerCase(Locale.ROOT);
        if (title.contains(query)) {
            return true;
        }
        for (GuideBlock block : section.blocks()) {
            if (blockRenderer.matchesBlock(block, query)) {
                return true;
            }
        }
        return false;
    }

    private List<Component> buildChapterTooltip(GuideChapterSpecs.Chapter chapter, AdvancementStats adv) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(chapter.id().titleKey()).withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("gui.piranport.guide.chapter_progress", adv.done, adv.total)
                .withStyle(adv.done >= adv.total ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        return lines;
    }

    private AdvancementStats readChapterProgress(GuideChapterSpecs.Chapter chapter) {
        List<ResourceLocation> ids = chapter.advancementIds();
        if (ids.isEmpty()) {
            return new AdvancementStats(0, 0);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getConnection() == null) {
            return new AdvancementStats(0, ids.size());
        }
        ClientAdvancements advs = mc.getConnection().getAdvancements();
        var progressMap = ((ClientAdvancementsAccessor) advs).piranport$progress();
        int done = 0;
        for (ResourceLocation id : ids) {
            AdvancementHolder holder = advs.get(id);
            if (holder != null) {
                AdvancementProgress prog = progressMap.get(holder);
                if (prog != null && prog.isDone()) {
                    done++;
                }
            }
        }
        return new AdvancementStats(done, ids.size());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;

        int rightX = leftPos + 150;
        int paneY = topPos + 24;
        int vx = rightX + 6;
        int vy = paneY + 6;
        int vw = RIGHT_W - 18;
        int vh = PANE_H - 32;
        int sbX = vx + vw + 4;
        if (button == 0 && maxScroll > 0 && smx >= sbX - 1 && smx <= sbX + 6 && smy >= vy && smy <= vy + vh) {
            draggingScrollbar = true;
            updateScrollFromScrollbar(smy, vy, vh);
            return true;
        }

        if (ui.click(smx, smy, button)) {
            return true;
        }
        if (GuideBlockRenderer.dispatchClick(contentHits, smx, smy, button, this::selectChapter, jeiRecipeLookup)) {
            return true;
        }
        return super.mouseClicked(smx, smy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double smy = mouseY / screenScale;
        if (draggingScrollbar && maxScroll > 0) {
            int vy = topPos + 30;
            int vh = PANE_H - 32;
            updateScrollFromScrollbar(smy, vy, vh);
            return true;
        }
        return super.mouseDragged(mouseX / screenScale, smy, button, dragX / screenScale, dragY / screenScale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX / screenScale, mouseY / screenScale, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double smx = mouseX / screenScale;
        double smy = mouseY / screenScale;
        if (ui.scroll(smx, smy, scrollY)) {
            return true;
        }
        return super.mouseScrolled(smx, smy, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (searchBox != null && searchBox.isFocused()) {
            return searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        if (!ModClientEvents.OPEN_GUIDE_KEY.isUnbound()
                && ModClientEvents.OPEN_GUIDE_KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchBox != null && searchBox.isFocused()) {
            return searchBox.charTyped(codePoint, modifiers);
        }
        return super.charTyped(codePoint, modifiers);
    }

    private void updateScrollFromScrollbar(double smy, int vy, int vh) {
        float ratio = Mth.clamp((float) ((smy - vy) / (double) Math.max(1, vh)), 0.0F, 1.0F);
        scrollOffset = Math.round(ratio * maxScroll);
    }

    private record AdvancementStats(int done, int total) {}
}
