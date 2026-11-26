package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.entity.projectile.DepthChargeEntity;
import com.lex0v0.piranport.entity.projectile.NavalShellEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册舰炮炮弹与深水炸弹弹体实体类型。
public final class ModEntityTypes {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, PiranPort.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<NavalShellEntity>> NAVAL_SHELL = ENTITIES.register(
            "naval_shell",
            () -> EntityType.Builder.<NavalShellEntity>of(NavalShellEntity::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("piranport:naval_shell"));

    public static final DeferredHolder<EntityType<?>, EntityType<DepthChargeEntity>> DEPTH_CHARGE = ENTITIES.register(
            "depth_charge",
            () -> EntityType.Builder.<DepthChargeEntity>of(DepthChargeEntity::new, MobCategory.MISC)
                    .sized(0.45F, 0.45F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("piranport:depth_charge"));

    private ModEntityTypes() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
