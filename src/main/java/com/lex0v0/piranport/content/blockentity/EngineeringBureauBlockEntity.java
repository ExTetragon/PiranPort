package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortYubariEntity;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 夕张工程局方块实体：唯一托管 1 名不落盘 PortYubariEntity，维护独立冷却并接入港区中枢统一开窗。
public final class EngineeringBureauBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    public EngineeringBureauBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ENGINEERING_BUREAU.get(), pos, state);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ENGINEERING;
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
}
