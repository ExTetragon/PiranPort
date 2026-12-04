package com.lex0v0.piranport.domain.ship;

import com.lex0v0.piranport.domain.NavalTier;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Objects;

// 舰船目录保存身份、国籍、中英文检索名及基础属性，不保存单枚核心的成长或内容。
public record ShipDefinition(ResourceLocation id, ShipType type, ShipNationality nationality, List<String> searchNames, ShipStats baseStats,
        NavalTier tier) {
    public ShipDefinition {
        searchNames = List.copyOf(searchNames);
        Objects.requireNonNull(tier);
    }

    public ShipDefinition(ResourceLocation id, ShipType type, ShipNationality nationality,
            List<String> searchNames, ShipStats baseStats) {
        this(id, type, nationality, searchNames, baseStats, NavalTier.T1);
    }

    public String translationKey() { return "ship.piranport." + id.getPath(); }
    public ShipSize size() { return type.size(); }
}
