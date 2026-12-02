package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

// 0.3.0 / 0.3.3 惰性深海传送门框架（完好与裂损共用）：空手提示缺少激活凭证；手持深海调谐密钥右键完好门框给出“密钥已就绪、深海维度待开放”专属反馈。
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
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive() || !stack.is(ModItems.ABYSSAL_TUNING_KEY.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            if (cracked) {
                player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.cracked"), true);
            } else {
                player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.key_ready"), true);
                level.playSound(null, pos, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 0.85F, 0.85F);
                if (level instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.PORTAL,
                            pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5,
                            18, 0.35, 0.25, 0.35, 0.12);
                }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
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
