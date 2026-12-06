package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.harbor.CanteenStorageData;
import com.lex0v0.piranport.domain.npc.CanteenMath;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 港区公共食堂方块实体（L22）：独立持久化当前值班菜系、5 菜系各自独立经验与独立食材储备点（野外可用、拆除打包 CANTEEN_STORAGE）。
public final class HarborCanteenBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    private String activeCuisineId = CanteenMath.DEFAULT_CUISINE_ID;
    private final Map<String, Integer> cuisineXp = new LinkedHashMap<>();
    private int supplyPoints;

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

    public int supplyPoints() {
        return supplyPoints;
    }

    public Map<String, Integer> cuisineXpMap() {
        return Map.copyOf(cuisineXp);
    }

    public int cuisineXp(String cuisineId) {
        if (cuisineId == null || cuisineId.isBlank()) return 0;
        return Math.max(0, cuisineXp.getOrDefault(cuisineId, 0));
    }

    public void addSupplyPoints(@Nullable ServerLevel sl, int delta) {
        if (delta <= 0) return;
        this.supplyPoints = (int) Math.min(Integer.MAX_VALUE, (long) this.supplyPoints + delta);
        setChanged();
        syncHarborSnapshot(sl);
    }

    public boolean consumeSupplyPoints(@Nullable ServerLevel sl, int cost) {
        if (cost <= 0 || this.supplyPoints < cost) return false;
        this.supplyPoints -= cost;
        setChanged();
        syncHarborSnapshot(sl);
        return true;
    }

    public void addCuisineXp(@Nullable ServerLevel sl, String cuisineId, int delta) {
        if (cuisineId == null || cuisineId.isBlank() || delta <= 0) return;
        int next = (int) Math.min(Integer.MAX_VALUE, (long) cuisineXp(cuisineId) + delta);
        cuisineXp.put(cuisineId, next);
        setChanged();
        syncHarborSnapshot(sl);
    }

    private void syncHarborSnapshot(@Nullable ServerLevel sl) {
        ServerLevel target = sl != null ? sl : (level instanceof ServerLevel s ? s : null);
        if (target != null && target.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(target).refreshCanteenSnapshot(
                    target, worldPosition, activeCuisineId, cuisineXp(activeCuisineId), supplyPoints);
        }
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
            syncHarborSnapshot(sl);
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
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (supplyPoints > 0 || !cuisineXp.isEmpty() || !CanteenMath.DEFAULT_CUISINE_ID.equals(activeCuisineId)) {
            components.set(ModDataComponents.CANTEEN_STORAGE.get(),
                    new CanteenStorageData(activeCuisineId, cuisineXp, supplyPoints));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncHarborSnapshot(null);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        CanteenStorageData storage = componentInput.get(ModDataComponents.CANTEEN_STORAGE.get());
        if (storage != null) {
            this.activeCuisineId = (storage.activeCuisineId() == null || storage.activeCuisineId().isBlank())
                    ? CanteenMath.DEFAULT_CUISINE_ID : storage.activeCuisineId();
            this.cuisineXp.clear();
            this.cuisineXp.putAll(storage.cuisineXp());
            this.supplyPoints = Math.max(0, storage.supplyPoints());
            syncHarborSnapshot(null);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("ActiveCuisineId", activeCuisineId);
        tag.putInt("SupplyPoints", supplyPoints);
        if (!cuisineXp.isEmpty()) {
            CompoundTag xpTag = new CompoundTag();
            cuisineXp.forEach((k, v) -> {
                if (k != null && !k.isBlank() && v != null && v > 0) {
                    xpTag.putInt(k, v);
                }
            });
            tag.put("CuisineXp", xpTag);
        }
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
        supplyPoints = Math.max(0, tag.getInt("SupplyPoints"));
        cuisineXp.clear();
        if (tag.contains("CuisineXp", Tag.TAG_COMPOUND)) {
            CompoundTag xpTag = tag.getCompound("CuisineXp");
            for (String key : xpTag.getAllKeys()) {
                int val = xpTag.getInt(key);
                if (!key.isBlank() && val > 0) {
                    cuisineXp.put(key, val);
                }
            }
        }
    }
}
