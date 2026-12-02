package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryFilter;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

// 筛选草稿只包含十五个类别和文字，取消不会修改主窗口。
public final class FactoryFilterDialog extends ManufacturingFilterDialog<FactoryFilter> {
    private static final Layout LAYOUT=new Layout(300,230,114,252,260,191,6);
    private final Map<Button,Component> labels=new LinkedHashMap<>();
    private final EnumSet<EquipmentCategory> categories=EnumSet.noneOf(EquipmentCategory.class);
    public FactoryFilterDialog(Font font,int centerX,int centerY,FactoryFilter initial,boolean all,ToIntFunction<FactoryFilter> count,Consumer<FactoryFilter> applied,Runnable closed){
        super(font,centerX,centerY,LAYOUT,"gui.piranport.development_factory.",initial,all,count,FactoryFilter.MAX_TEXT_LENGTH);
        categories.addAll(initial.categories());
        button(276,24,12,16,Component.literal("×"),()->input.setValue(""),()->false);
        for(var group:EquipmentCategory.Group.values()){
            int col=group.ordinal(),row=0;
            for(var category:EquipmentCategory.values())if(category.group()==group){
                var label=Component.translatable(category.translationKey());
                var button=button(12+col*94,76+row++*16,88,14,label,()->{if(!categories.remove(category))categories.add(category);if(categories.size()==EquipmentCategory.values().length)categories.clear();},()->categories.contains(category));labels.put(button,label);
            }
        }
        bottomRow(206,88,()->{categories.clear();input.setValue("");},closed,applied);
    }
    @Override public FactoryFilter value(){return new FactoryFilter(input.getValue(),categories);}
    @Override protected List<Component> conditions(){
        var conditions=new ArrayList<Component>();
        for(var category:EquipmentCategory.values())if(categories.contains(category))conditions.add(Component.translatable(category.translationKey()));
        return conditions;
    }
    @Override protected void drawLabels(GuiGraphics g){String[] groups={"weapons","devices","aircraft"};for(int col=0;col<3;col++)g.drawString(font,tr(groups[col]),x+12+col*94,y+62,WHITE,false);}
    @Override protected List<Component> extraTooltip(double mx,double my){for(var e:labels.entrySet())if(e.getKey().isMouseOver(mx,my))return List.of(e.getValue());return List.of();}
}
