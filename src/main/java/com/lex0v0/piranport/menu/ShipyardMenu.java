package com.lex0v0.piranport.menu;

import com.lex0v0.piranport.blockentity.ShipyardBlockEntity;
import com.lex0v0.piranport.blockentity.shipyard.ShipyardBrowseState;
import com.lex0v0.piranport.blockentity.shipyard.ShipyardFilter;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.Comparator;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

// 船坞菜单按船型与舰种排序浏览全部舰船。
public final class ShipyardMenu extends ManufacturingMenu<ShipyardBlockEntity, ShipyardBrowseState, ShipDefinition> {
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
        return ShipDefinitions.ALL.stream().filter(ship -> browse.all || machine.permitted(ship.id()))
                .filter(filter::matches)
                .sorted(Comparator.comparingInt((ShipDefinition ship) -> ship.size().ordinal())
                        .thenComparingInt(ship -> ship.type().ordinal())).toList();
    }

    @Override protected ShipyardBrowseState loadBrowse(CompoundTag tag) { return ShipyardBrowseState.load(tag); }
    @Override public List<ShipDefinition> visible() { return visibleShips(); }
    @Override public ResourceLocation entryId(ShipDefinition ship) { return ship.id(); }
    @Override public String targetKey() { return "Ship"; }
    @Override public String translationPrefix() { return "gui.piranport.shipyard."; }
    @Override protected CustomPacketPayload syncPayload(CompoundTag data) { return new ManufacturingSyncPayload(containerId, data); }
}
