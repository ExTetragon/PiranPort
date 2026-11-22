package com.lex0v0.piranport.blockentity.shipyard;

import com.lex0v0.piranport.blockentity.manufacturing.ManufacturingBrowseState;
import net.minecraft.nbt.CompoundTag;

// 船坞浏览状态，筛选为舰种、国籍与文字。
public final class ShipyardBrowseState extends ManufacturingBrowseState<ShipyardFilter> {
    public ShipyardBrowseState() { super(ShipyardFilter.NONE); }

    public static ShipyardBrowseState load(CompoundTag tag) {
        ShipyardBrowseState state = new ShipyardBrowseState(); state.read(tag, ShipyardFilter::load); return state;
    }
}
