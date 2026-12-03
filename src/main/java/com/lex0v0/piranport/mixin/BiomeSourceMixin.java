package com.lex0v0.piranport.mixin;

import com.google.common.collect.ImmutableSet;
import com.lex0v0.piranport.content.worldgen.biome.AbyssalBiomeInjection;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 0.3.4 /locate 兼容补丁：修正 BiomeSource.possibleBiomes 在 ServerAboutToStart 前提前缓存导致深渊海域未计入、深海基地无法定位的问题。
@Mixin(BiomeSource.class)
public abstract class BiomeSourceMixin {
    @Unique
    private volatile AbyssalBiomeInjection.PossibleBiomesCache piranport$possibleBiomesCache;

    @Inject(method = "possibleBiomes", at = @At("RETURN"), cancellable = true)
    private void piranport$ensureAbyssalWatersInPossibleBiomes(CallbackInfoReturnable<Set<Holder<Biome>>> cir) {
        if (!((Object) this instanceof MultiNoiseBiomeSource mn)
                || !mn.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD)) {
            return;
        }
        Holder<Biome> abyssal = AbyssalBiomeInjection.activeHolder();
        if (abyssal == null) {
            return;
        }
        Set<Holder<Biome>> orig = cir.getReturnValue();
        if (orig == null || orig.contains(abyssal)) {
            return;
        }
        AbyssalBiomeInjection.PossibleBiomesCache cached = this.piranport$possibleBiomesCache;
        if (cached != null && cached.orig() == orig && cached.abyssal() == abyssal) {
            cir.setReturnValue(cached.augmented());
            return;
        }
        Set<Holder<Biome>> augmented = ImmutableSet.<Holder<Biome>>builder().addAll(orig).add(abyssal).build();
        this.piranport$possibleBiomesCache = new AbyssalBiomeInjection.PossibleBiomesCache(orig, abyssal, augmented);
        cir.setReturnValue(augmented);
    }
}
