package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.DecisiveCommandBeaconBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignRewardSavedData;
import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.content.decisive.DecisiveBeaconState;
import com.lex0v0.piranport.content.decisive.DecisiveClusterSavedData;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalCompanionPlacement;
import com.lex0v0.piranport.domain.decisive.DecisiveClusterMath;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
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

// 深渊共鸣核心方块（决战主岛星辉式悬空主晶）：仅战中或有未领宝库时保护本 1 格；潜行查进度与副岛方位，右键领奖/开首克/投档案满配复战。
public final class DecisiveCommandBeaconBlock extends AbstractResonanceCoreBlock<DecisiveCommandBeaconBlockEntity> {
    public static final MapCodec<DecisiveCommandBeaconBlock> CODEC = simpleCodec(DecisiveCommandBeaconBlock::new);
    public static final EnumProperty<DecisiveBeaconState> STATE = EnumProperty.create("state", DecisiveBeaconState.class);
    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

    public DecisiveCommandBeaconBlock(BlockBehaviour.Properties properties) {
        super(properties, DecisiveCommandBeaconBlockEntity.class, SHAPE);
        registerDefaultState(stateDefinition.any().setValue(STATE, DecisiveBeaconState.IDLE));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(STATE); }
    @Override protected boolean isStateActive(BlockState state) { return state.getValue(STATE).isActive(); }
    @Override protected boolean forwardEmptyHandUse() { return true; }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DecisiveCommandBeaconBlockEntity(pos, state);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        DecisiveBeaconState st = state.getValue(STATE);
        var particle = switch (st) {
            case ACTIVE -> ParticleTypes.FLAME;
            case ACTIVE_REMATCH -> ParticleTypes.WITCH;
            case CONQUERED -> ParticleTypes.END_ROD;
            case IDLE -> ParticleTypes.PORTAL;
        };
        spawnAmbientOrbitParticle(level, pos, random, st.isActive() ? 1 : 3, 0.35, 0.45, 0.05, 0.95, 0.02, particle);
    }

    @Override
    protected void prepareOnInteract(ServerLevel sl, BlockPos pos, DecisiveCommandBeaconBlockEntity be) {
        be.syncWithSavedData(sl);
    }

    @Override
    protected void onRewardClaimed(ServerLevel sl, BlockPos pos, ServerPlayer sp, CampaignRewardSavedData.ClaimResult claim) {
        playRewardClaimEffects(sl, pos, 0.95F, 1.4, 16, 0.55, 0.45);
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

    @Override
    protected void handleCoreInteraction(ServerLevel sl, BlockPos pos, DecisiveCommandBeaconBlockEntity be, ServerPlayer sp) {
        if (be.beaconState().isActive()) {
            sp.displayClientMessage(DecisiveBattleTracker.describeActiveProgress(sl, pos), true);
            return;
        }
        if (!DecisiveClusterSavedData.get(sl).isConquered(be.clusterKey())) {
            notifyStartOutcome(sl, pos, sp, DecisiveBattleTracker.tryStartBattle(sl, pos, be, sp, false), false);
            return;
        }
        InteractionHand archiveHand = findCombatArchiveHand(sp);
        if (archiveHand == null) {
            sp.displayClientMessage(Component.translatable("message.piranport.decisive.conquered_need_archive")
                    .withStyle(ChatFormatting.AQUA), true);
            return;
        }
        DecisiveBattleTracker.StartOutcome outcome = DecisiveBattleTracker.tryStartBattle(sl, pos, be, sp, true);
        if (outcome == DecisiveBattleTracker.StartOutcome.STARTED && !sp.getAbilities().instabuild) {
            sp.getItemInHand(archiveHand).shrink(1);
        }
        notifyStartOutcome(sl, pos, sp, outcome, true);
    }

    private static void notifyStartOutcome(ServerLevel sl, BlockPos pos, ServerPlayer sp,
                                           DecisiveBattleTracker.StartOutcome outcome, boolean rematch) {
        if (outcome == DecisiveBattleTracker.StartOutcome.STARTED) {
            playStartSound(sl, pos, rematch, 0.95F);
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

    @Override
    protected void sendInspectStatus(ServerLevel sl, BlockPos pos, DecisiveCommandBeaconBlockEntity be,
                                     ServerPlayer sp, CampaignRewardSavedData rewardData) {
        long clusterKey = be.clusterKey();
        DecisiveClusterSavedData.ClusterState st = DecisiveClusterSavedData.get(sl).stateOf(clusterKey);
        int pending = rewardData.pendingCountForPlayer(pos, sp.getUUID(), sl.getGameTime());
        var bossVariant = be.resolvedVariant(sl);
        sp.sendSystemMessage(Component.translatable(
                st.conquered() ? "message.piranport.decisive.inspect_header_conquered" : "message.piranport.decisive.inspect_header",
                st.weakenedCount(), pending
        ).append(Component.literal(" [")).append(Component.translatable(bossVariant.titleKey())).append(Component.literal("]"))
                .withStyle(ChatFormatting.GOLD));

        AbyssalCompanionPlacement cfg = AbyssalCompanionPlacement.findRegistered(sl.registryAccess());
        int ringMin = cfg != null ? cfg.ringMinChunks() : DecisiveClusterMath.DEFAULT_RING_MIN_CHUNKS;
        int ringMax = cfg != null ? cfg.ringMaxChunks() : DecisiveClusterMath.DEFAULT_RING_MAX_CHUNKS;
        List<DecisiveClusterMath.SubIslandAnchor> anchors = DecisiveClusterMath.computeSubIslandChunks(
                sl.getSeed(), DecisiveClusterMath.unpackMainChunkX(clusterKey),
                DecisiveClusterMath.unpackMainChunkZ(clusterKey), ringMin, ringMax);
        for (DecisiveClusterMath.SubIslandAnchor anchor : anchors) {
            DecisiveSubNodeType node = anchor.nodeType();
            boolean destroyed = st.isWeakened(node);
            int dx = (anchor.chunkX() << 4) + 8 - pos.getX();
            int dz = (anchor.chunkZ() << 4) + 8 - pos.getZ();
            int dist = (int) Math.round(DecisiveClusterMath.horizontalDistanceBlocks(dx, dz));
            sp.sendSystemMessage(Component.translatable(
                    destroyed ? "message.piranport.decisive.inspect_sub_destroyed" : "message.piranport.decisive.inspect_sub_active",
                    Component.translatable(node.displayNameKey()),
                    Component.translatable(DecisiveClusterMath.compassKey(dx, dz)),
                    dist
            ).withStyle(destroyed ? ChatFormatting.GRAY : ChatFormatting.AQUA));
        }
    }
}
