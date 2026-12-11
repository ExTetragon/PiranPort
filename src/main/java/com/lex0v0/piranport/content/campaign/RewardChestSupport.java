package com.lex0v0.piranport.content.campaign;

import static com.lex0v0.piranport.content.campaign.EncounterTrackerSupport.getLoadedBlockEntity;
import static com.lex0v0.piranport.content.campaign.EncounterTrackerSupport.horizDistSqr;

import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 战役与决战共享的物理奖励箱放箱工具、击杀者归属解析与在线参与者工程局加成加算（严格零区块强载）。
public final class RewardChestSupport {
    private static final int SEARCH_RADIUS = 4;
    private static final int[] FLOATING_Y_OFFSETS = {0, 1};
    private static final int[] DECK_SOLID_Y_OFFSETS = {0, -1, 1, -2, 2};
    private static final int[] DECK_ANY_Y_OFFSETS = {0, 1, -1};

    private RewardChestSupport() {}

    public static @Nullable ServerPlayer resolveKillerPlayer(@Nullable DamageSource source, @Nullable LivingEntity victim) {
        if (source != null) {
            ServerPlayer direct = asEligibleActivePlayer(source.getEntity());
            if (direct != null) return direct;
            Entity immediate = source.getDirectEntity();
            if (immediate instanceof Projectile projectile) {
                ServerPlayer owner = asEligibleActivePlayer(projectile.getOwner());
                if (owner != null) return owner;
            }
        }
        if (victim != null) {
            ServerPlayer credit = asEligibleActivePlayer(victim.getKillCredit());
            if (credit != null) return credit;
            return asEligibleActivePlayer(victim.getLastHurtByMob());
        }
        return null;
    }

    public static @Nullable ServerPlayer asEligibleActivePlayer(@Nullable Entity entity) {
        if (entity instanceof ServerPlayer sp && PlayerRiggingRules.isEligiblePlayer(sp) && !sp.isSpectator()) {
            return sp;
        }
        return null;
    }

    // 去重在线非旁观参与者并加算对应工程科技效果值（不做人为封顶）。
    public static double sumOnlineCombatBonus(ServerLevel level, @Nullable Collection<UUID> participantUuids, String effectKey) {
        if (participantUuids == null || participantUuids.isEmpty() || level.getServer() == null) {
            return 0.0;
        }
        Set<UUID> seen = new HashSet<>(participantUuids.size());
        double total = 0.0;
        var playerList = level.getServer().getPlayerList();
        for (UUID id : participantUuids) {
            if (id == null || !seen.add(id)) continue;
            ServerPlayer sp = asEligibleActivePlayer(playerList.getPlayer(id));
            if (sp == null) continue;
            double value = EngineeringAttributeApplier.bonusesFor(sp, null).effectValue(effectKey);
            if (Double.isFinite(value) && value > 0.0) {
                total += value;
            }
        }
        return total;
    }

    public static Set<UUID> collectSubNodeParticipants(
            ServerLevel level,
            BlockPos turretPos,
            @Nullable ServerPlayer killer,
            @Nullable Collection<UUID> activeMainParticipants) {
        Set<UUID> result = new LinkedHashSet<>();
        if (asEligibleActivePlayer(killer) != null) {
            result.add(killer.getUUID());
        }
        long rSqr = (long) CampaignRewardMath.LEASH_DISENGAGE_RADIUS * CampaignRewardMath.LEASH_DISENGAGE_RADIUS;
        for (ServerPlayer sp : level.players()) {
            if (asEligibleActivePlayer(sp) != null && horizDistSqr(sp.blockPosition(), turretPos) <= rSqr) {
                result.add(sp.getUUID());
            }
        }
        if (activeMainParticipants != null) {
            for (UUID id : activeMainParticipants) {
                if (id != null) result.add(id);
            }
        }
        return result;
    }

    public static void addChunked(List<ItemStack> out, Item item, int count) {
        if (count <= 0) return;
        int maxStack = Math.max(1, item.getDefaultMaxStackSize());
        int remaining = count;
        while (remaining > 0) {
            int take = Math.min(remaining, maxStack);
            out.add(new ItemStack(item, take));
            remaining -= take;
        }
    }

    public static List<ItemStack> splitLegalStacks(List<ItemStack> rawRewards) {
        if (rawRewards == null || rawRewards.isEmpty()) return List.of();
        List<ItemStack> chunks = new ArrayList<>(rawRewards.size());
        for (ItemStack stack : rawRewards) {
            if (stack == null || stack.isEmpty()) continue;
            int maxStack = Math.max(1, stack.getMaxStackSize());
            int remaining = stack.getCount();
            while (remaining > 0) {
                int take = Math.min(remaining, maxStack);
                chunks.add(stack.copyWithCount(take));
                remaining -= take;
            }
        }
        return chunks;
    }

    public static List<BlockPos> spawnRewardChests(
            ServerLevel level,
            BlockPos origin,
            List<ItemStack> rawRewards,
            boolean floatingSurface,
            @Nullable Consumer<BlockPos> onChestPlaced) {
        List<ItemStack> chunks = splitLegalStacks(rawRewards);
        if (chunks.isEmpty()) return List.of();

        List<BlockPos> placed = new ArrayList<>(1);
        int cursor = 0;
        while (cursor < chunks.size()) {
            BlockPos spot = floatingSurface ? findFloatingChestPos(level, origin) : findDeckChestPos(level, origin);
            if (spot == null) break;
            boolean waterlogged = level.getFluidState(spot).is(FluidTags.WATER);
            BlockState chestState = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.WATERLOGGED, waterlogged);
            if (!level.setBlock(spot, chestState, Block.UPDATE_ALL)) {
                break;
            }
            ChestBlockEntity chest = getLoadedBlockEntity(level, spot, ChestBlockEntity.class);
            if (chest == null) {
                break;
            }
            int size = chest.getContainerSize();
            for (int slot = 0; slot < size && cursor < chunks.size(); slot++) {
                chest.setItem(slot, chunks.get(cursor++));
            }
            chest.setChanged();
            BlockPos immutableSpot = spot.immutable();
            placed.add(immutableSpot);
            level.playSound(null, immutableSpot, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.9F, 1.15F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    immutableSpot.getX() + 0.5, immutableSpot.getY() + 1.1, immutableSpot.getZ() + 0.5,
                    16, 0.5, 0.4, 0.5, 0.05);
            if (onChestPlaced != null) {
                onChestPlaced.accept(immutableSpot);
            }
        }

        while (cursor < chunks.size()) {
            spawnFallbackDrop(level, origin.getX() + 0.5, origin.getY() + 0.8, origin.getZ() + 0.5, chunks.get(cursor++));
        }
        return placed;
    }

    public static Component formatLocationMessage(BlockPos origin, List<BlockPos> placed) {
        if (placed.isEmpty()) {
            return Component.translatable("message.piranport.reward_chest.dropped",
                    origin.getX(), origin.getY(), origin.getZ()).withStyle(ChatFormatting.YELLOW);
        }
        BlockPos first = placed.get(0);
        return Component.translatable("message.piranport.reward_chest.spawned",
                first.getX(), first.getY(), first.getZ()).withStyle(ChatFormatting.GOLD);
    }

    public static void spawnFallbackDrop(ServerLevel level, double x, double y, double z, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemEntity item = new ItemEntity(level, x, y, z, stack);
        item.setDefaultPickUpDelay();
        item.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.14, 0.24, (level.random.nextDouble() - 0.5) * 0.14);
        level.addFreshEntity(item);
    }

    private static @Nullable BlockPos findFloatingChestPos(ServerLevel level, BlockPos origin) {
        for (int dy : FLOATING_Y_OFFSETS) {
            BlockPos found = findInRings(level, origin, SEARCH_RADIUS, dy, false);
            if (found != null) return found;
        }
        if (canPlaceRewardChestAt(level, origin.above())) return origin.above().immutable();
        if (canPlaceRewardChestAt(level, origin.above(2))) return origin.above(2).immutable();
        return findInRings(level, origin, 2, -1, false);
    }

    private static @Nullable BlockPos findDeckChestPos(ServerLevel level, BlockPos origin) {
        if (canPlaceRewardChestAt(level, origin)) {
            BlockPos cursor = origin;
            for (int down = 0; down < 4; down++) {
                BlockPos below = cursor.below();
                if (!canPlaceRewardChestAt(level, below)) break;
                cursor = below;
            }
            return cursor.immutable();
        }
        for (int radius = 1; radius <= SEARCH_RADIUS; radius++) {
            for (int dy : DECK_SOLID_Y_OFFSETS) {
                BlockPos found = findInSingleRing(level, origin, radius, dy, true);
                if (found != null) return found;
            }
        }
        if (canPlaceRewardChestAt(level, origin.below())) return origin.below().immutable();
        if (canPlaceRewardChestAt(level, origin.above())) return origin.above().immutable();
        for (int radius = 1; radius <= SEARCH_RADIUS; radius++) {
            for (int dy : DECK_ANY_Y_OFFSETS) {
                BlockPos found = findInSingleRing(level, origin, radius, dy, false);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static @Nullable BlockPos findInRings(ServerLevel level, BlockPos origin, int maxRadius, int dy, boolean requireSupport) {
        for (int radius = 1; radius <= maxRadius; radius++) {
            BlockPos found = findInSingleRing(level, origin, radius, dy, requireSupport);
            if (found != null) return found;
        }
        return null;
    }

    private static @Nullable BlockPos findInSingleRing(ServerLevel level, BlockPos origin, int radius, int dy, boolean requireSupport) {
        int y = origin.getY() + dy;
        int[][] cardinals = {{0, -radius}, {0, radius}, {radius, 0}, {-radius, 0}};
        for (int[] offset : cardinals) {
            BlockPos candidate = new BlockPos(origin.getX() + offset[0], y, origin.getZ() + offset[1]);
            if (matchesPlacement(level, candidate, requireSupport)) return candidate;
        }
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius || dx == 0 || dz == 0) continue;
                BlockPos candidate = new BlockPos(origin.getX() + dx, y, origin.getZ() + dz);
                if (matchesPlacement(level, candidate, requireSupport)) return candidate;
            }
        }
        return null;
    }

    private static boolean matchesPlacement(ServerLevel level, BlockPos pos, boolean requireSupport) {
        if (!canPlaceRewardChestAt(level, pos)) return false;
        if (!requireSupport) return true;
        BlockPos below = pos.below();
        return level.isInWorldBounds(below) && !canPlaceRewardChestAt(level, below);
    }

    public static boolean canPlaceRewardChestAt(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return false;
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return false;
        BlockState state = level.getBlockState(pos);
        if (state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0.0F) return false;
        return state.isAir() || state.canBeReplaced();
    }
}
