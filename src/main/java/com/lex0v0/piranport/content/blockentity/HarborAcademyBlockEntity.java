package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortVictoryEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 港区学院方块实体：唯一托管 1 名不落盘「教官 · 胜利号」实体，零玩家业务持久化与零锁核设计。
public final class HarborAcademyBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    public HarborAcademyBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARBOR_ACADEMY.get(), pos, state);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ACADEMY;
    }

    @Override
    public ResourceLocation profileId() {
        return NpcCatalog.VICTORY_PROFILE_ID;
    }

    @Override
    protected @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl) {
        return ModEntityTypes.PORT_VICTORY.get().create(sl);
    }

    @Override
    protected Class<? extends AbstractPortNpcEntity> npcEntityClass() {
        return PortVictoryEntity.class;
    }

    @Override
    public @Nullable PortVictoryEntity getManagedNpc() {
        AbstractPortNpcEntity npc = super.getManagedNpc();
        return npc instanceof PortVictoryEntity victory ? victory : null;
    }
}
