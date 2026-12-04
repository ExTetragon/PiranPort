package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.domain.npc.NpcCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

// 港务官「艾拉」派生实体（由港务联络台唯一托管，提供战利品兑换、日常/周常委托与调查简报）。
public final class PortEllaEntity extends AbstractPortNpcEntity {
    public PortEllaEntity(EntityType<? extends PortEllaEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.ELLA_PROFILE_ID;
    }
}
