package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 自定义舰炮与深弹伤害类型键（接入 #minecraft:bypasses_cooldown）与对空实体标签。
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> NAVAL_SHELL = key("naval_shell");
    public static final ResourceKey<DamageType> NAVAL_EXPLOSION = key("naval_explosion");
    public static final ResourceKey<DamageType> DEPTH_CHARGE = key("depth_charge");
    public static final ResourceKey<DamageType> NAVAL_TORPEDO = key("naval_torpedo");
    public static final ResourceKey<DamageType> NAVAL_MISSILE = key("naval_missile");
    public static final ResourceKey<DamageType> NAVAL_AIRCRAFT = key("naval_aircraft");

    public static final TagKey<EntityType<?>> AERIAL_TARGETS = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "aerial"));
    public static final TagKey<EntityType<?>> ABYSSAL_ENTITIES = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal"));
    public static final TagKey<EntityType<?>> SENSOR_IGNORED_ENTITIES = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "sensor_ignored_entities"));
    public static final TagKey<EntityType<?>> IFF_FORCE_HOSTILE = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "iff_force_hostile"));
    public static final TagKey<EntityType<?>> FRIENDLY_NPCS = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "friendly_npcs"));
    public static final TagKey<EntityType<?>> NON_COMBATANT_NPCS = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "non_combatant_npcs"));
    public static final TagKey<EntityType<?>> ABYSSAL_HOSTILE_TARGETS = TagKey.create(
            Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "abyssal_hostile_targets"));

    private ModDamageTypes() {}

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path));
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> key, @Nullable Entity direct, @Nullable Entity causing) {
        var holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
        return new DamageSource(holder, direct, causing);
    }
}
