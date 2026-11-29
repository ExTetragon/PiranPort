package com.lex0v0.piranport.item;

import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.entity.projectile.NavalCombatDamage;
import com.lex0v0.piranport.logging.ModLog;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// 可合成演习标靶浮标：右键水面或陆地顶面部署演习标靶，生存模式单玩家限 1 艘（先验后扣、支持潜行右键远程解绑旧配额）。
public final class NavalTargetBuoyItem extends Item {
    public NavalTargetBuoyItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)
                || !PlayerRiggingRules.isEligiblePlayer(sp) || sp.isSpectator()) {
            return InteractionResultHolder.pass(stack);
        }

        // 潜行右键：远程撤销已记录的标靶配额（用于旧标靶落在未加载区块时解绑；旧靶重载时将自动自毁）。
        if (sp.isShiftKeyDown()) {
            UUID active = PlayerRiggingRules.activeTargetDummy(sp);
            if (active != null) {
                NavalTargetDummyEntity.revokeDeployment(sp, active);
                sp.displayClientMessage(Component.translatable("message.piranport.target_buoy.unbound"), true);
                return InteractionResultHolder.success(stack);
            }
            return InteractionResultHolder.pass(stack);
        }

        Vec3 eye = sp.getEyePosition();
        Vec3 reachEnd = eye.add(sp.getLookAngle().scale(Math.max(4.5, sp.blockInteractionRange())));
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(sl, eye, reachEnd, 1.0)) {
            return InteractionResultHolder.fail(stack);
        }
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (!sp.isCreative() && PlayerRiggingRules.activeTargetDummy(sp) != null) {
            sp.displayClientMessage(Component.translatable("message.piranport.target_buoy.quota_reached"), true);
            return InteractionResultHolder.fail(stack);
        }

        // 无 Shift 瞄准开阔天空：零新物品原地放飞空中演习靶机（共享浮标单人配额与潜行解绑）。
        if (hit.getType() != HitResult.Type.BLOCK) {
            return deployAerialDummy(sl, sp, stack);
        }

        BlockPos pos = hit.getBlockPos();
        var fluid = level.getFluidState(pos);
        boolean waterSurface = fluid.isSource() && fluid.is(FluidTags.WATER)
                && !level.getFluidState(pos.above()).is(FluidTags.WATER);
        if (!waterSurface && (hit.getDirection() != Direction.UP
                || level.getBlockState(pos).getCollisionShape(level, pos).isEmpty())) {
            return InteractionResultHolder.fail(stack);
        }
        BlockPos placement = waterSurface ? pos : pos.above();
        if (level.isOutsideBuildHeight(placement) || !level.mayInteract(sp, pos) || !level.mayInteract(sp, placement)) {
            return InteractionResultHolder.fail(stack);
        }
        Vec3 spawnPos = waterSurface
                ? new Vec3(pos.getX() + 0.5, pos.getY() + fluid.getHeight(level, pos), pos.getZ() + 0.5)
                : Vec3.atBottomCenterOf(placement);

        NavalTargetDummyEntity dummy = ModEntityTypes.NAVAL_TARGET_DUMMY.get().create(sl);
        if (dummy == null) {
            return InteractionResultHolder.fail(stack);
        }
        dummy.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, sp.getYRot(), 0.0F);
        if (!level.getWorldBorder().isWithinBounds(dummy.getBoundingBox()) || !level.noCollision(dummy)) {
            return InteractionResultHolder.fail(stack);
        }
        dummy.setAnchor(spawnPos.x, spawnPos.z);
        if (!sp.isCreative()) {
            dummy.setOwnerUuid(sp.getUUID());
        }
        if (!sl.addFreshEntity(dummy)) {
            return InteractionResultHolder.fail(stack);
        }

        if (!sp.isCreative()) {
            PlayerRiggingRules.setActiveTargetDummy(sp, dummy.getUUID());
            stack.shrink(1);
        }
        sl.playSound(null, spawnPos.x, spawnPos.y, spawnPos.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 1.1F);
        sp.displayClientMessage(Component.translatable("message.piranport.target_buoy.deployed"), true);
        ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", "deploy_dummy", "player", sp.getUUID(), "dummy", dummy.getUUID());
        return InteractionResultHolder.success(stack);
    }

    private static InteractionResultHolder<ItemStack> deployAerialDummy(ServerLevel sl, ServerPlayer sp, ItemStack stack) {
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle().normalize();
        Vec3 spawnPos = eye.add(look.scale(20.0));
        double minValidY = sl.getMinBuildHeight() + 2.0;
        double maxValidY = sl.getMaxBuildHeight() - 3.0;
        spawnPos = new Vec3(spawnPos.x, Math.clamp(spawnPos.y, minValidY, maxValidY), spawnPos.z);
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(sl, eye, spawnPos, 3.0)) {
            return InteractionResultHolder.fail(stack);
        }
        BlockPos blockPos = BlockPos.containing(spawnPos);
        if (sl.isOutsideBuildHeight(blockPos) || NavalCombatDamage.isWaterAt(sl, spawnPos)) {
            return InteractionResultHolder.fail(stack);
        }
        AerialTargetDummyEntity dummy = ModEntityTypes.AERIAL_TARGET_DUMMY.get().create(sl);
        if (dummy == null) {
            return InteractionResultHolder.fail(stack);
        }
        dummy.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, sp.getYRot(), 0.0F);
        if (!sl.getWorldBorder().isWithinBounds(dummy.getBoundingBox()) || !sl.noCollision(dummy)) {
            return InteractionResultHolder.fail(stack);
        }
        dummy.setAnchor(spawnPos.x, spawnPos.y, spawnPos.z);
        if (!sp.isCreative()) {
            dummy.setOwnerUuid(sp.getUUID());
        }
        if (!sl.addFreshEntity(dummy)) {
            return InteractionResultHolder.fail(stack);
        }
        if (!sp.isCreative()) {
            PlayerRiggingRules.setActiveTargetDummy(sp, dummy.getUUID());
            stack.shrink(1);
        }
        sl.playSound(null, spawnPos.x, spawnPos.y, spawnPos.z, SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.8F, 1.1F);
        sp.displayClientMessage(Component.translatable("message.piranport.target_buoy.aerial_deployed"), true);
        ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", "deploy_aerial_dummy", "player", sp.getUUID(), "dummy", dummy.getUUID());
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.piranport.naval_target_buoy.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.piranport.naval_target_buoy.controls").withStyle(ChatFormatting.DARK_AQUA));
    }
}
