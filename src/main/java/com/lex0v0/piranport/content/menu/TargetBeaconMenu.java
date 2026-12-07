package com.lex0v0.piranport.content.menu;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

// 演习靶场信标极简配置菜单：零物品槽，复用原版 clickMenuButton 与 ContainerData 双向同步。
public final class TargetBeaconMenu extends AbstractBlockEntityMenu<TargetBeaconBlockEntity> {
    private final ContainerData data;

    public TargetBeaconMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory,
                readBlockEntity(playerInventory, extraData.readBlockPos(), TargetBeaconBlockEntity.class),
                new SimpleContainerData(TargetBeaconBlockEntity.DATA_COUNT));
    }

    public TargetBeaconMenu(int containerId, Inventory playerInventory,
                            @Nullable TargetBeaconBlockEntity beacon, ContainerData data) {
        super(ModMenus.TARGET_BEACON.get(), containerId, playerInventory, beacon, null);
        this.data = data;
        addDataSlots(data);
    }

    public TargetBeaconConfig.Domain domain() { return TargetBeaconConfig.Domain.fromOrdinal(data.get(0)); }
    public boolean isCruising() { return data.get(1) != 0; }
    public TargetBeaconConfig.ArmorTier armorTier() { return TargetBeaconConfig.ArmorTier.fromOrdinal(data.get(2)); }
    public boolean isActive() { return data.get(3) != 0; }
    public boolean hasTarget() { return data.get(4) != 0; }
    public int windowHits() { return data.get(5); }
    public float windowDamage() { return data.get(6) / 10.0F; }
    public float windowDps() { return data.get(7) / 10.0F; }

    @Override protected Block expectedBlock() { return ModBlocks.TARGET_BEACON.get(); }
    @Override protected boolean strictStillValid() { return true; }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (player == null || player.isSpectator() || blockEntity == null || !stillValid(player)) return false;
        return blockEntity.handleButtonAction(id);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
