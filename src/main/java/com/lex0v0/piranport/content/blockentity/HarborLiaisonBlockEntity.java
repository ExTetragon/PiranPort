package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortEllaEntity;
import com.lex0v0.piranport.content.menu.PortNpcMenu;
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

// 港务联络台方块实体：唯一托管 1 名不落盘 PortEllaEntity，按 profileId 隔离局部重招冷却并安全打开复合界面。
public final class HarborLiaisonBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    public HarborLiaisonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARBOR_LIAISON_DESK.get(), pos, state);
    }

    @Override
    public ResourceLocation profileId() {
        return NpcCatalog.ELLA_PROFILE_ID;
    }

    @Override
    protected @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl) {
        return ModEntityTypes.PORT_ELLA.get().create(sl);
    }

    @Override
    protected Class<? extends AbstractPortNpcEntity> npcEntityClass() {
        return PortEllaEntity.class;
    }

    @Override
    public @Nullable PortEllaEntity getManagedNpc() {
        AbstractPortNpcEntity npc = super.getManagedNpc();
        return npc instanceof PortEllaEntity ella ? ella : null;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("entity.piranport.port_ella");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new PortNpcMenu(containerId, playerInventory, worldPosition);
    }
}
