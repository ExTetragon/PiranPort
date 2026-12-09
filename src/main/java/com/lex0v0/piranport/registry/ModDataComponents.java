package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.blueprint.BlueprintContent;
import com.lex0v0.piranport.content.item.rigging.RiggingIdentity;
import com.lex0v0.piranport.content.item.rigging.RiggingProficiency;
import com.lex0v0.piranport.content.item.rigging.RiggingRuntimeState;
import com.lex0v0.piranport.content.item.rigging.RiggingTacticsData;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册燃油、蓝图许可与舰装核心的不可变组件。
public final class ModDataComponents {
    public static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, PiranPort.MODID);

    // 保存燃料桶掉落物携带的流体内容。
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> FLUID_CONTENT =
            DATA_COMPONENTS.register("fluid_content", () -> DataComponentType.<SimpleFluidContent>builder()
                    .persistent(SimpleFluidContent.CODEC)
                    .networkSynchronized(SimpleFluidContent.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.lex0v0.piranport.content.item.equipment.EquipmentIdentity>> EQUIPMENT_IDENTITY =
            DATA_COMPONENTS.register("equipment_identity", () -> DataComponentType.<com.lex0v0.piranport.content.item.equipment.EquipmentIdentity>builder()
                    .persistent(com.lex0v0.piranport.content.item.equipment.EquipmentIdentity.CODEC)
                    .networkSynchronized(com.lex0v0.piranport.content.item.equipment.EquipmentIdentity.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> DEVELOPMENT_FACTORY_STORAGE =
            DATA_COMPONENTS.register("development_factory_storage", () -> DataComponentType.<CustomData>builder().persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());

    private ModDataComponents() {
    }
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> AMMUNITION_FACTORY_STORAGE =
            DATA_COMPONENTS.register("ammunition_factory_storage", () -> DataComponentType.<CustomData>builder().persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> SHIPYARD_STORAGE =
            DATA_COMPONENTS.register("shipyard_storage", () -> DataComponentType.<CustomData>builder()
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RiggingIdentity>> RIGGING_IDENTITY =
            DATA_COMPONENTS.register("rigging_identity", () -> DataComponentType.<RiggingIdentity>builder()
                    .persistent(RiggingIdentity.CODEC).networkSynchronized(RiggingIdentity.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RiggingProficiency>> RIGGING_PROFICIENCY =
            DATA_COMPONENTS.register("rigging_proficiency", () -> DataComponentType.<RiggingProficiency>builder()
                    .persistent(RiggingProficiency.CODEC).networkSynchronized(RiggingProficiency.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RiggingTacticsData>> RIGGING_TACTICS =
            DATA_COMPONENTS.register("rigging_tactics", () -> DataComponentType.<RiggingTacticsData>builder()
                    .persistent(RiggingTacticsData.CODEC).networkSynchronized(RiggingTacticsData.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RiggingRuntimeState>> RIGGING_RUNTIME_STATE =
            DATA_COMPONENTS.register("rigging_runtime_state", () -> DataComponentType.<RiggingRuntimeState>builder()
                    .persistent(RiggingRuntimeState.CODEC).networkSynchronized(RiggingRuntimeState.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> RIGGING_WEAPONS = container("rigging_weapons");
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> RIGGING_EQUIPMENT = container("rigging_equipment");
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> RIGGING_AMMUNITION = container("rigging_ammunition");
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> RIGGING_CARGO = container("rigging_cargo");

    private static DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> container(String name) {
        return DATA_COMPONENTS.register(name, () -> DataComponentType.<ItemContainerContents>builder()
                .persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC).build());
    }

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintContent>> BLUEPRINT_CONTENT =
            DATA_COMPONENTS.register("blueprint_content", () -> DataComponentType.<BlueprintContent>builder()
                    .persistent(BlueprintContent.CODEC)
                    .networkSynchronized(BlueprintContent.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.lex0v0.piranport.content.item.chart.SeaChartSettings>> SEA_CHART_SETTINGS =
            DATA_COMPONENTS.register("sea_chart_settings", () -> DataComponentType.<com.lex0v0.piranport.content.item.chart.SeaChartSettings>builder()
                    .persistent(com.lex0v0.piranport.content.item.chart.SeaChartSettings.CODEC)
                    .networkSynchronized(com.lex0v0.piranport.content.item.chart.SeaChartSettings.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.lex0v0.piranport.content.item.harbor.AdmiraltyLink>> ADMIRALTY_LINK =
            DATA_COMPONENTS.register("admiralty_link", () -> DataComponentType.<com.lex0v0.piranport.content.item.harbor.AdmiraltyLink>builder()
                    .persistent(com.lex0v0.piranport.content.item.harbor.AdmiraltyLink.CODEC)
                    .networkSynchronized(com.lex0v0.piranport.content.item.harbor.AdmiraltyLink.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData>> ADMIRALTY_STORAGE =
            DATA_COMPONENTS.register("admiralty_storage", () -> DataComponentType.<com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData>builder()
                    .persistent(com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData.CODEC)
                    .networkSynchronized(com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.lex0v0.piranport.content.item.harbor.CanteenStorageData>> CANTEEN_STORAGE =
            DATA_COMPONENTS.register("canteen_storage", () -> DataComponentType.<com.lex0v0.piranport.content.item.harbor.CanteenStorageData>builder()
                    .persistent(com.lex0v0.piranport.content.item.harbor.CanteenStorageData.CODEC)
                    .networkSynchronized(com.lex0v0.piranport.content.item.harbor.CanteenStorageData.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> OIL_REFINERY_STORAGE =
            DATA_COMPONENTS.register("oil_refinery_storage", () -> DataComponentType.<CustomData>builder()
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> EXPEDITION_DESK_STORAGE =
            DATA_COMPONENTS.register("expedition_desk_storage", () -> DataComponentType.<CustomData>builder()
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> PORT_REFINERY_STORAGE =
            DATA_COMPONENTS.register("port_refinery_storage", () -> DataComponentType.<CustomData>builder()
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> SALVAGE_CRATE_KIND =
            DATA_COMPONENTS.register("salvage_crate_kind", () -> DataComponentType.<String>builder()
                    .persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    // 《港区指南》默认打开章节预设（例如遗迹宝箱开出的第 5 章校注本）。
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> GUIDE_PRESET_CHAPTER =
            DATA_COMPONENTS.register("guide_preset_chapter", () -> DataComponentType.<String>builder()
                    .persistent(Codec.string(1, 32))
                    .networkSynchronized(ByteBufCodecs.stringUtf8(32))
                    .build());

    // 与 ADMIRALTY_LINK 解耦的跨维中继标记，升级或改绑提督府后永久保留。
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> TERMINAL_CROSS_DIMENSIONAL =
            DATA_COMPONENTS.register("terminal_cross_dimensional", () -> DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    public static void register(IEventBus modEventBus) {
        DATA_COMPONENTS.register(modEventBus);
    }
}
