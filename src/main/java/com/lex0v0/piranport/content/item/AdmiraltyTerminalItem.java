package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.content.harbor.HarborFacilityOpener;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyLink;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import org.jetbrains.annotations.Nullable;

// 提督终端：以持久 harborId 为主键绑定主世界在册提督府（严禁复活已注销的无主状态旧港）；迁港后自动续连并刷新缓存坐标与名称。
public final class AdmiraltyTerminalItem extends Item {
    public AdmiraltyTerminalItem(Properties properties) {
        super(properties);
    }

    public static boolean isCrossDimensional(ItemStack stack) {
        return stack != null && Boolean.TRUE.equals(stack.get(ModDataComponents.TERMINAL_CROSS_DIMENSIONAL.get()));
    }

    // 仅扫描主背包与副手（绝不递归潜影盒/舰舱），供雷达海图收集玩家可见的已绑定母港。
    public static Set<UUID> collectLinkedHarborIds(Player player) {
        if (player == null) return Set.of();
        Set<UUID> ids = new LinkedHashSet<>();
        var inv = player.getInventory();
        for (ItemStack stack : inv.items) {
            addLinkIfPresent(stack, ids);
        }
        for (ItemStack stack : inv.offhand) {
            addLinkIfPresent(stack, ids);
        }
        return ids;
    }

    private static void addLinkIfPresent(ItemStack stack, Set<UUID> ids) {
        if (stack.getItem() instanceof AdmiraltyTerminalItem) {
            AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
            if (link != null && link.dimension().equals(Level.OVERWORLD)) {
                ids.add(link.harborId());
            }
        }
    }

    public static boolean hasBindingToHarbor(Player player, @Nullable UUID harborId, boolean requireCrossDimensional) {
        if (player == null || harborId == null) return false;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof AdmiraltyTerminalItem) {
                AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
                if (link != null && link.dimension().equals(Level.OVERWORLD) && link.harborId().equals(harborId)) {
                    if (!requireCrossDimensional || isCrossDimensional(stack)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean hasBindingTo(Player player, BlockPos admiraltyPos, boolean requireCrossDimensional) {
        if (player == null || admiraltyPos == null) return false;
        if (player.level() instanceof ServerLevel sl) {
            var rec = HarborRegistrySavedData.findRecord(sl, admiraltyPos).orElse(null);
            if (rec != null) {
                return hasBindingToHarbor(player, rec.harborId(), requireCrossDimensional);
            }
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof AdmiraltyTerminalItem) {
                AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
                if (link != null && link.dimension().equals(Level.OVERWORLD) && link.lastKnownPos().equals(admiraltyPos)) {
                    if (!requireCrossDimensional || isCrossDimensional(stack)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean hasBindingTo(Player player, BlockPos admiraltyPos) {
        return hasBindingTo(player, admiraltyPos, false);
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
            return com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.handleTerminalUseOn(context);
        }
        BlockPos pos = AdmiraltyBlock.resolveAnchorPos(clickedState, clickedPos);
        if (level.dimension() != Level.OVERWORLD) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.overworld_only"), true);
            }
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide && level instanceof ServerLevel sl) {
            // 严禁为已注销的无主状态旧港自动补登记复活！
            var recOpt = HarborRegistrySavedData.findRecord(sl, pos);
            if (recOpt.isEmpty()) {
                if (!player.isSpectator()) {
                    AdmiraltyBlock.breakAndDropClean(sl, pos);
                }
                player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
                return InteractionResult.FAIL;
            }
            var rec = recOpt.get();
            if (!com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.canBindTerminal(rec, player)) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
                return InteractionResult.FAIL;
            }
            ItemStack stack = context.getItemInHand();
            stack.set(ModDataComponents.ADMIRALTY_LINK.get(),
                    new AdmiraltyLink(Level.OVERWORLD, rec.harborId(), rec.admiraltyPos(), rec.customName()));
            sl.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 1.35F);
            player.displayClientMessage(Component.translatable(
                    "message.piranport.admiralty_terminal.bound", pos.getX(), pos.getY(), pos.getZ()), true);
            if (player instanceof ServerPlayer sp) {
                com.lex0v0.piranport.network.ExpeditionNetworking.sendOverlayTo(
                        sp, com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.buildOverlayPayload(sl, rec));
            }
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
            // 按 harborId 解析当前在册坐标（零区块强载，搬迁自动续连且旧址新港绝不串连）。
            var recOpt = HarborRegistrySavedData.findByHarborId(sl, link.harborId());
            if (recOpt.isEmpty()) {
                sp.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.offline"), true);
                return InteractionResultHolder.fail(stack);
            }
            var rec = recOpt.get();
            AdmiraltyLink refreshed = link.withRefreshed(rec.admiraltyPos(), rec.customName());
            if (refreshed != link) {
                stack.set(ModDataComponents.ADMIRALTY_LINK.get(), refreshed);
            }
            HarborFacilityOpener.openFacility(sp, HarborFacilityType.ADMIRALTY, rec.admiraltyPos(), rec.admiraltyPos(), true);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        boolean crossDim = isCrossDimensional(stack);
        AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
        if (link != null) {
            BlockPos pos = link.lastKnownPos();
            if (!link.cachedName().isEmpty()) {
                tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.bound_named",
                        link.cachedName(), pos.getX(), pos.getY(), pos.getZ()).withStyle(ChatFormatting.AQUA));
            } else {
                tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.bound",
                        pos.getX(), pos.getY(), pos.getZ()).withStyle(ChatFormatting.AQUA));
            }
            tooltip.add(Component.translatable(crossDim
                    ? "tooltip.piranport.admiralty_terminal.cross_dimensional"
                    : "tooltip.piranport.admiralty_terminal.use_hint")
                    .withStyle(crossDim ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        } else {
            if (crossDim) {
                tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.cross_dimensional")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            tooltip.add(Component.translatable("tooltip.piranport.admiralty_terminal.unbound").withStyle(ChatFormatting.YELLOW));
        }
    }
}
