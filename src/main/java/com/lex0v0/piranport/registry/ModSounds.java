package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 模组音效事件注册表（含 0.5.1-F 海战音效包 v1）。
public final class ModSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, PiranPort.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> SHIPYARD_COMPLETE = register("shipyard_complete");

    // 火炮与防空
    public static final DeferredHolder<SoundEvent, SoundEvent> GUN_FIRE_LIGHT = register("gun_fire_light");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUN_FIRE_MEDIUM = register("gun_fire_medium");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUN_FIRE_HEAVY = register("gun_fire_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> AA_FIRE = register("aa_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> COILGUN_FIRE = register("coilgun_fire");

    // 鱼雷与反潜
    public static final DeferredHolder<SoundEvent, SoundEvent> TORPEDO_LAUNCH = register("torpedo_launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> TORPEDO_HIT = register("torpedo_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEPTH_CHARGE_BLAST = register("depth_charge_blast");

    // 命中、过穿/跳弹、水柱与哑弹
    public static final DeferredHolder<SoundEvent, SoundEvent> SHELL_IMPACT_ARMOR = register("shell_impact_armor");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHELL_IMPACT_ARMOR_HEAVY = register("shell_impact_armor_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHELL_RICOCHET = register("shell_ricochet");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHELL_SPLASH_WATER = register("shell_splash_water");
    public static final DeferredHolder<SoundEvent, SoundEvent> LAND_DUD_CLANK = register("land_dud_clank");

    // 航空、火控与告警
    public static final DeferredHolder<SoundEvent, SoundEvent> AIRCRAFT_LAUNCH = register("aircraft_launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_DIVE = register("bomb_dive");
    public static final DeferredHolder<SoundEvent, SoundEvent> FCS_LOCK_READY = register("fcs_lock_ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> MAWS_ALERT = register("maws_alert");

    // Boss 与胜利结算
    public static final DeferredHolder<SoundEvent, SoundEvent> BOSS_CHARGE = register("boss_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOSS_ROAR = register("boss_roar");
    public static final DeferredHolder<SoundEvent, SoundEvent> DECISIVE_VICTORY = register("decisive_victory");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAMPAIGN_VICTORY = register("campaign_victory");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAMPAIGN_VICTORY_OMINOUS = register("campaign_victory_ominous");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, name)));
    }

    private ModSounds() {}

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
