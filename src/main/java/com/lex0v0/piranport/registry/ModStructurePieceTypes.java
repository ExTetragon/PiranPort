package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalBasePiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalOutpostPiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalPortalRuinPiece;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSupplyStationPiece;
import com.lex0v0.piranport.content.worldgen.structure.DecisiveMainIslandPiece;
import com.lex0v0.piranport.content.worldgen.structure.DecisiveSubIslandPiece;
import com.lex0v0.piranport.content.worldgen.structure.SeaCampaignSitePiece;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册主世界海洋建筑模板片类型（0.3.0+）。
public final class ModStructurePieceTypes {
    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, PiranPort.MODID);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> ABYSSAL_PORTAL_RUIN =
            STRUCTURE_PIECES.register("abyssal_portal_ruin",
                    () -> (StructurePieceType.StructureTemplateType) AbyssalPortalRuinPiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> ABYSSAL_SUPPLY_STATION =
            STRUCTURE_PIECES.register("abyssal_supply_station",
                    () -> (StructurePieceType.StructureTemplateType) AbyssalSupplyStationPiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> ABYSSAL_OUTPOST =
            STRUCTURE_PIECES.register("abyssal_outpost",
                    () -> (StructurePieceType.StructureTemplateType) AbyssalOutpostPiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> ABYSSAL_BASE =
            STRUCTURE_PIECES.register("abyssal_base",
                    () -> (StructurePieceType.StructureTemplateType) AbyssalBasePiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> SEA_CAMPAIGN_SITE =
            STRUCTURE_PIECES.register("sea_campaign_site",
                    () -> (StructurePieceType.ContextlessType) SeaCampaignSitePiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> DECISIVE_MAIN_ISLAND =
            STRUCTURE_PIECES.register("decisive_main_island",
                    () -> (StructurePieceType.StructureTemplateType) DecisiveMainIslandPiece::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> DECISIVE_SUB_ISLAND =
            STRUCTURE_PIECES.register("decisive_sub_island",
                    () -> (StructurePieceType.StructureTemplateType) DecisiveSubIslandPiece::new);

    private ModStructurePieceTypes() {}

    public static void register(IEventBus bus) {
        STRUCTURE_PIECES.register(bus);
    }
}
