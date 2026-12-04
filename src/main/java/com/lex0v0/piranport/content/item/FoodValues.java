package com.lex0v0.piranport.content.item;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

// 0.3.7 营养校准后的舰R食物基础属性表：严格按港区餐厅 Lv.1(4-6) / Lv.2(7-10) / Lv.3(10-14) 梯次递增。
public final class FoodValues {
    // Lv.1 轻食、点心与饮品（4–6 饱食）
    public static final FoodProperties TAPTAP_ICE_CREAM = food(4, 4.8F);
    public static final FoodProperties LATIAO = food(4, 4.8F);
    public static final FoodProperties SWEET_TOFU_PUDDING = food(4, 5.0F, Items.BOWL);
    public static final FoodProperties SAVORY_TOFU_PUDDING = food(4, 5.0F, Items.BOWL);
    public static final FoodProperties TOFU_WITH_SALTED_EGG = food(5, 6.2F);
    public static final FoodProperties YOKAN = food(4, 5.0F);
    public static final FoodProperties INSTANT_NOODLES = food(5, 6.0F);
    public static final FoodProperties MISO_SOUP = food(5, 6.2F, Items.BOWL);
    public static final FoodProperties SCONE = food(4, 5.0F);
    public static final FoodProperties TOAST_BREAD = food(5, 6.0F);
    public static final FoodProperties NAVY_BAKED_BEANS = food(5, 6.2F);
    public static final FoodProperties EGG_SANDWICH = food(5, 6.2F);
    public static final FoodProperties HOT_DOG = food(5, 6.2F);
    public static final FoodProperties YORKSHIRE_PUDDING = food(5, 6.2F);
    public static final FoodProperties TORPEDO_JUICE = food(5, 6.2F);
    public static final FoodProperties RYE_BREAD = food(4, 5.0F);
    public static final FoodProperties FRESH_RYE_BREAD = food(5, 6.2F);
    public static final FoodProperties KVASS = food(4, 5.0F, Items.GLASS_BOTTLE);
    public static final FoodProperties SURSTROMMING = food(4, 5.0F);
    public static final FoodProperties SALAMI_PIZZA_SLICES = food(4, 5.0F);
    public static final FoodProperties MACARON = food(4, 5.0F);
    public static final FoodProperties TARTE_TATIN = food(6, 7.2F);

    // Lv.2 特色主食与招牌菜（7–10 饱食）
    public static final FoodProperties TANGYUAN = food(7, 8.8F);
    public static final FoodProperties DELUXE_BAOZI = food(9, 11.2F);
    public static final FoodProperties SOBA_NOODLES = food(7, 8.8F);
    public static final FoodProperties FISH_TEMPURA = food(8, 10.0F);
    public static final FoodProperties CHICKEN_TATSUTA_AGE = food(9, 11.2F);
    public static final FoodProperties BACON_SANDWICH = food(7, 8.8F);
    public static final FoodProperties FISH_AND_CHIPS = food(7, 8.8F);
    public static final FoodProperties BLACK_TEA_SANDWICH = food(7, 8.8F);
    public static final FoodProperties BLACK_TEA_SCONE = food(7, 8.8F);
    public static final FoodProperties EGGS_BENEDICT = food(8, 10.0F);
    public static final FoodProperties AMERICAN_BURGER = food(8, 10.0F);
    public static final FoodProperties APPLE_PIE = food(8, 10.0F);
    public static final FoodProperties BARBECUE = food(9, 11.2F);
    public static final FoodProperties DOUBLE_AMERICAN_BURGER = food(10, 12.5F);
    public static final FoodProperties PELMENI = food(7, 8.8F);
    public static final FoodProperties THURINGIAN_ROSTBRATWURST = food(8, 10.0F);
    public static final FoodProperties WEISSWURST_WITH_BAGEL = food(8, 10.0F);
    public static final FoodProperties KHOLODETS = food(8, 10.0F);
    public static final FoodProperties LABLAB_BEAN_SOUP_WITH_RYE_BREAD = food(9, 11.2F, Items.BOWL);
    public static final FoodProperties BOLOGNESE_LINGUINE = food(8, 10.0F);
    public static final FoodProperties VENETIAN_CUTTLEFISH_NOODLES = food(9, 11.2F);

    // Lv.3 港区御膳与宴会硬菜（10–14 饱食，多款配 food_effects 正向增益）
    public static final FoodProperties MAPO_TOFU = food(10, 12.5F);
    public static final FoodProperties ASSORTED_CHAR_SIU_FRIED_RICE = food(11, 14.0F);
    public static final FoodProperties DONGPO_PORK = food(13, 16.5F);
    public static final FoodProperties NAVAL_CURRY = food(11, 14.0F);
    public static final FoodProperties GRILLED_FISH_MISO_SOUP = food(11, 14.0F, Items.BOWL);
    public static final FoodProperties TEMPURA_SOBA_NOODLES = food(12, 15.0F);
    public static final FoodProperties STARGAZY_PIE = food(11, 14.0F);
    public static final FoodProperties PLATED_ROYAL_NAVAL_SALTED_BEEF = food(12, 15.0F, Items.BOWL);
    public static final FoodProperties TRIPLE_AMERICAN_BURGER = food(14, 18.0F);
    public static final FoodProperties THURINGIAN_ROSTBRATWURST_WITH_BEER = food(11, 14.0F, Items.GLASS_BOTTLE);
    public static final FoodProperties BLACK_FOREST_GATEAU = food(11, 14.0F);
    public static final FoodProperties SCHWEINSHAXE = food(13, 16.5F);
    public static final FoodProperties BORSCHT = food(14, 18.0F, Items.BOWL);
    public static final FoodProperties BOUILLABAISSE = food(12, 15.0F, Items.BOWL);
    public static final FoodProperties MUSSOLINIS_OO = food(12, 15.0F);
    public static final FoodProperties SALAMI_PIZZA = food(14, 18.0F);

    private FoodValues() {
    }

    private static FoodProperties food(int nutrition, float saturation) {
        return food(nutrition, saturation, null);
    }

    private static FoodProperties food(int nutrition, float saturation, ItemLike container) {
        FoodProperties.Builder builder = new FoodProperties.Builder()
                .nutrition(nutrition)
                .saturationModifier(saturation / (nutrition * 2.0F));
        if (container != null) {
            builder.usingConvertsTo(container);
        }
        return builder.build();
    }
}
