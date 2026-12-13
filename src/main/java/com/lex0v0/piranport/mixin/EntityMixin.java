package com.lex0v0.piranport.mixin;

import com.lex0v0.piranport.rigging.ShipSurfaceNavigation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// 水面浮航增强：在 Entity#collide 放行水面跨阶，并在水体刷新/移动灭火判定中为水面浮航舰娘与深海舰豁免脚下原版海水灭火。
@Mixin(Entity.class)
public abstract class EntityMixin {
    @ModifyExpressionValue(
            method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;onGround()Z"))
    private boolean piranport$allowWaterSurfaceStepUp(boolean original) {
        return original || ShipSurfaceNavigation.canStepUpFromWaterSurface((Entity) (Object) this);
    }

    @WrapOperation(
            method = "updateInWaterStateAndDoWaterCurrentPushing()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;clearFire()V"))
    private void piranport$exemptSurfaceWaterClearFire(Entity instance, Operation<Void> original) {
        if (ShipSurfaceNavigation.shouldExemptWaterExtinguish(instance)) {
            return;
        }
        original.call(instance);
    }

    @ModifyExpressionValue(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isInWaterRainOrBubble()Z"))
    private boolean piranport$exemptMoveWaterExtinguishCheck(boolean original) {
        if (!original) return false;
        Entity self = (Entity) (Object) this;
        if (ShipSurfaceNavigation.shouldExemptWaterExtinguish(self)) {
            return ShipSurfaceNavigation.isInRainOrBubbleOnly(self);
        }
        return true;
    }

    @ModifyExpressionValue(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isInFluidType(Ljava/util/function/BiPredicate;)Z"))
    private boolean piranport$exemptMoveWaterFluidExtinguishCheck(boolean original) {
        if (!original) return false;
        Entity self = (Entity) (Object) this;
        if (ShipSurfaceNavigation.shouldExemptWaterExtinguish(self)) {
            return ShipSurfaceNavigation.isInNonWaterExtinguishFluid(self);
        }
        return true;
    }
}
