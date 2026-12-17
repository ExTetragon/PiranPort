package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import java.util.EnumMap;
import java.util.Map;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 通用港区独立 NPC 锚点方块基类（提督府 / 港区商店 / 工程局 / 港区餐厅 / 港区学院共用朝向、四向旋转形状、交互、驻员清理与主世界港区注册表事件联动）。
public abstract class AbstractPortNpcAnchorBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** 零注册表依赖的四向 VoxelShape 旋转与预缓存工具，支持零 Bootstrap JUnit 5 单测。 */
    public static final class Shapes4Way {
        private Shapes4Way() {}

        public static VoxelShape boxPx(double x0, double y0, double z0, double x1, double y1, double z1) {
            return Shapes.box(x0 / 16.0, y0 / 16.0, z0 / 16.0, x1 / 16.0, y1 / 16.0, z1 / 16.0);
        }

        public static VoxelShape rotateFromNorth(Direction facing, VoxelShape northShape) {
            if (facing == Direction.NORTH || facing.getAxis().isVertical()) {
                return northShape;
            }
            VoxelShape result = Shapes.empty();
            for (AABB b : northShape.toAabbs()) {
                VoxelShape rotated = switch (facing) {
                    case EAST -> Shapes.box(1.0 - b.maxZ, b.minY, b.minX, 1.0 - b.minZ, b.maxY, b.maxX);
                    case SOUTH -> Shapes.box(1.0 - b.maxX, b.minY, 1.0 - b.maxZ, 1.0 - b.minX, b.maxY, 1.0 - b.minZ);
                    case WEST -> Shapes.box(b.minZ, b.minY, 1.0 - b.maxX, b.maxZ, b.maxY, 1.0 - b.minX);
                    default -> Shapes.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
                };
                result = Shapes.or(result, rotated);
            }
            return result.optimize();
        }

        public static Map<Direction, VoxelShape> buildHorizontalCache(VoxelShape northShape) {
            Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
            VoxelShape optNorth = northShape.optimize();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                map.put(dir, rotateFromNorth(dir, optNorth));
            }
            return map;
        }
    }

    protected AbstractPortNpcAnchorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public abstract HarborFacilityType facilityType();

    protected abstract VoxelShape anchorShape(BlockState state);

    /** 多格设施仅在主锚格返回 true；单格设施恒返回 true。 */
    protected boolean isAnchorPrimary(BlockState state) {
        return true;
    }

    /** 将方块内任意格位置归一化到持有 BlockEntity 的唯一主锚坐标。 */
    protected BlockPos resolvePrimaryAnchorPos(BlockState state, BlockPos pos) {
        return pos;
    }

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
        return anchorShape(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return anchorShape(state);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        BlockPos primaryPos = resolvePrimaryAnchorPos(state, pos);
        if (!level.isClientSide && player instanceof ServerPlayer sp
                && level.getBlockEntity(primaryPos) instanceof AbstractPortNpcAnchorBlockEntity be) {
            be.openPortMenu(sp);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!isAnchorPrimary(state)) {
            return;
        }
        if (!level.isClientSide && !state.is(oldState.getBlock())
                && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            if (facilityType() == HarborFacilityType.ADMIRALTY) {
                var rec = HarborRegistrySavedData.get(sl).registerUnownedIfAbsent(sl, pos);
                if (level.getBlockEntity(pos) instanceof com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity admBe
                        && admBe.harborId() == null) {
                    admBe.applyStateFromRecord(rec);
                }
            } else {
                HarborRegistrySavedData.get(sl).onFacilityChanged(sl, pos, facilityType(), true);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (isAnchorPrimary(state) && !state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                be.despawnManagedNpc();
            }
            if (!level.isClientSide && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
                if (facilityType() == HarborFacilityType.ADMIRALTY) {
                    HarborRegistrySavedData.get(sl).deregisterHarborAt(sl, pos);
                } else {
                    HarborRegistrySavedData.get(sl).onFacilityChanged(sl, pos, facilityType(), false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
