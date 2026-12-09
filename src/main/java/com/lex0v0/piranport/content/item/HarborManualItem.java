package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.domain.guide.GuideChapterId;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 《港区指南》物品本体：支持预设默认打开章节组件，客户端由注册回调打开纯海军终端 Screen，保持专用服务器零客户端依赖。
public final class HarborManualItem extends Item {
    private static volatile Consumer<@Nullable GuideChapterId> clientOpenHandler = chapter -> {};
    private static volatile @Nullable Consumer<List<Component>> keyHintAppender;

    public HarborManualItem(Properties properties) {
        super(properties);
    }

    public static void setClientHandlers(Consumer<@Nullable GuideChapterId> openHandler,
                                         @Nullable Consumer<List<Component>> hintAppender) {
        clientOpenHandler = openHandler == null ? chapter -> {} : openHandler;
        keyHintAppender = hintAppender;
    }

    public static ItemStack createWithPresetChapter(@Nullable GuideChapterId chapter) {
        ItemStack stack = new ItemStack(ModItems.HARBOR_MANUAL.get());
        if (chapter != null) {
            stack.set(ModDataComponents.GUIDE_PRESET_CHAPTER.get(), chapter.id());
        }
        return stack;
    }

    public static @Nullable GuideChapterId presetChapter(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String raw = stack.get(ModDataComponents.GUIDE_PRESET_CHAPTER.get());
        return GuideChapterId.byId(raw);
    }

    public static void openClientGuide(@Nullable GuideChapterId initialChapter) {
        clientOpenHandler.accept(initialChapter);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            clientOpenHandler.accept(presetChapter(stack));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        GuideChapterId preset = presetChapter(stack);
        if (preset != null) {
            tooltip.add(Component.translatable("tooltip.piranport.harbor_manual.preset",
                            Component.translatable(preset.titleKey()))
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.translatable("tooltip.piranport.harbor_manual.hint")
                    .withStyle(ChatFormatting.AQUA));
        }
        Consumer<List<Component>> appender = keyHintAppender;
        if (appender != null) {
            appender.accept(tooltip);
        }
    }
}
