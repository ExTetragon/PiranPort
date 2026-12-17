package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.domain.npc.NpcWanderMath;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 港区独立 NPC 村民风格游荡 AI 集合：交互驻足转向、越界软回返、有节奏的域内安全漫步（全程零区块强载）。
public final class PortNpcWanderGoals {
    private PortNpcWanderGoals() {}

    // 玩家右键交互或正打开本设施本地菜单且在近处时停步并转向玩家（对标原版村民交易停步）。
    public static final class InteractPauseGoal extends Goal {
        private final AbstractPortNpcEntity npc;
        private @Nullable ServerPlayer activePlayer;

        public InteractPauseGoal(AbstractPortNpcEntity npc) {
            this.npc = npc;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            this.activePlayer = npc.resolveActiveInteractor();
            return this.activePlayer != null;
        }

        @Override
        public boolean canContinueToUse() {
            this.activePlayer = npc.resolveActiveInteractor();
            return this.activePlayer != null;
        }

        @Override
        public void start() {
            npc.getNavigation().stop();
        }

        @Override
        public void stop() {
            this.activePlayer = null;
        }

        @Override
        public void tick() {
            npc.getNavigation().stop();
            if (this.activePlayer != null) {
                npc.getLookControl().setLookAt(this.activePlayer, 30.0F, npc.getMaxHeadXRot());
            }
        }
    }

    // 港区缩容或拆港降级后实体位于当前范围外时，优先主动寻路走回合法边界内（无锚点实体不触发）。
    public static final class ReturnToBoundsGoal extends Goal {
        private static final int RETRY_COOLDOWN_TICKS = 15;
        private static final int MAX_MOVE_TICKS = 120;

        private final AbstractPortNpcEntity npc;
        private long nextAttemptGameTime;
        private int moveTicks;
        private double targetX;
        private double targetY;
        private double targetZ;

        public ReturnToBoundsGoal(AbstractPortNpcEntity npc) {
            this.npc = npc;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!(npc.level() instanceof ServerLevel sl) || npc.isMovementPaused()) {
                return false;
            }
            NpcWanderMath.WanderBounds bounds = npc.wanderBounds();
            if (bounds == null || bounds.containsPoint(npc.getX(), npc.getY(), npc.getZ())) {
                return false;
            }
            if (sl.getGameTime() < nextAttemptGameTime) {
                return false;
            }
            Vec3 dest = pickReturnDestination(sl, bounds);
            if (dest == null) {
                nextAttemptGameTime = sl.getGameTime() + RETRY_COOLDOWN_TICKS;
                return false;
            }
            targetX = dest.x;
            targetY = dest.y;
            targetZ = dest.z;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (npc.isMovementPaused() || moveTicks >= MAX_MOVE_TICKS) {
                return false;
            }
            return !npc.getNavigation().isDone();
        }

        @Override
        public void start() {
            moveTicks = 0;
            npc.getNavigation().moveTo(targetX, targetY, targetZ, NpcWanderMath.RETURN_SPEED_MODIFIER);
        }

        @Override
        public void tick() {
            moveTicks++;
        }

        @Override
        public void stop() {
            npc.getNavigation().stop();
            if (npc.level() instanceof ServerLevel sl) {
                nextAttemptGameTime = sl.getGameTime() + RETRY_COOLDOWN_TICKS;
            }
        }

        private @Nullable Vec3 pickReturnDestination(ServerLevel sl, NpcWanderMath.WanderBounds bounds) {
            int curOverflow = bounds.overflowBlocks(npc.getX(), npc.getY(), npc.getZ());
            int[] step = bounds.stepTowardBounds(
                    npc.getBlockX(), npc.getBlockY(), npc.getBlockZ(), NpcWanderMath.MAX_STEP_HORIZONTAL);
            Vec3 stepCenter = new Vec3(step[0] + 0.5D, step[1], step[2] + 0.5D);
            for (int attempt = 0; attempt < 4; attempt++) {
                Vec3 candidate = DefaultRandomPos.getPosTowards(
                        npc, NpcWanderMath.MAX_STEP_HORIZONTAL, NpcWanderMath.MAX_STEP_VERTICAL, stepCenter, Math.PI / 3.0D);
                if (candidate != null
                        && bounds.overflowBlocks(candidate.x, candidate.y, candidate.z) < curOverflow
                        && isSafeStrollDestination(sl, candidate)) {
                    return candidate;
                }
            }
            if (isChunkLoadedAt(sl, step[0], step[2])) {
                BlockPos grounded = findNearbyGround(sl, step[0], step[1], step[2], NpcWanderMath.MAX_STEP_VERTICAL);
                if (grounded != null) {
                    return Vec3.atBottomCenterOf(grounded);
                }
            }
            BlockPos anchor = npc.anchorPos();
            if (anchor != null && isChunkLoadedAt(sl, anchor.getX(), anchor.getZ())) {
                return Vec3.atBottomCenterOf(anchor);
            }
            return null;
        }
    }

    // 域内原版村民风散步：短中程移动（3~10 格）+ 3~10 秒停顿张望；严格校验界内、已加载区块、避水避险与高差。
    public static final class BoundedStrollGoal extends Goal {
        private static final int MIN_PAUSE_TICKS = 60;
        private static final int EXTRA_PAUSE_TICKS = 140;
        private static final int BLOCKED_RETRY_TICKS = 100;
        private static final int MAX_STROLL_TICKS = 200;
        private static final double MIN_STEP_DISTANCE_SQR = 6.25D;

        private final AbstractPortNpcEntity npc;
        private int pauseCountdownTicks;
        private int strollTicks;
        private double targetX;
        private double targetY;
        private double targetZ;

        public BoundedStrollGoal(AbstractPortNpcEntity npc) {
            this.npc = npc;
            this.pauseCountdownTicks = 40 + npc.getRandom().nextInt(60);
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!(npc.level() instanceof ServerLevel sl) || npc.isMovementPaused()) {
                return false;
            }
            NpcWanderMath.WanderBounds bounds = npc.wanderBounds();
            if (bounds == null || !bounds.containsPoint(npc.getX(), npc.getY(), npc.getZ())) {
                return false;
            }
            if (pauseCountdownTicks > 0) {
                pauseCountdownTicks--;
                return false;
            }
            Vec3 dest = pickStrollDestination(sl, bounds);
            if (dest == null) {
                pauseCountdownTicks = BLOCKED_RETRY_TICKS + npc.getRandom().nextInt(60);
                return false;
            }
            targetX = dest.x;
            targetY = dest.y;
            targetZ = dest.z;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (npc.isMovementPaused() || strollTicks >= MAX_STROLL_TICKS) {
                return false;
            }
            NpcWanderMath.WanderBounds bounds = npc.wanderBounds();
            if (bounds == null || !bounds.containsPoint(targetX, targetY, targetZ)) {
                return false;
            }
            return !npc.getNavigation().isDone();
        }

        @Override
        public void start() {
            strollTicks = 0;
            npc.getNavigation().moveTo(targetX, targetY, targetZ, NpcWanderMath.STROLL_SPEED_MODIFIER);
        }

        @Override
        public void tick() {
            strollTicks++;
        }

        @Override
        public void stop() {
            npc.getNavigation().stop();
            pauseCountdownTicks = MIN_PAUSE_TICKS + npc.getRandom().nextInt(EXTRA_PAUSE_TICKS);
        }

        private @Nullable Vec3 pickStrollDestination(ServerLevel sl, NpcWanderMath.WanderBounds bounds) {
            // 优先走原版陆地随机采样，获得与原版村民一致的地表偏好和转角自然度。
            for (int i = 0; i < 6; i++) {
                Vec3 candidate = LandRandomPos.getPos(npc, 8, NpcWanderMath.MAX_STEP_VERTICAL);
                if (isValidStrollCandidate(sl, bounds, candidate)) {
                    return candidate;
                }
            }
            // 贴近港区边缘时易随机抽到界外：改为朝界内随机局部点定向采样。
            RandomSource rng = npc.getRandom();
            int curX = npc.getBlockX();
            int curY = npc.getBlockY();
            int curZ = npc.getBlockZ();
            for (int i = 0; i < 4; i++) {
                int rawX = curX + rng.nextInt(17) - 8;
                int rawZ = curZ + rng.nextInt(17) - 8;
                int aimX = bounds.clampBlockX(rawX);
                int aimY = bounds.clampBlockY(curY);
                int aimZ = bounds.clampBlockZ(rawZ);
                Vec3 aim = new Vec3(aimX + 0.5D, aimY, aimZ + 0.5D);
                Vec3 candidate = DefaultRandomPos.getPosTowards(
                        npc, 8, NpcWanderMath.MAX_STEP_VERTICAL, aim, Math.PI / 2.5D);
                if (isValidStrollCandidate(sl, bounds, candidate)) {
                    return candidate;
                }
            }
            return null;
        }

        private boolean isValidStrollCandidate(
                ServerLevel sl, NpcWanderMath.WanderBounds bounds, @Nullable Vec3 candidate) {
            if (candidate == null) {
                return false;
            }
            if (!bounds.containsPoint(candidate.x, candidate.y, candidate.z)) {
                return false;
            }
            if (Math.abs(candidate.y - npc.getY()) > NpcWanderMath.MAX_STEP_VERTICAL + 0.5D) {
                return false;
            }
            if (npc.position().distanceToSqr(candidate) < MIN_STEP_DISTANCE_SQR) {
                return false;
            }
            return isSafeStrollDestination(sl, candidate);
        }
    }

    static boolean isChunkLoadedAt(ServerLevel sl, int blockX, int blockZ) {
        return sl.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4) != null;
    }

    static boolean isSafeStrollDestination(ServerLevel sl, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos);
        if (!isChunkLoadedAt(sl, feet.getX(), feet.getZ())) {
            return false;
        }
        return isSafeStandablePos(sl, feet);
    }

    private static @Nullable BlockPos findNearbyGround(ServerLevel sl, int x, int baseY, int z, int verticalRadius) {
        for (int dy = 0; dy <= verticalRadius; dy++) {
            BlockPos up = new BlockPos(x, baseY + dy, z);
            if (isSafeStandablePos(sl, up)) {
                return up;
            }
            if (dy > 0) {
                BlockPos down = new BlockPos(x, baseY - dy, z);
                if (isSafeStandablePos(sl, down)) {
                    return down;
                }
            }
        }
        return null;
    }

    private static boolean isSafeStandablePos(ServerLevel sl, BlockPos feet) {
        BlockPos below = feet.below();
        BlockPos head = feet.above();
        BlockState belowState = sl.getBlockState(below);
        if (!belowState.getFluidState().isEmpty()
                || belowState.getCollisionShape(sl, below).isEmpty()
                || isHazardBlock(belowState)) {
            return false;
        }
        return isClearSafeCell(sl, feet) && isClearSafeCell(sl, head);
    }

    private static boolean isClearSafeCell(ServerLevel sl, BlockPos pos) {
        BlockState state = sl.getBlockState(pos);
        if (!state.getFluidState().isEmpty() || isHazardBlock(state)) {
            return false;
        }
        return state.getCollisionShape(sl, pos).isEmpty();
    }

    private static boolean isHazardBlock(BlockState state) {
        return state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW);
    }
}
