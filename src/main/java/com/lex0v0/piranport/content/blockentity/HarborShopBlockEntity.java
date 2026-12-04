package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortEllaEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 港区商店方块实体：唯一托管 1 名不落盘「港区商店 · 艾拉」实体，负责战利品/功勋/战备券多币种商店入口。
public final class HarborShopBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    public HarborShopBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARBOR_SHOP.get(), pos, state);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.SHOP;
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
}
