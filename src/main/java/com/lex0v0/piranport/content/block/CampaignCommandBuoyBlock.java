package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignPhase;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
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
import net.minecraft.world.entity.LivingEntity;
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

// 海域共鸣核心方块（星辉式悬空水晶）：零 GUI 双手统一右键交互、射控穿透、持物潜行只读查询及战中/待领奖爆炸保护。
public final class CampaignCommandBuoyBlock extends BaseEntityBlock {
    public static final MapCodec<CampaignCommandBuoyBlock> CODEC = simpleCodec(CampaignCommandBuoyBlock::new);
    public static final EnumProperty<CampaignPhase> PHASE = EnumProperty.create("phase", CampaignPhase.class);
    private static final VoxelShape SHAPE = Block.box(3.0, 1.0, 3.0, 13.0, 15.0, 13.0);

    public CampaignCommandBuoyBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PHASE, CampaignPhase.IDLE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PHASE);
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
        CampaignPhase phase = state.getValue(PHASE);
        int chance = phase.isActive() ? 2 : (phase == CampaignPhase.COOLDOWN ? 7 : 4);
        if (random.nextInt(chance) == 0) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double radius = 0.25 + random.nextDouble() * 0.35;
            double x = pos.getX() + 0.5 + Math.cos(angle) * radius;
            double y = pos.getY() + 0.15 + random.nextDouble() * 0.75;
            double z = pos.getZ() + 0.5 + Math.sin(angle) * radius;
            var particle = switch (phase) {
                case ACTIVE -> ParticleTypes.FLAME;
                case ACTIVE_OMINOUS -> ParticleTypes.WITCH;
                case COOLDOWN -> ParticleTypes.ENCHANT;
                case IDLE -> ParticleTypes.END_ROD;
            };
            level.addParticle(particle, x, y, z, 0.0, 0.015, 0.0);
        }
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CampaignCommandBuoyBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof CampaignCommandBuoyBlockEntity be) {
            be.ensureDefaultCampaignForDimension();
        }
    }

    private static boolean isProtected(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.getValue(PHASE).isActive()) {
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
        // 1. 射控态硬穿透：把右键完整让给光学瞄准放大。
        if (PlayerRiggingRules.isFireControlActive(player)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // 单次交互仅在主手入口统一裁决双手状态，杜绝主副手重复触发或误开普通场。
        if (hand != InteractionHand.MAIN_HAND) {
            return ItemInteractionResult.CONSUME;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return ItemInteractionResult.CONSUME;
        }
        if (!(sl.getBlockEntity(pos) instanceof CampaignCommandBuoyBlockEntity be)) {
            return ItemInteractionResult.CONSUME;
        }

        be.ensureDefaultCampaignForDimension();
        be.syncPhaseWithClock(sl);
        CampaignRewardSavedData rewardData = CampaignRewardSavedData.get(sl);

        // 2. 潜行只读查询（兼容持物潜行）：永不开战、不扣物品、不触发贴脸放方块。
        if (player.isShiftKeyDown()) {
            sendSiteStatus(sl, pos, be, sp, rewardData);
            return ItemInteractionResult.CONSUME;
        }

        // 3. 优先结算本站点该玩家全部未过期待领奖励（与当前站是否冷却/重开完全解耦）。
        if (rewardData.hasPendingForPlayer(pos, sp.getUUID(), sl.getGameTime())) {
            CampaignRewardSavedData.ClaimResult claim = rewardData.claimAllForPlayerAtSite(sl, pos, sp);
            if (claim.claimedAny()) {
                sl.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.9F, 1.15F);
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        pos.getX() + 0.5, pos.getY() + 1.3, pos.getZ() + 0.5,
                        14, 0.5, 0.4, 0.5, 0.05);
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.reward_claimed",
                        claim.totalTickets()).withStyle(ChatFormatting.GOLD), true);
                if (claim.grantedFirstRelayCore()) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.campaign.first_relay_core_claimed")
                            .withStyle(ChatFormatting.AQUA));
                } else if (claim.bonusRelayCores() > 0) {
                    sp.sendSystemMessage(Component.translatable("message.piranport.campaign.bonus_relay_core_claimed",
                            claim.bonusRelayCores()).withStyle(ChatFormatting.AQUA));
                }
            }
            return ItemInteractionResult.CONSUME;
        }

        CampaignPhase phase = be.phase();
        // 4. 冷却态提示与海图引导。
        if (phase == CampaignPhase.COOLDOWN) {
            long remSec = Math.max(1L, (be.remainingCooldownTicks(sl.getGameTime()) + 19L) / 20L);
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.on_cooldown",
                    formatMmSs(remSec)).withStyle(ChatFormatting.YELLOW), true);
            return ItemInteractionResult.CONSUME;
        }

        // 5. 作战态提示当前波次进度。
        if (phase.isActive()) {
            sp.displayClientMessage(CampaignSiteTracker.describeActiveProgress(sl, pos), true);
            return ItemInteractionResult.CONSUME;
        }

        // 6. IDLE 态双手统一单次判定深海战报档案（主手优先，副手其次；和平拦截与首波预检均在提交前完成，绝不吞票）。
        InteractionHand archiveHand = findCombatArchiveHand(sp);
        CampaignSiteTracker.StartOutcome outcome = CampaignSiteTracker.tryStartCampaign(
                sl, pos, be, sp, archiveHand != null);
        if (outcome == CampaignSiteTracker.StartOutcome.STARTED) {
            if (archiveHand != null && !sp.getAbilities().instabuild) {
                sp.getItemInHand(archiveHand).shrink(1);
            }
            sl.playSound(null, pos,
                    archiveHand != null ? SoundEvents.RAID_HORN.value() : SoundEvents.BEACON_ACTIVATE,
                    SoundSource.BLOCKS, 1.0F, archiveHand != null ? 0.85F : 1.0F);
        } else if (outcome == CampaignSiteTracker.StartOutcome.BLOCKED_TERRAIN) {
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.spawn_blocked")
                    .withStyle(ChatFormatting.RED), true);
        } else if (outcome == CampaignSiteTracker.StartOutcome.PEACEFUL) {
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.peaceful_blocked")
                    .withStyle(ChatFormatting.RED), true);
        } else {
            sp.displayClientMessage(CampaignSiteTracker.describeActiveProgress(sl, pos), true);
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (PlayerRiggingRules.isFireControlActive(player)) {
            return InteractionResult.PASS;
        }
        return InteractionResult.CONSUME;
    }

    public static @Nullable InteractionHand findCombatArchiveHand(Player player) {
        if (player.getMainHandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().is(ModItems.ABYSSAL_COMBAT_ARCHIVE.get())) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static void sendSiteStatus(ServerLevel sl, BlockPos pos, CampaignCommandBuoyBlockEntity be,
                                       ServerPlayer sp, CampaignRewardSavedData rewardData) {
        Optional<SeaCampaignDefinition> defOpt = be.resolveDefinition();
        Component title = defOpt.map(d -> Component.translatable(d.titleKey()))
                .orElseGet(() -> Component.translatable(be.displayTitleKey()));
        Component affix = defOpt.map(d -> Component.translatable(d.ominousAffix().titleKey()))
                .orElseGet(() -> Component.literal("-"));
        boolean firstCleared = be.hasFirstCleared(sp.getUUID());
        int pendingCount = rewardData.pendingCountForPlayer(pos, sp.getUUID(), sl.getGameTime());
        long remSec = (be.remainingCooldownTicks(sl.getGameTime()) + 19L) / 20L;

        Component statusLine;
        if (be.phase().isActive()) {
            statusLine = CampaignSiteTracker.describeActiveProgress(sl, pos);
        } else if (be.phase() == CampaignPhase.COOLDOWN) {
            statusLine = Component.translatable("message.piranport.campaign.status_cooldown", formatMmSs(remSec));
        } else {
            statusLine = Component.translatable("message.piranport.campaign.status_idle");
        }

        Component summary = Component.translatable(
                "message.piranport.campaign.inspect",
                title,
                statusLine,
                affix,
                Component.translatable(firstCleared
                        ? "message.piranport.campaign.first_clear_done"
                        : "message.piranport.campaign.first_clear_ready"),
                pendingCount
        ).withStyle(ChatFormatting.AQUA);
        sp.displayClientMessage(summary, true);
        sp.sendSystemMessage(summary);
    }

    public static String formatMmSs(long totalSeconds) {
        long clamped = Math.max(0L, totalSeconds);
        long minutes = clamped / 60L;
        long seconds = clamped % 60L;
        return String.format("%02d:%02d", minutes, seconds);
    }
}
