package com.lex0v0.piranport.content.blockentity.manufacturing;

import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

// 每个打开窗口独立浏览，最后关闭者写回机器。
public abstract class ManufacturingBrowseState<F extends ManufacturingFilter> {
    public boolean all;
    public int scroll;
    public ResourceLocation selected;
    public F filter;

    protected ManufacturingBrowseState(F filter) { this.filter = filter; }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("All", all); tag.putInt("Scroll", scroll);
        if (selected != null) tag.putString("Selected", selected.toString());
        tag.put("Filter", filter.save());
        return tag;
    }

    protected void read(CompoundTag tag, Function<CompoundTag, F> filters) {
        all = tag.getBoolean("All"); scroll = Math.max(0, tag.getInt("Scroll"));
        selected = ResourceLocation.tryParse(tag.getString("Selected"));
        filter = filters.apply(tag.getCompound("Filter"));
    }
}
