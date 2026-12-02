package com.lex0v0.piranport.content.blockentity.manufacturing;

import net.minecraft.nbt.CompoundTag;

// 船坞与开发工厂筛选共用的文字条件、启用判断与浏览存档。
public interface ManufacturingFilter {
    String text();
    boolean active();
    CompoundTag save();
}
