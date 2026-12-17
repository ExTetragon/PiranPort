package com.lex0v0.piranport.content.item.harbor;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.network.payload.OpenHarborDeregisterConfirmPayload;
import com.lex0v0.piranport.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayer;

// 提督府方块物品：落块前拦截假人放置、既有港区范围互斥与单玩家限港上限（超限时弹出轻量 ConfirmScreen 注销旧港，不与落块耦合）。
public final class AdmiraltyBlockItem extends BlockItem {
    public AdmiraltyBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Level level = context.getLevel();
        if (!level.isClientSide && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            Player player = context.getPlayer();
            if (player instanceof FakePlayer) {
                return InteractionResult.FAIL;
            }
            BlockPos pos = context.getClickedPos();
            HarborRegistrySavedData reg = HarborRegistrySavedData.get(sl);
            if (reg.isPlacementBlocked(pos)) {
                if (player != null) {
                    player.displayClientMessage(Component.translatable("message.piranport.admiralty.placement_overlap")
                            .withStyle(ChatFormatting.RED), true);
                }
                return InteractionResult.FAIL;
            }
            int max = Config.MAX_ADMIRALTIES_PER_PLAYER.get();
            if (player instanceof ServerPlayer sp && max > 0) {
                int owned = reg.ownedCount(sp.getUUID());
                if (owned >= max) {
                    if (sp.isCreative()) {
                        sp.displayClientMessage(Component.translatable(
                                "message.piranport.admiralty.creative_limit_bypass", owned + 1, max)
                                .withStyle(ChatFormatting.YELLOW), true);
                    } else {
                        List<HarborRegistrySavedData.HarborRecord> list = reg.ownedHarbors(sp.getUUID());
                        if (list.size() == 1) {
                            var old = list.getFirst();
                            String oldName = old.customName().isEmpty()
                                    ? Component.translatable("gui.piranport.admiralty.default_name").getString()
                                    : old.customName();
                            int bound = HarborLogisticsSavedData.get(sl).nodes(old.harborId()).size();
                            sp.displayClientMessage(Component.translatable(
                                    "message.piranport.admiralty.limit_reached_single", owned, max, oldName)
                                    .withStyle(ChatFormatting.YELLOW), true);
                            NpcNetworking.sendDeregisterPrompt(sp, new OpenHarborDeregisterConfirmPayload(
                                    old.harborId(), old.customName(), owned, max, bound, false));
                        } else {
                            sp.displayClientMessage(Component.translatable(
                                    "message.piranport.admiralty.limit_reached_multi", owned, max)
                                    .withStyle(ChatFormatting.YELLOW), true);
                        }
                        return InteractionResult.FAIL;
                    }
                }
            }
        }
        return super.place(context);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        AdmiraltyStorageData storage = stack.get(ModDataComponents.ADMIRALTY_STORAGE.get());
        if (storage != null) {
            tooltip.add(Component.translatable("tooltip.piranport.admiralty.storage",
                    storage.harborLevel(),
                    Component.translatable("gui.piranport.admiralty.tier." + storage.harborLevel()),
                    storage.activeRadius()).withStyle(ChatFormatting.AQUA));
            if (storage.totalExpeditionsCompleted() > 0L || storage.totalFuelRefinedMb() > 0L) {
                tooltip.add(Component.translatable("gui.piranport.admiralty.infra_history",
                        storage.totalExpeditionsCompleted(),
                        storage.totalFuelRefinedMb()).withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
