package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ShipyardFilter;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

// 船坞菜单：按船型与舰种浏览舰船，继承 ManufacturingMenu 共享底部「物品栏｜舰仓」桥接与高延迟事务门禁。
public final class ShipyardMenu extends ManufacturingMenu<ShipyardBlockEntity, ShipyardBrowseState, ShipDefinition> {
    private static final String CARGO_VIEW_TAG = "PiranCargoView";

    public final ShipyardBlockEntity shipyard;

    public ShipyardMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer, ShipyardBlockEntity.class));
        readClientBrowse(buffer);
    }

    public ShipyardMenu(int id, Inventory inventory, ShipyardBlockEntity shipyard) {
        super(ModMenus.SHIPYARD.get(), id, inventory, shipyard, 0);
        this.shipyard = shipyard;
        normalizeBrowse();
    }

    public List<ShipDefinition> visibleShips() { return visibleShips(browse.filter); }

    public List<ShipDefinition> visibleShips(ShipyardFilter filter) {
        return ShipDefinitions.all().stream()
                .filter(ship -> machine.recipe(ship.id()) != null)
                .filter(ship -> browse.all || machine.permitted(ship.id()))
                .filter(filter::matches)
                .sorted(Comparator.comparingInt((ShipDefinition ship) -> ship.size().ordinal())
                        .thenComparingInt(ship -> ship.type().ordinal())).toList();
    }

    @Override protected ShipyardBrowseState loadBrowse(CompoundTag tag) { return ShipyardBrowseState.load(tag); }
    @Override protected void revealTarget(ResourceLocation target) {
        var ship = ShipDefinitions.byId(target);
        var f = browse.filter;
        browse.filter = new ShipyardFilter(
                new ShipyardFilter(f.text(), Set.of(), Set.of()).matches(ship) ? f.text() : "",
                f.nationalities().contains(ship.nationality()) ? f.nationalities() : Set.of(),
                f.types().contains(ship.type()) ? f.types() : Set.of());
    }
    @Override public List<ShipDefinition> visible() { return visibleShips(); }
    @Override public ResourceLocation entryId(ShipDefinition ship) { return ship.id(); }
    @Override public String targetKey() { return "Ship"; }
    @Override public String translationPrefix() { return "gui.piranport.shipyard."; }
    @Override protected CustomPacketPayload syncPayload(CompoundTag data) { return new ManufacturingSyncPayload(containerId, data); }

    @Override
    protected CompoundTag buildSyncTag(ServerPlayer server) {
        CompoundTag data = super.buildSyncTag(server);
        CompoundTag view = new CompoundTag();
        writeBaseCargoViewFields(view, server);
        data.put(CARGO_VIEW_TAG, view);
        return data;
    }

    @Override
    public void receiveState(CompoundTag data) {
        super.receiveState(data);
        if (!data.contains(CARGO_VIEW_TAG, Tag.TAG_COMPOUND)) return;
        applyBaseCargoViewFields(data.getCompound(CARGO_VIEW_TAG));
    }
}
