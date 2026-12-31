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

// 陆海两栖水面浮标方块物品：支持常规贴面放置与瞄准水源表面直接漂浮布设。
public final class WaterSurfaceBlockItem extends BlockItem {
    private final String useTooltipKey;
    private final List<String> detailTooltipKeys;

    public WaterSurfaceBlockItem(Block block, Properties properties, String useTooltipKey, String... detailTooltipKeys) {
        super(block, properties);
        this.useTooltipKey = useTooltipKey;
        this.detailTooltipKeys = List.of(detailTooltipKeys);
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
        tooltip.add(Component.translatable(useTooltipKey).withStyle(ChatFormatting.GRAY));
        for (String key : detailTooltipKeys) tooltip.add(Component.translatable(key).withStyle(ChatFormatting.DARK_AQUA));
    }
}
