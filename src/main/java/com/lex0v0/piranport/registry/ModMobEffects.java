package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.effect.DamageControlRegenMobEffect;
import com.lex0v0.piranport.content.effect.FlagshipBlessingMobEffect;
import com.lex0v0.piranport.content.effect.FlammableMobEffect;
import com.lex0v0.piranport.content.effect.FloodingMobEffect;
import com.lex0v0.piranport.content.effect.NavalRationMobEffect;
import com.lex0v0.piranport.content.effect.OutOfFuelMobEffect;
import com.lex0v0.piranport.content.effect.OverweightMobEffect;
import java.util.List;
import net.minecraft.core.Holder;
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

    public static final DeferredHolder<MobEffect, DamageControlRegenMobEffect> DAMAGE_CONTROL_REGEN =
            MOB_EFFECTS.register("damage_control_regen", DamageControlRegenMobEffect::new);

    public static final DeferredHolder<MobEffect, OverweightMobEffect> OVERWEIGHT =
            MOB_EFFECTS.register("overweight", OverweightMobEffect::new);

    public static final DeferredHolder<MobEffect, FloodingMobEffect> FLOODING =
            MOB_EFFECTS.register("flooding", FloodingMobEffect::new);

    public static final DeferredHolder<MobEffect, FlagshipBlessingMobEffect> FLAGSHIP_BLESSING =
            MOB_EFFECTS.register("flagship_blessing", FlagshipBlessingMobEffect::new);

    public static final DeferredHolder<MobEffect, NavalRationMobEffect> RATION_FIREPOWER =
            MOB_EFFECTS.register("ration_firepower", () -> new NavalRationMobEffect(NavalRationMobEffect.Kind.FIREPOWER));

    public static final DeferredHolder<MobEffect, NavalRationMobEffect> RATION_RELOAD =
            MOB_EFFECTS.register("ration_reload", () -> new NavalRationMobEffect(NavalRationMobEffect.Kind.RELOAD));

    public static final DeferredHolder<MobEffect, NavalRationMobEffect> RATION_ECONOMY =
            MOB_EFFECTS.register("ration_economy", () -> new NavalRationMobEffect(NavalRationMobEffect.Kind.ECONOMY));

    public static final DeferredHolder<MobEffect, NavalRationMobEffect> RATION_DAMAGE_CONTROL =
            MOB_EFFECTS.register("ration_damage_control", () -> new NavalRationMobEffect(NavalRationMobEffect.Kind.DAMAGE_CONTROL));

    public static List<Holder<MobEffect>> rationEffects() {
        return List.of(RATION_FIREPOWER, RATION_RELOAD, RATION_ECONOMY, RATION_DAMAGE_CONTROL);
    }

    public static boolean isRationEffect(Holder<MobEffect> holder) {
        return holder != null && (holder.is(RATION_FIREPOWER)
                || holder.is(RATION_RELOAD)
                || holder.is(RATION_ECONOMY)
                || holder.is(RATION_DAMAGE_CONTROL));
    }

    private ModMobEffects() {}

    public static void register(IEventBus eventBus) {
        MOB_EFFECTS.register(eventBus);
    }
}
