package com.lex0v0.piranport.content.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import org.jetbrains.annotations.Nullable;

// 0.3.1 深海补给舰掉落的舰R经典「战利品」（预留用于后续战利品商店兑换，保留 2022 注册表轻量可燃彩蛋）。
public class NavalTrophyItem extends Item {
    private static final int EASTER_EGG_BURN_TICKS = 100;

    public NavalTrophyItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getBurnTime(ItemStack itemStack, @Nullable RecipeType<?> recipeType) {
        return EASTER_EGG_BURN_TICKS;
    }
}
