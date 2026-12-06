package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

// 港务官「艾拉」派生实体（由港区商店唯一托管，默认指向包内唯一一份萌系体素 v2.2 三端兼容模型，并继续支持数据包档案热覆写）。
public final class PortEllaEntity extends AbstractPortNpcEntity {
    public static final ResourceLocation ELLA_GEO =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/npc/port_ella.geo.json");
    public static final ResourceLocation ELLA_TEX =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/npc/port_ella.png");
    public static final ResourceLocation ELLA_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/npc/shipgirl_cute_base.animation.json");

    public PortEllaEntity(EntityType<? extends PortEllaEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.ELLA_PROFILE_ID;
    }

    @Override
    public ResourceLocation geoModelLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::model).orElse(ELLA_GEO);
    }

    @Override
    public ResourceLocation skinTextureLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::texture).orElse(ELLA_TEX);
    }

    @Override
    public ResourceLocation animationLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::animation).orElse(ELLA_ANIM);
    }
}
