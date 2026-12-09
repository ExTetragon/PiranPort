package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignPhase;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 海域共鸣核心方块（星辉式悬空水晶）：零 GUI 双手统一右键交互、射控穿透、持物潜行只读查询及战中/待领奖爆炸保护。
public final class CampaignCommandBuoyBlock extends AbstractResonanceCoreBlock<CampaignCommandBuoyBlockEntity> {
    public static final MapCodec<CampaignCommandBuoyBlock> CODEC = simpleCodec(CampaignCommandBuoyBlock::new);
    public static final EnumProperty<CampaignPhase> PHASE = EnumProperty.create("phase", CampaignPhase.class);
    private static final VoxelShape SHAPE = Block.box(3.0, 1.0, 3.0, 13.0, 15.0, 13.0);

    public CampaignCommandBuoyBlock(BlockBehaviour.Properties properties) {
        super(properties, CampaignCommandBuoyBlockEntity.class, SHAPE);
        registerDefaultState(stateDefinition.any().setValue(PHASE, CampaignPhase.IDLE));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(PHASE); }
    @Override protected boolean isStateActive(BlockState state) { return state.getValue(PHASE).isActive(); }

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

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        CampaignPhase phase = state.getValue(PHASE);
        int chance = phase.isActive() || phase.isExtraWaveOffered() ? 2 : (phase == CampaignPhase.COOLDOWN ? 7 : 4);
        var particle = switch (phase) {
            case ACTIVE -> ParticleTypes.FLAME;
            case ACTIVE_OMINOUS -> ParticleTypes.WITCH;
            case EXTRA_WAVE_OFFERED, IDLE -> ParticleTypes.END_ROD;
            case COOLDOWN -> ParticleTypes.ENCHANT;
        };
        spawnAmbientOrbitParticle(level, pos, random, chance, 0.25, 0.35, 0.15, 0.75, 0.015, particle);
    }

    @Override
    protected void prepareOnInteract(ServerLevel sl, BlockPos pos, CampaignCommandBuoyBlockEntity be) {
        be.ensureDefaultCampaignForDimension();
        be.syncPhaseWithClock(sl);
    }

    @Override
    protected void onRewardClaimed(ServerLevel sl, BlockPos pos, ServerPlayer sp, CampaignRewardSavedData.ClaimResult claim) {
        playRewardClaimEffects(sl, pos, 0.9F, 1.3, 14, 0.5, 0.4);
        sp.displayClientMessage(Component.translatable("message.piranport.campaign.reward_claimed",
                claim.totalTickets()).withStyle(ChatFormatting.GOLD), true);
        if (claim.grantedFirstRelayCore()) {
            sp.sendSystemMessage(Component.translatable("message.piranport.campaign.first_relay_core_claimed")
                    .withStyle(ChatFormatting.AQUA));
        } else if (claim.bonusRelayCores() > 0) {
            sp.sendSystemMessage(Component.translatable("message.piranport.campaign.bonus_relay_core_claimed",
                    claim.bonusRelayCores()).withStyle(ChatFormatting.AQUA));
        }
        if (sl.getBlockEntity(pos) instanceof CampaignCommandBuoyBlockEntity be
                && be.phase() == CampaignPhase.EXTRA_WAVE_OFFERED) {
            boolean nightOrAbyssal = com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions.isAbyssalWill(sl)
                    || com.lex0v0.piranport.domain.campaign.SeaEnvironmentMath.isOverworldNight(false, sl.getDayTime());
            Component pursueLabel = Component.translatable(
                    nightOrAbyssal ? "message.piranport.campaign.pursue_night_name" : "message.piranport.campaign.pursue_day_name");
            sp.sendSystemMessage(Component.translatable("message.piranport.campaign.pursue_ready_hint", pursueLabel)
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    @Override
    protected void handleCoreInteraction(ServerLevel sl, BlockPos pos, CampaignCommandBuoyBlockEntity be, ServerPlayer sp) {
        CampaignPhase phase = be.phase();
        if (phase == CampaignPhase.EXTRA_WAVE_OFFERED) {
            CampaignSiteTracker.StartOutcome outcome = CampaignSiteTracker.tryAcceptExtraWave(sl, pos, be, sp);
            if (outcome == CampaignSiteTracker.StartOutcome.STARTED) {
                playStartSound(sl, pos, true, 1.1F);
            } else if (outcome == CampaignSiteTracker.StartOutcome.BLOCKED_TERRAIN) {
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.spawn_blocked")
                        .withStyle(ChatFormatting.RED), true);
            } else if (outcome == CampaignSiteTracker.StartOutcome.PEACEFUL) {
                sp.displayClientMessage(Component.translatable("message.piranport.campaign.peaceful_blocked")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (phase == CampaignPhase.COOLDOWN) {
            long remSec = Math.max(1L, (be.remainingCooldownTicks(sl.getGameTime()) + 19L) / 20L);
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.on_cooldown",
                    formatMmSs(remSec)).withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        if (phase.isActive()) {
            sp.displayClientMessage(CampaignSiteTracker.describeActiveProgress(sl, pos), true);
            return;
        }
        InteractionHand archiveHand = findCombatArchiveHand(sp);
        CampaignSiteTracker.StartOutcome outcome = CampaignSiteTracker.tryStartCampaign(sl, pos, be, sp, archiveHand != null);
        if (outcome == CampaignSiteTracker.StartOutcome.STARTED) {
            if (archiveHand != null && !sp.getAbilities().instabuild) sp.getItemInHand(archiveHand).shrink(1);
            playStartSound(sl, pos, archiveHand != null, 1.0F);
        } else if (outcome == CampaignSiteTracker.StartOutcome.BLOCKED_TERRAIN) {
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.spawn_blocked")
                    .withStyle(ChatFormatting.RED), true);
        } else if (outcome == CampaignSiteTracker.StartOutcome.PEACEFUL) {
            sp.displayClientMessage(Component.translatable("message.piranport.campaign.peaceful_blocked")
                    .withStyle(ChatFormatting.RED), true);
        } else {
            sp.displayClientMessage(CampaignSiteTracker.describeActiveProgress(sl, pos), true);
        }
    }

    @Override
    protected void sendInspectStatus(ServerLevel sl, BlockPos pos, CampaignCommandBuoyBlockEntity be,
                                     ServerPlayer sp, CampaignRewardSavedData rewardData) {
        Optional<SeaCampaignDefinition> defOpt = be.resolveDefinition();
        Component title = defOpt.map(d -> Component.translatable(d.titleKey()))
                .orElseGet(() -> Component.translatable(be.displayTitleKey()));
        Component affix = defOpt.map(d -> Component.translatable(d.ominousAffix().titleKey()))
                .orElseGet(() -> Component.literal("-"));
        int pendingCount = rewardData.pendingCountForPlayer(pos, sp.getUUID(), sl.getGameTime());
        long remSec = (be.remainingCooldownTicks(sl.getGameTime()) + 19L) / 20L;
        Component statusLine = be.phase().isActive()
                ? CampaignSiteTracker.describeActiveProgress(sl, pos)
                : (be.phase() == CampaignPhase.EXTRA_WAVE_OFFERED
                        ? Component.translatable("message.piranport.campaign.status_pursue_offered")
                        : (be.phase() == CampaignPhase.COOLDOWN
                                ? Component.translatable("message.piranport.campaign.status_cooldown", formatMmSs(remSec))
                                : Component.translatable("message.piranport.campaign.status_idle")));
        Component summary = Component.translatable(
                "message.piranport.campaign.inspect",
                title, statusLine, affix,
                Component.translatable(be.hasFirstCleared(sp.getUUID())
                        ? "message.piranport.campaign.first_clear_done"
                        : "message.piranport.campaign.first_clear_ready"),
                pendingCount
        ).withStyle(ChatFormatting.AQUA);
        sp.displayClientMessage(summary, true);
        sp.sendSystemMessage(summary);
    }

    public static String formatMmSs(long totalSeconds) {
        long clamped = Math.max(0L, totalSeconds);
        return String.format("%02d:%02d", clamped / 60L, clamped % 60L);
    }
}
