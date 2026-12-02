package com.lex0v0.piranport.content.recipe;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// 船坞与开发工厂共用的单次制造费用、产物及开工快照契约。
public interface ManufacturingRecipe {
    ResourceLocation target();
    int fuel();
    int ammunition();
    int steel();
    int aluminum();
    int seconds();
    boolean knownTarget();
    ItemStack result();
    // 开工时冻结全部字段，任务读取快照而不重新查询当前数据包。
    void writeSnapshot(CompoundTag tag);

    default int ticks() { return seconds() * 20; }

    default void writeCost(CompoundTag tag) {
        tag.putInt("FuelCost", fuel()); tag.putInt("AmmoCost", ammunition());
        tag.putInt("Steel", steel()); tag.putInt("Aluminum", aluminum()); tag.putInt("Seconds", seconds());
    }
}
