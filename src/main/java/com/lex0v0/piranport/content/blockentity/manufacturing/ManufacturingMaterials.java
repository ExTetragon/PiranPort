package com.lex0v0.piranport.content.blockentity.manufacturing;

import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.recipe.ManufacturingRecipe;
import com.lex0v0.piranport.registry.ModItemTags;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

// 在库存副本中规划扣料，找零与退款只按净费用结算。
public final class ManufacturingMaterials {
    public static final int SLOTS = 12;
    private static final int[] UNITS = {1, 9, 81};
    // 12 格原料槽全部放满金属块时，一次开发能投入的金属粒上限。
    public static final int MAX_METAL_NUGGETS = SLOTS * 64 * UNITS[UNITS.length - 1];

    private static final TagKey<Item> STEEL_NUGGETS = commonTag("nuggets/steel");
    private static final TagKey<Item> STEEL_INGOTS = commonTag("ingots/steel");
    private static final TagKey<Item> STEEL_BLOCKS = commonTag("storage_blocks/steel");
    private static final TagKey<Item> ALUMINUM_NUGGETS = commonTag("nuggets/aluminum");
    private static final TagKey<Item> ALUMINUM_INGOTS = commonTag("ingots/aluminum");
    private static final TagKey<Item> ALUMINUM_BLOCKS = commonTag("storage_blocks/aluminum");
    private static final TagKey<Item> COPPER_NUGGETS = commonTag("nuggets/copper");
    private static final TagKey<Item> COPPER_INGOTS = commonTag("ingots/copper");
    private static final TagKey<Item> COPPER_BLOCKS = commonTag("storage_blocks/copper");

    private ManufacturingMaterials() {}

    private static TagKey<Item> commonTag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    public static int value(ItemStack stack, String material) {
        if (stack.isEmpty()) return 0;
        return switch (material) {
            case "steel" -> valueByTags(stack, STEEL_NUGGETS, STEEL_INGOTS, STEEL_BLOCKS);
            case "aluminum" -> valueByTags(stack, ALUMINUM_NUGGETS, ALUMINUM_INGOTS, ALUMINUM_BLOCKS);
            case "copper" -> valueByTags(stack, COPPER_NUGGETS, COPPER_INGOTS, COPPER_BLOCKS);
            default -> valueDynamic(stack, material);
        };
    }

    private static int valueByTags(ItemStack stack, TagKey<Item> nuggets, TagKey<Item> ingots, TagKey<Item> blocks) {
        if (stack.is(nuggets)) return 1;
        if (stack.is(ingots)) return 9;
        if (stack.is(blocks)) return 81;
        return 0;
    }

    private static int valueDynamic(ItemStack stack, String material) {
        if (stack.is(commonTag("nuggets/" + material))) return 1;
        if (stack.is(commonTag("ingots/" + material))) return 9;
        if (stack.is(commonTag("storage_blocks/" + material))) return 81;
        return 0;
    }

    public static boolean accepts(ItemStack stack) {
        return (stack.is(ModItemTags.AMMUNITION) && AmmunitionItem.points(stack) > 0)
                || value(stack, "steel") > 0 || value(stack, "aluminum") > 0;
    }

    public static long available(List<ItemStack> stacks, String material) {
        return stacks.stream().mapToLong(stack -> (long) value(stack, material) * stack.getCount()).sum();
    }

    public static long ammunition(List<ItemStack> stacks) {
        return stacks.stream().filter(stack -> stack.is(ModItemTags.AMMUNITION))
                .mapToLong(stack -> (long) AmmunitionItem.points(stack) * stack.getCount()).sum();
    }

    public record Plan(List<ItemStack> remaining, List<ItemStack> ammunition, List<ItemStack> change) {}

    public static Plan plan(List<ItemStack> source, ManufacturingRecipe recipe) {
        List<ItemStack> remaining = source.stream().map(ItemStack::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<ItemStack> ammunition = takeAmmunition(remaining, recipe.ammunition());
        if (ammunition == null) return null;
        List<ItemStack> change = new ArrayList<>();
        if (!spend(remaining, "steel", recipe.steel() * 9, change)
                || !spend(remaining, "aluminum", recipe.aluminum() * 9, change)) return null;
        return new Plan(List.copyOf(remaining), List.copyOf(ammunition), List.copyOf(change));
    }

    public static List<ItemStack> ammunitionPlan(List<ItemStack> source, int needed) {
        return takeAmmunition(source.stream().map(ItemStack::copy).toList(), needed);
    }

    private static List<ItemStack> takeAmmunition(List<ItemStack> remaining, int needed) {
        List<ItemStack> ammunition = new ArrayList<>();
        for (ItemStack stack : remaining) {
            if (needed <= 0) break;
            int points = stack.is(ModItemTags.AMMUNITION) ? AmmunitionItem.points(stack) : 0;
            if (points == 0) continue;
            int taken = (int) Math.min(stack.getCount(), ((long) needed + points - 1) / points);
            ammunition.add(stack.copyWithCount(taken));
            stack.shrink(taken); needed -= taken * points;
        }
        return needed > 0 ? null : ammunition;
    }

    // 精确到粒的钢/铝扣料规划（供开发工厂装备维修使用，不扣弹药，投入整锭自动找回金属粒）。
    public static Plan planMetals(List<ItemStack> source, long steelNuggets, long aluminumNuggets) {
        if (steelNuggets < 0 || aluminumNuggets < 0) return null;
        List<ItemStack> remaining = source.stream().map(ItemStack::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<ItemStack> change = new ArrayList<>();
        if ((steelNuggets > 0 && !spend(remaining, "steel", steelNuggets, change))
                || (aluminumNuggets > 0 && !spend(remaining, "aluminum", aluminumNuggets, change))) {
            return null;
        }
        return new Plan(List.copyOf(remaining), List.of(), List.copyOf(change));
    }

    private static boolean spend(List<ItemStack> stacks, String material, long required, List<ItemStack> change) {
        long remaining = required;
        for (int unit : UNITS) {
            for (ItemStack stack : stacks) {
                if (remaining <= 0) break;
                if (value(stack, material) != unit) continue;
                int count = (int) Math.min(stack.getCount(), Math.ceilDiv(remaining, unit));
                stack.shrink(count); remaining -= count * unit;
            }
        }
        if (remaining > 0) return false;
        change.addAll(normalized(material, (int) -remaining));
        return true;
    }

    public static List<ItemStack> normalized(String material, int nuggets) {
        Item ingot = material.equals("steel") ? ModItems.STEEL_INGOT.get() : ModItems.ALUMINUM_INGOT.get();
        Item nugget = material.equals("steel") ? ModItems.STEEL_NUGGET.get() : ModItems.ALUMINUM_NUGGET.get();
        List<ItemStack> result = new ArrayList<>();
        int count = nuggets / 9;
        while (count > 0) { int batch = Math.min(count, 64); result.add(new ItemStack(ingot, batch)); count -= batch; }
        if (nuggets % 9 != 0) result.add(new ItemStack(nugget, nuggets % 9));
        return result;
    }
}
