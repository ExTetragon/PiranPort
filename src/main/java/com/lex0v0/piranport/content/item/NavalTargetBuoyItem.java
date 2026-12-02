package com.lex0v0.piranport.content.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// 演习靶场信标方块物品：支持像睡莲一样直接右键水面摆放，也支持常规陆地/码头方块顶面放置，挖掘 100% 回收。
public final class NavalTargetBuoyItem extends BlockItem {
    public NavalTargetBuoyItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos waterPos = hit.getBlockPos();
            var fluid = level.getFluidState(waterPos);
            if (fluid.isSource() && fluid.is(FluidTags.WATER)
                    && !level.getFluidState(waterPos.above()).is(FluidTags.WATER)) {
                BlockHitResult aboveHit = hit.withPosition(waterPos.above()).withDirection(Direction.UP);
                InteractionResult placed = super.useOn(new UseOnContext(player, hand, aboveHit));
                if (placed.consumesAction()) {
                    return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
                }
            }
        }
        return super.use(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.piranport.naval_target_buoy.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.piranport.naval_target_buoy.controls").withStyle(ChatFormatting.DARK_AQUA));
    }
}
