package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.util.ModLog;
import java.util.List;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

// 菜单保存窗口浏览状态，实际库存与制造事务仍由方块实体管理。
public abstract class ManufacturingMenu<M extends ManufacturingBlockEntity<?, B>, B extends ManufacturingBrowseState<?>, E> extends AbstractContainerMenu {
    public static final int MACHINE_SLOTS = ManufacturingBlockEntity.TOTAL_SLOTS;
    public final M machine;
    public B browse;
    protected final Player viewer;
    protected long sentRevision = Long.MIN_VALUE;

    // 两台设施仅在水平偏移、条目来源和网络载荷上不同，槽位相对布局保持一致。
    protected ManufacturingMenu(MenuType<?> type, int id, Inventory inventory, M machine, int offsetX) {
        super(type, id);
        this.machine = machine; this.viewer = inventory.player; this.browse = machine.remembered();
        for (int slot = 0; slot < ManufacturingBlockEntity.CACHE_START; slot++) {
            final int index = slot;
            addSlot(new SlotItemHandler(machine.menuInventory(), slot, offsetX + (slot == ManufacturingBlockEntity.BLUEPRINT_SLOT ? 213 : 323), 123) {
                @Override public boolean isActive() { return isBuildTabActive(); }
                @Override public boolean mayPickup(Player player) { return isBuildTabActive() && (index == ManufacturingBlockEntity.BLUEPRINT_SLOT && machine.job() != null || super.mayPickup(player)); }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 4; col++)
            addSlot(new SlotItemHandler(machine.menuInventory(), ManufacturingBlockEntity.CACHE_START + row * 4 + col, 55 + offsetX / 2 + col * 18, 165 + row * 18));
        addPlayerInventorySlots(inventory, offsetX);
    }

    protected boolean isBuildTabActive() { return true; }

    protected void addPlayerInventorySlots(Inventory inventory, int offsetX) {
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 151 + offsetX / 2 + col * 18, 165 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 151 + offsetX / 2 + col * 18, 223));
    }

    protected static <T> T clientEntity(Inventory inventory, RegistryFriendlyByteBuf buffer, Class<T> type) {
        var entity = inventory.player.level().getBlockEntity(buffer.readBlockPos());
        if (!type.isInstance(entity)) throw new IllegalStateException("Missing " + type.getSimpleName() + " at menu position");
        return type.cast(entity);
    }

    protected final void readClientBrowse(RegistryFriendlyByteBuf buffer) {
        CompoundTag state = buffer.readNbt();
        if (state != null) browse = loadBrowse(state);
        normalizeBrowse();
    }

    protected abstract B loadBrowse(CompoundTag tag);
    public abstract List<E> visible();
    public abstract ResourceLocation entryId(E entry);
    // 开工意图中的目标字段名与提示文案前缀，保持两台设施原有网络格式和翻译键。
    public abstract String targetKey();
    public abstract String translationPrefix();
    protected abstract CustomPacketPayload syncPayload(CompoundTag data);

    public void normalizeBrowse() {
        List<E> entries = visible();
        if (entries.stream().noneMatch(entry -> entryId(entry).equals(browse.selected))) browse.selected = null;
        browse.scroll = Math.clamp(browse.scroll, 0, Math.max(0, entries.size() - 4));
    }

    public void handleAction(int action, CompoundTag data) {
        if (!stillValid(viewer) || viewer.level().isClientSide) return;
        if (action == 0) { browse = loadBrowse(data); normalizeBrowse(); }
        else if (viewer.isSpectator()) return;
        else if (action == 1) {
            ResourceLocation target = ResourceLocation.tryParse(data.getString(targetKey()));
            var result = machine.start(target, viewer);
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "start", "target", target, "result", result);
            if (result != ManufacturingBlockEntity.StartResult.STARTED)
                viewer.displayClientMessage(Component.translatable(translationPrefix() + "result." + result.name().toLowerCase(Locale.ROOT)), true);
        } else if (action == 2 && data.hasUUID("Job")) {
            boolean cancelled = machine.cancel(data.getUUID("Job"), viewer);
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "cancel", "job", data.getUUID("Job"), "accepted", cancelled);
        }
        else if (action == 3) {
            var result = machine.transferContainer(getCarried(), data.getBoolean("Inject"), viewer);
            if (result.isSuccess()) setCarried(result.getResult());
            ModLog.machine(ModLog.Event.ACTION, machine, "action", "fluid_container", "accepted", result.isSuccess());
        }
        sentRevision = Long.MIN_VALUE;
        broadcastChanges();
    }

    protected boolean shouldForceSync(ServerPlayer server) { return false; }

    protected CompoundTag buildSyncTag(ServerPlayer server) {
        return machine.saveWithoutMetadata(server.registryAccess());
    }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer instanceof ServerPlayer server && (sentRevision == Long.MIN_VALUE
                || shouldForceSync(server)
                || (machine.revision() != sentRevision && viewer.tickCount % 5 == 0))) {
            CustomPacketPayload payload = syncPayload(buildSyncTag(server));
            if (server.connection != null && server.connection.hasChannel(payload.type())) {
                PacketDistributor.sendToPlayer(server, payload);
            }
            sentRevision = machine.revision();
        }
    }

    public void receiveState(CompoundTag data) {
        machine.loadWithComponents(data, viewer.registryAccess()); normalizeBrowse();
    }

    @Override public boolean stillValid(Player player) {
        return !machine.isRemoved() && player.level().getBlockEntity(machine.getBlockPos()) == machine
                && player.distanceToSqr(machine.getBlockPos().getCenter()) <= 64;
    }

    @Override public void removed(Player player) {
        if (!player.level().isClientSide) { normalizeBrowse(); machine.remember(browse); }
        super.removed(player);
    }

    @Override public void clicked(int index, int button, ClickType type, Player player) {
        if (index == ManufacturingBlockEntity.BLUEPRINT_SLOT && machine.job() != null && type == ClickType.SWAP) return;
        super.clicked(index, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) return ItemStack.EMPTY;
        if (index < MACHINE_SLOTS) {
            int count = Math.min(original.getCount(), machine.extractable(index));
            if (count == 0) return ItemStack.EMPTY;
            ItemStack moving = original.copyWithCount(count);
            if (!moveItemStackTo(moving, MACHINE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
            source.remove(count - moving.getCount()); source.setChanged();
        } else {
            ItemStack remaining = original.copy();
            if (original.getItem() instanceof BlueprintItem) {
                remaining = machine.menuInventory().insertItem(ManufacturingBlockEntity.BLUEPRINT_SLOT, remaining, false);
            } else if (ManufacturingMaterials.accepts(original)) {
                for (int i = ManufacturingBlockEntity.CACHE_START; i < MACHINE_SLOTS && !remaining.isEmpty(); i++) remaining = machine.menuInventory().insertItem(i, remaining, false);
            } else {
                if (index < MACHINE_SLOTS + 27) moveItemStackTo(remaining, MACHINE_SLOTS + 27, slots.size(), false);
                else moveItemStackTo(remaining, MACHINE_SLOTS, MACHINE_SLOTS + 27, false);
            }
            if (remaining.getCount() == original.getCount()) return ItemStack.EMPTY;
            source.set(remaining); source.setChanged();
        }
        source.onTake(player, original); return original;
    }
}
