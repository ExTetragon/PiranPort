package com.lex0v0.piranport.mixin;

import com.lex0v0.piranport.rigging.ShipSurfaceNavigation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// 海面跳跃与海面着火豁免：在 aiStep 接管水表跳跃，并在 baseTick 为水面浮航舰娘与深海舰豁免脚下原版海水自动灭火。
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Shadow
    private int noJumpDelay;

    @WrapOperation(
            method = "aiStep()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;jumpInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V"))
    private void piranport$handleWaterSurfaceJump(LivingEntity instance, FluidType fluidType, Operation<Void> original) {
        ShipSurfaceNavigation.WaterSurfaceJumpResult result =
                ShipSurfaceNavigation.tryHandleWaterSurfaceJump(instance, fluidType, this.noJumpDelay);
        if (result == ShipSurfaceNavigation.WaterSurfaceJumpResult.CONSUMED_JUMPED) {
            this.noJumpDelay = 10;
            return;
        }
        if (result == ShipSurfaceNavigation.WaterSurfaceJumpResult.CONSUMED_COOLDOWN) {
            return;
        }
        original.call(instance, fluidType);
    }

    @WrapOperation(
            method = "baseTick()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;extinguishFire()V"))
    private void piranport$exemptSurfaceWaterExtinguish(LivingEntity instance, Operation<Void> original) {
        if (ShipSurfaceNavigation.shouldExemptWaterExtinguish(instance)
                && !ShipSurfaceNavigation.hasNonWaterExtinguishSource(instance)) {
            return;
        }
        original.call(instance);
    }
}
