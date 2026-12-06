package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 提督府秘书舰身份投影实体（不扣留核心、仅记录 shipId 派生不落盘实体，动态换肤并显示对应舰娘名称）。
public final class PortSecretaryEntity extends AbstractPortNpcEntity {
    private static final EntityDataAccessor<String> DATA_SHIP_ID =
            SynchedEntityData.defineId(PortSecretaryEntity.class, EntityDataSerializers.STRING);

    public PortSecretaryEntity(EntityType<? extends PortSecretaryEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SHIP_ID, "");
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.ADMIRALTY_PROFILE_ID;
    }

    public @Nullable ResourceLocation shipId() {
        String raw = this.entityData.get(DATA_SHIP_ID);
        return (raw == null || raw.isBlank()) ? null : ResourceLocation.tryParse(raw);
    }

    public void setShipId(@Nullable ResourceLocation shipId) {
        this.entityData.set(DATA_SHIP_ID, shipId == null ? "" : shipId.toString());
    }

    public static ResourceLocation shipSkinLocation(@Nullable ResourceLocation shipId) {
        if (shipId == null) {
            return DEFAULT_SKIN;
        }
        return ResourceLocation.fromNamespaceAndPath(
                shipId.getNamespace(), "textures/entity/npc/ships/" + shipId.getPath() + ".png");
    }

    @Override
    public ResourceLocation skinTextureLocation() {
        return shipSkinLocation(shipId());
    }

    @Override
    public ResourceLocation geoModelLocation() {
        return NpcCatalog.shipGeoModel(shipId(), SHARED_SLIM_GEO);
    }

    @Override
    public ResourceLocation animationLocation() {
        return NpcCatalog.shipAnimation(shipId(), DEFAULT_ANIM);
    }

    @Override
    public Component getTypeName() {
        ResourceLocation id = shipId();
        if (id != null) {
            ShipDefinition def = ShipDefinitions.byId(id);
            String key = def != null ? def.translationKey() : ("ship." + id.getNamespace() + "." + id.getPath());
            return Component.translatable("entity.piranport.port_secretary.named", Component.translatable(key));
        }
        return super.getTypeName();
    }
}
