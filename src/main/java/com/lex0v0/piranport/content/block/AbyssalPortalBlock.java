package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalPortalForcer;
import com.lex0v0.piranport.content.worldgen.structure.LoadedSeaMarkerIndex;
import com.lex0v0.piranport.domain.abyssal.AbyssalTier;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 深海传送门方块：实现 MC 1.21.1 原生 Portal 与 SimpleWaterloggedBlock，支持海面含水水门直冲、20t 短蓄力与破框连锁熄灭。
public final class AbyssalPortalBlock extends Block implements Portal, SimpleWaterloggedBlock {
    public static final MapCodec<AbyssalPortalBlock> CODEC = simpleCodec(AbyssalPortalBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape X_AXIS_AABB = Block.box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0);
    private static final VoxelShape Z_AXIS_AABB = Block.box(6.0, 0.0, 0.0, 10.0, 16.0, 16.0);

    public AbyssalPortalBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(AXIS, Direction.Axis.X)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.Z ? Z_AXIS_AABB : X_AXIS_AABB;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90, COUNTERCLOCKWISE_90 -> state.setValue(AXIS,
                    state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
            default -> state;
        };
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel sl && !oldState.is(this)) {
            LoadedSeaMarkerIndex.registerPortal(sl, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (level instanceof ServerLevel sl && !newState.is(this)) {
            LoadedSeaMarkerIndex.unregisterPortal(sl, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction facing, BlockState facingState,
                                     LevelAccessor level, BlockPos currentPos, BlockPos facingPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(currentPos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        Direction.Axis facingAxis = facing.getAxis();
        Direction.Axis portalAxis = state.getValue(AXIS);
        boolean perpendicularHorizontal = portalAxis != facingAxis && facingAxis.isHorizontal();
        if (!perpendicularHorizontal && !facingState.is(this)
                && !new AbyssalPortalShape(level, currentPos, portalAxis).isComplete()) {
            return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, facing, facingState, level, currentPos, facingPos);
    }

    // 显式拦截在空舰载机、海军投射物、演习标靶与 BOSS 阶位深海误穿门，其余实体遵循原版 Portal 契约。
    public static boolean isPortalEligible(@Nullable Entity entity) {
        if (entity == null || !entity.canUsePortal(false)) {
            return false;
        }
        if (entity instanceof NavalAircraftEntity
                || entity instanceof NavalShellEntity
                || entity instanceof NavalTorpedoEntity
                || entity instanceof DepthChargeEntity
                || entity instanceof NavalMissileEntity
                || entity instanceof NavalTargetDummyEntity
                || entity instanceof AerialTargetDummyEntity) {
            return false;
        }
        if (entity instanceof AbstractAbyssalShipEntity ship
                && (ship.activeSpec().tier() == AbyssalTier.BOSS || ship.isCampaignEnemy())) {
            return false;
        }
        return true;
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (isPortalEligible(entity)) {
            entity.setAsInsidePortal(this, pos);
        }
    }

    @Override
    public int getPortalTransitionTime(ServerLevel level, Entity entity) {
        if (entity instanceof Player player) {
            return player.getAbilities().invulnerable
                    ? AbyssalDimensionConstants.CREATIVE_PORTAL_TRANSITION_TICKS
                    : AbyssalDimensionConstants.PORTAL_TRANSITION_TICKS;
        }
        return 0;
    }

    @Override
    public Portal.Transition getLocalTransition() {
        return Portal.Transition.CONFUSION;
    }

    @Override
    public @Nullable DimensionTransition getPortalDestination(ServerLevel level, Entity entity, BlockPos pos) {
        if (!isPortalEligible(entity)) {
            return null;
        }
        ResourceKey<Level> targetKey = AbyssalDimensions.oppositePortalDimension(level.dimension());
        if (targetKey == null) {
            return null;
        }
        ServerLevel targetLevel = level.getServer().getLevel(targetKey);
        if (targetLevel == null) {
            return null;
        }
        return AbyssalPortalForcer.findOrCreateTransition(level, targetLevel, entity, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(120) == 0) {
            level.playLocalSound(
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    SoundEvents.PORTAL_AMBIENT, SoundSource.BLOCKS,
                    0.45F, random.nextFloat() * 0.35F + 0.65F, false);
        }
        for (int i = 0; i < 2; i++) {
            double x = pos.getX() + random.nextDouble();
            double y = pos.getY() + random.nextDouble();
            double z = pos.getZ() + random.nextDouble();
            double vx = (random.nextDouble() - 0.5) * 0.35;
            double vy = (random.nextDouble() - 0.5) * 0.35;
            double vz = (random.nextDouble() - 0.5) * 0.35;
            level.addParticle(i == 0 ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL, x, y, z, vx, vy, vz);
        }
    }
}
