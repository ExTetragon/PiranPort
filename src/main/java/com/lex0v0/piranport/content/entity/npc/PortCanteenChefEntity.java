package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.domain.npc.CanteenCuisineDefinition;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 港区餐厅值班舰娘主厨实体（单台餐厅托管 1 名不落盘实体，随本地切换 5 大菜系实时换肤与换名）。
public final class PortCanteenChefEntity extends AbstractPortNpcEntity {
    private static final EntityDataAccessor<String> DATA_CUISINE_ID =
            SynchedEntityData.defineId(PortCanteenChefEntity.class, EntityDataSerializers.STRING);

    public PortCanteenChefEntity(EntityType<? extends PortCanteenChefEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_CUISINE_ID, CanteenMath.DEFAULT_CUISINE_ID);
    }

    @Override
    protected ResourceLocation defaultProfileId() {
        return NpcCatalog.CANTEEN_PROFILE_ID;
    }

    public String cuisineId() {
        String id = this.entityData.get(DATA_CUISINE_ID);
        return (id == null || id.isBlank()) ? CanteenMath.DEFAULT_CUISINE_ID : id;
    }

    public void setCuisineId(String cuisineId) {
        if (cuisineId != null && !cuisineId.isBlank()) {
            this.entityData.set(DATA_CUISINE_ID, cuisineId);
        }
    }

    @Override
    public ResourceLocation skinTextureLocation() {
        return NpcCatalog.canteenCuisine(cuisineId())
                .map(CanteenCuisineDefinition::skinTexture)
                .orElse(ResourceLocation.fromNamespaceAndPath("piranport", "textures/entity/npc/ships/yat_sen.png"));
    }

    private @Nullable ResourceLocation chefShipId() {
        return NpcCatalog.canteenCuisine(cuisineId())
                .map(CanteenCuisineDefinition::chefShipId)
                .orElse(null);
    }

    @Override
    public ResourceLocation geoModelLocation() {
        return NpcCatalog.shipGeoModel(chefShipId(), SHARED_SLIM_GEO);
    }

    @Override
    public ResourceLocation animationLocation() {
        return NpcCatalog.shipAnimation(chefShipId(), DEFAULT_ANIM);
    }

    @Override
    public Component getTypeName() {
        var cuisine = NpcCatalog.canteenCuisine(cuisineId()).orElse(null);
        if (cuisine != null && !cuisine.chefNameKey().isBlank()) {
            return Component.translatable("entity.piranport.port_canteen_chef.named",
                    Component.translatable(cuisine.chefNameKey()));
        }
        return super.getTypeName();
    }
}
