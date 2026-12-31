package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.entity.npc.NpcTransactionService;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.client.gui.theme.NavalGuiTheme;
import com.lex0v0.piranport.client.gui.theme.NavalWindowStyle;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData.ActiveTraining;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticDefinition;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.rigging.ExperienceMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload;
import com.lex0v0.piranport.network.payload.PortNpcActionPayload.ActionType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// 港区学院 v1.0（方案 B · 胜利号战术黑板 · 388×248 单屏合一，去框化三层封顶）：
// 隐藏底部 36 格背包（开课与演习全自动跨背包/舰舱/核心弹药库扣料，零协议升版）；
// 左侧 240×184 深青灰哑光推演黑板绘制俯视粉笔舰体与 10 门战术战况轨迹（选中时单独点亮对应轨迹与速记）、
// 顶部 3 枚可一键卸下的装配槽卡签及右上角 18×18 胜利号迷你头像（复用 64×64 原生皮肤头部）；
// 底部将实弹演习并入 0→100 精锐(2槽)→200 ★王牌(3槽) 熟练度标尺右端；右侧 117px 无外框详情栏展示选中战术与三态操作。
public final class HarborAcademyScreen extends AbstractHarborScreen<AbstractHarborFacilityMenu> {
    private static final int WIN_W = 388;
    private static final int WIN_H = 248;
    private static final int TITLE_MIN_END = 98;

    private static final int STAGE_X = 10;
    private static final int STAGE_Y = 26;
    private static final int STAGE_W = 240;
    private static final int STAGE_H = 184;

    private static final int RULER_X = 10;
    private static final int RULER_Y = 215;
    private static final int RULER_W = 240;
    private static final int RULER_H = 23;
    private static final int RULER_BAR_W = 146;
    private static final int DRILL_BTN_W = 43;
    private static final int DRILL_BTN_H = 20;

    private static final int DIV_X = 255;
    private static final int RIGHT_X = 261;
    private static final int RIGHT_Y = 26;
    private static final int RIGHT_W = 117;
    private static final int BOTTOM_Y = RULER_Y + RULER_H; // 238
    private static final int CTA_H = 19;

    private static final int SHIP_OX = 102;
    private static final int SHIP_OY = 94;
    private static final int TOKEN_RADIUS = 10;
    private static final int ICON_SHEET_W = 160;
    private static final int ICON_SHEET_H = 16;
    private static final int EXTRA_PER_PAGE = 10;

    private static final int COLOR_EQUIPPED_GREEN = 0xFF7BE3A1;
    private static final int COLOR_XP = 0xFFA5F07D;
    private static final int COLOR_XP_BORDER = 0xFF5A9B52;
    private static final int COLOR_LOCK = 0xFF6E8799;

    private static final int CHALK_HULL_FILL = 0x3A204A54;
    private static final int CHALK_HULL = 0x6CC4E8EA;
    private static final int CHALK_DIM = 0x42B0E0E4;
    private static final int CHALK_EQUIP_DIM = 0x5A98E8B8;

    private static final ResourceLocation TACTIC_ICONS =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/gui/academy_tactic_icons.png");
    private static final ResourceLocation VICTORY_SKIN =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/npc/port_victory.png");

    private static final String[] XP_ORB_GLYPH = {
            "..###..",
            ".#@@@#.",
            "#@##@@#",
            "#@#@#@#",
            "#@@##@#",
            ".#@@@#.",
            "..###.."
    };

    private record BoardNodeMeta(
            int iconIndex,
            int ox,
            int oy,
            int accent,
            String groupKey,
            String chalkKey,
            int cueOx,
            int cueOy) {}

    private static final Map<ResourceLocation, BoardNodeMeta> BUILTIN_LAYOUT = Map.of(
            CoreTacticMath.AIR_SUPREMACY, new BoardNodeMeta(
                    0, 84, 48, 0xFF78D2FF, "gui.piranport.harbor_academy.group.air",
                    "gui.piranport.harbor_academy.chalk.air_supremacy", 48, 27),
            CoreTacticMath.AA_BARRAGE, new BoardNodeMeta(
                    1, 144, 48, 0xFFCFA6FF, "gui.piranport.harbor_academy.group.air",
                    "gui.piranport.harbor_academy.chalk.aa_barrage", 102, 70),
            CoreTacticMath.CROSSING_THE_T, new BoardNodeMeta(
                    2, 202, 59, 0xFFF2C96B, "gui.piranport.harbor_academy.group.firepower",
                    "gui.piranport.harbor_academy.chalk.crossing_the_t", 142, 76),
            CoreTacticMath.TORPEDO_AMBUSH, new BoardNodeMeta(
                    3, 208, 102, 0xFF5ED8FF, "gui.piranport.harbor_academy.group.firepower",
                    "gui.piranport.harbor_academy.chalk.torpedo_ambush", 148, 86),
            CoreTacticMath.AMMO_READINESS, new BoardNodeMeta(
                    4, 158, 110, 0xFFF5B85B, "gui.piranport.harbor_academy.group.firepower",
                    "gui.piranport.harbor_academy.chalk.ammo_readiness", SHIP_OX - 13, SHIP_OY + 15),
            CoreTacticMath.ASSAULT_FORMATION, new BoardNodeMeta(
                    5, 36, 69, 0xFFF5B85B, "gui.piranport.harbor_academy.group.maneuver",
                    "gui.piranport.harbor_academy.chalk.assault_formation", 16, 46),
            CoreTacticMath.LAND_NAVIGATION, new BoardNodeMeta(
                    6, 36, 116, 0xFF6FE0B8, "gui.piranport.harbor_academy.group.maneuver",
                    "gui.piranport.harbor_academy.chalk.land_navigation", 14, 93),
            CoreTacticMath.HIGH_ANGLE_EVASION, new BoardNodeMeta(
                    7, 74, 151, 0xFF7CE09B, "gui.piranport.harbor_academy.group.survival",
                    "gui.piranport.harbor_academy.chalk.high_angle_evasion", 54, 123),
            CoreTacticMath.UNSINKABLE_LEGEND, new BoardNodeMeta(
                    8, 128, 151, 0xFF9FE38D, "gui.piranport.harbor_academy.group.survival",
                    "gui.piranport.harbor_academy.chalk.unsinkable_legend", 104, 124),
            CoreTacticMath.LIGHT_EQUIPMENT, new BoardNodeMeta(
                    9, 186, 151, 0xFF86D6C8, "gui.piranport.harbor_academy.group.survival",
                    "gui.piranport.harbor_academy.chalk.light_equipment", 156, 130)
    );

    private @Nullable ResourceLocation selectedTacticId;
    private int extraPage = 0; // 0 = 主黑板（10 门内置战术），>=1 = 数据包扩展战术页
    private @Nullable ResourceLocation lastClickedTacticId;
    private long lastClickMs = 0L;
    private final UiFrame.InPlaceConfirm overwriteConfirm = new UiFrame.InPlaceConfirm();

    public HarborAcademyScreen(AbstractHarborFacilityMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = WIN_W;
        this.imageHeight = WIN_H;
    }

    @Override
    protected Component windowTitle() {
        return Component.translatable("gui.piranport.harbor_academy.title");
    }

    @Override
    protected int verticalScalePadding() {
        return 10;
    }

    private void clearConfirm() {
        overwriteConfirm.clear();
    }

    private void selectTactic(ResourceLocation id) {
        if (!id.equals(selectedTacticId)) {
            selectedTacticId = id;
            clearConfirm();
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        ui.begin(g, font, NavalWindowStyle.HARBOR_NAVY, mouseX, mouseY);
        int x = leftPos;
        int y = topPos;
        PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
        PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
        int liveCooldownSec = menu.remoteMode() ? 0 : NpcNetworking.liveClientCooldownSeconds();
        boolean actionsAllowed = liveCooldownSec == 0 && !isRemoteReadOnly(snap);
        boolean hasValidCore = self.hasCore() && self.identityStatus() == RiggingCoreRules.IdentityStatus.VALID;
        int xpNow = currentPlayerTotalXp();
        boolean creative = isClientCreative();
        long nowMs = Util.getMillis();
        overwriteConfirm.expireIfNeeded(nowMs);

        List<CoreTacticDefinition> allTactics = NpcCatalog.effectiveCoreTactics();
        List<CoreTacticDefinition> boardTactics = new ArrayList<>(10);
        List<CoreTacticDefinition> extraTactics = new ArrayList<>();
        int learnedCount = 0;
        for (CoreTacticDefinition def : allTactics) {
            if (hasValidCore && self.hasLearnedTactic(def.id())) {
                learnedCount++;
            }
            if (BUILTIN_LAYOUT.containsKey(def.id())) {
                boardTactics.add(def);
            } else {
                extraTactics.add(def);
            }
        }
        int extraPages = extraTactics.isEmpty() ? 0 : (extraTactics.size() + EXTRA_PER_PAGE - 1) / EXTRA_PER_PAGE;
        int totalPages = 1 + extraPages;
        extraPage = Mth.clamp(extraPage, 0, Math.max(0, totalPages - 1));

        Optional<ActiveTraining> activeOpt = hasValidCore ? self.activeTraining() : Optional.empty();
        CoreTacticDefinition selected = resolveSelected(allTactics, self, hasValidCore, activeOpt);

        NavalGuiTheme.drawWindow(g, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, WIN_H);
        int rightClusterLeft = renderHeaderControls(g, x, y, snap, liveCooldownSec, xpNow);
        Component clamped = clampedWindowTitle(rightClusterLeft - (x + 26));
        NavalGuiTheme.drawTitleBand(g, font, NavalWindowStyle.HARBOR_NAVY, x, y, WIN_W, TITLE_MIN_END, clamped);

        g.fill(x + DIV_X, y + 27, x + DIV_X + 1, y + WIN_H - 9, NavalGuiTheme.DIVIDER);

        renderChalkboard(g, x + STAGE_X, y + STAGE_Y, mouseX, mouseY, snap, self, hasValidCore, actionsAllowed,
                liveCooldownSec, allTactics.size(), learnedCount, boardTactics, extraTactics, totalPages,
                activeOpt, selected, nowMs);
        renderProficiencyAndDrillBar(g, x + RULER_X, y + RULER_Y, self, hasValidCore, actionsAllowed, xpNow, creative, activeOpt.isPresent());
        renderDetailPane(g, x + RIGHT_X, y + RIGHT_Y, self, hasValidCore, actionsAllowed, liveCooldownSec,
                xpNow, creative, activeOpt, selected, allTactics, nowMs);
    }

    private int renderHeaderControls(
            GuiGraphics g, int x, int y, PlayerNpcLedgerData.Snapshot snap, int liveCooldownSec, int xpNow) {
        return renderHarborHeader(g, x, y, snap, liveCooldownSec, rightEdge -> {
            String xpTxt = xpNow + "XP";
            int pw = Math.max(44, 16 + font.width(xpTxt));
            int px = rightEdge - pw;
            int py = y + NavalGuiTheme.HEADER_BTN_Y;
            int ph = NavalGuiTheme.HEADER_BTN_H;
            boolean hovered = ui.hovered(px, py, pw, ph);
            NavalGuiTheme.drawAnchorPill(g, font, px, py, pw, ph, xpTxt,
                    NavalGuiTheme.PILL_BG, COLOR_XP_BORDER, COLOR_XP, COLOR_XP, hovered);
            drawXpOrb(g, px + 4, py + 3);
            ui.tooltip(px, py, pw, ph, () -> {
                int bpCount = countPlayerItem(ModItems.OUTFITTING_BLUEPRINT.get());
                int trophyCount = countPlayerItem(ModItems.NAVAL_TROPHY.get());
                return List.of(
                        Component.translatable("gui.piranport.harbor_academy.xp_points", xpNow).withStyle(ChatFormatting.GREEN),
                    UiAmounts.amount(bpCount, ModItems.OUTFITTING_BLUEPRINT.get()),
                    UiAmounts.amount(trophyCount, ModItems.NAVAL_TROPHY.get())
                );
            });
            return px;
        });
    }

    private void renderChalkboard(
            GuiGraphics g, int sx, int sy, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, boolean actionsAllowed, int liveCooldownSec,
            int totalTactics, int learnedCount,
            List<CoreTacticDefinition> boardTactics, List<CoreTacticDefinition> extraTactics, int totalPages,
            Optional<ActiveTraining> activeOpt, @Nullable CoreTacticDefinition selected, long nowMs) {
        // 深青灰哑光推演黑板（嵌于海军外框内，极低对比度粉笔内框与 16px 网格）
        g.fillGradient(sx, sy, sx + STAGE_W, sy + STAGE_H, 0xFF102A33, 0xFF0B2028);
        ManufacturingGuiStyle.outline(g, sx, sy, STAGE_W, STAGE_H, 0xFF3E6C80);
        ManufacturingGuiStyle.outline(g, sx + 2, sy + 2, STAGE_W - 4, STAGE_H - 4, 0x369AD0D4);
        for (int gx = sx + 16; gx < sx + STAGE_W - 4; gx += 16) {
            g.fill(gx, sy + 3, gx + 1, sy + STAGE_H - 3, 0x129ED6D8);
        }
        for (int gy = sy + 16; gy < sy + STAGE_H - 4; gy += 16) {
            g.fill(sx + 3, gy, sx + STAGE_W - 3, gy + 1, 0x129ED6D8);
        }

        // 底部粉笔槽沿与两段白/金粉笔小细节
        g.fill(sx + 3, sy + STAGE_H - 4, sx + STAGE_W - 3, sy + STAGE_H - 2, 0x823A5E6C);
        g.fill(sx + 16, sy + STAGE_H - 5, sx + 29, sy + STAGE_H - 3, 0xA5DAE8EA);
        g.fill(sx + 33, sy + STAGE_H - 5, sx + 42, sy + STAGE_H - 3, 0xAFF2CE72);

        if (extraPage == 0) {
            drawChalkWarship(g, sx + SHIP_OX, sy + SHIP_OY);
            ResourceLocation selId = selected != null ? selected.id() : null;
            int selHighlight = highlightColorFor(selected, self, hasValidCore, activeOpt);
            drawAllChalkTrajectories(g, sx, sy, self, hasValidCore, selId, selHighlight);
            if (selId != null) {
                BoardNodeMeta meta = BUILTIN_LAYOUT.get(selId);
                if (meta != null) {
                    String cue = Component.translatable(meta.chalkKey()).getString();
                    drawScaledString(g, cue, sx + meta.cueOx(), sy + meta.cueOy(), NavalGuiTheme.FONT_MICRO, selHighlight, false);
                }
            }
            for (CoreTacticDefinition def : boardTactics) {
                BoardNodeMeta meta = BUILTIN_LAYOUT.get(def.id());
                if (meta != null) {
                    drawTacticToken(g, def, meta.iconIndex(), meta.accent(), sx + meta.ox(), sy + meta.oy(),
                            mouseX, mouseY, self, hasValidCore, actionsAllowed, activeOpt, selected, nowMs);
                }
            }
        } else {
            int start = (extraPage - 1) * EXTRA_PER_PAGE;
            int end = Math.min(extraTactics.size(), start + EXTRA_PER_PAGE);
            for (int i = start; i < end; i++) {
                int local = i - start;
                int col = local % 5;
                int row = local / 5;
                CoreTacticDefinition def = extraTactics.get(i);
                drawTacticToken(g, def, fallbackIconIndex(def.category()), fallbackAccent(def.category()),
                        sx + 30 + col * 45, sy + 74 + row * 56,
                        mouseX, mouseY, self, hasValidCore, actionsAllowed, activeOpt, selected, nowMs);
            }
        }

        // 左上角当前佩戴舰装核心微芯片（无外层双框）
        renderCoreMicroChip(g, sx + 4, sy + 4, self, hasValidCore, learnedCount, totalTactics);
        // 顶部居中 3 枚已装战术粉笔卡签
        renderPinnedSlotRail(g, sx + 79, sy + 6, self, hasValidCore, actionsAllowed);
        // 右上角 18×18 边框迷你胜利号教官头像
        renderVictoryAvatar(g, sx + STAGE_W - 22, sy + 4, mouseX, mouseY, snap, hasValidCore, liveCooldownSec);

        // 仅当数据包追加额外战术时在黑板右下角显露翻页控件
        if (totalPages > 1) {
            int py = sy + STAGE_H - 16;
            String pgTxt = (extraPage + 1) + "/" + totalPages;
            drawTinyPagerBtn(g, sx + STAGE_W - 44, py, "<", extraPage > 0, () -> {
                extraPage = Math.max(0, extraPage - 1);
                clearConfirm();
            });
            drawScaledCentered(g, pgTxt, sx + STAGE_W - 24.5F, py + 2.5F, NavalGuiTheme.FONT_MICRO, COLOR_DIM, false);
            drawTinyPagerBtn(g, sx + STAGE_W - 15, py, ">", extraPage < totalPages - 1, () -> {
                extraPage = Math.min(totalPages - 1, extraPage + 1);
                clearConfirm();
            });
        }
    }

    private void renderCoreMicroChip(
            GuiGraphics g, int x, int y, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, int learnedCount, int totalTactics) {
        int w = 70;
        int h = 14;
        g.fill(x, y, x + w, y + h, 0xA8091A28);
        if (!hasValidCore) {
            g.fill(x, y, x + 2, y + h, COLOR_AMBER);
            String noCore = Component.translatable("gui.piranport.harbor_academy.no_core_short").getString();
            drawScaledString(g, shorten(noCore, Mth.floor((w - 8) / NavalGuiTheme.FONT_MICRO)),
                    x + 6, y + 4.5F, NavalGuiTheme.FONT_MICRO, COLOR_AMBER, false);
            ui.tooltip(x, y, w, h, () -> List.of(
                    Component.translatable("gui.piranport.harbor_academy.no_core").withStyle(ChatFormatting.GOLD)));
            return;
        }
        ResourceLocation shipId = self.shipId().orElse(null);
        ShipDefinition ship = shipId != null ? ShipDefinitions.byId(shipId) : null;
        int nameCol = ship != null ? (0xFF000000 | ship.tier().colorRgb()) : COLOR_CYAN;
        String shipName = ship != null
                ? Component.translatable(ship.translationKey()).getString()
                : Component.translatable("item.piranport.rigging_core").getString();
        String progTxt = learnedCount + "/" + totalTactics;

        g.fill(x, y, x + 2, y + h, nameCol);
        ItemStack coreIcon = ship != null
                ? RiggingCoreRules.create(shipId)
                : new ItemStack(ModItems.RIGGING_CORE.get());
        renderScaledItem(g, coreIcon, x + 4.0F, y + 2.0F, NavalGuiTheme.FONT_MICRO, true);

        float micro = NavalGuiTheme.FONT_MICRO;
        int cntW = Mth.ceil(font.width(progTxt) * micro);
        int nameMax = Math.max(18, Mth.floor((w - 19 - cntW) / micro));
        drawScaledString(g, shorten(compactShipLabel(shipName), nameMax), x + 16.0F, y + 4.5F, micro, nameCol, false);
        drawScaledRight(g, progTxt, x + w - 2.5F, y + 4.5F, micro, COLOR_DIM);

        ui.tooltip(x, y, w, h, () -> {
            int prof = self.proficiency();
            int tier = CoreTacticMath.proficiencyTier(prof);
            int bonusPct = tier >= 2 ? 10 : (tier == 1 ? 5 : 0);
            List<Component> tip = new ArrayList<>(4);
            tip.add(Component.literal(shipName).withStyle(ChatFormatting.GOLD));
            tip.add(Component.translatable("gui.piranport.harbor_academy.tooltip_core_learned", learnedCount, totalTactics)
                    .withStyle(ChatFormatting.AQUA));
            tip.add(Component.translatable("tooltip.piranport.core.proficiency_" + (tier >= 2 ? "ace" : tier == 1 ? "elite" : "normal"),
                    prof, CoreTacticMath.PROFICIENCY_MAX));
            if (tier > 0) tip.add(Component.translatable("tooltip.piranport.core.proficiency_bonus", bonusPct).withStyle(ChatFormatting.GREEN));
            tip.add(Component.translatable("gui.piranport.harbor_academy.tooltip_core_fuel", self.fuelAmount())
                    .withStyle(ChatFormatting.GRAY));
            return tip;
        });
    }

    private void renderPinnedSlotRail(
            GuiGraphics g, int x0, int y, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, boolean actionsAllowed) {
        int slotLimit = hasValidCore ? CoreTacticMath.slotLimitForProficiency(self.proficiency()) : 0;
        List<ResourceLocation> equipped = hasValidCore ? self.equippedTactics() : List.of();
        for (int i = 0; i < 3; i++) {
            int bx = x0 + i * 45;
            int bw = 42;
            int bh = 11;
            boolean unlocked = i < slotLimit;
            ResourceLocation eqId = (unlocked && i < equipped.size()) ? equipped.get(i) : null;
            boolean hovered = ui.hovered(bx, y, bw, bh);
            int slotNum = i + 1;
            int reqProf = i == 1 ? CoreTacticMath.PROFICIENCY_ELITE_THRESHOLD : CoreTacticMath.PROFICIENCY_ACE_THRESHOLD;

            if (eqId != null) {
                g.fill(bx, y, bx + bw, y + bh, hovered ? 0xE21D5762 : 0xCD102E34);
                ManufacturingGuiStyle.outline(g, bx, y, bw, bh, hovered ? COLOR_SELECTED : COLOR_EQUIPPED_GREEN);
                String tName = compactTacticName(Component.translatable("tactic.piranport." + eqId.getPath()).getString());
                String lbl = slotNum + "·" + tName;
                drawScaledCentered(g, shorten(lbl, Mth.floor((bw - 4) / NavalGuiTheme.FONT_MICRO)),
                        bx + bw / 2.0F, y + 3.0F, NavalGuiTheme.FONT_MICRO, COLOR_EQUIPPED_GREEN, false);
                ResourceLocation targetId = eqId;
                ui.onClick(bx, y, bw, bh, actionsAllowed, true, () -> {
                    selectTactic(targetId);
                    sendAction(ActionType.ACADEMY_TOGGLE_EQUIP, targetId);
                });
                ui.tooltip(bx, y, bw, bh, () -> List.of(
                        Component.translatable("tactic.piranport." + targetId.getPath()).withStyle(ChatFormatting.GREEN),
                        Component.translatable("gui.piranport.harbor_academy.slot_click_unequip").withStyle(ChatFormatting.GRAY)));
            } else if (unlocked) {
                g.fill(bx, y, bx + bw, y + bh, 0xA50C2430);
                ManufacturingGuiStyle.outline(g, bx, y, bw, bh, 0x775FA6CC);
                String lbl = Component.translatable("gui.piranport.harbor_academy.pin_empty", slotNum).getString();
                drawScaledCentered(g, shorten(lbl, Mth.floor((bw - 4) / NavalGuiTheme.FONT_MICRO)),
                        bx + bw / 2.0F, y + 3.0F, NavalGuiTheme.FONT_MICRO, COLOR_DIM, false);
                ui.tooltip(bx, y, bw, bh, () -> List.of(
                        Component.translatable("gui.piranport.harbor_academy.pin_empty_tip").withStyle(ChatFormatting.AQUA)));
            } else {
                g.fill(bx, y, bx + bw, y + bh, 0xA00A1A22);
                ManufacturingGuiStyle.outline(g, bx, y, bw, bh, 0x556D8F9E);
                String lbl = hasValidCore
                        ? Component.translatable("gui.piranport.harbor_academy.pin_locked", slotNum, reqProf).getString()
                        : Component.translatable("gui.piranport.harbor_academy.pin_empty", slotNum).getString();
                drawScaledCentered(g, shorten(lbl, Mth.floor((bw - 4) / NavalGuiTheme.FONT_MICRO)),
                        bx + bw / 2.0F, y + 3.0F, NavalGuiTheme.FONT_MICRO, 0xFF6B8899, false);
                ui.tooltip(bx, y, bw, bh, () -> List.of(
                        Component.translatable(hasValidCore
                                ? "gui.piranport.harbor_academy.pin_locked_tip"
                                : "gui.piranport.harbor_academy.no_core", reqProf).withStyle(ChatFormatting.GRAY)));
            }
        }
    }

    private void renderVictoryAvatar(
            GuiGraphics g, int avX, int avY, int mouseX, int mouseY,
            PlayerNpcLedgerData.Snapshot snap, boolean hasValidCore, int liveCooldownSec) {
        drawMiniNpcAvatar(g, avX, avY, mouseX, mouseY, VICTORY_SKIN, 64, 64, 8, 8, 8, 8, true);
        ui.tooltip(avX - 1, avY - 1, 18, 18, () -> buildNpcGreetingTooltip(
                "entity.piranport.port_victory",
                NpcCatalog.VICTORY_PROFILE_ID,
                hasValidCore ? "npc.piranport.victory.greeting.has_core" : "npc.piranport.victory.greeting.default",
                snap, hasValidCore, liveCooldownSec));
    }

    private void drawChalkWarship(GuiGraphics g, int cx, int cy) {
        for (int dx = -40; dx <= 36; dx++) {
            float half;
            if (dx < -36) {
                half = 6.0F * (dx + 40) / 4.0F;
            } else if (dx <= 14) {
                half = 6.0F + 2.0F * (dx + 36) / 50.0F;
            } else {
                half = 8.0F * (36 - dx) / 22.0F;
            }
            int ih = Math.round(half);
            if (ih > 0) {
                g.fill(cx + dx, cy - ih + 1, cx + dx + 1, cy + ih, CHALK_HULL_FILL);
            }
            g.fill(cx + dx, cy - ih, cx + dx + 1, cy - ih + 1, CHALK_HULL);
            g.fill(cx + dx, cy + ih, cx + dx + 1, cy + ih + 1, CHALK_HULL);
        }
        ManufacturingGuiStyle.outline(g, cx - 12, cy - 4, 21, 9, CHALK_HULL);
        drawRing(g, cx + 16, cy, 3.0F, CHALK_HULL);
        g.fill(cx + 19, cy - 1, cx + 28, cy, CHALK_HULL);
        g.fill(cx + 19, cy + 1, cx + 28, cy + 2, CHALK_HULL);
        drawRing(g, cx - 21, cy, 3.0F, CHALK_HULL);
        g.fill(cx - 32, cy, cx - 24, cy + 1, CHALK_HULL);
    }

    private void drawAllChalkTrajectories(
            GuiGraphics g, int sx, int sy, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, @Nullable ResourceLocation selId, int selCol) {
        int shX = sx + SHIP_OX;
        int shY = sy + SHIP_OY;

        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.AIR_SUPREMACY, baseChalkColor(self, hasValidCore, CoreTacticMath.AIR_SUPREMACY));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.AA_BARRAGE, baseChalkColor(self, hasValidCore, CoreTacticMath.AA_BARRAGE));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.CROSSING_THE_T, baseChalkColor(self, hasValidCore, CoreTacticMath.CROSSING_THE_T));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.TORPEDO_AMBUSH, baseChalkColor(self, hasValidCore, CoreTacticMath.TORPEDO_AMBUSH));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.AMMO_READINESS, baseChalkColor(self, hasValidCore, CoreTacticMath.AMMO_READINESS));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.ASSAULT_FORMATION, baseChalkColor(self, hasValidCore, CoreTacticMath.ASSAULT_FORMATION));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.LAND_NAVIGATION, baseChalkColor(self, hasValidCore, CoreTacticMath.LAND_NAVIGATION));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.HIGH_ANGLE_EVASION, baseChalkColor(self, hasValidCore, CoreTacticMath.HIGH_ANGLE_EVASION));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.UNSINKABLE_LEGEND, baseChalkColor(self, hasValidCore, CoreTacticMath.UNSINKABLE_LEGEND));
        drawTrajectory(g, sx, sy, shX, shY, CoreTacticMath.LIGHT_EQUIPMENT, baseChalkColor(self, hasValidCore, CoreTacticMath.LIGHT_EQUIPMENT));

        if (selId != null && BUILTIN_LAYOUT.containsKey(selId)) {
            drawTrajectory(g, sx, sy, shX, shY, selId, selCol);
        }
    }

    private static int baseChalkColor(PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, ResourceLocation id) {
        return (hasValidCore && self.hasEquippedTactic(id)) ? CHALK_EQUIP_DIM : CHALK_DIM;
    }

    private static void drawTrajectory(GuiGraphics g, int sx, int sy, int shX, int shY, ResourceLocation id, int col) {
        if (id.equals(CoreTacticMath.AIR_SUPREMACY)) {
            drawDashedArc(g, shX - 10, shY - 38, 34, 12, 165, 355, col, 11);
        } else if (id.equals(CoreTacticMath.AA_BARRAGE)) {
            for (int deg : new int[]{-122, -104, -84, -66}) {
                double rad = Math.toRadians(deg);
                drawDashedLine(g, shX + 4, shY - 9, shX + 4 + 44 * Math.cos(rad), shY - 9 + 42 * Math.sin(rad), col);
            }
        } else if (id.equals(CoreTacticMath.CROSSING_THE_T)) {
            drawDashedLine(g, sx + 141, shY - 4, sx + 190, sy + 63, col);
            drawDashedLine(g, sx + 224, sy + 42, sx + 224, sy + 80, col);
            drawDashedLine(g, sx + 217, sy + 42, sx + 231, sy + 42, col);
        } else if (id.equals(CoreTacticMath.TORPEDO_AMBUSH)) {
            drawDashedLine(g, sx + 138, shY + 4, sx + 195, sy + 96, col);
            drawDashedLine(g, sx + 138, shY + 7, sx + 195, sy + 106, col);
        } else if (id.equals(CoreTacticMath.AMMO_READINESS)) {
            drawDashedArc(g, shX + 18, shY + 1, 20, 20, -28, 72, col, 11);
            drawDashedLine(g, shX + 26, shY + 6, sx + 147, sy + 108, col);
        } else if (id.equals(CoreTacticMath.ASSAULT_FORMATION)) {
            drawDashedLine(g, sx + 59, shY - 4, sx + 46, sy + 72, col);
            drawDashedLine(g, sx + 52, shY - 12, sx + 64, shY - 12, col);
        } else if (id.equals(CoreTacticMath.LAND_NAVIGATION)) {
            drawDashedLine(g, sx + 59, shY + 4, sx + 46, sy + 114, col);
            drawDashedLine(g, sx + 15, sy + 138, sx + 57, sy + 138, col);
        } else if (id.equals(CoreTacticMath.HIGH_ANGLE_EVASION)) {
            drawDashedArc(g, shX - 24, shY + 28, 22, 14, 15, 165, col, 12);
        } else if (id.equals(CoreTacticMath.UNSINKABLE_LEGEND)) {
            drawDashedArc(g, shX + 2, shY + 12, 42, 19, 25, 155, col, 10);
        } else if (id.equals(CoreTacticMath.LIGHT_EQUIPMENT)) {
            drawDashedLine(g, shX + 34, shY + 8, sx + 178, sy + 141, col);
        }
    }

    private void drawTacticToken(
            GuiGraphics g, CoreTacticDefinition def, int iconIndex, int accent,
            int cx, int cy, int mouseX, int mouseY,
            PlayerRiggingSummary.SelfSummary self, boolean hasValidCore, boolean actionsAllowed,
            Optional<ActiveTraining> activeOpt, @Nullable CoreTacticDefinition selected, long nowMs) {
        ResourceLocation id = def.id();
        int equipIdx = hasValidCore ? self.equippedTactics().indexOf(id) : -1;
        boolean equipped = equipIdx >= 0;
        boolean learned = hasValidCore && self.hasLearnedTactic(id);
        boolean training = activeOpt.map(t -> t.tacticId().equals(id)).orElse(false);
        float trainRatio = training ? Mth.clamp(activeOpt.get().progress() / (float) CoreTacticMath.TRAINING_MAX, 0.0F, 1.0F) : 0.0F;
        boolean isSel = selected != null && selected.id().equals(id);
        boolean hovered = inRect(mouseX, mouseY, cx - TOKEN_RADIUS - 2, cy - TOKEN_RADIUS - 2,
                (TOKEN_RADIUS + 2) * 2, (TOKEN_RADIUS + 2) * 2 + 8);

        int fillCol;
        int edgeCol;
        int iconCol;
        float iconAlpha;
        int txtCol;
        if (equipped) {
            fillCol = 0xF5123842;
            edgeCol = COLOR_EQUIPPED_GREEN;
            iconCol = accent;
            iconAlpha = 1.0F;
            txtCol = 0xFFEAF7EE;
        } else if (training) {
            fillCol = 0xF5203036;
            edgeCol = 0xFF5D7B8F;
            iconCol = COLOR_GOLD_WARM;
            iconAlpha = 0.98F;
            txtCol = COLOR_GOLD_WARM;
        } else if (learned) {
            fillCol = 0xEE122D42;
            edgeCol = 0xFF5FA6CC;
            iconCol = accent;
            iconAlpha = 0.92F;
            txtCol = NavalGuiTheme.TEXT_MAIN;
        } else {
            fillCol = 0xDE0C1E2E;
            edgeCol = isSel ? COLOR_SELECTED : (hovered ? 0xFF6B9BB9 : 0xC844708C);
            iconCol = (isSel || hovered) ? accent : NavalGuiTheme.blend(accent, 0xFF8AAEC4, 0.42F);
            iconAlpha = (isSel || hovered) ? 0.94F : 0.72F;
            txtCol = hovered ? NavalGuiTheme.TEXT_MAIN : COLOR_DIM;
        }

        if (isSel) {
            drawFilledDisc(g, cx, cy, TOKEN_RADIUS + 2, 0x3629B9E5);
            drawRing(g, cx, cy, TOKEN_RADIUS + 2.5F, COLOR_SELECTED);
        } else if (hovered) {
            drawFilledDisc(g, cx, cy, TOKEN_RADIUS + 2, 0x2278D8FF);
        }
        drawFilledDisc(g, cx, cy + 1, TOKEN_RADIUS, 0x70040A10);
        drawFilledDisc(g, cx, cy, TOKEN_RADIUS, fillCol);
        drawRing(g, cx, cy, TOKEN_RADIUS, edgeCol);

        if (training) {
            drawRingArc(g, cx, cy, TOKEN_RADIUS + 1.4F, 0.0F, 1.0F, 0xB4163042);
            drawRingArc(g, cx, cy, TOKEN_RADIUS + 1.4F, 0.0F, Math.max(0.03F, trainRatio), COLOR_GOLD_WARM);
        }

        drawTintedTacticIcon(g, iconIndex, cx - 6, cy - 6, 12, iconCol, iconAlpha);

        if (equipped) {
            int dx = cx + TOKEN_RADIUS - 1;
            int dy = cy - TOKEN_RADIUS + 1;
            drawFilledDisc(g, dx, dy, 4, 0xF50E262C);
            drawRing(g, dx, dy, 4.0F, COLOR_EQUIPPED_GREEN);
            drawScaledCentered(g, Integer.toString(equipIdx + 1), dx + 0.3F, dy - 2.3F, NavalGuiTheme.FONT_MICRO, 0xFFC3FFD6, false);
        } else if (training) {
            String pTxt = Math.round(trainRatio * 100.0F) + "%";
            float pScale = NavalGuiTheme.FONT_MICRO;
            int pw = Mth.ceil(font.width(pTxt) * pScale);
            int bx = cx + TOKEN_RADIUS - 6;
            int by = cy - TOKEN_RADIUS - 4;
            g.fill(bx - 1, by, bx + pw + 1, by + 7, 0xF012222E);
            ManufacturingGuiStyle.outline(g, bx - 1, by, pw + 2, 7, 0xE6F2C96B);
            drawScaledString(g, pTxt, bx, by + 1.0F, pScale, 0xFFFFE8A3, false);
        }

        String shortName = compactTacticName(Component.translatable(def.titleKey()).getString());
        drawScaledCentered(g, shortName, cx, cy + TOKEN_RADIUS + 1.8F, NavalGuiTheme.FONT_MICRO,
                isSel ? 0xFF9BE7FF : txtCol, true);
        boolean slotsFull = !equipped && self.equippedTactics().size() >= CoreTacticMath.slotLimitForProficiency(self.proficiency());
        if (learned) {
            ui.tooltip(cx - TOKEN_RADIUS - 1, cy - TOKEN_RADIUS - 1, (TOKEN_RADIUS + 1) * 2, (TOKEN_RADIUS + 1) * 2 + 8,
                    () -> List.of(Component.translatable(slotsFull ? "gui.piranport.harbor_academy.btn_slots_full"
                            : equipped ? "gui.piranport.harbor_academy.hint_quick_unequip" : "gui.piranport.harbor_academy.hint_quick_equip")));
        }
        ui.onClick(cx - TOKEN_RADIUS - 1, cy - TOKEN_RADIUS - 1, (TOKEN_RADIUS + 1) * 2, (TOKEN_RADIUS + 1) * 2 + 8,
                true, true, () -> {
                    boolean isDouble = id.equals(lastClickedTacticId) && id.equals(selectedTacticId)
                            && (nowMs - lastClickMs) <= NavalGuiTheme.DOUBLE_CLICK_MS;
                    if (isDouble && hasValidCore && actionsAllowed && learned && !slotsFull) {
                        lastClickMs = 0L;
                        clearConfirm();
                        sendAction(ActionType.ACADEMY_TOGGLE_EQUIP, id);
                        return;
                    }
                    selectTactic(id);
                    lastClickedTacticId = id;
                    lastClickMs = nowMs;
                });
    }

    private void renderProficiencyAndDrillBar(
            GuiGraphics g, int rx, int ry, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, boolean actionsAllowed, int xpNow, boolean creative, boolean hasActiveTraining) {
        int prof = hasValidCore ? self.proficiency() : 0;
        int pTier = CoreTacticMath.proficiencyTier(prof);
        int slotLimit = CoreTacticMath.slotLimitForProficiency(prof);
        int bonusPct = pTier >= 2 ? 10 : (pTier == 1 ? 5 : 0);
        String tierName = Component.translatable(pTier >= 2
                ? "gui.piranport.harbor_academy.tier_ace"
                : (pTier == 1 ? "gui.piranport.harbor_academy.tier_elite" : "gui.piranport.harbor_academy.tier_normal")).getString();
        int valCol = !hasValidCore ? COLOR_DIM : (pTier >= 2 ? COLOR_GOLD_WARM : COLOR_CYAN);

        float topScale = NavalGuiTheme.FONT_MICRO;
        String profLbl = Component.translatable("gui.piranport.harbor_academy.prof_label").getString();
        String profNum = prof + "/" + CoreTacticMath.PROFICIENCY_MAX;
        drawScaledString(g, profLbl, rx, ry + 1.0F, topScale, COLOR_DIM, false);
        float numX = rx + font.width(profLbl) * topScale + 3.0F;
        drawScaledString(g, profNum, numX, ry + 1.0F, topScale, valCol, false);
        String tierMeta = hasValidCore
                ? (bonusPct > 0
                        ? Component.translatable("gui.piranport.harbor_academy.prof_meta_bonus", tierName, slotLimit, bonusPct).getString()
                        : Component.translatable("gui.piranport.harbor_academy.prof_meta_base", tierName, slotLimit).getString())
                : Component.translatable("gui.piranport.harbor_academy.no_core_short").getString();
        int metaMax = Math.max(16, Mth.floor((rx + RULER_BAR_W - (numX + font.width(profNum) * topScale + 4.0F)) / topScale));
        drawScaledRight(g, shorten(tierMeta, metaMax), rx + RULER_BAR_W, ry + 1.0F, topScale, NavalGuiTheme.TEXT_MUTED);

        int by = ry + 10;
        g.fill(rx, by, rx + RULER_BAR_W, by + 5, 0xCC071826);
        int fillW = Math.round(RULER_BAR_W * Mth.clamp(prof / (float) CoreTacticMath.PROFICIENCY_MAX, 0.0F, 1.0F));
        int half = RULER_BAR_W / 2;
        if (fillW > 0) {
            int seg1 = Math.min(fillW, half);
            g.fill(rx, by + 1, rx + seg1, by + 4, 0xFF56C9F0);
            if (fillW > half) {
                g.fill(rx + half, by + 1, rx + fillW, by + 4, COLOR_GOLD_WARM);
            }
        }
        g.fill(rx + half, by - 1, rx + half + 1, by + 6, prof >= CoreTacticMath.PROFICIENCY_ELITE_THRESHOLD ? COLOR_GOLD_WARM : 0xFF5D849E);
        g.fill(rx + RULER_BAR_W - 1, by - 1, rx + RULER_BAR_W, by + 6, prof >= CoreTacticMath.PROFICIENCY_ACE_THRESHOLD ? COLOR_GOLD_WARM : 0xFF5D849E);

        float tickScale = NavalGuiTheme.FONT_MICRO;
        drawScaledString(g, Component.translatable("gui.piranport.harbor_academy.tick_0").getString(),
                rx + 2, by + 6.5F, tickScale, COLOR_DIM, false);
        drawScaledCentered(g, Component.translatable("gui.piranport.harbor_academy.tick_100").getString(),
                rx + half, by + 6.5F, tickScale, pTier >= 1 ? COLOR_CYAN : COLOR_DIM, false);
        drawScaledRight(g, Component.translatable("gui.piranport.harbor_academy.tick_200").getString(),
                rx + RULER_BAR_W, by + 6.5F, tickScale, pTier >= 2 ? COLOR_GOLD_WARM : COLOR_DIM);

        int fuelNow = hasValidCore ? self.fuelAmount() : 0;
        int ammoInv = countPlayerAmmo();
        boolean maxed = hasValidCore && prof >= CoreTacticMath.PROFICIENCY_MAX;
        boolean okXp = creative || xpNow >= CoreTacticMath.DRILL_XP_COST;
        boolean okFuel = creative || fuelNow >= CoreTacticMath.DRILL_FUEL_MB;
        int coreNeed = Math.max(0, CoreTacticMath.DRILL_AMMO_COUNT - ammoInv);
        int coreAmmo = NpcNetworking.clientSnapshot().harbor().drillCoreAmmoCount();
        boolean okAmmo = creative || coreAmmo >= coreNeed;
        boolean canDrill = actionsAllowed && hasValidCore && !maxed && okXp && okFuel && okAmmo;

        int dx = rx + RULER_BAR_W + 5;
        int dy = ry + 2;
        Component btnText = Component.translatable("gui.piranport.harbor_academy.btn_drill_short");
        ui.button(dx, dy, DRILL_BTN_W, DRILL_BTN_H, btnText, canDrill, canDrill, hasValidCore,
                () -> sendAction(ActionType.ACADEMY_DRILL, PortNpcActionPayload.NONE_ID));
        ui.tooltip(dx, dy, DRILL_BTN_W, DRILL_BTN_H, () -> {
            var snap = NpcNetworking.clientSnapshot();
            var unavailable = blockedActionTip(snap);
            if (unavailable != null) return unavailable;
            if (!hasValidCore) return List.of(Component.translatable("gui.piranport.ui.no_core"));
            if (maxed) return List.of(Component.translatable("gui.piranport.harbor_academy.drill_maxed"), Component.translatable("gui.piranport.harbor_academy.no_drill"));
            List<Component> tip = new ArrayList<>();
            if (!okXp) tip.add(Component.translatable("message.piranport.academy.insufficient_xp", CoreTacticMath.DRILL_XP_COST - xpNow));
            if (!okFuel) tip.add(Component.translatable("message.piranport.academy.insufficient_fuel", CoreTacticMath.DRILL_FUEL_MB - fuelNow));
            if (!okAmmo) tip.add(Component.translatable("message.piranport.academy.insufficient_ammo", coreNeed - coreAmmo));
            if (!tip.isEmpty()) return tip;
            if (!creative) tip.add(UiAmounts.cost(UiAmounts.join(List.of(
                    Component.translatable("gui.piranport.ui.xp", CoreTacticMath.DRILL_XP_COST),
                    Component.translatable("gui.piranport.harbor_academy.core_fuel", CoreTacticMath.DRILL_FUEL_MB),
                    coreNeed > 0 ? Component.translatable("gui.piranport.harbor_academy.from_core", CoreTacticMath.DRILL_AMMO_COUNT, coreNeed)
                            : Component.translatable("gui.piranport.harbor_academy.ammo", CoreTacticMath.DRILL_AMMO_COUNT)))));
            addProgress(tip, self, CoreTacticMath.DRILL_PROFICIENCY_GAIN, CoreTacticMath.DRILL_TRAINING_GAIN);
            return tip;
        });

        // 0.6.5 功勋副舰熟练度与研修加速（2 功勋 -> +15 熟练度 & +250 研修进度，紧邻演习按钮）
        int mx = rx + RULER_W - DRILL_BTN_W;
        int meritHave = countPlayerItem(ModItems.MERIT_MEDAL.get());
        int meritCost = NpcTransactionService.ACADEMY_MERIT_BOOST_COST;
        boolean meritUseful = hasValidCore && (!maxed || hasActiveTraining);
        boolean okMerit = creative || meritHave >= meritCost;
        boolean canMeritBoost = actionsAllowed && meritUseful && okMerit;
        ui.button(mx, dy, DRILL_BTN_W, DRILL_BTN_H,
                Component.translatable("gui.piranport.harbor_academy.btn_merit_boost"),
                canMeritBoost, false, hasValidCore,
                () -> sendAction(ActionType.ACADEMY_MERIT_BOOST, PortNpcActionPayload.NONE_ID));
        ui.tooltip(mx, dy, DRILL_BTN_W, DRILL_BTN_H, () -> {
            var snap = NpcNetworking.clientSnapshot();
            var unavailable = blockedActionTip(snap);
            if (unavailable != null) return unavailable;
            if (!hasValidCore) return List.of(Component.translatable("gui.piranport.ui.no_core"));
            if (!meritUseful) return List.of(Component.translatable("message.piranport.academy.merit_boost_maxed"));
            if (!okMerit) return List.of(UiAmounts.missing(UiAmounts.amount(meritCost - meritHave, ModItems.MERIT_MEDAL.get())));
            List<Component> tip = new ArrayList<>();
            if (!creative) tip.add(UiAmounts.cost(UiAmounts.amount(meritCost, ModItems.MERIT_MEDAL.get())));
            addProgress(tip, self, NpcTransactionService.ACADEMY_MERIT_PROFICIENCY_GAIN, NpcTransactionService.ACADEMY_MERIT_TRAINING_GAIN);
            return tip;
        });
    }

    private static void addProgress(List<Component> tip, PlayerRiggingSummary.SelfSummary self, int profGain, int trainingGain) {
        int prof = Math.min(CoreTacticMath.PROFICIENCY_MAX, self.proficiency() + profGain);
        if (prof > self.proficiency()) tip.add(Component.translatable("gui.piranport.harbor_academy.proficiency_to", prof));
        self.activeTraining().ifPresent(course -> {
            int progress = course.progress() + trainingGain;
            tip.add(progress >= CoreTacticMath.TRAINING_MAX ? Component.translatable("gui.piranport.harbor_academy.complete")
                    : Component.translatable("gui.piranport.harbor_academy.progress_to", Math.round(progress / 10f)));
        });
    }

    private List<Component> boostTip(PlayerRiggingSummary.SelfSummary self, int xp, boolean creative, int cost, int gain) {
        var snap = NpcNetworking.clientSnapshot();
        var unavailable = blockedActionTip(snap);
        if (unavailable != null) return unavailable;
        if (!creative && xp < cost) return List.of(Component.translatable("message.piranport.academy.insufficient_xp", cost - xp));
        List<Component> tip = new ArrayList<>();
        if (!creative) tip.add(UiAmounts.cost(Component.translatable("gui.piranport.ui.xp", cost)));
        addProgress(tip, self, 0, gain);
        return tip;
    }

    private void renderDetailPane(
            GuiGraphics g, int rx, int ry, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, boolean actionsAllowed, int liveCooldownSec,
            int xpNow, boolean creative, Optional<ActiveTraining> activeOpt,
            @Nullable CoreTacticDefinition def, List<CoreTacticDefinition> allTactics, long nowMs) {
        if (def == null) return;
        ResourceLocation id = def.id();
        BoardNodeMeta meta = BUILTIN_LAYOUT.get(id);
        int iconIndex = meta != null ? meta.iconIndex() : fallbackIconIndex(def.category());
        int accent = meta != null ? meta.accent() : fallbackAccent(def.category());
        String groupStr = Component.translatable(meta != null ? meta.groupKey() : def.category().translationKey()).getString();

        int equipIdx = hasValidCore ? self.equippedTactics().indexOf(id) : -1;
        boolean equipped = equipIdx >= 0;
        boolean learned = hasValidCore && self.hasLearnedTactic(id);
        boolean training = activeOpt.map(t -> t.tacticId().equals(id)).orElse(false);

        ManufacturingGuiStyle.frame(g, rx, ry, 28, 28);
        int bigCol = (equipped || learned || training) ? accent : NavalGuiTheme.blend(accent, COLOR_DIM, 0.25F);
        drawTintedTacticIcon(g, iconIndex, rx + 4, ry + 4, 20, bigCol, 1.0F);

        int tx = rx + 33;
        int textMax = RIGHT_W - 33;
        String titleStr = compactTacticName(Component.translatable(def.titleKey()).getString());
        g.drawString(font, shorten(titleStr, textMax), tx, ry + 1, NavalGuiTheme.TEXT_MAIN, false);
        drawScaledString(g, shorten(groupStr, Mth.floor(textMax / NavalGuiTheme.FONT_MICRO)),
                tx, ry + 12.0F, NavalGuiTheme.FONT_MICRO, accent, false);

        String stateStr;
        int stateCol;
        if (equipped) {
            stateStr = Component.translatable("gui.piranport.harbor_academy.status_equipped", equipIdx + 1).getString();
            stateCol = COLOR_EQUIPPED_GREEN;
        } else if (training) {
            int pct = Math.round(activeOpt.get().progress() / 10.0F);
            stateStr = Component.translatable("gui.piranport.harbor_academy.status_training", pct).getString();
            stateCol = COLOR_GOLD_WARM;
        } else if (learned) {
            stateStr = Component.translatable("gui.piranport.harbor_academy.status_learned").getString();
            stateCol = COLOR_CYAN;
        } else {
            stateStr = Component.translatable("gui.piranport.harbor_academy.status_unlearned").getString();
            stateCol = COLOR_DIM;
        }
        drawScaledString(g, shorten(stateStr, Mth.floor(textMax / NavalGuiTheme.FONT_MICRO)),
                tx, ry + 20.0F, NavalGuiTheme.FONT_MICRO, stateCol, false);

        g.fill(rx, ry + 33, rx + RIGHT_W, ry + 34, SUB_DIVIDER);

        boolean ambush = id.getPath().equals("torpedo_ambush");
        boolean sub = self.shipType().orElse(null) == ShipType.SUBMARINE;
        String trigger = Component.translatable(ambush && hasValidCore
                ? "tactic.piranport.torpedo_ambush." + (sub ? "sub" : "surface") : def.triggerKey()).getString();
        float trScale = NavalGuiTheme.FONT_MICRO;
        List<String> trLines = wrapText(trigger, Mth.floor((RIGHT_W - 9) / trScale), 2);
        int trY = ry + 39;
        int trH = 7 + trLines.size() * 8;
        g.fill(rx, trY, rx + RIGHT_W, trY + trH, BAND_TINT);
        g.fill(rx, trY, rx + 2, trY + trH, COLOR_CYAN);
        for (int i = 0; i < trLines.size(); i++) {
            drawScaledString(g, trLines.get(i), rx + 6, trY + 4.0F + i * 8.0F, trScale, COLOR_CYAN, false);
        }

        int botY = topPos + BOTTOM_Y;
        int ctaY = botY - CTA_H;
        int actionTopY = !hasValidCore ? (ctaY - 4)
                : (training ? (botY - 38) : (learned ? (activeOpt.isPresent() ? botY - 48 : botY - 31) : (ctaY - 4)));
        String desc = Component.translatable(ambush && !hasValidCore ? def.summaryKey() : def.descKey()).getString();
        if (ambush && sub) desc += " · " + Component.translatable("tactic.piranport.torpedo_ambush.reveal").getString();
        float descScale = NavalGuiTheme.FONT_MICRO;
        int descTop = trY + trH + 6;
        int maxDescLines = Math.max(1, (actionTopY - descTop) / 9);
        List<String> descLines = wrapText(desc, Mth.floor(RIGHT_W / descScale), maxDescLines);
        for (int i = 0; i < descLines.size(); i++) {
            drawScaledString(g, descLines.get(i), rx, descTop + i * 9.0F, descScale, NavalGuiTheme.TEXT_MAIN, false);
        }

        if (!hasValidCore) {
            ui.button(rx, ctaY, RIGHT_W, CTA_H,
                    Component.translatable("gui.piranport.harbor_academy.btn_enroll"), false, false, false, null);
            ui.tooltip(rx, ctaY, RIGHT_W, CTA_H, () -> List.of(Component.translatable("gui.piranport.ui.no_core")));
            return;
        }

        if (training) {
            ActiveTraining tr = activeOpt.get();
            int pct = Math.round(tr.progress() / 10.0F);
            int py = botY - 36;
            drawScaledString(g, Component.translatable("gui.piranport.harbor_academy.training_progress_label").getString(),
                    rx, py, NavalGuiTheme.FONT_MICRO, COLOR_DIM, false);
            drawScaledRight(g, pct + "%", rx + RIGHT_W, py, NavalGuiTheme.FONT_MICRO, COLOR_GOLD_WARM);
            g.fill(rx, py + 8, rx + RIGHT_W, py + 12, 0xCC071826);
            g.fill(rx, py + 9, rx + Math.round(RIGHT_W * (tr.progress() / (float) CoreTacticMath.TRAINING_MAX)), py + 11, COLOR_GOLD_WARM);

            int hw = (RIGHT_W - 3) / 2;
            boolean canBoost = actionsAllowed && (creative || xpNow >= CoreTacticMath.XP_BOOST_COST);
            drawCompactBtn(g, rx, ctaY, hw, CTA_H,
                    Component.translatable("gui.piranport.harbor_academy.btn_boost_compact").getString(),
                    canBoost, false, () -> sendAction(ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 1));

            int gradXp = CoreTacticMath.computeInstantGraduateXp(tr.progress());
            boolean canGrad = actionsAllowed && (creative || xpNow >= gradXp);
            drawCompactBtn(g, rx + hw + 3, ctaY, RIGHT_W - hw - 3, CTA_H,
                    Component.translatable("gui.piranport.harbor_academy.btn_graduate_compact").getString(),
                    canGrad, true, () -> sendAction(ActionType.ACADEMY_XP_BOOST, tr.tacticId(), 2));
            ui.tooltip(rx, ctaY, hw, CTA_H, () -> boostTip(self, xpNow, creative, CoreTacticMath.XP_BOOST_COST, CoreTacticMath.XP_BOOST_GAIN));
            ui.tooltip(rx + hw + 3, ctaY, RIGHT_W - hw - 3, CTA_H, () -> boostTip(self, xpNow, creative, gradXp, CoreTacticMath.TRAINING_MAX));
            return;
        }

        if (learned) {
            if (activeOpt.isPresent()) {
                renderActiveCourseJumpStrip(g, rx, botY - 46, activeOpt.get(), allTactics);
            }
            int slotLimit = CoreTacticMath.slotLimitForProficiency(self.proficiency());
            boolean slotsFull = !equipped && self.equippedTactics().size() >= slotLimit;
            boolean enabled = actionsAllowed && (equipped || !slotsFull);
            Component lbl = Component.translatable(equipped ? "gui.piranport.harbor_academy.btn_unequip" : "gui.piranport.harbor_academy.btn_equip");
            ui.button(rx, ctaY, RIGHT_W, CTA_H, lbl, enabled, enabled && !equipped,
                    () -> sendAction(ActionType.ACADEMY_TOGGLE_EQUIP, id));
            ui.tooltip(rx, ctaY, RIGHT_W, CTA_H, () -> {
                var snap = NpcNetworking.clientSnapshot();
                var unavailable = blockedActionTip(snap);
                if (unavailable != null) return unavailable;
                if (slotsFull) return List.of(Component.translatable("gui.piranport.harbor_academy.btn_slots_full"));
                return List.of(Component.translatable(equipped ? "gui.piranport.harbor_academy.unequip" : "gui.piranport.harbor_academy.equip", Component.translatable(def.titleKey())));
            });
            return;
        }

        // 未开课：紧凑图标费用条 + 开课 / 暖琥珀原地覆盖确认(3s)
        boolean affordable = canAffordEnroll(def, creative);
        boolean canEnroll = actionsAllowed && affordable;
        boolean hasOtherTraining = activeOpt.isPresent();
        boolean confirming = canEnroll && hasOtherTraining && overwriteConfirm.isArmed(id, nowMs);
        ui.tooltip(rx, ctaY, RIGHT_W, CTA_H, () -> {
            var snap = NpcNetworking.clientSnapshot();
            var unavailable = blockedActionTip(snap);
            if (unavailable != null) return unavailable;
            List<Component> lines = new ArrayList<>();
            if (affordable) activeOpt.ifPresent(t -> lines.add(Component.translatable("gui.piranport.harbor_academy.overwrite_short",
                    Component.translatable("tactic.piranport." + t.tacticId().getPath())).withStyle(ChatFormatting.YELLOW)));
            if (!creative) {
                List<Component> materials = new ArrayList<>();
                for (var cost : def.enrollCosts()) {
                    Item item = BuiltInRegistries.ITEM.get(cost.itemId());
                    int n = affordable ? cost.count() : cost.count() - countPlayerItem(item);
                    if (n > 0) materials.add(UiAmounts.amount(n, item));
                }
                if (!affordable) return List.of(UiAmounts.missing(UiAmounts.join(materials)));
                if (!materials.isEmpty()) lines.add(UiAmounts.cost(UiAmounts.join(materials)));
            }
            lines.add(Component.translatable("gui.piranport.harbor_academy.enroll", Component.translatable(def.titleKey())));
            if (confirming) lines.add(overwriteConfirm.reminder(nowMs));
            return lines;
        });
        if (confirming) {
            String cTxt = Component.translatable("gui.piranport.harbor_academy.btn_overwrite_confirm").getString();
            ui.confirmButton(rx, ctaY, RIGHT_W, CTA_H, cTxt, NavalGuiTheme.FONT_SMALL, () -> {
                clearConfirm();
                sendAction(ActionType.ACADEMY_START_TRAINING, id);
            });
        } else {
            Component lbl = Component.translatable("gui.piranport.harbor_academy.btn_enroll");
            ui.button(rx, ctaY, RIGHT_W, CTA_H, lbl, canEnroll, canEnroll, () -> {
                if (hasOtherTraining) {
                    overwriteConfirm.arm(id, nowMs);
                } else {
                    clearConfirm();
                    sendAction(ActionType.ACADEMY_START_TRAINING, id);
                }
            });
        }
    }

    private void renderActiveCourseJumpStrip(
            GuiGraphics g, int rx, int qy, ActiveTraining tr, List<CoreTacticDefinition> allTactics) {
        g.fill(rx, qy, rx + RIGHT_W, qy + 1, SUB_DIVIDER);
        boolean hovered = ui.hovered(rx, qy + 1, RIGHT_W, 14);
        if (hovered) {
            g.fill(rx, qy + 1, rx + RIGHT_W, qy + 15, 0x2629B9E5);
        }
        String tName = compactTacticName(Component.translatable("tactic.piranport." + tr.tacticId().getPath()).getString());
        int pct = Math.round(tr.progress() / 10.0F);
        String rightTxt = pct + "%";
        float scale = NavalGuiTheme.FONT_MICRO;
        int rw = Mth.ceil(font.width(rightTxt) * scale) + 6;
        String leftTxt = Component.translatable("gui.piranport.harbor_academy.jump_training", tName).getString();
        drawScaledString(g, shorten(leftTxt, Mth.floor((RIGHT_W - rw) / scale)), rx, qy + 4.0F, scale, COLOR_GOLD_WARM, false);
        drawScaledRight(g, rightTxt, rx + RIGHT_W - 5.0F, qy + 4.0F, scale, COLOR_CYAN);
        NavalGuiTheme.drawChevronRight(g, rx + RIGHT_W - 3, qy + 4, COLOR_CYAN);
        g.fill(rx, qy + 12, rx + RIGHT_W, qy + 14, 0xCC071826);
        g.fill(rx, qy + 12, rx + Math.round(RIGHT_W * (tr.progress() / (float) CoreTacticMath.TRAINING_MAX)), qy + 14, COLOR_GOLD_WARM);
        ui.onClick(rx, qy + 1, RIGHT_W, 14, true, true, () -> {
            selectTactic(tr.tacticId());
            if (!BUILTIN_LAYOUT.containsKey(tr.tacticId())) {
                int extraIdx = 0;
                for (CoreTacticDefinition d : allTactics) {
                    if (BUILTIN_LAYOUT.containsKey(d.id())) continue;
                    if (d.id().equals(tr.tacticId())) {
                        extraPage = 1 + extraIdx / EXTRA_PER_PAGE;
                        break;
                    }
                    extraIdx++;
                }
            } else {
                extraPage = 0;
            }
        });
    }

    private @Nullable CoreTacticDefinition resolveSelected(
            List<CoreTacticDefinition> all, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, Optional<ActiveTraining> activeOpt) {
        if (all.isEmpty()) {
            selectedTacticId = null;
            return null;
        }
        if (selectedTacticId != null) {
            for (CoreTacticDefinition d : all) {
                if (d.id().equals(selectedTacticId)) return d;
            }
        }
        if (activeOpt.isPresent()) {
            ResourceLocation aid = activeOpt.get().tacticId();
            for (CoreTacticDefinition d : all) {
                if (d.id().equals(aid)) {
                    selectedTacticId = aid;
                    return d;
                }
            }
        }
        if (hasValidCore && !self.equippedTactics().isEmpty()) {
            ResourceLocation eid = self.equippedTactics().getFirst();
            for (CoreTacticDefinition d : all) {
                if (d.id().equals(eid)) {
                    selectedTacticId = eid;
                    return d;
                }
            }
        }
        selectedTacticId = all.getFirst().id();
        return all.getFirst();
    }

    private static int highlightColorFor(
            @Nullable CoreTacticDefinition selected, PlayerRiggingSummary.SelfSummary self,
            boolean hasValidCore, Optional<ActiveTraining> activeOpt) {
        if (selected == null || !hasValidCore) return 0xEB78D8FF;
        if (activeOpt.map(t -> t.tacticId().equals(selected.id())).orElse(false)) return 0xEBF2CE72;
        if (self.hasEquippedTactic(selected.id())) return 0xEB7BE3A1;
        return 0xEB78D8FF;
    }

    private boolean canAffordEnroll(CoreTacticDefinition def, boolean creative) {
        if (creative) return true;
        for (var cost : def.enrollCosts()) {
            Item item = BuiltInRegistries.ITEM.getOptional(cost.itemId()).orElse(Items.AIR);
            if (item == Items.AIR || countPlayerItem(item) < cost.count()) return false;
        }
        return true;
    }

    private void drawCompactBtn(GuiGraphics g, int x, int y, int w, int h, String label, boolean enabled, boolean accent, Runnable onClick) {
        boolean hovered = enabled && ui.hovered(x, y, w, h);
        int top = !enabled ? ManufacturingGuiStyle.DISABLED_TOP
                : (accent ? (hovered ? 0xFF3594CC : NavalGuiTheme.TITLE_TOP) : (hovered ? 0xFF537B99 : 0xFF496D88));
        int bot = !enabled ? ManufacturingGuiStyle.DISABLED_BOTTOM
                : (accent ? (hovered ? 0xFF1D6296 : NavalGuiTheme.TITLE_BOTTOM) : (hovered ? 0xFF315A78 : 0xFF294C67));
        int bd = !enabled ? 0xFF2A465C : (accent ? (hovered ? COLOR_SELECTED : 0xFF29B9E5) : (hovered ? 0xFF6B9BB9 : 0xFF47758F));
        g.fillGradient(x, y, x + w, y + h, top, bot);
        ManufacturingGuiStyle.outline(g, x, y, w, h, bd);
        if (enabled) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, accent ? 0xFF56B4E6 : 0xFF658BA5);
        }
        float scale = NavalGuiTheme.FONT_MICRO;
        drawScaledCentered(g, shorten(label, Mth.floor((w - 4) / scale)),
                x + w / 2.0F, y + (h - 8 * scale) / 2.0F, scale,
                enabled ? NavalGuiTheme.TEXT_MAIN : 0xFF6F879A, false);
        if (enabled) {
            ui.onClick(x, y, w, h, true, true, onClick);
        }
    }

    private void drawTinyPagerBtn(GuiGraphics g, int x, int y, String label, boolean enabled, Runnable onClick) {
        boolean hovered = enabled && ui.hovered(x, y, 10, 10);
        g.fill(x, y, x + 10, y + 10, hovered ? 0xCC21516C : 0xAA0C2230);
        ManufacturingGuiStyle.outline(g, x, y, 10, 10, enabled ? (hovered ? COLOR_SELECTED : 0xFF47758F) : 0xFF2B4657);
        drawScaledCentered(g, label, x + 5.2F, y + 2.5F, NavalGuiTheme.FONT_MICRO, enabled ? NavalGuiTheme.TEXT_MAIN : COLOR_LOCK, false);
        if (enabled) {
            ui.onClick(x, y, 10, 10, true, true, onClick);
        }
    }

    private static void drawTintedTacticIcon(GuiGraphics g, int index, int x, int y, int size, int rgbColor, float alpha) {
        float r = ((rgbColor >> 16) & 0xFF) / 255.0F;
        float gr = ((rgbColor >> 8) & 0xFF) / 255.0F;
        float b = (rgbColor & 0xFF) / 255.0F;
        int u = Mth.clamp(index, 0, 9) * 16;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(r, gr, b, Mth.clamp(alpha, 0.0F, 1.0F));
        try {
            g.blit(TACTIC_ICONS, x, y, size, size, u, 0, 16, 16, ICON_SHEET_W, ICON_SHEET_H);
        } finally {
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static void drawXpOrb(GuiGraphics g, int x, int y) {
        for (int r = 0; r < XP_ORB_GLYPH.length; r++) {
            String row = XP_ORB_GLYPH[r];
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                if (ch == '#') {
                    g.fill(x + c, y + r, x + c + 1, y + r + 1, 0xFF56B846);
                } else if (ch == '@') {
                    g.fill(x + c, y + r, x + c + 1, y + r + 1, 0xFFC8FF8A);
                }
            }
        }
    }

    private static void drawFilledDisc(GuiGraphics g, int cx, int cy, int r, int color) {
        int rSq = r * r;
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.floor(Math.sqrt(rSq - dy * dy + 0.35));
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    private static void drawRing(GuiGraphics g, int cx, int cy, float r, int color) {
        drawRingArc(g, cx, cy, r, 0.0F, 1.0F, color);
    }

    private static void drawRingArc(GuiGraphics g, int cx, int cy, float r, float startFrac, float endFrac, int color) {
        int steps = Math.max(16, Math.round(r * 10.0F));
        int i0 = Math.round(steps * startFrac);
        int i1 = Math.round(steps * endFrac);
        int lastX = Integer.MIN_VALUE;
        int lastY = Integer.MIN_VALUE;
        for (int i = i0; i <= i1; i++) {
            double ang = -Math.PI * 0.5 + (Math.PI * 2.0 * i) / steps;
            int px = Math.round(cx + (float) Math.cos(ang) * r);
            int py = Math.round(cy + (float) Math.sin(ang) * r);
            if (px != lastX || py != lastY) {
                g.fill(px, py, px + 1, py + 1, color);
                lastX = px;
                lastY = py;
            }
        }
    }

    private static void drawDashedLine(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        double dist = Math.hypot(x1 - x0, y1 - y0);
        if (dist < 1.0) return;
        int steps = (int) Math.ceil(dist);
        for (int i = 0; i <= steps; i++) {
            if ((i % 7) >= 4) continue;
            double t = i / (double) steps;
            int px = (int) Math.round(x0 + (x1 - x0) * t);
            int py = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    private static void drawDashedArc(
            GuiGraphics g, double cx, double cy, double rx, double ry,
            double a0Deg, double a1Deg, int color, double periodDeg) {
        double span = a1Deg - a0Deg;
        int steps = Math.max(16, (int) Math.ceil(Math.abs(span) / 1.5));
        int lastX = Integer.MIN_VALUE;
        int lastY = Integer.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            double deg = a0Deg + span * (i / (double) steps);
            double phase = ((deg - a0Deg) % periodDeg + periodDeg) % periodDeg;
            if (phase > periodDeg * 0.58) {
                lastX = Integer.MIN_VALUE;
                continue;
            }
            double rad = Math.toRadians(deg);
            int px = (int) Math.round(cx + rx * Math.cos(rad));
            int py = (int) Math.round(cy + ry * Math.sin(rad));
            if (px != lastX || py != lastY) {
                g.fill(px, py, px + 1, py + 1, color);
                lastX = px;
                lastY = py;
            }
        }
    }

    private void drawScaledString(GuiGraphics g, String text, float x, float y, float scale, int color, boolean halo) {
        NavalGuiTheme.drawScaledString(g, font, text, x, y, scale, color, halo);
    }

    private void drawScaledRight(GuiGraphics g, String text, float rightX, float y, float scale, int color) {
        NavalGuiTheme.drawScaledRight(g, font, text, rightX, y, scale, color);
    }

    private void drawScaledCentered(GuiGraphics g, String text, float cx, float y, float scale, int color, boolean halo) {
        NavalGuiTheme.drawScaledCentered(g, font, text, cx, y, scale, color, halo);
    }

    private List<String> wrapText(String raw, int maxW, int maxLines) {
        return NavalGuiTheme.wrapText(font, raw, maxW, maxLines);
    }

    private static String compactTacticName(String raw) {
        return raw.replace("T 字", "T字");
    }

    private static String compactShipLabel(String raw) {
        int idx = raw.indexOf('（');
        if (idx > 0) return raw.substring(0, idx);
        int idxEn = raw.indexOf(" (");
        return idxEn > 0 ? raw.substring(0, idxEn) : raw;
    }

    private static int fallbackIconIndex(CoreTacticDefinition.Category cat) {
        return switch (cat) {
            case NAVIGATION -> 6;
            case COMBAT -> 2;
            case SURVIVAL -> 8;
            case FIT -> 9;
        };
    }

    private static int fallbackAccent(CoreTacticDefinition.Category cat) {
        return switch (cat) {
            case NAVIGATION -> 0xFF6FE0B8;
            case COMBAT -> 0xFFF2C96B;
            case SURVIVAL -> 0xFF7CE09B;
            case FIT -> 0xFF86D6C8;
        };
    }

    private String shorten(String text, int maxW) {
        return NavalGuiTheme.shorten(font, text, maxW);
    }

    private static int currentPlayerTotalXp() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : ExperienceMath.currentTotalXp(p.experienceLevel, p.experienceProgress);
    }

    private static int countPlayerAmmo() {
        return countPlayerMatching(s -> s.getItem() instanceof AmmunitionItem, item -> item instanceof AmmunitionItem);
    }
}
