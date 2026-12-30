package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.AbyssalPortalFrameBlock;
import com.lex0v0.piranport.domain.combat.NavalTerrainMath;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** 一座炮的一轮 AP 共用破坏额度。只由本轮弹体和待发连发持有，不跨轮次、存档或维度缓存。 */
public final class ApSalvo {
    private record Hole(BlockPos pos, VoxelShape original, int cost) {}

    private final int initial;
    private int available;
    private final List<Hole> holes = new ArrayList<>();

    public ApSalvo(float referenceDamage) {
        initial = NavalTerrainMath.apBudget(referenceDamage);
        available = initial;
    }

    final class Path {
        private int remaining = initial;
        private int paidMask;

        float damageScale() {
            return initial == 0 ? 1.0F : (float) remaining / initial;
        }

        boolean canContinue() {
            return NavalTerrainMath.canContinue(remaining, initial);
        }

        // 同轮开出的孔已不参与世界碰撞。仅对当前线段到最近命中点之间真正相交的原形状收费。
        boolean crossHoles(ServerLevel level, Vec3 start, Vec3 end) {
            while (true) {
                int next = -1;
                double nearest = Double.POSITIVE_INFINITY;
                for (int i = 0; i < holes.size(); i++) {
                    if ((paidMask & (1 << i)) != 0) continue;
                    Hole hole = holes.get(i);
                    BlockHitResult hit = hole.original.clip(start, end, hole.pos);
                    if (hit == null) continue;
                    double distance = start.distanceToSqr(hit.getLocation());
                    if (distance < nearest) {
                        nearest = distance;
                        next = i;
                    }
                }
                if (next < 0) return true;
                Hole hole = holes.get(next);
                BlockPos pos = hole.pos;
                if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                        || !level.getBlockState(pos).isAir()) return false;
                paidMask |= 1 << next;
                remaining -= hole.cost;
                if (!canContinue()) return false;
            }
        }

        boolean penetrate(ServerLevel level, NavalShellEntity shell, BlockHitResult hit, BlockState expected) {
            if (holes.size() >= NavalTerrainMath.MAX_AP_BLOCKS || !canContinue() || available <= 0
                    || !shell.allowsTerrainDestruction() || !Config.SHELL_TERRAIN_DESTRUCTION.get()
                    || !(shell.getOwner() instanceof LivingEntity owner) || !owner.isAlive()
                    || owner.level() != level || owner.isSpectator()) return false;

            BlockPos pos = hit.getBlockPos().immutable();
            Vec3 point = hit.getLocation();
            if (!NavalCombatDamage.areChunksLoadedInRadius(level, Vec3.atCenterOf(pos), 2.0)
                    || !level.getWorldBorder().isWithinBounds(pos) || level.getBlockState(pos) != expected
                    || expected.isAir() || expected.hasBlockEntity() || !expected.getFluidState().isEmpty()
                    || expected.getBlock() instanceof TntBlock || expected.getBlock() instanceof GameMasterBlock
                    || expected.getBlock() instanceof AbyssalPortalFrameBlock
                    || NavalCombatDamage.isWaterAt(level, point.relative(hit.getDirection(), 1.0E-4))) return false;
            float hardness = expected.getDestroySpeed(level, pos);
            if (!Float.isFinite(hardness) || hardness < 0) return false;
            for (Hole hole : holes) if (hole.pos.equals(pos)) return false;
            VoxelShape shape = expected.getCollisionShape(level, pos, CollisionContext.of(shell));
            if (shape.isEmpty()) return false;

            // 仅提供 NeoForge 动态抗性查询上下文。AP 不执行爆炸。
            int cost;
            try {
                Explosion query = new Explosion(level, shell, point.x, point.y, point.z, 0.0F, false,
                        Explosion.BlockInteraction.KEEP);
                cost = NavalTerrainMath.apCost(expected.getExplosionResistance(level, pos, query));
            } catch (RuntimeException ex) {
                ModLog.warn(ModLog.Event.RIGGING_COMBAT, "action", "ap_resistance_failed", "block", expected, "error", ex);
                return false;
            }
            if (cost > remaining || cost > available || !CommonHooks.canEntityDestroy(level, pos, owner)) return false;
            if (owner instanceof ServerPlayer player) {
                // 远程破块也发玩家破坏事件，不把玩家手持物当成挖掘工具。
                if (!player.mayBuild() || !level.mayInteract(player, pos)
                        || player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())
                        || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, expected, player)).isCanceled()) return false;
            }
            if (shell.isRemoved() || shell.getOwner() != owner || !owner.isAlive() || owner.level() != level
                    || !shell.allowsTerrainDestruction() || !Config.SHELL_TERRAIN_DESTRUCTION.get()
                    || !NavalCombatDamage.areChunksLoadedInRadius(level, Vec3.atCenterOf(pos), 2.0)
                    || level.getBlockState(pos) != expected || !level.destroyBlock(pos, false, owner)
                    || !level.getBlockState(pos).isAir()) return false;
            paidMask |= 1 << holes.size();
            holes.add(new Hole(pos, shape, cost));
            available -= cost;
            remaining -= cost;
            return true;
        }
    }
}
