package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 海域/深渊共鸣核心方块共享基类：统一射控右键穿透、主手单次裁决、潜行只读查询、战中/待领奖破坏与爆炸保护及领奖/开战声效。
public abstract class AbstractResonanceCoreBlock<BE extends BlockEntity> extends BaseEntityBlock {
    private final Class<BE> blockEntityClass;
    private final VoxelShape shape;

    protected AbstractResonanceCoreBlock(BlockBehaviour.Properties properties, Class<BE> blockEntityClass, VoxelShape shape) {
        super(properties);
        this.blockEntityClass = blockEntityClass;
        this.shape = shape;
    }

    protected abstract boolean isStateActive(BlockState state);
    protected abstract void prepareOnInteract(ServerLevel level, BlockPos pos, BE be);
    protected abstract void sendInspectStatus(ServerLevel level, BlockPos pos, BE be, ServerPlayer player, CampaignRewardSavedData rewardData);
    protected abstract void onRewardClaimed(ServerLevel level, BlockPos pos, ServerPlayer player, CampaignRewardSavedData.ClaimResult claim);
    protected abstract void handleCoreInteraction(ServerLevel level, BlockPos pos, BE be, ServerPlayer player);
    protected boolean forwardEmptyHandUse() { return false; }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    protected boolean isProtected(BlockGetter level, BlockPos pos, BlockState state) {
        if (isStateActive(state)) return true;
        return level instanceof ServerLevel sl
                && CampaignRewardSavedData.get(sl).hasAnyPendingAtSite(pos, sl.getGameTime());
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (!player.getAbilities().instabuild && isProtected(level, pos, state)) return 0.0F;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                  BiConsumer<ItemStack, BlockPos> dropConsumer) {
        if (isProtected(level, pos, state)) return;
        super.onExplosionHit(state, level, pos, explosion, dropConsumer);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (PlayerRiggingRules.isFireControlActive(player)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (hand != InteractionHand.MAIN_HAND) return ItemInteractionResult.CONSUME;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return ItemInteractionResult.CONSUME;
        }
        BlockEntity raw = sl.getBlockEntity(pos);
        if (!blockEntityClass.isInstance(raw)) return ItemInteractionResult.CONSUME;
        BE be = blockEntityClass.cast(raw);

        prepareOnInteract(sl, pos, be);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);
        if (player.isShiftKeyDown()) {
            sendInspectStatus(sl, pos, be, sp, rewardData);
            return ItemInteractionResult.CONSUME;
        }
        if (rewardData.hasPendingForPlayer(pos, sp.getUUID(), sl.getGameTime())) {
            CampaignRewardSavedData.ClaimResult claim = rewardData.claimAllForPlayerAtSite(sl, pos, sp);
            if (claim.claimedAny()) onRewardClaimed(sl, pos, sp, claim);
            return ItemInteractionResult.CONSUME;
        }
        handleCoreInteraction(sl, pos, be, sp);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (PlayerRiggingRules.isFireControlActive(player)) return InteractionResult.PASS;
        return forwardEmptyHandUse()
                ? useItemOn(ItemStack.EMPTY, state, level, pos, player, InteractionHand.MAIN_HAND, hitResult).result()
                : InteractionResult.CONSUME;
    }

    public static @Nullable InteractionHand findCombatArchiveHand(Player player) {
        if (player.getMainHandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) return InteractionHand.MAIN_HAND;
        if (player.getOffhandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) return InteractionHand.OFF_HAND;
        return null;
    }

    protected static void spawnAmbientOrbitParticle(Level level, BlockPos pos, RandomSource random,
                                                    int chance, double minR, double spanR,
                                                    double minY, double spanY, double vy, ParticleOptions particle) {
        if (random.nextInt(chance) != 0) return;
        double angle = random.nextDouble() * Math.PI * 2.0;
        double radius = minR + random.nextDouble() * spanR;
        level.addParticle(particle,
                pos.getX() + 0.5 + Math.cos(angle) * radius,
                pos.getY() + minY + random.nextDouble() * spanY,
                pos.getZ() + 0.5 + Math.sin(angle) * radius,
                0.0, vy, 0.0);
    }

    protected static void playRewardClaimEffects(ServerLevel sl, BlockPos pos, float volume,
                                                 double yOffset, int count, double spreadXZ, double spreadY) {
        sl.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, volume, 1.15F);
        sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                pos.getX() + 0.5, pos.getY() + yOffset, pos.getZ() + 0.5,
                count, spreadXZ, spreadY, spreadXZ, 0.05);
    }

    protected static void playStartSound(ServerLevel sl, BlockPos pos, boolean enhanced, float basePitch) {
        sl.playSound(null, pos,
                enhanced ? SoundEvents.RAID_HORN.value() : SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, 1.0F, enhanced ? 0.85F : basePitch);
    }
}
