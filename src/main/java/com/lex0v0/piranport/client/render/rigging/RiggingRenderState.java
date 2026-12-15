package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.CruiseGear;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯数据舰装渲染入参：世界实体、舰装界面与船坞预览统一组装为本值对象，彻底隔离世界状态与 GUI 预览。
public record RiggingRenderState(
        boolean visible,
        @Nullable ResourceLocation shipId,
        @Nullable ShipType shipType,
        @Nullable ShipSize shipSize,
        List<Optional<ResourceLocation>> weaponModels,
        boolean fireControlActive,
        CruiseGear cruiseGear,
        boolean guiPreview,
        boolean hasRadar,
        byte airborneAircraftSlotMask) {

    public static final RiggingRenderState HIDDEN = new RiggingRenderState(
            false, null, null, null, List.of(), false, CruiseGear.IDLE, false, false, (byte) 0);

    public RiggingRenderState(
            boolean visible,
            @Nullable ResourceLocation shipId,
            @Nullable ShipType shipType,
            @Nullable ShipSize shipSize,
            List<Optional<ResourceLocation>> weaponModels,
            boolean fireControlActive,
            CruiseGear cruiseGear,
            boolean guiPreview) {
        this(visible, shipId, shipType, shipSize, weaponModels, fireControlActive, cruiseGear, guiPreview, false, (byte) 0);
    }

    public RiggingRenderState {
        weaponModels = weaponModels == null ? List.of() : List.copyOf(weaponModels);
        cruiseGear = cruiseGear == null ? CruiseGear.IDLE : cruiseGear;
        airborneAircraftSlotMask = (byte) (airborneAircraftSlotMask & 0x3F);
    }

    public boolean isAircraftSlotAirborne(int slot) {
        return slot >= 0 && slot < PlayerRiggingSummary.MAX_VISIBLE_WEAPONS
                && ((airborneAircraftSlotMask & (1 << slot)) != 0);
    }

    public static RiggingRenderState fromAppearance(@Nullable PlayerRiggingSummary.AppearanceSnapshot snapshot) {
        if (snapshot == null || !snapshot.transformed() || snapshot.shipId().isEmpty()) {
            return HIDDEN;
        }
        ResourceLocation id = snapshot.shipId().get();
        ShipDefinition def = ShipDefinitions.byId(id);
        if (def == null) {
            return HIDDEN;
        }
        return new RiggingRenderState(true, def.id(), def.type(), def.size(),
                snapshot.weaponModels(), snapshot.fireControlActive(), snapshot.cruiseGear(), false,
                snapshot.hasRadar(), snapshot.airborneAircraftSlotMask());
    }

    // 舰装界面预览：只要核心有效（含未变身态），即按当前槽位镜像实时组装舰装预览。
    public static RiggingRenderState forRiggingMenu(@Nullable PlayerRiggingSummary.SelfSummary summary,
                                                    List<Optional<ResourceLocation>> slotModels) {
        if (summary == null || !summary.hasCore() || summary.identityStatus() != RiggingCoreRules.IdentityStatus.VALID
                || summary.shipId().isEmpty()) {
            return HIDDEN;
        }
        ShipDefinition def = ShipDefinitions.byId(summary.shipId().get());
        if (def == null) {
            return HIDDEN;
        }
        return new RiggingRenderState(true, def.id(), def.type(), def.size(),
                slotModels, summary.fireControlActive(), CruiseGear.IDLE, true,
                summary.equipmentOccupied() > 0, (byte) 0);
    }

    // 船坞候选舰预览：按舰种填充代表性展示挂件，帮助玩家直观辨识不同船型与舰种轮廓。
    public static RiggingRenderState forShipyardPreview(@Nullable ShipDefinition ship) {
        if (ship == null) {
            return HIDDEN;
        }
        int slots = ship.size().weapons();
        List<Optional<ResourceLocation>> previewWeapons = new ArrayList<>(slots);
        for (int i = 0; i < slots; i++) {
            previewWeapons.add(Optional.empty());
        }
        ResourceLocation mainLarge = id("italian_triple_381mm");
        ResourceLocation mainMed = id("us_triple_mk16_8in");
        ResourceLocation mainSmall = id("british_twin_mkn5_6in");
        ResourceLocation torpedo = id("japanese_sextuple_610mm");
        ResourceLocation subTorp = id("g7e_t10_submarine");
        ResourceLocation aircraft = id("b25_doolittle");
        switch (ship.type()) {
            case BATTLESHIP, BATTLECRUISER -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(mainLarge));
                if (slots > 1) previewWeapons.set(1, Optional.of(mainLarge));
                if (slots > 2) previewWeapons.set(2, Optional.of(mainSmall));
                if (slots > 3) previewWeapons.set(3, Optional.of(mainSmall));
            }
            case AIRCRAFT_CARRIER, LIGHT_AIRCRAFT_CARRIER -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(aircraft));
                if (slots > 1) previewWeapons.set(1, Optional.of(aircraft));
            }
            case HEAVY_CRUISER, LIGHT_CRUISER -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(mainMed));
                if (slots > 1) previewWeapons.set(1, Optional.of(mainMed));
                if (slots > 2) previewWeapons.set(2, Optional.of(torpedo));
                if (slots > 3) previewWeapons.set(3, Optional.of(torpedo));
            }
            case MONITOR -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(mainLarge));
                if (slots > 1) previewWeapons.set(1, Optional.of(mainLarge));
            }
            case DESTROYER -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(mainSmall));
                if (slots > 1) previewWeapons.set(1, Optional.of(mainSmall));
                if (slots > 2) previewWeapons.set(2, Optional.of(torpedo));
                if (slots > 3) previewWeapons.set(3, Optional.of(torpedo));
            }
            case SUBMARINE -> {
                if (slots > 0) previewWeapons.set(0, Optional.of(subTorp));
                if (slots > 1) previewWeapons.set(1, Optional.of(subTorp));
            }
        }
        return new RiggingRenderState(true, ship.id(), ship.type(), ship.size(),
                previewWeapons, false, CruiseGear.IDLE, true, true, (byte) 0);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }
}
