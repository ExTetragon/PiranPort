package com.lex0v0.piranport.mixin.client;

import com.lex0v0.piranport.client.render.rigging.ShipgirlSkinResolver;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 客户端专属玩家皮肤覆写：变身态与舰装/船坞 GUI 预览自动切换为对应舰娘 Slim 皮肤，专服永不加载。
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void piranport$overrideShipgirlSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin original = cir.getReturnValue();
        PlayerSkin replaced = ShipgirlSkinResolver.overridePlayerSkin((AbstractClientPlayer) (Object) this, original);
        if (replaced != null && replaced != original) {
            cir.setReturnValue(replaced);
        }
    }
}
