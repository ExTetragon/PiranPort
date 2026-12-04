package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 港区餐厅方块实体：托管单一不落盘舰娘主厨实体，仅持久化当前值班菜系 ID（默认 chinese）。
public final class HarborCanteenBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    private String activeCuisineId = CanteenMath.DEFAULT_CUISINE_ID;

    public HarborCanteenBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARBOR_CANTEEN.get(), pos, state);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.CANTEEN;
    }

    @Override
    public ResourceLocation profileId() {
        return NpcCatalog.CANTEEN_PROFILE_ID;
    }

    public String activeCuisineId() {
        return activeCuisineId;
    }

    @Override
    public Component npcDisplayTitle() {
        var cuisine = NpcCatalog.canteenCuisine(activeCuisineId).orElse(null);
        if (cuisine != null && !cuisine.chefNameKey().isBlank()) {
            return Component.translatable("entity.piranport.port_canteen_chef.named",
                    Component.translatable(cuisine.chefNameKey()));
        }
        return Component.translatable("entity.piranport.port_canteen_chef");
    }

    public boolean setActiveCuisine(ServerLevel sl, String cuisineId) {
        if (cuisineId == null || NpcCatalog.canteenCuisine(cuisineId).isEmpty()) {
            return false;
        }
        if (!cuisineId.equals(this.activeCuisineId)) {
            this.activeCuisineId = cuisineId;
            setChanged();
        }
        PortCanteenChefEntity chef = getManagedNpc();
        if (chef != null) {
            chef.setCuisineId(this.activeCuisineId);
        }
        return true;
    }

    @Override
    protected @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl) {
        PortCanteenChefEntity chef = ModEntityTypes.PORT_CANTEEN_CHEF.get().create(sl);
        if (chef != null) {
            chef.setCuisineId(activeCuisineId);
        }
        return chef;
    }

    @Override
    protected Class<? extends AbstractPortNpcEntity> npcEntityClass() {
        return PortCanteenChefEntity.class;
    }

    @Override
    public @Nullable PortCanteenChefEntity getManagedNpc() {
        AbstractPortNpcEntity npc = super.getManagedNpc();
        return npc instanceof PortCanteenChefEntity chef ? chef : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("ActiveCuisineId", activeCuisineId);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("ActiveCuisineId", Tag.TAG_STRING)) {
            String raw = tag.getString("ActiveCuisineId");
            if (!raw.isBlank()) {
                activeCuisineId = raw;
            }
        }
    }
}
