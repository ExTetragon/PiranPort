package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardFilter;
import com.lex0v0.piranport.domain.ship.ShipNationality;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

// 船坞筛选：船型作为舰种分组开关，舰种与国籍各九列。
public final class ShipyardFilterDialog extends ManufacturingFilterDialog<ShipyardFilter> {
    private static final Layout LAYOUT = new Layout(348, 210, 105, 292, 304, 168, 4);
    private final Map<Button, ShipNationality> countries = new LinkedHashMap<>();
    private final Map<Button, Component> typeLabels = new LinkedHashMap<>();
    private final EnumSet<ShipNationality> nationalities = EnumSet.noneOf(ShipNationality.class);
    private final EnumSet<ShipType> types = EnumSet.noneOf(ShipType.class);

    public ShipyardFilterDialog(Font font, int centerX, int centerY, ShipyardFilter initial, boolean all,
                               ToIntFunction<ShipyardFilter> count, Consumer<ShipyardFilter> applied, Runnable closed) {
        super(font, centerX, centerY, LAYOUT, "gui.piranport.shipyard.", initial, all, count, ShipyardFilter.MAX_TEXT_LENGTH);
        nationalities.addAll(initial.nationalities()); types.addAll(initial.types());
        button(320, 24, 16, 16, Component.literal("×"), () -> input.setValue(""), () -> false);
        button(12, 73, 48, 14, tr("any"), types::clear, this::unrestricted);
        for (ShipSize size : ShipSize.values()) {
            button(64 + size.ordinal() * 52, 73, 48, 14, Component.translatable(size.translationKey()), () -> {
                if(sizeSelected(size))types.removeIf(type->type.size()==size);
                else for(var type:ShipType.values())if(type.size()==size)types.add(type);
            }, () -> sizeSelected(size));
        }
        button(284, 92, 52, 14, tr("any"), types::clear, this::unrestricted);
        for (ShipType type : ShipType.values()) {
            int index=type.ordinal();
            Component label=tr("type."+type.path());
            var button=button(12+index*36,108,34,14,label,()->{
                if(!types.remove(type))types.add(type);
            },()->types.contains(type));
            typeLabels.put(button,Component.translatable(type.translationKey()));
        }
        button(284, 128, 52, 14, tr("any"), nationalities::clear, nationalities::isEmpty);
        for (ShipNationality nationality : ShipNationality.values()) {
            int index = nationality.ordinal();
            var button = button(12 + index * 36, 144, 34, 14,
                    tr("nation."+nationality.path()), () -> {
                        if (!nationalities.remove(nationality)) nationalities.add(nationality);
                        if (nationalities.size() == ShipNationality.values().length) nationalities.clear();
                    }, () -> nationalities.contains(nationality));
            countries.put(button, nationality);
        }
        bottomRow(184, 104, () -> { nationalities.clear(); types.clear(); input.setValue(""); }, closed, applied);
    }

    // 舰种是联动后的实际条件，船型只表示完整分组，避免再次取交集丢失其他组的部分选择。
    @Override public ShipyardFilter value() { return new ShipyardFilter(input.getValue(), nationalities, types); }
    private boolean unrestricted(){return types.isEmpty()||types.size()==ShipType.values().length;}
    private boolean sizeSelected(ShipSize size){
        for(var type:ShipType.values())if(type.size()==size&&!types.contains(type))return false;
        return true;
    }

    @Override protected List<Component> conditions() {
        var conditions=new ArrayList<Component>();
        if(!unrestricted()){
            for(var size:ShipSize.values())if(sizeSelected(size))conditions.add(Component.translatable(size.translationKey()));
            for(var type:ShipType.values())if(types.contains(type))conditions.add(Component.translatable(type.translationKey()));
        }
        for(var nation:ShipNationality.values())if(nationalities.contains(nation))conditions.add(Component.translatable(nation.translationKey()));
        return conditions;
    }

    @Override protected void drawLabels(GuiGraphics g) {
        g.drawString(font, tr("sizes"), x + 12, y + 61, WHITE, false);
        g.drawString(font, tr("types"), x + 12, y + 95, WHITE, false);
        g.drawString(font, tr("nationalities"), x + 12, y + 131, WHITE, false);
    }

    @Override protected List<Component> extraTooltip(double mx, double my) {
        for(var entry:typeLabels.entrySet())if(entry.getKey().isMouseOver(mx,my))return List.of(entry.getValue());
        for (var entry : countries.entrySet()) if (entry.getKey().isMouseOver(mx, my))
            return List.of(Component.translatable(entry.getValue().countryTranslationKey()));
        return List.of();
    }
}
