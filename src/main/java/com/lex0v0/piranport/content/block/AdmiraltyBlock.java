package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.AdmiraltyBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// 提督府方块（C 类 1×2 竖向两格试点 · 方案 C 舰队经纬地球仪战略台）：LOWER 为罗盘玫瑰战略仪台主锚（唯一 BE、秘书舰投影与 ±12 格注册，兼作 1:1 物品栏主体）；UPPER 为黄铜经纬双环与深海蓝战略地球仪，交互与绑定均归一化至 LOWER。
public final class AdmiraltyBlock extends AbstractPortNpcAnchorBlock {
    public static final MapCodec<AdmiraltyBlock> CODEC = simpleCodec(AdmiraltyBlock::new);
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    /** 零注册表依赖的 1×2 提督府主从契约与四向形状规则，供零 Bootstrap JUnit 5 直接单测。 */
    public static final class MultiBlockRules {
        private static final Map<Direction, VoxelShape> LOWER_SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
                Shapes4Way.boxPx(1, 0, 1, 15, 4, 15),    // 阶梯式罗盘玫瑰基座
                Shapes4Way.boxPx(4, 4, 4, 12, 13, 12),   // 舰队锚徽与海图柱身
                Shapes4Way.boxPx(2, 13, 2, 14, 16, 14)   // 黄铜四爪战略托台
        ));
        private static final Map<Direction, VoxelShape> UPPER_SHAPES = Shapes4Way.buildHorizontalCache(Shapes.or(
                Shapes4Way.boxPx(7, 0, 7, 9, 16, 9),     // 极轴与北极星顶针
                Shapes4Way.boxPx(1, 1, 1, 15, 15, 15)    // 黄铜经纬双环与深海蓝战略地球仪
        ));

        private MultiBlockRules() {}

        public static boolean isPrimary(DoubleBlockHalf half) {
            return half == DoubleBlockHalf.LOWER;
        }

        public static int partnerOffsetY(DoubleBlockHalf half) {
            return half == DoubleBlockHalf.LOWER ? 1 : -1;
        }

        public static BlockPos anchorPosFor(DoubleBlockHalf half, BlockPos clickedPos) {
            return half == DoubleBlockHalf.UPPER ? clickedPos.below() : clickedPos;
        }

        public static VoxelShape shapeFor(Direction facing, DoubleBlockHalf half) {
            Map<Direction, VoxelShape> cache = half == DoubleBlockHalf.UPPER ? UPPER_SHAPES : LOWER_SHAPES;
            return cache.getOrDefault(facing, cache.get(Direction.NORTH));
        }
    }

    public AdmiraltyBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER));
    }

    /** 将玩家点击/绑定的提督府任意格位置归一化到持有 BE 的唯一主锚（LOWER）。 */
    public static BlockPos resolveAnchorPos(BlockState state, BlockPos pos) {
        return VerticalDoubleBlockSupport.resolveAnchorPos(state, pos, AdmiraltyBlock.class);
    }

    /** 零区块强载安全拆除已注销提督府：清空方块实体信息并驱散秘书舰，移除上下两格后掉落无组件的干净提督府物品。 */
    public static boolean breakAndDropClean(ServerLevel overworld, @Nullable BlockPos pos) {
        if (overworld == null || pos == null || overworld.dimension() != Level.OVERWORLD) {
            return false;
        }
        LevelChunk chunk = overworld.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            return false;
        }
        BlockState state = chunk.getBlockState(pos);
        if (!(state.getBlock() instanceof AdmiraltyBlock)) {
            return false;
        }
        BlockPos lowerPos = resolveAnchorPos(state, pos);
        BlockState lowerState = lowerPos.equals(pos) ? state : chunk.getBlockState(lowerPos);
        if (chunk.getBlockEntity(lowerPos) instanceof AdmiraltyBlockEntity admBe) {
            admBe.clearHarborState();
        }
        BlockPos upperPos = lowerPos.above();
        BlockState upperState = chunk.getBlockState(upperPos);
        if (upperState.is(ModBlocks.ADMIRALTY.get()) && upperState.getValue(HALF) == DoubleBlockHalf.UPPER) {
            int upperFlags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
            overworld.setBlock(upperPos, Blocks.AIR.defaultBlockState(), upperFlags);
            overworld.updateNeighborsAt(upperPos, ModBlocks.ADMIRALTY.get());
        }
        if (lowerState.is(ModBlocks.ADMIRALTY.get())) {
            int lowerFlags = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
            overworld.setBlock(lowerPos, Blocks.AIR.defaultBlockState(), lowerFlags);
            overworld.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, lowerPos, Block.getId(lowerState));
            Block.popResource(overworld, lowerPos, new ItemStack(ModItems.ADMIRALTY_ITEM.get()));
            return true;
        }
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ADMIRALTY;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean isAnchorPrimary(BlockState state) {
        return MultiBlockRules.isPrimary(state.getValue(HALF));
    }

    @Override
    protected BlockPos resolvePrimaryAnchorPos(BlockState state, BlockPos pos) {
        return MultiBlockRules.anchorPosFor(state.getValue(HALF), pos);
    }

    @Override
    protected VoxelShape anchorShape(BlockState state) {
        return MultiBlockRules.shapeFor(state.getValue(FACING), state.getValue(HALF));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return VerticalDoubleBlockSupport.stateForPlacement(context, this.defaultBlockState(), FACING);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER) return;
        VerticalDoubleBlockSupport.placeUpperHalf(level, pos, state);
        if (!level.isClientSide && level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD
                && placer instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) {
            AdmiraltyStorageData storage = stack.get(ModDataComponents.ADMIRALTY_STORAGE.get());
            Component nameComp = stack.get(DataComponents.CUSTOM_NAME);
            String customName = nameComp == null ? "" : HarborInfrastructureMath.sanitizeHarborName(nameComp.getString());
            var res = HarborRegistrySavedData.get(sl).registerFromPlayerPlacement(
                    sl, pos, sp.getUUID(), storage, customName);
            if (sl.getBlockEntity(pos) instanceof AdmiraltyBlockEntity admBe) {
                admBe.applyStateFromRecord(res.record());
            }
            if (res.regeneratedDuplicateId()) {
                sp.displayClientMessage(Component.translatable("message.piranport.admiralty.duplicate_id_regenerated"), true);
            }
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (!VerticalDoubleBlockSupport.isPartnerValid(this, state, direction, neighborState, FACING)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        VerticalDoubleBlockSupport.handlePlayerWillDestroy(level, pos, state, player, this, null);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return MultiBlockRules.isPrimary(state.getValue(HALF)) ? new AdmiraltyBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || !MultiBlockRules.isPrimary(state.getValue(HALF))) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.ADMIRALTY.get(), AdmiraltyBlockEntity::serverTick);
    }
}
