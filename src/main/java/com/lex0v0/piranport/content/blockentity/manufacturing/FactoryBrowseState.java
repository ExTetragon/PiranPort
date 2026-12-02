package com.lex0v0.piranport.content.blockentity.manufacturing;

import net.minecraft.nbt.CompoundTag;

// 开发工厂浏览状态，筛选为装备类别与文字。
public final class FactoryBrowseState extends ManufacturingBrowseState<FactoryFilter> {
    public FactoryBrowseState() { super(FactoryFilter.NONE); }

    public static FactoryBrowseState load(CompoundTag tag) {
        FactoryBrowseState state = new FactoryBrowseState(); state.read(tag, FactoryFilter::load); return state;
    }
}
