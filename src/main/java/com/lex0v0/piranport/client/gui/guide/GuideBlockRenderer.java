package com.lex0v0.piranport.client.gui.guide;

import com.lex0v0.piranport.client.gui.screen.UiFrame;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.client.render.item.DynamicIdentityItemModel;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.domain.guide.GuideBlock;
import com.lex0v0.piranport.domain.guide.GuideCatalog;
import com.lex0v0.piranport.domain.guide.GuideChapterId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 《港区指南》客户端块渲染与测量器：统一处理 6 类数据块及预留 3D SceneSlot 扩展点，并驱动物品条悬停与 JEI 点击查配方。
public final class GuideBlockRenderer {
    @FunctionalInterface
    public interface SceneRenderer {
        int render(GuiGraphics g, Font font, int x, int y, int width, int preferredHeight,
                   int mouseX, int mouseY, GuideBlock.SceneSlot slot);
    }

    public record ItemHit(int x, int y, int w, int h, ItemStack stack) {}

    public record JumpHit(int x, int y, int w, int h, GuideChapterId target) {}

    public static final class RenderState {
        public final List<ItemHit> itemHits = new ArrayList<>();
        public final List<JumpHit> jumpHits = new ArrayList<>();

        public void clear() {
            itemHits.clear();
            jumpHits.clear();
        }
    }

    private static final int LINE_H = 10;
    private static final int BLOCK_GAP = 6;
    private static final Map<ResourceLocation, SceneRenderer> SCENE_RENDERERS = new ConcurrentHashMap<>();
    private final Map<GuideBlock.ItemEntry, ItemStack> stackCache = new HashMap<>();

    public static void registerSceneRenderer(ResourceLocation sceneId, SceneRenderer renderer) {
        if (sceneId != null && renderer != null) {
            SCENE_RENDERERS.put(sceneId, renderer);
        }
    }

    public ItemStack resolveItemStack(GuideBlock.ItemEntry entry) {
        return stackCache.computeIfAbsent(entry, e -> {
            if (e.equipModelId() != null) {
                try {
                    return EquipmentRules.create(e.equipModelId());
                } catch (IllegalArgumentException ignored) {
                    // 回退至基础品类物品，防止目录数据变动引发崩溃。
                }
            }
            Item item = BuiltInRegistries.ITEM.get(e.itemId());
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        });
    }

    public ItemStack resolveItemStack(ResourceLocation itemId) {
        Item item = BuiltInRegistries.ITEM.get(itemId);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    public boolean matchesBlock(GuideBlock block, String lowerQuery) {
        if (lowerQuery.isEmpty()) {
            return true;
        }
        return switch (block) {
            case GuideBlock.Heading h -> trText(h.titleKey()).toLowerCase(Locale.ROOT).contains(lowerQuery);
            case GuideBlock.Paragraph p -> trText(p.textKey()).toLowerCase(Locale.ROOT).contains(lowerQuery);
            case GuideBlock.Callout c -> trText(c.titleKey()).toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || trText(c.bodyKey()).toLowerCase(Locale.ROOT).contains(lowerQuery);
            case GuideBlock.KeybindRow k -> trText(k.descKey()).toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || resolveKeyLabel(k).toLowerCase(Locale.ROOT).contains(lowerQuery);
            case GuideBlock.ItemStrip s -> s.entries().stream().anyMatch(e ->
                    trText(e.labelKey()).toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || resolveItemStack(e).getHoverName().getString().toLowerCase(Locale.ROOT).contains(lowerQuery));
            case GuideBlock.QuickJump q -> trText(q.labelKey()).toLowerCase(Locale.ROOT).contains(lowerQuery);
            case GuideBlock.SceneSlot sc -> trText(sc.captionKey()).toLowerCase(Locale.ROOT).contains(lowerQuery);
        };
    }

    public int measureAndRender(@Nullable GuiGraphics g, Font font, GuideBlock block,
                                int x, int y, int width, int mouseX, int mouseY,
                                @Nullable RenderState state, boolean highlight) {
        return switch (block) {
            case GuideBlock.Heading h -> renderHeading(g, font, h, x, y, width, highlight);
            case GuideBlock.Paragraph p -> renderParagraph(g, font, p, x, y, width);
            case GuideBlock.Callout c -> renderCallout(g, font, c, x, y, width);
            case GuideBlock.KeybindRow k -> renderKeybind(g, font, k, x, y, width);
            case GuideBlock.ItemStrip s -> renderItemStrip(g, font, s, x, y, width, mouseX, mouseY, state);
            case GuideBlock.QuickJump q -> renderQuickJump(g, font, q, x, y, width, mouseX, mouseY, state);
            case GuideBlock.SceneSlot sc -> renderSceneSlot(g, font, sc, x, y, width, mouseX, mouseY);
        };
    }

    private int renderHeading(@Nullable GuiGraphics g, Font font, GuideBlock.Heading block,
                              int x, int y, int width, boolean highlight) {
        String text = trText(block.titleKey());
        if (g != null) {
            g.fill(x, y + 1, x + 2, y + 11, highlight ? NavalGuiTheme.GOLD : NavalGuiTheme.ACCENT_CYAN);
            g.drawString(font, text, x + 6, y + 2, NavalGuiTheme.TEXT_MAIN, false);
            g.fill(x, y + 13, x + width, y + 14, NavalGuiTheme.DIVIDER);
        }
        return 14 + BLOCK_GAP;
    }

    private int renderParagraph(@Nullable GuiGraphics g, Font font, GuideBlock.Paragraph block,
                                int x, int y, int width) {
        List<FormattedCharSequence> lines = font.split(Component.literal(trText(block.textKey())), Math.max(40, width));
        if (g != null) {
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), x, y + i * LINE_H, NavalGuiTheme.TEXT_MUTED, false);
            }
        }
        return Math.max(LINE_H, lines.size() * LINE_H) + BLOCK_GAP;
    }

    private int renderCallout(@Nullable GuiGraphics g, Font font, GuideBlock.Callout block,
                              int x, int y, int width) {
        int innerW = Math.max(40, width - 12);
        List<FormattedCharSequence> bodyLines = font.split(Component.literal(trText(block.bodyKey())), innerW);
        int boxH = 16 + Math.max(1, bodyLines.size()) * LINE_H + 4;
        if (g != null) {
            int barCol = switch (block.kind()) {
                case INFO -> NavalGuiTheme.ACCENT_CYAN;
                case WARNING -> NavalGuiTheme.AMBER;
                case INTEGRATION -> NavalGuiTheme.GREEN;
            };
            int bgCol = switch (block.kind()) {
                case INFO -> 0x8F0E263A;
                case WARNING -> 0x8F2F210D;
                case INTEGRATION -> 0x8F0E2D22;
            };
            g.fill(x, y, x + width, y + boxH, bgCol);
            g.fill(x, y, x + 2, y + boxH, barCol);
            g.drawString(font, trText(block.titleKey()), x + 6, y + 4, barCol, false);
            for (int i = 0; i < bodyLines.size(); i++) {
                g.drawString(font, bodyLines.get(i), x + 6, y + 16 + i * LINE_H, NavalGuiTheme.TEXT_MAIN, false);
            }
        }
        return boxH + BLOCK_GAP;
    }

    private int renderKeybind(@Nullable GuiGraphics g, Font font, GuideBlock.KeybindRow block,
                              int x, int y, int width) {
        String keyLabel = resolveKeyLabel(block);
        int pillW = Math.max(36, Math.min(82, font.width(keyLabel) + 12));
        int descW = Math.max(40, width - pillW - 10);
        List<FormattedCharSequence> descLines = font.split(Component.literal(trText(block.descKey())), descW);
        int rowH = Math.max(16, descLines.size() * LINE_H + 4);
        if (g != null) {
            g.fill(x, y, x + width, y + rowH, 0x660A1D2D);
            g.fill(x, y + rowH - 1, x + width, y + rowH, NavalGuiTheme.SUB_DIVIDER);
            int pillY = y + (rowH - 12) / 2;
            g.fill(x + 3, pillY, x + 3 + pillW, pillY + 12, 0xFF1A4668);
            NavalGuiTheme.drawOutline(g, x + 3, pillY, pillW, 12, NavalGuiTheme.ACCENT_CYAN);
            String shortKey = NavalGuiTheme.shorten(font, keyLabel, pillW - 6);
            g.drawString(font, shortKey, x + 3 + (pillW - font.width(shortKey)) / 2, pillY + 2, NavalGuiTheme.TEXT_MAIN, false);
            for (int i = 0; i < descLines.size(); i++) {
                g.drawString(font, descLines.get(i), x + pillW + 8, y + 3 + i * LINE_H, NavalGuiTheme.TEXT_MUTED, false);
            }
        }
        return rowH + 4;
    }

    private int renderItemStrip(@Nullable GuiGraphics g, Font font, GuideBlock.ItemStrip block,
                                int x, int y, int width, int mouseX, int mouseY, @Nullable RenderState state) {
        List<GuideBlock.ItemEntry> entries = block.entries();
        if (entries.isEmpty()) {
            return 0;
        }
        int gap = 4;
        int cols = Math.max(1, Math.min(3, width / 76));
        int tileW = (width - (cols - 1) * gap) / cols;
        int tileH = 22;
        int rows = (entries.size() + cols - 1) / cols;
        if (g != null) {
            for (int i = 0; i < entries.size(); i++) {
                GuideBlock.ItemEntry entry = entries.get(i);
                int col = i % cols;
                int row = i / cols;
                int tx = x + col * (tileW + gap);
                int ty = y + row * (tileH + gap);
                boolean hovered = mouseX >= tx && mouseX < tx + tileW && mouseY >= ty && mouseY < ty + tileH;
                g.fill(tx, ty, tx + tileW, ty + tileH, hovered ? 0xCC1A4360 : 0x780A1D2D);
                if (hovered) {
                    NavalGuiTheme.drawOutline(g, tx, ty, tileW, tileH, NavalGuiTheme.ACCENT_CYAN);
                }
                NavalGuiTheme.drawSlot(g, tx + 2, ty + 2);
                ItemStack stack = resolveItemStack(entry);
                if (!stack.isEmpty()) {
                    try (var ignored = DynamicIdentityItemModel.withSlotBackdrop()) {
                        g.renderItem(stack, tx + 3, ty + 3);
                    }
                }
                String label = NavalGuiTheme.shorten(font, trText(entry.labelKey()), Math.max(12, tileW - 25));
                g.drawString(font, label, tx + 22, ty + 7, hovered ? NavalGuiTheme.TEXT_MAIN : NavalGuiTheme.TEXT_MUTED, false);
                if (state != null && !stack.isEmpty()) {
                    state.itemHits.add(new ItemHit(tx, ty, tileW, tileH, stack));
                }
            }
        }
        return rows * tileH + Math.max(0, rows - 1) * gap + BLOCK_GAP;
    }

    private int renderQuickJump(@Nullable GuiGraphics g, Font font, GuideBlock.QuickJump block,
                                int x, int y, int width, int mouseX, int mouseY, @Nullable RenderState state) {
        int btnW = Math.min(width, Math.max(120, font.width(trText(block.labelKey())) + 24));
        int btnH = 16;
        if (g != null) {
            boolean hovered = mouseX >= x && mouseX < x + btnW && mouseY >= y && mouseY < y + btnH;
            NavalGuiTheme.drawButton(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, btnW, btnH,
                    Component.literal("→ " + trText(block.labelKey())), hovered, true, true);
            if (state != null) {
                state.jumpHits.add(new JumpHit(x, y, btnW, btnH, block.targetChapter()));
            }
        }
        return btnH + BLOCK_GAP;
    }

    private int renderSceneSlot(@Nullable GuiGraphics g, Font font, GuideBlock.SceneSlot block,
                                int x, int y, int width, int mouseX, int mouseY) {
        SceneRenderer custom = SCENE_RENDERERS.get(block.sceneId());
        if (custom != null && g != null) {
            return custom.render(g, font, x, y, width, block.preferredHeight(), mouseX, mouseY, block) + BLOCK_GAP;
        }
        int h = 18;
        if (g != null) {
            g.fill(x, y, x + width, y + h, NavalGuiTheme.BAND_TINT);
            g.fill(x, y, x + 2, y + h, NavalGuiTheme.DIVIDER);
            String caption = NavalGuiTheme.shorten(font, trText(block.captionKey()), Math.max(20, width - 12));
            g.drawString(font, caption, x + 6, y + 5, NavalGuiTheme.TEXT_MUTED, false);
        }
        return h + BLOCK_GAP;
    }

    public static void renderItemHoverTooltip(GuiGraphics g, Font font, ItemStack stack,
                                              int screenMouseX, int screenMouseY, boolean jeiAvailable) {
        Minecraft mc = Minecraft.getInstance();
        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(mc, stack));
        lines.add(Component.translatable(jeiAvailable
                        ? "gui.piranport.guide.item.jei_click"
                        : "gui.piranport.guide.item.no_jei")
                .withStyle(jeiAvailable ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY));
        g.renderTooltip(font, lines, stack.getTooltipImage(), stack, screenMouseX, screenMouseY);
    }

    private static String trText(String key) {
        String text = GuideCatalog.interpolateLiveMetrics(Component.translatable(key).getString());
        if (text.contains("{min_fuel}")) {
            int minFuel = com.lex0v0.piranport.Config.minTransformFuelMb();
            text = text.replace("{min_fuel}", Integer.toString(minFuel));
        }
        return text;
    }

    private static String resolveKeyLabel(GuideBlock.KeybindRow row) {
        Minecraft mc = Minecraft.getInstance();
        String fallback = trText(row.fallbackKeyLabelKey());
        if (!fallback.equals(Component.translatable(row.fallbackKeyLabelKey()).getString()) || !fallback.isEmpty()) {
            // 优先支持长按 R 等带操作语义的文案，再补充当前实际键位。
            KeyMapping mapping = findKeyMapping(mc, row.keyMappingId());
            if (mapping != null && !mapping.isUnbound() && "key.piranport.toggle_fire_control".equals(row.keyMappingId())) {
                return fallback;
            }
            if (mapping != null) {
                return mapping.isUnbound() ? trText("gui.piranport.guide.key_unbound_short")
                        : mapping.getTranslatedKeyMessage().getString();
            }
        }
        return fallback;
    }

    private static @Nullable KeyMapping findKeyMapping(Minecraft mc, String keyName) {
        if (mc == null || mc.options == null) {
            return null;
        }
        for (KeyMapping mapping : mc.options.keyMappings) {
            if (mapping.getName().equals(keyName)) {
                return mapping;
            }
        }
        return null;
    }

    public static boolean dispatchClick(RenderState state, double scaledMouseX, double scaledMouseY, int button,
                                        Consumer<GuideChapterId> onJump, @Nullable Predicate<ItemStack> onJeiLookup) {
        if (button != 0) {
            return false;
        }
        for (JumpHit hit : state.jumpHits) {
            if (scaledMouseX >= hit.x && scaledMouseX < hit.x + hit.w
                    && scaledMouseY >= hit.y && scaledMouseY < hit.y + hit.h) {
                UiFrame.playClick();
                onJump.accept(hit.target);
                return true;
            }
        }
        for (ItemHit hit : state.itemHits) {
            if (scaledMouseX >= hit.x && scaledMouseX < hit.x + hit.w
                    && scaledMouseY >= hit.y && scaledMouseY < hit.y + hit.h) {
                if (onJeiLookup != null && onJeiLookup.test(hit.stack)) {
                    UiFrame.playClick();
                    return true;
                }
                return false;
            }
        }
        return false;
    }
}
