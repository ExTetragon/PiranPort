package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.domain.expedition.SalvageCrateKind;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

// 未分选打捞货箱（海洋/综合/裂隙三变体）：可堆叠、右键手开，或在 port_refinery 以 10t / 0 mB 自动拆包分流。
public final class SalvageCrateItem extends Item {
    public SalvageCrateItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(SalvageCrateKind kind, int count) {
        ItemStack stack = new ItemStack(ModItems.SALVAGE_CRATE.get(), Math.max(1, count));
        stack.set(ModDataComponents.SALVAGE_CRATE_KIND.get(), (kind == null ? SalvageCrateKind.OCEAN : kind).id());
        return stack;
    }

    public static SalvageCrateKind kindOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return SalvageCrateKind.OCEAN;
        String raw = stack.get(ModDataComponents.SALVAGE_CRATE_KIND.get());
        SalvageCrateKind parsed = SalvageCrateKind.byId(raw);
        return parsed != null ? parsed : SalvageCrateKind.OCEAN;
    }

    public static List<ItemStack> rollLoot(SalvageCrateKind kind, RandomGenerator rng) {
        List<ItemStack> out = new ArrayList<>(6);
        switch (kind == null ? SalvageCrateKind.OCEAN : kind) {
            case OCEAN -> {
                out.add(new ItemStack(Items.PRISMARINE_SHARD, rng.nextInt(12, 21)));
                out.add(new ItemStack(Items.PRISMARINE_CRYSTALS, rng.nextInt(8, 17)));
                out.add(new ItemStack(Items.INK_SAC, rng.nextInt(8, 15)));
                out.add(new ItemStack(Items.DRIED_KELP_BLOCK, rng.nextInt(4, 9)));
                if (rng.nextDouble() < 0.25) out.add(new ItemStack(Items.SPONGE, 1));
                if (rng.nextDouble() < 0.30) out.add(new ItemStack(Items.NAUTILUS_SHELL, 1));
            }
            case MIXED -> {
                out.add(new ItemStack(Items.REDSTONE, rng.nextInt(20, 33)));
                out.add(new ItemStack(Items.LAPIS_LAZULI, rng.nextInt(16, 25)));
                out.add(new ItemStack(Items.GLOWSTONE_DUST, rng.nextInt(16, 25)));
                if (rng.nextDouble() < 0.60) out.add(new ItemStack(Items.IRON_INGOT, rng.nextInt(8, 17)));
                if (rng.nextDouble() < 0.50) out.add(new ItemStack(Items.SLIME_BALL, rng.nextInt(4, 9)));
            }
            case RIFT -> {
                out.add(new ItemStack(Items.CRYING_OBSIDIAN, rng.nextInt(8, 15)));
                out.add(new ItemStack(Items.MAGMA_CREAM, rng.nextInt(8, 15)));
                out.add(new ItemStack(Items.BLAZE_POWDER, rng.nextInt(8, 15)));
                out.add(new ItemStack(Items.QUARTZ, rng.nextInt(16, 25)));
                if (rng.nextDouble() < 0.50) out.add(new ItemStack(Items.ENDER_PEARL, rng.nextInt(2, 5)));
                if (rng.nextDouble() < 0.35) out.add(new ItemStack(Items.GHAST_TEAR, rng.nextInt(1, 3)));
            }
        }
        return out;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(kindOf(stack).translationKey());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator()) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            SalvageCrateKind kind = kindOf(stack);
            List<ItemStack> loot = rollLoot(kind, ThreadLocalRandom.current());
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            for (ItemStack item : loot) {
                com.lex0v0.piranport.util.InventoryUtil.giveOrDrop(player, item);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.BARREL_OPEN, SoundSource.PLAYERS, 0.7F, 1.15F);
            player.displayClientMessage(Component.translatable("message.piranport.salvage_crate.opened",
                    Component.translatable(kind.translationKey())), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.piranport.salvage_crate.hint").withStyle(ChatFormatting.GRAY));
    }
}
