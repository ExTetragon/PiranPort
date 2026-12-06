package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 通用港区独立 NPC 基类（纯通用层零 GeckoLib 依赖，遵守 R7；提供皮肤与共享模型钩子，派生不落盘、防推搡但保留完整沙盒可击杀物理）。
public abstract class AbstractPortNpcEntity extends PathfinderMob {
    public static final ResourceLocation SHARED_SLIM_GEO =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "geo/npc/port_humanoid_slim.geo.json");
    public static final ResourceLocation DEFAULT_ANIM =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "animations/abyssal/naval_humanoid.animation.json");
    public static final ResourceLocation DEFAULT_SKIN =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "textures/entity/npc/port_yubari.png");

    private static final EntityDataAccessor<String> DATA_PROFILE_ID =
            SynchedEntityData.defineId(AbstractPortNpcEntity.class, EntityDataSerializers.STRING);

    private @Nullable BlockPos anchorPos;

    protected AbstractPortNpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createPortNpcAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.24D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PROFILE_ID, defaultProfileId().toString());
    }

    protected abstract ResourceLocation defaultProfileId();

    public ResourceLocation profileId() {
        ResourceLocation parsed = ResourceLocation.tryParse(this.entityData.get(DATA_PROFILE_ID));
        return parsed != null ? parsed : defaultProfileId();
    }

    public void setProfileId(ResourceLocation id) {
        if (id != null) {
            this.entityData.set(DATA_PROFILE_ID, id.toString());
        }
    }

    // 渲染皮肤纹理钩子：常驻 NPC 走 Profile 定义，秘书舰/餐厅主厨动态覆写为对应舰娘皮肤。
    public ResourceLocation skinTextureLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::texture).orElse(DEFAULT_SKIN);
    }

    public ResourceLocation geoModelLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::model).orElse(SHARED_SLIM_GEO);
    }

    public ResourceLocation animationLocation() {
        return NpcCatalog.profile(profileId()).map(NpcProfileDefinition::animation).orElse(DEFAULT_ANIM);
    }

    public @Nullable BlockPos anchorPos() {
        return anchorPos;
    }

    public void bindAnchor(@Nullable BlockPos pos) {
        this.anchorPos = pos == null ? null : pos.immutable();
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public void push(double x, double y, double z) {}

    @Override
    public void setTarget(@Nullable LivingEntity target) {}

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount % 20 == 0 && anchorPos != null) {
            if (level().isLoaded(anchorPos)) {
                if (!(level().getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be)
                        || !this.getUUID().equals(be.managedNpcUuid())) {
                    this.discard();
                }
            } else {
                this.discard();
            }
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (!level().isClientSide && player instanceof ServerPlayer sp) {
            if (anchorPos != null && level().isLoaded(anchorPos)
                    && level().getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                be.openPortMenu(sp);
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void die(DamageSource damageSource) {
        super.die(damageSource);
        if (!level().isClientSide && anchorPos != null && level() instanceof ServerLevel sl) {
            if (sl.isLoaded(anchorPos) && sl.getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                be.onManagedNpcDied(this.getUUID(), sl);
            }
        }
    }
}
