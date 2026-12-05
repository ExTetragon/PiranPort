package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.content.harbor.HarborFacilityOpener;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyLink;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

// 提督终端：潜行右键主世界提督府绑定；主世界非射控态右键零区块强载远程访问已登记港区设施，跨维度提示信号中断。
public final class AdmiraltyTerminalItem extends Item {
    public AdmiraltyTerminalItem(Properties properties) {
        super(properties);
    }

    public static boolean isCrossDimensional(ItemStack stack) {
        return stack != null && Boolean.TRUE.equals(stack.get(ModDataComponents.TERMINAL_CROSS_DIMENSIONAL.get()));
    }

    public static boolean hasBindingTo(Player player, BlockPos admiraltyPos) {
        return hasBindingTo(player, admiraltyPos, false);
    }

    // 跨维场景下强制校验「同一把」终端同时满足目标绑定与跨维组件，杜绝普通终端借壳过检。
    public static boolean hasBindingTo(Player player, BlockPos admiraltyPos, boolean requireCrossDimensional) {
        if (player == null || admiraltyPos == null) return false;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof AdmiraltyTerminalItem) {
                AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
                if (link != null && link.dimension().equals(Level.OVERWORLD) && link.pos().equals(admiraltyPos)) {
                    if (!requireCrossDimensional || isCrossDimensional(stack)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();
        var clickedState = level.getBlockState(clickedPos);
        if (!(clickedState.getBlock() instanceof AdmiraltyBlock)) {
            return InteractionResult.PASS;
        }
        BlockPos pos = AdmiraltyBlock.resolveAnchorPos(clickedState, clickedPos);
        if (level.dimension() != Level.OVERWORLD) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.overworld_only"), true);
            }
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide && level instanceof ServerLevel sl) {
            ItemStack stack = context.getItemInHand();
            stack.set(ModDataComponents.ADMIRALTY_LINK.get(), new AdmiraltyLink(Level.OVERWORLD, pos.immutable()));
            // 确保该提督府已在主世界注册表登记
            if (HarborRegistrySavedData.findRecord(sl, pos).isEmpty()) {
                HarborRegistrySavedData.get(sl).registerOrRefreshLoaded(sl, pos, null, "", pos, HarborFacilityType.ADMIRALTY, null);
            }
            sl.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 1.35F);
            player.displayClientMessage(Component.translatable(
                    "message.piranport.admiralty_terminal.bound", pos.getX(), pos.getY(), pos.getZ()), true);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator()) {
            return InteractionResultHolder.pass(stack);
        }
        // 射控态右键维持光学放大优先级，不误弹终端。
        if (!level.isClientSide && player.getData(ModAttachments.PLAYER_RIGGING).fireControlActive()) {
            return InteractionResultHolder.pass(stack);
        }
        AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
        if (link == null) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.unbound"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        boolean crossDim = level.dimension() != Level.OVERWORLD;
        if (!link.dimension().equals(Level.OVERWORLD) || (crossDim && !isCrossDimensional(stack))) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.signal_lost"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            if (CampaignSiteTracker.isTerminalJammed(sp)) {
                sp.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.jammed")
                        .withStyle(ChatFormatting.RED), true);
                return InteractionResultHolder.fail(stack);
            }
            // 严守零区块强载：仅查主世界 SavedData 注册表，绝不调用 sl.getBlockEntity(link.pos())。
            if (HarborRegistrySavedData.findRecord(sl, link.pos()).isEmpty()) {
                sp.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.offline"), true);
                return InteractionResultHolder.fail(stack);
            }
            HarborFacilityOpener.openFacility(sp, HarborFacilityType.ADMIRALTY, link.pos(), link.pos(), true);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (isCrossDimensional(stack)) {
            tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.cross_dimensional")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
        if (link != null) {
            BlockPos pos = link.pos();
            tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.bound",
                    pos.getX(), pos.getY(), pos.getZ()).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.use_hint").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.unbound").withStyle(ChatFormatting.YELLOW));
        }
    }
}
