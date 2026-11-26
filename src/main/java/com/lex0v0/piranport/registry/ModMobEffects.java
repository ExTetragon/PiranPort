package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.effect.FlammableMobEffect;
import com.lex0v0.piranport.effect.OutOfFuelMobEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册本模组专用状态效果。
public final class ModMobEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, PiranPort.MODID);

    public static final DeferredHolder<MobEffect, OutOfFuelMobEffect> OUT_OF_FUEL =
            MOB_EFFECTS.register("out_of_fuel", OutOfFuelMobEffect::new);

    public static final DeferredHolder<MobEffect, FlammableMobEffect> FLAMMABLE =
            MOB_EFFECTS.register("flammable", FlammableMobEffect::new);

    private ModMobEffects() {}

    public static void register(IEventBus eventBus) {
        MOB_EFFECTS.register(eventBus);
    }
}
