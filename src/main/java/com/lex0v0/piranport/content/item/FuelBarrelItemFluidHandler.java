package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.util.ModLog;
import net.minecraft.world.item.ItemStack;

// 携带的燃料桶按单格配置转移流体，降容保留余量并允许抽出。
public final class FuelBarrelItemFluidHandler extends DynamicFluidItemHandler {
    public FuelBarrelItemFluidHandler(ItemStack stack) { super(stack, ModLog.Event.BARREL_ITEM_FILL, ModLog.Event.BARREL_ITEM_DRAIN); }
    @Override protected int dynamicCapacity() { return Config.FUEL_BARREL_CAPACITY.get(); }
}
