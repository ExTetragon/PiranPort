package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.domain.npc.NpcCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

// 港区学院教官「胜利号」派生不落盘实体（1.0×1.95 共享 Slim 骨架，提供单核战术研修与实弹演习速训入口）。
public final class PortVictoryEntity extends AbstractPortNpcEntity {
    public PortVictoryEntity(EntityType<? extends PortVictoryEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.VICTORY_PROFILE_ID;
    }
}
