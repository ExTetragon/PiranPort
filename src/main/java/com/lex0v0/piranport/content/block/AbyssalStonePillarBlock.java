package com.lex0v0.piranport.content.block;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 深海建筑瘦身石柱（方案 A + 1px 缩进）：
 * <ul>
 *   <li>孤立段（{@code single}）：两端完整 {@code 16×16×3px} 柱头/柱础，中段缩进至 {@code 14×14×10px}；</li>
 *   <li>顶/正端段（{@code top}）：沿轴正方向端（+Y/+X/+Z）保留 {@code 16×16×3px} 柱头，其余 {@code 13px} 为 {@code 14×14} 瘦身柱干；</li>
 *   <li>中段（{@code middle}）：整格 {@code 14×14×16px} 贯通凹槽柱干；</li>
 *   <li>底/负端段（{@code bottom}）：沿轴负方向端（-Y/-X/-Z）保留 {@code 16×16×3px} 柱础，其余 {@code 13px} 为 {@code 14×14} 瘦身柱干。</li>
 * </ul>
 * 支持三轴放置、含水（水下遗迹/桩基无气泡空隙）以及结构旋转/镜像时正负端柱头柱础自动翻转。
 */
public class AbyssalStonePillarBlock extends RotatedPillarBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<AbyssalStonePillarBlock> CODEC = simpleCodec(AbyssalStonePillarBlock::new);
    public static final EnumProperty<PillarPart> PART = EnumProperty.create("part", PillarPart.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public static final int SHAFT_INSET_PX = 1;
    public static final int CAP_THICKNESS_PX = 3;

    public enum PillarPart implements StringRepresentable {
        SINGLE,
        TOP,
        MIDDLE,
        BOTTOM;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        public PillarPart flipped() {
            return switch (this) {
                case TOP -> BOTTOM;
                case BOTTOM -> TOP;
                case SINGLE, MIDDLE -> this;
            };
        }
    }

    /** 零注册表依赖的纯几何与状态推演规则，可供零 Bootstrap JUnit 5 直接单测。 */
    public static final class Rules {
        private static final Map<Direction.Axis, Map<PillarPart, VoxelShape>> SHAPES = buildShapes();

        private Rules() {}

        /** 沿轴正方向（+Y UP / +X EAST / +Z SOUTH），与 blockstates 旋转及 VoxelShape 定义严格一致。 */
        public static Direction positiveDirection(Direction.Axis axis) {
            return switch (axis) {
                case X -> Direction.EAST;
                case Y -> Direction.UP;
                case Z -> Direction.SOUTH;
            };
        }

        /** 根据轴向正/负两端是否存在同轴同种石柱，计算柱段部位。 */
        public static PillarPart resolvePart(boolean connectPositiveEnd, boolean connectNegativeEnd) {
            if (connectPositiveEnd && connectNegativeEnd) {
                return PillarPart.MIDDLE;
            }
            if (connectNegativeEnd) {
                return PillarPart.TOP;
            }
            if (connectPositiveEnd) {
                return PillarPart.BOTTOM;
            }
            return PillarPart.SINGLE;
        }

        /** 计算经世界旋转后的新轴向。 */
        public static Direction.Axis rotateAxis(Direction.Axis axis, Rotation rotation) {
            return rotation.rotate(positiveDirection(axis)).getAxis();
        }

        /** 计算经世界旋转后的柱段部位（若原正端落入新轴负方向则翻转 TOP/BOTTOM）。 */
        public static PillarPart rotatePart(Direction.Axis axis, PillarPart part, Rotation rotation) {
            Direction rotatedPos = rotation.rotate(positiveDirection(axis));
            return rotatedPos.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? part.flipped() : part;
        }

        /** 计算经世界镜像后的柱段部位（若本轴被镜像翻转则互换 TOP/BOTTOM）。 */
        public static PillarPart mirrorPart(Direction.Axis axis, PillarPart part, Mirror mirror) {
            Direction mirroredPos = mirror.mirror(positiveDirection(axis));
            return mirroredPos.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? part.flipped() : part;
        }

        public static VoxelShape shapeFor(Direction.Axis axis, PillarPart part) {
            return SHAPES.get(axis).get(part);
        }

        private static Map<Direction.Axis, Map<PillarPart, VoxelShape>> buildShapes() {
            Map<Direction.Axis, Map<PillarPart, VoxelShape>> byAxis = new EnumMap<>(Direction.Axis.class);
            double inMin = SHAFT_INSET_PX;
            double inMax = 16.0 - SHAFT_INSET_PX;
            double capLow = CAP_THICKNESS_PX;
            double capHigh = 16.0 - CAP_THICKNESS_PX;

            for (Direction.Axis axis : Direction.Axis.values()) {
                Map<PillarPart, VoxelShape> byPart = new EnumMap<>(PillarPart.class);
                VoxelShape bottomCap = axisBox(axis, 0.0, 16.0, 0.0, capLow);
                VoxelShape topCap = axisBox(axis, 0.0, 16.0, capHigh, 16.0);

                byPart.put(PillarPart.SINGLE, Shapes.or(
                        bottomCap,
                        axisBox(axis, inMin, inMax, capLow, capHigh),
                        topCap
                ).optimize());
                byPart.put(PillarPart.TOP, Shapes.or(
                        axisBox(axis, inMin, inMax, 0.0, capHigh),
                        topCap
                ).optimize());
                byPart.put(PillarPart.MIDDLE, axisBox(axis, inMin, inMax, 0.0, 16.0).optimize());
                byPart.put(PillarPart.BOTTOM, Shapes.or(
                        bottomCap,
                        axisBox(axis, inMin, inMax, capLow, 16.0)
                ).optimize());
                byAxis.put(axis, byPart);
            }
            return byAxis;
        }

        private static VoxelShape axisBox(Direction.Axis axis, double crossMin, double crossMax,
                                          double alongMin, double alongMax) {
            return switch (axis) {
                case Y -> Shapes.box(crossMin / 16.0, alongMin / 16.0, crossMin / 16.0,
                        crossMax / 16.0, alongMax / 16.0, crossMax / 16.0);
                case X -> Shapes.box(alongMin / 16.0, crossMin / 16.0, crossMin / 16.0,
                        alongMax / 16.0, crossMax / 16.0, crossMax / 16.0);
                case Z -> Shapes.box(crossMin / 16.0, crossMin / 16.0, alongMin / 16.0,
                        crossMax / 16.0, crossMax / 16.0, alongMax / 16.0);
            };
        }
    }

    public AbyssalStonePillarBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(AXIS, Direction.Axis.Y)
                .setValue(PART, PillarPart.SINGLE)
                .setValue(WATERLOGGED, false));
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PART, WATERLOGGED);
    }

    public static Direction positiveDirection(Direction.Axis axis) {
        return Rules.positiveDirection(axis);
    }

    public static PillarPart resolvePart(boolean connectPositiveEnd, boolean connectNegativeEnd) {
        return Rules.resolvePart(connectPositiveEnd, connectNegativeEnd);
    }

    public static Direction.Axis rotateAxis(Direction.Axis axis, Rotation rotation) {
        return Rules.rotateAxis(axis, rotation);
    }

    public static PillarPart rotatePart(Direction.Axis axis, PillarPart part, Rotation rotation) {
        return Rules.rotatePart(axis, part, rotation);
    }

    public static PillarPart mirrorPart(Direction.Axis axis, PillarPart part, Mirror mirror) {
        return Rules.mirrorPart(axis, part, mirror);
    }

    public static VoxelShape shapeFor(Direction.Axis axis, PillarPart part) {
        return Rules.shapeFor(axis, part);
    }

    public boolean connectsTo(BlockState neighborState, Direction.Axis axis) {
        return neighborState.is(this) && neighborState.getValue(AXIS) == axis;
    }

    public BlockState resolveStateInWorld(BlockGetter level, BlockPos pos, Direction.Axis axis, boolean waterlogged) {
        Direction posDir = positiveDirection(axis);
        boolean connectPos = connectsTo(level.getBlockState(pos.relative(posDir)), axis);
        boolean connectNeg = connectsTo(level.getBlockState(pos.relative(posDir.getOpposite())), axis);
        return defaultBlockState()
                .setValue(AXIS, axis)
                .setValue(PART, resolvePart(connectPos, connectNeg))
                .setValue(WATERLOGGED, waterlogged);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.getClickedFace().getAxis();
        BlockPos pos = context.getClickedPos();
        boolean waterlogged = context.getLevel().getFluidState(pos).getType() == Fluids.WATER;
        return resolveStateInWorld(context.getLevel(), pos, axis, waterlogged);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        Direction.Axis axis = state.getValue(AXIS);
        if (direction.getAxis() == axis) {
            Direction posDir = positiveDirection(axis);
            Direction negDir = posDir.getOpposite();
            BlockState posState = direction == posDir ? neighborState : level.getBlockState(pos.relative(posDir));
            BlockState negState = direction == negDir ? neighborState : level.getBlockState(pos.relative(negDir));
            PillarPart updated = resolvePart(connectsTo(posState, axis), connectsTo(negState, axis));
            if (updated != state.getValue(PART)) {
                return state.setValue(PART, updated);
            }
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        Direction.Axis axis = state.getValue(AXIS);
        if (direction.getAxis() == axis && connectsTo(adjacentState, axis)) {
            return true;
        }
        return super.skipRendering(state, adjacentState, direction);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeFor(state.getValue(AXIS), state.getValue(PART));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction.Axis axis = state.getValue(AXIS);
        PillarPart part = state.getValue(PART);
        return state
                .setValue(AXIS, rotateAxis(axis, rotation))
                .setValue(PART, rotatePart(axis, part, rotation));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction.Axis axis = state.getValue(AXIS);
        PillarPart part = state.getValue(PART);
        return state.setValue(PART, mirrorPart(axis, part, mirror));
    }
}
