package com.lex0v0.piranport.menu;

import com.lex0v0.piranport.blockentity.DevelopmentFactoryBlockEntity;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryBrowseState;
import com.lex0v0.piranport.blockentity.developmentfactory.FactoryFilter;
import com.lex0v0.piranport.network.payload.ManufacturingSyncPayload;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryCatalog;
import com.lex0v0.piranport.recipe.developmentfactory.FactoryEntry;
import com.lex0v0.piranport.registry.ModMenus;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

// 开发工厂菜单按目录顺序浏览装备与消耗品，布局整体右移36像素。
public final class DevelopmentFactoryMenu extends ManufacturingMenu<DevelopmentFactoryBlockEntity, FactoryBrowseState, FactoryEntry> {
    public final DevelopmentFactoryBlockEntity factory;

    public DevelopmentFactoryMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, clientEntity(inventory, buffer, DevelopmentFactoryBlockEntity.class));
        readClientBrowse(buffer);
    }

    public DevelopmentFactoryMenu(int id, Inventory inventory, DevelopmentFactoryBlockEntity factory) {
        super(ModMenus.DEVELOPMENT_FACTORY.get(), id, inventory, factory, 36);
        this.factory = factory;
        normalizeBrowse();
    }

    public List<FactoryEntry> visibleEntries() { return visibleEntries(browse.filter); }

    public List<FactoryEntry> visibleEntries(FactoryFilter filter) {
        return FactoryCatalog.ALL.stream().filter(entry -> browse.all || machine.permitted(entry.id()))
                .filter(filter::matches).toList();
    }

    @Override protected FactoryBrowseState loadBrowse(CompoundTag tag) { return FactoryBrowseState.load(tag); }
    @Override public List<FactoryEntry> visible() { return visibleEntries(); }
    @Override public ResourceLocation entryId(FactoryEntry entry) { return entry.id(); }
    @Override public String targetKey() { return "Target"; }
    @Override public String translationPrefix() { return "gui.piranport.development_factory."; }
    @Override protected CustomPacketPayload syncPayload(CompoundTag data) { return new ManufacturingSyncPayload(containerId, data); }
}
