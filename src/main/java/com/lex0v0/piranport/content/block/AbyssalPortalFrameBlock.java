package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

// 0.3.0 / 0.3.3 / 0.3.4 惰性深海传送门框架（完好与裂损共用）：
// 依据上下与水平相邻门框自动连接切换孤立/竖直/水平/转角形态；空手提示缺少激活凭证；手持深海调谐密钥右键完好门框给出专属共振反馈。
public class AbyssalPortalFrameBlock extends Block {
    public enum FrameShape implements StringRepresentable {
        ISOLATED("isolated"),
        VERTICAL("vertical"),
        HORIZONTAL("horizontal"),
        CORNER("corner");

        private final String serializedName;

        FrameShape(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final EnumProperty<FrameShape> SHAPE = EnumProperty.create("shape", FrameShape.class);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

    private final boolean cracked;

    public AbyssalPortalFrameBlock(Properties properties, boolean cracked) {
        super(properties);
        this.cracked = cracked;
        registerDefaultState(stateDefinition.any()
                .setValue(SHAPE, FrameShape.ISOLATED)
                .setValue(AXIS, Direction.Axis.X));
    }

    public boolean isCracked() {
        return cracked;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE, AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction.Axis fallback = context.getHorizontalDirection().getClockWise().getAxis();
        return defaultBlockState()
                .setValue(SHAPE, computeShape(level, pos))
                .setValue(AXIS, computeAxis(level, pos, fallback));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return state.setValue(SHAPE, computeShape(level, pos))
                .setValue(AXIS, computeAxis(level, pos, state.getValue(AXIS)));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90, COUNTERCLOCKWISE_90 -> state.setValue(AXIS,
                    state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
            default -> state;
        };
    }

    public static Direction.Axis computeAxis(LevelReader level, BlockPos pos, Direction.Axis fallback) {
        boolean ew = isFrame(level.getBlockState(pos.east())) || isFrame(level.getBlockState(pos.west()));
        boolean ns = isFrame(level.getBlockState(pos.north())) || isFrame(level.getBlockState(pos.south()));
        if (ns && !ew) {
            return Direction.Axis.Z;
        }
        if (ew && !ns) {
            return Direction.Axis.X;
        }
        return fallback == Direction.Axis.Z ? Direction.Axis.Z : Direction.Axis.X;
    }

    public static FrameShape computeShape(LevelReader level, BlockPos pos) {
        boolean vert = isFrame(level.getBlockState(pos.above())) || isFrame(level.getBlockState(pos.below()));
        boolean horiz = isFrame(level.getBlockState(pos.north()))
                || isFrame(level.getBlockState(pos.south()))
                || isFrame(level.getBlockState(pos.east()))
                || isFrame(level.getBlockState(pos.west()));
        if (vert && horiz) {
            return FrameShape.CORNER;
        }
        if (vert) {
            return FrameShape.VERTICAL;
        }
        if (horiz) {
            return FrameShape.HORIZONTAL;
        }
        return FrameShape.ISOLATED;
    }

    private static boolean isFrame(BlockState state) {
        return state.getBlock() instanceof AbyssalPortalFrameBlock;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive()) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (!stack.is(ModItems.ABYSSAL_TUNING_KEY.get())) {
            if (!stack.isEmpty()) {
                return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
            }
            if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(ModItems.ABYSSAL_TUNING_KEY.get())) {
                return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            if (cracked) {
                player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.cracked"), true);
            } else if (!AbyssalDimensions.isSupportedPortalDimension(level.dimension())) {
                player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.wrong_dimension"), true);
            } else {
                AbyssalPortalShape.ActivationResult result = AbyssalPortalShape.tryActivate(level, pos, hitResult.getDirection());
                switch (result) {
                    case ACTIVATED -> {
                        player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.activated"), true);
                        level.playSound(null, pos, com.lex0v0.piranport.registry.ModSounds.SUBMARINE_DIVE.get(), SoundSource.BLOCKS, 0.95F, 0.88F);
                        level.playSound(null, pos, com.lex0v0.piranport.registry.ModSounds.CAMPAIGN_WAVE_START.get(), SoundSource.BLOCKS, 0.75F, 1.05F);
                        if (level instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.PORTAL,
                                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5,
                                    32, 0.65, 0.65, 0.65, 0.18);
                        }
                    }
                    case ALREADY_ACTIVE ->
                            player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.already_active"), true);
                    case CONTAINS_CRACKED ->
                            player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.frame_has_cracked"), true);
                    case INVALID_SIZE ->
                            player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.invalid_size"), true);
                    case INCOMPLETE ->
                            player.displayClientMessage(Component.translatable("message.piranport.abyssal_portal_frame.incomplete_frame"), true);
                }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            String key = cracked
                    ? "message.piranport.abyssal_portal_frame.cracked"
                    : "message.piranport.abyssal_portal_frame.dormant";
            player.displayClientMessage(Component.translatable(key), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
