package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 提督府方块实体：仅轻量持久化秘书舰 shipId 与自定义港区名，不扣留任何玩家核心；本地打开时自愈重扫 ±12 格设施。
public final class AdmiraltyBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    private @Nullable ResourceLocation secretaryShipId;
    private String customName = "";

    public AdmiraltyBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ADMIRALTY.get(), pos, state);
    }

    @Override
    public HarborFacilityType facilityType() {
        return HarborFacilityType.ADMIRALTY;
    }

    @Override
    public ResourceLocation profileId() {
        return NpcCatalog.ADMIRALTY_PROFILE_ID;
    }

    @Override
    public boolean shouldSpawnNpc() {
        return secretaryShipId != null;
    }

    public @Nullable ResourceLocation secretaryShipId() {
        return secretaryShipId;
    }

    public String customName() {
        return customName;
    }

    @Override
    public Component npcDisplayTitle() {
        if (secretaryShipId != null) {
            ShipDefinition def = ShipDefinitions.byId(secretaryShipId);
            String key = def != null ? def.translationKey()
                    : ("ship." + secretaryShipId.getNamespace() + "." + secretaryShipId.getPath());
            return Component.translatable("entity.piranport.port_secretary.named", Component.translatable(key));
        }
        return Component.translatable("entity.piranport.port_secretary");
    }

    @Override
    protected @Nullable AbstractPortNpcEntity createManagedNpc(ServerLevel sl) {
        if (secretaryShipId == null) return null;
        PortSecretaryEntity entity = ModEntityTypes.PORT_SECRETARY.get().create(sl);
        if (entity != null) {
            entity.setShipId(secretaryShipId);
        }
        return entity;
    }

    @Override
    protected Class<? extends AbstractPortNpcEntity> npcEntityClass() {
        return PortSecretaryEntity.class;
    }

    @Override
    public @Nullable PortSecretaryEntity getManagedNpc() {
        AbstractPortNpcEntity npc = super.getManagedNpc();
        return npc instanceof PortSecretaryEntity sec ? sec : null;
    }

    // 任命秘书舰身份投影（不扣留核心，仅复制 shipId，实时刷新实体与主世界注册表）。
    public boolean appointSecretary(ServerLevel sl, ResourceLocation shipId, @Nullable ServerPlayer actor) {
        if (sl == null || shipId == null) return false;
        ShipDefinition def = ShipDefinitions.byId(shipId);
        if (def == null) return false;
        this.secretaryShipId = def.id();
        setChanged();
        if (sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl).registerOrRefreshLoaded(
                    sl, worldPosition, this.secretaryShipId, customName, worldPosition, HarborFacilityType.ADMIRALTY, null);
        }
        PortSecretaryEntity existing = getManagedNpc();
        if (existing != null) {
            existing.setShipId(this.secretaryShipId);
        } else if (remainingCooldownTicks(sl) <= 0L) {
            spawnManagedNpc(sl);
        }
        if (actor != null) {
            actor.displayClientMessage(Component.translatable(
                    "message.piranport.admiralty.secretary_appointed",
                    Component.translatable(def.translationKey())), true);
        }
        return true;
    }

    // 撤销秘书舰投影，回归空岗并清理站岗投影实体。
    public void clearSecretary(ServerLevel sl, @Nullable ServerPlayer actor) {
        this.secretaryShipId = null;
        despawnManagedNpc();
        setChanged();
        if (sl != null && sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl).updateSecretary(worldPosition, null);
        }
        if (actor != null) {
            actor.displayClientMessage(Component.translatable("message.piranport.admiralty.secretary_cleared"), true);
        }
    }

    @Override
    protected void beforeLocalOpen(ServerLevel sl) {
        if (sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl).registerOrRefreshLoaded(
                    sl, worldPosition, secretaryShipId, customName, worldPosition, HarborFacilityType.ADMIRALTY, null);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (secretaryShipId != null) {
            tag.putString("SecretaryShipId", secretaryShipId.toString());
        }
        if (!customName.isEmpty()) {
            tag.putString("CustomName", customName);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        secretaryShipId = tag.contains("SecretaryShipId", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(tag.getString("SecretaryShipId")) : null;
        customName = tag.getString("CustomName");
    }
}
