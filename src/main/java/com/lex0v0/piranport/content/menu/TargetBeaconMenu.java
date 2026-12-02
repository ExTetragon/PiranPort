package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 演习靶场信标极简配置菜单：零物品槽，复用原版 clickMenuButton 与 ContainerData 双向同步。
public final class TargetBeaconMenu extends AbstractContainerMenu {
    private final @Nullable TargetBeaconBlockEntity beacon;
    private final ContainerLevelAccess access;
    private final ContainerData data;

    public TargetBeaconMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory,
                resolveBeacon(playerInventory, extraData.readBlockPos()),
                new SimpleContainerData(TargetBeaconBlockEntity.DATA_COUNT));
    }

    public TargetBeaconMenu(int containerId, Inventory playerInventory,
                            @Nullable TargetBeaconBlockEntity beacon, ContainerData data) {
        super(ModMenus.TARGET_BEACON.get(), containerId);
        this.beacon = beacon;
        this.access = beacon != null && beacon.getLevel() != null
                ? ContainerLevelAccess.create(beacon.getLevel(), beacon.getBlockPos())
                : ContainerLevelAccess.NULL;
        this.data = data;
        addDataSlots(data);
    }

    private static @Nullable TargetBeaconBlockEntity resolveBeacon(Inventory inv, BlockPos pos) {
        if (inv.player.level().getBlockEntity(pos) instanceof TargetBeaconBlockEntity be) {
            return be;
        }
        return null;
    }

    public TargetBeaconConfig.Domain domain() { return TargetBeaconConfig.Domain.fromOrdinal(data.get(0)); }
    public boolean isCruising() { return data.get(1) != 0; }
    public TargetBeaconConfig.ArmorTier armorTier() { return TargetBeaconConfig.ArmorTier.fromOrdinal(data.get(2)); }
    public boolean isActive() { return data.get(3) != 0; }
    public boolean hasTarget() { return data.get(4) != 0; }
    public int windowHits() { return data.get(5); }
    public float windowDamage() { return data.get(6) / 10.0F; }
    public float windowDps() { return data.get(7) / 10.0F; }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (beacon == null || !stillValid(player)) return false;
        return beacon.handleButtonAction(id);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.TARGET_BEACON.get());
    }
}
