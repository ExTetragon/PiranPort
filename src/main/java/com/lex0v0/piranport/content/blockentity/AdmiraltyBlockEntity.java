package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyStorageData;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// 提督府方块实体：镜像持久化基建等级/有效半径/秘书舰投影/港区名与港史统计供挖下打包；严禁自动复活已注销旧港。
public final class AdmiraltyBlockEntity extends AbstractPortNpcAnchorBlockEntity {
    private @Nullable UUID harborId;
    private int harborLevel = HarborInfrastructureMath.MIN_LEVEL;
    private int activeRadius = HarborInfrastructureMath.DEFAULT_RADIUS;
    private @Nullable ResourceLocation secretaryShipId;
    private String customName = "";
    private long totalExpeditionsCompleted;
    private long totalFuelRefinedMb;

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
        return super.shouldSpawnNpc() && secretaryShipId != null;
    }

    public @Nullable UUID harborId() { return harborId; }
    public int harborLevel() { return harborLevel; }
    public int activeRadius() { return activeRadius; }
    public @Nullable ResourceLocation secretaryShipId() { return secretaryShipId; }
    public String customName() { return customName; }
    public long totalExpeditionsCompleted() { return totalExpeditionsCompleted; }
    public long totalFuelRefinedMb() { return totalFuelRefinedMb; }

    public void applyStateFromRecord(HarborRegistrySavedData.HarborRecord rec) {
        if (rec == null) return;
        this.harborId = rec.harborId();
        this.harborLevel = rec.harborLevel();
        this.activeRadius = rec.activeRadius();
        this.secretaryShipId = rec.secretaryShipId();
        this.customName = rec.customName();
        setChanged();
    }

    public void applyHistoryStats(long expeditionsCompleted, long fuelRefinedMb) {
        long safeExp = Math.max(0L, expeditionsCompleted);
        long safeFuel = Math.max(0L, fuelRefinedMb);
        if (this.totalExpeditionsCompleted != safeExp || this.totalFuelRefinedMb != safeFuel) {
            this.totalExpeditionsCompleted = safeExp;
            this.totalFuelRefinedMb = safeFuel;
            setChanged();
        }
    }

    private void syncHistoryFromLogistics(ServerLevel sl, @Nullable UUID id) {
        if (sl == null || id == null || sl.dimension() != Level.OVERWORLD) return;
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
        applyHistoryStats(log.totalExpeditionsCompleted(id), log.totalFuelRefinedMb(id));
    }

    public void clearHarborState() {
        boolean dirty = managedNpcUuid != null
                || !isNpcVisible()
                || harborId != null
                || harborLevel != HarborInfrastructureMath.MIN_LEVEL
                || activeRadius != HarborInfrastructureMath.DEFAULT_RADIUS
                || secretaryShipId != null
                || !customName.isEmpty()
                || totalExpeditionsCompleted != 0L
                || totalFuelRefinedMb != 0L;
        despawnManagedNpc();
        resetNpcVisible();
        this.harborId = null;
        this.harborLevel = HarborInfrastructureMath.MIN_LEVEL;
        this.activeRadius = HarborInfrastructureMath.DEFAULT_RADIUS;
        this.secretaryShipId = null;
        this.customName = "";
        this.totalExpeditionsCompleted = 0L;
        this.totalFuelRefinedMb = 0L;
        if (dirty) {
            setChanged();
        }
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

    @Override
    public void openPortMenu(ServerPlayer player) {
        if (level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD
                && HarborRegistrySavedData.findRecord(sl, worldPosition).isEmpty()) {
            if (!player.isSpectator()) {
                AdmiraltyBlock.breakAndDropClean(sl, worldPosition);
            }
            player.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
            return;
        }
        super.openPortMenu(player);
    }

    // 任命秘书舰身份投影（不扣留核心；仅在提督府在册时更新主世界注册表，严禁复活已注销旧港）。
    public boolean appointSecretary(ServerLevel sl, ResourceLocation shipId, @Nullable ServerPlayer actor) {
        if (sl == null || shipId == null) return false;
        if (sl.dimension() == Level.OVERWORLD) {
            var recOpt = HarborRegistrySavedData.findRecord(sl, worldPosition);
            if (recOpt.isEmpty()) {
                if (actor != null) {
                    actor.displayClientMessage(Component.translatable("message.piranport.admiralty.inert"), true);
                }
                return false;
            }
            if (actor != null && !com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.canOperateHarbor(recOpt.get(), actor)) {
                actor.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
                return false;
            }
        }
        ShipDefinition def = ShipDefinitions.byId(shipId);
        if (def == null) return false;
        this.secretaryShipId = def.id();
        setChanged();
        if (sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl).refreshExistingLoaded(
                    sl, worldPosition, this.secretaryShipId, true, null, false);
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
    public boolean clearSecretary(ServerLevel sl, @Nullable ServerPlayer actor) {
        if (sl != null && sl.dimension() == Level.OVERWORLD && actor != null) {
            var recOpt = HarborRegistrySavedData.findRecord(sl, worldPosition);
            if (recOpt.isPresent()
                    && !com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.canOperateHarbor(recOpt.get(), actor)) {
                actor.displayClientMessage(Component.translatable("message.piranport.admiralty.owner_only"), true);
                return false;
            }
        }
        this.secretaryShipId = null;
        despawnManagedNpc();
        setChanged();
        if (sl != null && sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl).updateSecretary(worldPosition, null);
        }
        if (actor != null) {
            actor.displayClientMessage(Component.translatable("message.piranport.admiralty.secretary_cleared"), true);
        }
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.findRecord(sl, worldPosition).ifPresentOrElse(rec -> {
                applyStateFromRecord(rec);
                syncHistoryFromLogistics(sl, rec.harborId());
            }, this::clearHarborState);
        }
    }

    @Override
    protected void beforeLocalOpen(ServerLevel sl) {
        if (sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData.get(sl)
                    .refreshExistingLoaded(sl, worldPosition, null, false, null, false)
                    .ifPresent(rec -> {
                        applyStateFromRecord(rec);
                        syncHistoryFromLogistics(sl, rec.harborId());
                    });
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        long expDone = this.totalExpeditionsCompleted;
        long fuelMb = this.totalFuelRefinedMb;
        if (level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD && harborId != null) {
            HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
            expDone = Math.max(expDone, log.totalExpeditionsCompleted(harborId));
            fuelMb = Math.max(fuelMb, log.totalFuelRefinedMb(harborId));
        }
        if (harborLevel > HarborInfrastructureMath.MIN_LEVEL
                || activeRadius != HarborInfrastructureMath.DEFAULT_RADIUS
                || secretaryShipId != null
                || expDone > 0L
                || fuelMb > 0L) {
            components.set(ModDataComponents.ADMIRALTY_STORAGE.get(), new AdmiraltyStorageData(
                    harborLevel, activeRadius, Optional.ofNullable(secretaryShipId), expDone, fuelMb));
        }
        // 打包态名称仅以 DataComponents.CUSTOM_NAME 为唯一真源（空串不写，铁砧清空即可恢复默认）。
        if (!customName.isEmpty()) {
            components.set(DataComponents.CUSTOM_NAME, Component.literal(customName));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        AdmiraltyStorageData storage = componentInput.get(ModDataComponents.ADMIRALTY_STORAGE.get());
        if (storage != null) {
            this.harborLevel = HarborInfrastructureMath.clampLevel(storage.harborLevel());
            this.activeRadius = HarborInfrastructureMath.clampActiveRadius(this.harborLevel, storage.activeRadius());
            this.secretaryShipId = storage.secretaryShipId().orElse(null);
            this.totalExpeditionsCompleted = storage.totalExpeditionsCompleted();
            this.totalFuelRefinedMb = storage.totalFuelRefinedMb();
        }
        Component nameComp = componentInput.get(DataComponents.CUSTOM_NAME);
        this.customName = nameComp == null ? "" : HarborInfrastructureMath.sanitizeHarborName(nameComp.getString());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (harborId != null) {
            tag.putUUID("HarborId", harborId);
        }
        tag.putInt("HarborLevel", harborLevel);
        tag.putInt("ActiveRadius", activeRadius);
        if (secretaryShipId != null) {
            tag.putString("SecretaryShipId", secretaryShipId.toString());
        }
        if (!customName.isEmpty()) {
            tag.putString("CustomName", customName);
        }
        if (totalExpeditionsCompleted > 0L) {
            tag.putLong("TotalExpeditionsCompleted", totalExpeditionsCompleted);
        }
        if (totalFuelRefinedMb > 0L) {
            tag.putLong("TotalFuelRefinedMb", totalFuelRefinedMb);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        harborId = tag.hasUUID("HarborId") ? tag.getUUID("HarborId") : null;
        harborLevel = HarborInfrastructureMath.clampLevel(tag.getInt("HarborLevel"));
        activeRadius = tag.contains("ActiveRadius", Tag.TAG_INT)
                ? HarborInfrastructureMath.clampActiveRadius(harborLevel, tag.getInt("ActiveRadius"))
                : HarborInfrastructureMath.DEFAULT_RADIUS;
        secretaryShipId = tag.contains("SecretaryShipId", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(tag.getString("SecretaryShipId")) : null;
        customName = HarborInfrastructureMath.sanitizeHarborName(tag.getString("CustomName"));
        totalExpeditionsCompleted = Math.max(0L, tag.getLong("TotalExpeditionsCompleted"));
        totalFuelRefinedMb = Math.max(0L, tag.getLong("TotalFuelRefinedMb"));
    }
}
