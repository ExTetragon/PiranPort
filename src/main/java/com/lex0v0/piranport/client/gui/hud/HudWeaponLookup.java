package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.domain.combat.WeaponCombatCatalog;
import com.lex0v0.piranport.domain.combat.WeaponCombatSpec;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary.AppearanceSnapshot;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// HUD 和战术轮盘只读展示。目录热更可能在新的外观快照之前到达。
final class HudWeaponLookup {
    private static final Map<ResourceLocation, ItemStack> ICONS = new HashMap<>();
    private static long revision;

    private HudWeaponLookup() {}

    private static Optional<ResourceLocation> model(AppearanceSnapshot appearance, int slot) {
        var models = appearance.weaponModels();
        return slot >= 0 && slot < models.size() ? models.get(slot) : Optional.empty();
    }

    static @Nullable WeaponCombatSpec spec(AppearanceSnapshot appearance, int slot) {
        return model(appearance, slot).flatMap(WeaponCombatCatalog::find).orElse(null);
    }

    static ItemStack icon(AppearanceSnapshot appearance, int slot) {
        long current = EquipmentDefinitions.revision();
        if (revision != current) {
            ICONS.clear();
            revision = current;
        }
        var model = model(appearance, slot);
        if (model.isEmpty()) return ItemStack.EMPTY;
        var icon = ICONS.computeIfAbsent(model.get(),
                id -> EquipmentDefinitions.find(id).map(EquipmentRules::create).orElse(null));
        return icon == null ? ItemStack.EMPTY : icon;
    }
}
