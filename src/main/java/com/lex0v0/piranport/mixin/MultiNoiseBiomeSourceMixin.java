package com.lex0v0.piranport.mixin;

import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 0.3.3 / 0.3.11 零前置主世界深渊海域注入：仅拦截主世界 OVERWORLD 且原群系属于 #minecraft:is_ocean 的采样点（连片覆盖内部浅海海山避免蓝水缝隙，绝不侵入陆地、沙滩、河流或洞穴）。
@Mixin(MultiNoiseBiomeSource.class)
public abstract class MultiNoiseBiomeSourceMixin {
    // 0=未判定, 1=非主世界, 2=主世界（MultiNoiseBiomeSource 参数表构造后不可变，缓存消除每 quart 重复 stable() 检查）。
    @Unique
    private byte piranport$overworldState;

    @Shadow
    public abstract boolean stable(ResourceKey<MultiNoiseBiomeSourceParameterList> resourceKey);

    @Unique
    private boolean piranport$isOverworld() {
        byte state = this.piranport$overworldState;
        if (state == 0) {
            state = this.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD) ? (byte) 2 : (byte) 1;
            this.piranport$overworldState = state;
        }
        return state == 2;
    }

    @Inject(method = "collectPossibleBiomes", at = @At("RETURN"), cancellable = true)
    private void piranport$appendAbyssalWaters(CallbackInfoReturnable<Stream<Holder<Biome>>> cir) {
        if (!this.piranport$isOverworld()) {
            return;
        }
        Holder<Biome> abyssal = AbyssalBiomeInjection.activeHolder();
        if (abyssal != null) {
            cir.setReturnValue(Stream.concat(cir.getReturnValue(), Stream.of(abyssal)));
        }
    }

    @Inject(
            method = "getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;",
            at = @At("RETURN"),
            cancellable = true)
    private void piranport$injectAbyssalWaters(int x, int y, int z, Climate.Sampler sampler,
                                               CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!this.piranport$isOverworld()) {
            return;
        }
        Holder<Biome> orig = cir.getReturnValue();
        if (orig == null || !orig.is(BiomeTags.IS_OCEAN)) {
            return;
        }
        Holder<Biome> abyssal = AbyssalBiomeInjection.activeHolder();
        if (abyssal != null && AbyssalBiomeInjection.shouldInjectAtQuartUnchecked(x, z)) {
            cir.setReturnValue(abyssal);
        }
    }
}
