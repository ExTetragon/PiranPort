package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.domain.npc.NpcCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

// 工程局首席技师「夕张」派生实体（由工程局工作台唯一托管，提供 5 分支 20 节点科技树与 18 项定向装备整备）。
public final class PortYubariEntity extends AbstractPortNpcEntity {
    public PortYubariEntity(EntityType<? extends PortYubariEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.YUBARI_PROFILE_ID;
    }
}
