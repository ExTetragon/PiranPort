package com.lex0v0.piranport.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

// 0.3.0 惰性深海传送门框架（完好与裂损共用）：空手非潜行右键提示缺少共鸣核心，暂不开启跨维传送。
public class AbyssalPortalFrameBlock extends Block {
    private final boolean cracked;

    public AbyssalPortalFrameBlock(Properties properties, boolean cracked) {
        super(properties);
        this.cracked = cracked;
    }

    public boolean isCracked() {
        return cracked;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            String key = cracked
                    ? "message.piranport.abyssal_portal_frame.cracked"
                    : "message.piranport.abyssal_portal_frame.dormant";
            player.displayClientMessage(Component.translatable(key), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
