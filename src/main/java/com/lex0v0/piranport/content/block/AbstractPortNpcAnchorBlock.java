package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

// 通用港区独立 NPC 锚点方块基类（提督府 / 港区商店 / 工程局 / 港区餐厅 / 港区学院共用朝向、交互、驻员清理与主世界港区注册表事件联动）。
public abstract class AbstractPortNpcAnchorBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    protected AbstractPortNpcAnchorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public abstract HarborFacilityType facilityType();

    protected abstract VoxelShape anchorShape();

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return anchorShape();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return anchorShape();
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide && player instanceof ServerPlayer sp
                && level.getBlockEntity(pos) instanceof AbstractPortNpcAnchorBlockEntity be) {
            be.openPortMenu(sp);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && !state.is(oldState.getBlock())
                && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            if (facilityType() == HarborFacilityType.ADMIRALTY) {
                HarborRegistrySavedData.get(sl).registerOrRefreshLoaded(sl, pos, null, "", pos, HarborFacilityType.ADMIRALTY, null);
            } else {
                HarborRegistrySavedData.get(sl).onFacilityChanged(sl, pos, facilityType(), true);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                be.despawnManagedNpc();
            }
            if (!level.isClientSide && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
                if (facilityType() == HarborFacilityType.ADMIRALTY) {
                    HarborRegistrySavedData.get(sl).removeHarbor(pos);
                } else {
                    HarborRegistrySavedData.get(sl).onFacilityChanged(sl, pos, facilityType(), false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
