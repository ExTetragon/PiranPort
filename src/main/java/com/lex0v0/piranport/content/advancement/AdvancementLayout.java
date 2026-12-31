package com.lex0v0.piranport.content.advancement;

import com.lex0v0.piranport.PiranPort;
import java.util.HashMap;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.resources.ResourceLocation;

// 原版子节点按对象散列遍历。按叶子指定行序，父节点居中，列仍由原版根据 parent 决定。
public final class AdvancementLayout {
    private static final List<String> ROWS = List.of(
            "story/oil_refinery", "blueprints/all_ship_types", "blueprints/all_equipment_types",
            "harbor/cross_dim_terminal", "harbor/flagship_blessing", "harbor/engineering_all_max",
            "harbor/academy_master", "harbor/rift_expedition",

            "combat/asw_hunter", "combat/missile_strike", "combat/damage_control_save", "combat/ace_core",

            "exploration/bind_homing_buoy", "exploration/all_campaign_modes", "exploration/abyssal_sea_campaign",
            "exploration/defeat_all_dames", "exploration/decisive_unweakened_clear", "exploration/t4_arsenal",
            "exploration/decisive_counter_break");

    private AdvancementLayout() {}

    public static void arrange(AdvancementTree tree) {
        var root = tree.get(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "story/root"));
        if (root == null) return;
        Map<AdvancementNode, IntSummaryStatistics> spans = new HashMap<>();
        for (int row = 0; row < ROWS.size(); row++) {
            var leaf = tree.get(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, ROWS.get(row)));
            if (leaf == null || leaf.root() != root || leaf.children().iterator().hasNext()) return;
            for (var node = leaf; node != null; node = node.parent()) {
                if (!node.holder().id().getNamespace().equals(PiranPort.MODID)) return;
                spans.computeIfAbsent(node, ignored -> new IntSummaryStatistics()).accept(row);
            }
        }
        // 扩展包增删分支时保留原版布局，避免新节点和预设行重叠。
        for (var node : spans.keySet()) {
            for (var child : node.children()) {
                if (!spans.containsKey(child)) return;
            }
        }
        spans.forEach((node, span) -> node.advancement().display().ifPresent(display ->
                display.setLocation(display.getX(), (span.getMin() + span.getMax()) / 2.0F)));
    }
}
