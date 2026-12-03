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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 0.3.3 零前置主世界深海群系注入：仅拦截主世界 OVERWORLD 且原群系属于 #minecraft:is_deep_ocean 的采样点，不干扰陆地或第三方地形模组。
@Mixin(MultiNoiseBiomeSource.class)
public abstract class MultiNoiseBiomeSourceMixin {
    @Shadow
    public abstract boolean stable(ResourceKey<MultiNoiseBiomeSourceParameterList> resourceKey);

    @Inject(method = "collectPossibleBiomes", at = @At("RETURN"), cancellable = true)
    private void piranport$appendAbyssalWaters(CallbackInfoReturnable<Stream<Holder<Biome>>> cir) {
        if (!this.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD)) {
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
        if (!this.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD)) {
            return;
        }
        Holder<Biome> orig = cir.getReturnValue();
        if (orig == null || !orig.is(BiomeTags.IS_DEEP_OCEAN)) {
            return;
        }
        Holder<Biome> abyssal = AbyssalBiomeInjection.activeHolder();
        if (abyssal != null && AbyssalBiomeInjection.shouldInjectAtQuartUnchecked(x, z)) {
            cir.setReturnValue(abyssal);
        }
    }
}
