package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalBaseStructure;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalCoastalOutpostStructure;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalOutpostStructure;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalPortalRuinStructure;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSupplyStationStructure;
import com.lex0v0.piranport.content.worldgen.structure.DecisiveMainIslandStructure;
import com.lex0v0.piranport.content.worldgen.structure.DecisiveSubIslandStructure;
import com.lex0v0.piranport.content.worldgen.structure.SeaCampaignSiteStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册主世界海洋建筑结构类型（0.3.0+）。
public final class ModStructureTypes {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, PiranPort.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<AbyssalPortalRuinStructure>> ABYSSAL_PORTAL_RUIN =
            STRUCTURE_TYPES.register("abyssal_portal_ruin", () -> () -> AbyssalPortalRuinStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<AbyssalSupplyStationStructure>> ABYSSAL_SUPPLY_STATION =
            STRUCTURE_TYPES.register("abyssal_supply_station", () -> () -> AbyssalSupplyStationStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<AbyssalOutpostStructure>> ABYSSAL_OUTPOST =
            STRUCTURE_TYPES.register("abyssal_outpost", () -> () -> AbyssalOutpostStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<AbyssalCoastalOutpostStructure>> ABYSSAL_COASTAL_OUTPOST =
            STRUCTURE_TYPES.register("abyssal_coastal_outpost", () -> () -> AbyssalCoastalOutpostStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<AbyssalBaseStructure>> ABYSSAL_BASE =
            STRUCTURE_TYPES.register("abyssal_base", () -> () -> AbyssalBaseStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<SeaCampaignSiteStructure>> SEA_CAMPAIGN_SITE =
            STRUCTURE_TYPES.register("sea_campaign_site", () -> () -> SeaCampaignSiteStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<DecisiveMainIslandStructure>> DECISIVE_MAIN_ISLAND =
            STRUCTURE_TYPES.register("decisive_main_island", () -> () -> DecisiveMainIslandStructure.CODEC);

    public static final DeferredHolder<StructureType<?>, StructureType<DecisiveSubIslandStructure>> DECISIVE_SUB_ISLAND =
            STRUCTURE_TYPES.register("decisive_sub_island", () -> () -> DecisiveSubIslandStructure.CODEC);

    private ModStructureTypes() {}

    public static void register(IEventBus bus) {
        STRUCTURE_TYPES.register(bus);
    }
}
