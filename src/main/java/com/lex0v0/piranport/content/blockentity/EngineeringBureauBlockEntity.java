package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortYubariEntity;
import com.lex0v0.piranport.content.menu.EngineeringBureauMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 夕张工程局方块实体：唯一托管 1 名不落盘 PortYubariEntity，维护独立冷却并打开工程局双页签界面。
public final class EngineeringBureauBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    public EngineeringBureauBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ENGINEERING_BUREAU.get(), pos, state);
    }

    @Override
    public ResourceLocation profileId() {
        return NpcCatalog.YUBARI_PROFILE_ID;
    }

    @Override
    protected @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl) {
        return ModEntityTypes.PORT_YUBARI.get().create(sl);
    }

    @Override
    protected Class<? extends AbstractPortNpcEntity> npcEntityClass() {
        return PortYubariEntity.class;
    }

    @Override
    public @Nullable PortYubariEntity getManagedNpc() {
        AbstractPortNpcEntity npc = super.getManagedNpc();
        return npc instanceof PortYubariEntity yubari ? yubari : null;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.piranport.engineering_bureau");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new EngineeringBureauMenu(containerId, playerInventory, worldPosition);
    }
}
