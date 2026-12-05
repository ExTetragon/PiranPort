package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.content.decisive.DecisiveBeaconState;
import com.lex0v0.piranport.content.decisive.DecisiveClusterSavedData;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalCompanionPlacement;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 深渊共鸣核心方块（决战主岛星辉式悬空主晶）：仅战中或有未领宝库时保护本 1 格（周边普通方块全程自由拆建）；潜行查进度与副岛方位，右键领奖/开首克/投档案满配复战。
public final class DecisiveCommandBeaconBlock extends BaseEntityBlock {
    public static final MapCodec<DecisiveCommandBeaconBlock> CODEC = simpleCodec(DecisiveCommandBeaconBlock::new);
    public static final EnumProperty<DecisiveBeaconState> STATE = EnumProperty.create("state", DecisiveBeaconState.class);
    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

    public DecisiveCommandBeaconBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(STATE, DecisiveBeaconState.IDLE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STATE);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        DecisiveBeaconState st = state.getValue(STATE);
        int chance = st.isActive() ? 1 : 3;
        if (random.nextInt(chance) == 0) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double radius = 0.35 + random.nextDouble() * 0.45;
            double x = pos.getX() + 0.5 + Math.cos(angle) * radius;
            double y = pos.getY() + 0.05 + random.nextDouble() * 0.95;
            double z = pos.getZ() + 0.5 + Math.sin(angle) * radius;
            var particle = switch (st) {
                case ACTIVE -> ParticleTypes.FLAME;
                case ACTIVE_REMATCH -> ParticleTypes.WITCH;
                case CONQUERED -> ParticleTypes.END_ROD;
                case IDLE -> ParticleTypes.PORTAL;
            };
            level.addParticle(particle, x, y, z, 0.0, 0.02, 0.0);
        }
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DecisiveCommandBeaconBlockEntity(pos, state);
    }

    private static boolean isProtected(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.getValue(STATE).isActive()) {
            return true;
        }
        if (level instanceof ServerLevel sl) {
            return CampaignRewardSavedData.get(sl).hasAnyPendingAtSite(pos, sl.getGameTime());
        }
        return false;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (!player.getAbilities().instabuild && isProtected(level, pos, state)) {
            return 0.0F;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                  BiConsumer<ItemStack, BlockPos> dropConsumer) {
        if (isProtected(level, pos, state)) {
            return;
        }
        super.onExplosionHit(state, level, pos, explosion, dropConsumer);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        // 1. 射控态硬穿透
        if (PlayerRiggingRules.isFireControlActive(player)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (hand != InteractionHand.MAIN_HAND) {
            return ItemInteractionResult.CONSUME;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return ItemInteractionResult.CONSUME;
        }
        if (!(sl.getBlockEntity(pos) instanceof DecisiveCommandBeaconBlockEntity be)) {
            return ItemInteractionResult.CONSUME;
        }

        be.syncWithSavedData(sl);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);

        // 2. 潜行只读查询（含 Sub-A/B/C 削弱状态、是否攻克、待领宝库与零区块加载的副岛方位距离）
        if (player.isShiftKeyDown()) {
            sendClusterStatus(sl, pos, be, sp, rewardData);
            return ItemInteractionResult.CONSUME;
        }

        // 3. 优先领取本人待领决战宝库奖励
        if (rewardData.hasPendingForPlayer(pos, sp.getUUID(), sl.getGameTime())) {
            CampaignRewardSavedData.ClaimResult claim = rewardData.claimAllForPlayerAtSite(sl, pos, sp);
            if (claim.claimedAny()) {
                sl.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.95F, 1.15F);
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5,
                        16, 0.55, 0.45, 0.55, 0.05);
                sp.displayClientMessage(Component.translatable("message.piranport.decisive.reward_claimed",
                        claim.totalMeritMedals()).withStyle(ChatFormatting.GOLD), true);
                if (claim.grantedFirstCoilgun()) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.first_coilgun_claimed")
                            .withStyle(ChatFormatting.AQUA));
                } else if (claim.bonusCoilguns() > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.bonus_coilgun_claimed",
                            claim.bonusCoilguns()).withStyle(ChatFormatting.AQUA));
                }
                if (claim.legendaryCores() > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.decisive.legendary_core_claimed",
                            claim.legendaryCores()).withStyle(ChatFormatting.LIGHT_PURPLE));
                }
            }
            return ItemInteractionResult.CONSUME;
        }

        // 4. 交战中提示进度
        if (be.beaconState().isActive()) {
            sp.displayClientMessage(DecisiveBattleTracker.describeActiveProgress(sl, pos), true);
            return ItemInteractionResult.CONSUME;
        }

        boolean conquered = DecisiveClusterSavedData.get(sl).isConquered(be.clusterKey());
        if (!conquered) {
            // 5. 未攻克：免费直接开启首克决战
            DecisiveBattleTracker.StartOutcome outcome = DecisiveBattleTracker.tryStartBattle(sl, pos, be, sp, false);
            notifyStartOutcome(sl, pos, sp, outcome, false);
            return ItemInteractionResult.CONSUME;
        }

        // 6. 已攻克：需手持深海战报档案开启满配 0 削弱复战（成功刷出后原子扣票，零吞票）
        InteractionHand archiveHand = findCombatArchiveHand(sp);
        if (archiveHand == null) {
            sp.displayClientMessage(Component.translatable("message.piranport.decisive.conquered_need_archive")
                    .withStyle(ChatFormatting.AQUA), true);
            return ItemInteractionResult.CONSUME;
        }
        DecisiveBattleTracker.StartOutcome outcome = DecisiveBattleTracker.tryStartBattle(sl, pos, be, sp, true);
        if (outcome == DecisiveBattleTracker.StartOutcome.STARTED && !sp.getAbilities().instabuild) {
            sp.getItemInHand(archiveHand).shrink(1);
        }
        notifyStartOutcome(sl, pos, sp, outcome, true);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (PlayerRiggingRules.isFireControlActive(player)) {
            return InteractionResult.PASS;
        }
        return useItemOn(ItemStack.EMPTY, state, level, pos, player, InteractionHand.MAIN_HAND, hitResult).result();
    }

    private static void notifyStartOutcome(ServerLevel sl, BlockPos pos, ServerPlayer sp,
                                           DecisiveBattleTracker.StartOutcome outcome, boolean rematch) {
        if (outcome == DecisiveBattleTracker.StartOutcome.STARTED) {
            sl.playSound(null, pos,
                    rematch ? SoundEvents.RAID_HORN.value() : SoundEvents.BEACON_ACTIVATE,
                    SoundSource.BLOCKS, 1.0F, rematch ? 0.85F : 0.95F);
        } else if (outcome == DecisiveBattleTracker.StartOutcome.PEACEFUL) {
            sp.displayClientMessage(Component.translatable("message.piranport.decisive.peaceful_blocked")
                    .withStyle(ChatFormatting.RED), true);
        } else if (outcome == DecisiveBattleTracker.StartOutcome.SPAWN_FAILED) {
            sp.displayClientMessage(Component.translatable("message.piranport.decisive.spawn_failed")
                    .withStyle(ChatFormatting.RED), true);
        } else {
            sp.displayClientMessage(DecisiveBattleTracker.describeActiveProgress(sl, pos), true);
        }
    }

    private static @Nullable InteractionHand findCombatArchiveHand(Player player) {
        if (player.getMainHandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static void sendClusterStatus(ServerLevel sl, BlockPos pos, DecisiveCommandBeaconBlockEntity be,
                                          ServerPlayer sp, CampaignRewardSavedData rewardData) {
        long clusterKey = be.clusterKey();
        DecisiveClusterSavedData.ClusterState st = DecisiveClusterSavedData.get(sl).stateOf(clusterKey);
        int pending = rewardData.pendingCountForPlayer(pos, sp.getUUID(), sl.getGameTime());

        sp.sendSystemMessage(Component.translatable(
                st.conquered() ? "message.piranport.decisive.inspect_header_conquered" : "message.piranport.decisive.inspect_header",
                st.weakenedCount(), pending
        ).withStyle(ChatFormatting.GOLD));

        int mainCx = DecisiveClusterMath.unpackMainChunkX(clusterKey);
        int mainCz = DecisiveClusterMath.unpackMainChunkZ(clusterKey);
        AbyssalCompanionPlacement cfg = AbyssalCompanionPlacement.findRegistered(sl.registryAccess());
        int ringMin = cfg != null ? cfg.ringMinChunks() : DecisiveClusterMath.DEFAULT_RING_MIN_CHUNKS;
        int ringMax = cfg != null ? cfg.ringMaxChunks() : DecisiveClusterMath.DEFAULT_RING_MAX_CHUNKS;
        List<DecisiveClusterMath.SubIslandAnchor> anchors = DecisiveClusterMath.computeSubIslandChunks(
                sl.getSeed(), mainCx, mainCz, ringMin, ringMax);
        for (DecisiveClusterMath.SubIslandAnchor anchor : anchors) {
            DecisiveSubNodeType node = anchor.nodeType();
            boolean destroyed = st.isWeakened(node);
            int subX = (anchor.chunkX() << 4) + 8;
            int subZ = (anchor.chunkZ() << 4) + 8;
            int dx = subX - pos.getX();
            int dz = subZ - pos.getZ();
            int dist = (int) Math.round(DecisiveClusterMath.horizontalDistanceBlocks(dx, dz));
            String compassKey = DecisiveClusterMath.compassKey(dx, dz);
            sp.sendSystemMessage(Component.translatable(
                    destroyed ? "message.piranport.decisive.inspect_sub_destroyed" : "message.piranport.decisive.inspect_sub_active",
                    Component.translatable(node.displayNameKey()),
                    Component.translatable(compassKey),
                    dist
            ).withStyle(destroyed ? ChatFormatting.GRAY : ChatFormatting.AQUA));
        }
    }
}
