package com.lex0v0.piranport.domain.npc;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

// 进服初始舰礼包数据包定义（支持舰R四初始舰四选一及预装油/炮/雷/弹/快修全 JSON 驱动）。
public record StarterPackDefinition(
        ResourceLocation id,
        List<Option> options) {

    public StarterPackDefinition {
        options = options == null ? List.of() : List.copyOf(options);
    }

    public record EquipmentEntry(ResourceLocation equipmentModelId) {}

    public record ItemEntry(ResourceLocation itemId, int count) {
        public ItemEntry {
            count = Math.max(1, count);
        }
    }

    public record Option(
            String optionId,
            ResourceLocation shipId,
            String displayNameKey,
            String descKey,
            boolean enabled,
            float fuelRatio,
            List<EquipmentEntry> weapons,
            List<ItemEntry> equipmentItems,
            List<ItemEntry> ammoItems) {

        public int fuelAmount(int capacity) {
            return Math.round(capacity * fuelRatio);
        }

        public Option {
            optionId = optionId == null ? "" : optionId;
            displayNameKey = displayNameKey == null ? "" : displayNameKey;
            descKey = descKey == null ? "" : descKey;
            fuelRatio = Math.clamp(fuelRatio, 0.0F, 1.0F);
            weapons = weapons == null ? List.of() : List.copyOf(weapons);
            equipmentItems = equipmentItems == null ? List.of() : List.copyOf(equipmentItems);
            ammoItems = ammoItems == null ? List.of() : List.copyOf(ammoItems);
        }
    }
}
