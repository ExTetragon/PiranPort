package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import com.lex0v0.piranport.registry.ModItems;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

// 归航浮标方块（piranport:homing_buoy）：
// 主世界与深海意志世界双维通用，支持陆地与开阔海面漂浮放置，燃油桶 4 格充能；
// 重写 NeoForge IBlockExtension#getRespawnPosition（零 Mixin）实现优先陆地、回退浮标顶面/海面的安全复活，他维绝不爆炸。
public final class HomingBuoyBlock extends Block {
    public static final MapCodec<HomingBuoyBlock> CODEC = simpleCodec(HomingBuoyBlock::new);
    public static final IntegerProperty CHARGES = IntegerProperty.create("charges", 0, AbyssalDimensionConstants.HOMING_BUOY_MAX_CHARGES);
    public static final ResourceLocation BIND_ADVANCEMENT_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/bind_homing_buoy");

    // 八角甲板与归航落点共用高度，四向引导灯不凸出落脚面。
    private static final double DECK_HEIGHT = 14.0;
    private static final double DECK_TOP_Y = DECK_HEIGHT / 16.0;
    private static final VoxelShape SHAPE = OctagonalShape.upright(0.75, DECK_HEIGHT);

    private static final List<Vec3i> HORIZONTAL_OFFSETS = List.of(
            new Vec3i(0, 0, -1),
            new Vec3i(-1, 0, 0),
            new Vec3i(0, 0, 1),
            new Vec3i(1, 0, 0),
            new Vec3i(-1, 0, -1),
            new Vec3i(1, 0, -1),
            new Vec3i(-1, 0, 1),
            new Vec3i(1, 0, 1)
    );

    public HomingBuoyBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CHARGES, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGES);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return AbyssalDimensionConstants.homingBuoyComparatorSignal(state.getValue(CHARGES));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive()) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        int charges = state.getValue(CHARGES);
        if (stack.is(ModItems.FUEL_OIL_BUCKET.get())) {
            if (!AbyssalDimensions.isSupportedHomingBuoyDimension(level.dimension())) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("message.piranport.homing_buoy.wrong_dimension"), true);
                    level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.6F, 0.7F);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (charges < AbyssalDimensionConstants.HOMING_BUOY_MAX_CHARGES) {
                if (!level.isClientSide) {
                    BlockState next = state.setValue(CHARGES, charges + 1);
                    level.setBlock(pos, next, 3);
                    level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, next));
                    level.playSound(null, pos, com.lex0v0.piranport.registry.ModSounds.BUOY_BIND.get(), SoundSource.BLOCKS, 0.85F, 0.95F);
                    level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.65F, 1.0F);
                    ItemStack result = ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET));
                    player.setItemInHand(hand, result);
                    player.displayClientMessage(Component.translatable(
                            "message.piranport.homing_buoy.charged",
                            charges + 1, AbyssalDimensionConstants.HOMING_BUOY_MAX_CHARGES), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.homing_buoy.full"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        if (hand == InteractionHand.MAIN_HAND
                && player.getOffhandItem().is(ModItems.FUEL_OIL_BUCKET.get())
                && charges < AbyssalDimensionConstants.HOMING_BUOY_MAX_CHARGES) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (!AbyssalDimensions.isSupportedHomingBuoyDimension(level.dimension())) {
            // 下界、末地及其他维度绝不爆炸，仅给出温和提示。
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.homing_buoy.wrong_dimension"), true);
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.6F, 0.7F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        int charges = state.getValue(CHARGES);
        if (charges <= 0) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.homing_buoy.uncharged"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            sp.setRespawnPosition(level.dimension(), pos, 0.0F, false, true);
            level.playSound(null, pos, com.lex0v0.piranport.registry.ModSounds.BUOY_BIND.get(), SoundSource.BLOCKS, 0.95F, 1.08F);
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.homing_buoy.bound",
                    charges, AbyssalDimensionConstants.HOMING_BUOY_MAX_CHARGES), true);
            var advHolder = sp.server.getAdvancements().get(BIND_ADVANCEMENT_ID);
            if (advHolder != null) {
                sp.getAdvancements().award(advHolder, "bind_buoy");
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // 零 Mixin 双级海陆安全复活：优先周边实心陆地/码头格，若漂浮于开阔海面则直接稳落于浮标宽顶面或紧邻安全水面。
    @Override
    public Optional<ServerPlayer.RespawnPosAngle> getRespawnPosition(
            BlockState state, EntityType<?> type, LevelReader levelReader, BlockPos pos, float orientation) {
        if (state.getValue(CHARGES) <= 0) {
            return Optional.empty();
        }
        if (levelReader instanceof Level lvl && !AbyssalDimensions.isSupportedHomingBuoyDimension(lvl.dimension())) {
            return Optional.empty();
        }

        // 第 1 级：优先周边 8 邻实心码头/陆地安全站位（与原版重生锚陆地体验一致）。
        Optional<Vec3> landPos = findLandStandUpPosition(type, levelReader, pos, true);
        if (landPos.isEmpty()) {
            landPos = findLandStandUpPosition(type, levelReader, pos, false);
        }
        if (landPos.isPresent()) {
            return Optional.of(ServerPlayer.RespawnPosAngle.of(landPos.get(), pos));
        }

        // 第 2 级（开阔海面漂浮模式）：优先稳立于浮标平顶中央（普通态不沉水，舰娘态一步入海）。
        if (isClearHeadroom(levelReader, pos.above()) && isClearHeadroom(levelReader, pos.above(2))) {
            Vec3 topCenter = new Vec3(pos.getX() + 0.5, pos.getY() + DECK_TOP_Y, pos.getZ() + 0.5);
            return Optional.of(new ServerPlayer.RespawnPosAngle(topCenter, orientation));
        }

        // 第 2b 级兜底：浮标顶被遮挡时，允许落于紧邻的开阔无遮挡水面。
        for (Vec3i off : HORIZONTAL_OFFSETS) {
            BlockPos surface = pos.offset(off);
            if (levelReader.getFluidState(surface.below()).is(FluidTags.WATER)
                    && isClearHeadroom(levelReader, surface)
                    && isClearHeadroom(levelReader, surface.above())) {
                Vec3 waterSpot = new Vec3(surface.getX() + 0.5, surface.getY() + 0.1, surface.getZ() + 0.5);
                return Optional.of(ServerPlayer.RespawnPosAngle.of(waterSpot, pos));
            }
        }
        return Optional.empty();
    }

    private static Optional<Vec3> findLandStandUpPosition(EntityType<?> type, LevelReader level,
                                                          BlockPos origin, boolean checkDangerous) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy : new int[]{0, -1, 1}) {
            for (Vec3i off : HORIZONTAL_OFFSETS) {
                cursor.set(origin.getX() + off.getX(), origin.getY() + dy, origin.getZ() + off.getZ());
                Vec3 spot = DismountHelper.findSafeDismountLocation(type, level, cursor, checkDangerous);
                if (spot != null) {
                    return Optional.of(spot);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isClearHeadroom(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        if (state.getFluidState().is(FluidTags.LAVA)) {
            return false;
        }
        return !state.is(Blocks.FIRE) && !state.is(Blocks.SOUL_FIRE)
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.SWEET_BERRY_BUSH);
    }

    // 真实死亡复活扣除 1 格充能（由 PlayerRespawnPositionEvent 在非末地凯旋路径调用）。
    public static boolean consumeCharge(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof HomingBuoyBlock)) {
            return false;
        }
        int cur = state.getValue(CHARGES);
        if (cur <= 0) {
            return false;
        }
        BlockState updated = state.setValue(CHARGES, cur - 1);
        level.setBlock(pos, updated, 3);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(updated));
        level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int charges = state.getValue(CHARGES);
        if (charges > 0 && random.nextInt(5) == 0) {
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.65;
            double y = pos.getY() + DECK_TOP_Y + 0.08;
            double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.65;
            level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, 0.015 * charges, 0.0);
        }
    }
}
