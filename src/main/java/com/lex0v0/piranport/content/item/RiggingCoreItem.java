package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.menu.RiggingMenu;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

// 核心物品的默认名称、简洁说明、配置门控右键开窗及身份无关的掉落物保护。
public final class RiggingCoreItem extends Item {
    public static final int NAME_COLOR = 0x6699FF;
    public RiggingCoreItem(Properties properties) { super(properties); }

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
        if (!level.isClientSide && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            ItemStack stack = context.getItemInHand();
            var defOpt = RiggingCoreRules.definition(stack);
            if (RiggingCoreRules.status(stack) != RiggingCoreRules.IdentityStatus.VALID || defOpt.isEmpty()) {
                sp.displayClientMessage(Component.translatable("message.piranport.admiralty.invalid_core"), true);
                return InteractionResult.FAIL;
            }
            if (sl.getBlockEntity(pos) instanceof AdmiraltyBlockEntity be) {
                be.appointSecretary(sl, defOpt.get().id(), sp);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.FAIL;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!Config.ALLOW_CORE_RIGHT_CLICK_OPEN.get() || player.isShiftKeyDown() || !player.isAlive() || player.isSpectator()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            RiggingMenu.open(serverPlayer, RiggingMenu.Tab.ARMAMENT);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
    @Override public Component getName(ItemStack stack) {
        var shipOpt = RiggingCoreRules.definition(stack);
        if (shipOpt.isPresent()) {
            var ship = shipOpt.get();
            return Component.translatable(ship.translationKey()).withStyle(style -> style.withColor(ship.tier().colorRgb()));
        }
        return Component.translatable(RiggingCoreRules.status(stack) == RiggingCoreRules.IdentityStatus.MISSING
                ? "item.piranport.rigging_core.uninitialized" : "item.piranport.rigging_core.unknown")
                .withStyle(style -> style.withColor(NAME_COLOR));
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var shipOpt = RiggingCoreRules.definition(stack);
        shipOpt.ifPresent(ship -> {
            var tier = ship.tier();
            lines.add(Component.literal(tier.starString() + " ")
                    .append(Component.translatable(tier.translationKey()))
                    .withStyle(style -> style.withColor(tier.colorRgb())));
        });
        lines.add(Component.translatable("item.piranport.rigging_core").withStyle(ChatFormatting.GRAY));
        shipOpt.ifPresent(ship -> {
            int prof = RiggingCoreRules.getProficiency(stack);
            var tactics = RiggingCoreRules.tactics(stack);
            if (prof > 0 || !tactics.equippedTactics().isEmpty() || tactics.activeTraining().isPresent()) {
                int pTier = com.lex0v0.piranport.domain.rigging.CoreTacticMath.proficiencyTier(prof);
                String badgeKey = pTier >= 2 ? "tooltip.piranport.core.proficiency_ace"
                        : (pTier == 1 ? "tooltip.piranport.core.proficiency_elite" : "tooltip.piranport.core.proficiency_normal");
                ChatFormatting badgeColor = pTier >= 2 ? ChatFormatting.GOLD : (pTier == 1 ? ChatFormatting.AQUA : ChatFormatting.GRAY);
                lines.add(Component.translatable(badgeKey, prof, com.lex0v0.piranport.domain.rigging.CoreTacticMath.PROFICIENCY_MAX)
                        .withStyle(badgeColor));
                if (!tactics.equippedTactics().isEmpty()) {
                    net.minecraft.network.chat.MutableComponent joined = Component.empty();
                    for (int i = 0; i < tactics.equippedTactics().size(); i++) {
                        if (i > 0) joined.append(Component.literal(" / "));
                        var tid = tactics.equippedTactics().get(i);
                        joined.append(Component.translatable("tactic.piranport." + tid.getPath()));
                    }
                    lines.add(Component.translatable("tooltip.piranport.core.equipped_tactics", joined)
                            .withStyle(ChatFormatting.GREEN));
                }
                tactics.activeTraining().ifPresent(tr -> {
                    int pct = Math.round(tr.progress() / 10.0F);
                    lines.add(Component.translatable("tooltip.piranport.core.active_training",
                            Component.translatable("tactic.piranport." + tr.tacticId().getPath()), pct)
                            .withStyle(ChatFormatting.YELLOW));
                });
            }
        });
    }
    @Override public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL);
    }
    @Override public int getEntityLifespan(ItemStack stack, Level level) { return Integer.MAX_VALUE; }
    @Override public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        entity.setUnlimitedLifetime();
        return false;
    }
}
