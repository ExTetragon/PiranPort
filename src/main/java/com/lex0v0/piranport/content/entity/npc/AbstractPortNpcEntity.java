package com.lex0v0.piranport.content.entity.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.blockentity.AbstractPortNpcAnchorBlockEntity;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcProfileDefinition;
import com.lex0v0.piranport.domain.npc.NpcWanderMath;
import java.util.UUID;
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
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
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

    private static final double INTERACT_KEEP_DISTANCE_SQR = 72.25D;

    private @Nullable BlockPos anchorPos;
    private @Nullable NpcWanderMath.WanderBounds wanderBounds;
    private @Nullable UUID interactingPlayerUuid;
    private long interactPauseUntilGameTime;
    private long strollPauseUntilGameTime;
    private int outOfBoundsTicks;

    protected AbstractPortNpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
        if (this.getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanPassDoors(true);
            nav.setCanFloat(true);
        }
        // 临海港区强烈避水，避免 NPC 下海抄近路，同时保留落水漂浮与寻路上岸能力。
        this.setPathfindingMalus(PathType.WATER, 8.0F);
        this.setPathfindingMalus(PathType.WATER_BORDER, 2.0F);
        this.setPathfindingMalus(PathType.DANGER_FIRE, 16.0F);
        this.setPathfindingMalus(PathType.DANGER_OTHER, 16.0F);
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

    public @Nullable NpcWanderMath.WanderBounds wanderBounds() {
        return wanderBounds;
    }

    public void updateWanderBounds(@Nullable NpcWanderMath.WanderBounds bounds) {
        this.wanderBounds = bounds;
        if (bounds == null || bounds.containsPoint(getX(), getY(), getZ())) {
            this.outOfBoundsTicks = 0;
        }
    }

    public int outOfBoundsTicks() {
        return outOfBoundsTicks;
    }

    public boolean isMovementPaused() {
        return level().getGameTime() < strollPauseUntilGameTime;
    }

    public void onRecalledToAnchor(boolean pauseStroll) {
        this.getNavigation().stop();
        this.outOfBoundsTicks = 0;
        if (pauseStroll) {
            this.strollPauseUntilGameTime = Math.max(
                    this.strollPauseUntilGameTime,
                    level().getGameTime() + NpcWanderMath.RECALL_PAUSE_TICKS);
        }
    }

    public void markInteracting(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }
        this.interactingPlayerUuid = player.getUUID();
        this.interactPauseUntilGameTime = level().getGameTime() + NpcWanderMath.INTERACT_GRACE_TICKS;
        this.getNavigation().stop();
    }

    @Nullable ServerPlayer resolveActiveInteractor() {
        if (interactingPlayerUuid == null || !(level() instanceof ServerLevel sl)) {
            return null;
        }
        Player found = sl.getPlayerByUUID(interactingPlayerUuid);
        if (!(found instanceof ServerPlayer sp)
                || !sp.isAlive()
                || sp.isSpectator()
                || sp.distanceToSqr(this) > INTERACT_KEEP_DISTANCE_SQR) {
            interactingPlayerUuid = null;
            return null;
        }
        boolean menuOpen = anchorPos != null
                && sp.containerMenu instanceof AbstractHarborFacilityMenu menu
                && !menu.remoteMode()
                && anchorPos.equals(menu.anchorPos());
        if (menuOpen || sl.getGameTime() < interactPauseUntilGameTime) {
            return sp;
        }
        interactingPlayerUuid = null;
        return null;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(2, new PortNpcWanderGoals.InteractPauseGoal(this));
        this.goalSelector.addGoal(3, new PortNpcWanderGoals.ReturnToBoundsGoal(this));
        this.goalSelector.addGoal(4, new PortNpcWanderGoals.BoundedStrollGoal(this));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, AbstractPortNpcEntity.class, 6.0F, 0.04F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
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
        if (!level().isClientSide && level() instanceof ServerLevel sl) {
            if (wanderBounds != null && !wanderBounds.containsPoint(getX(), getY(), getZ())) {
                outOfBoundsTicks = Math.min(outOfBoundsTicks + 1, NpcWanderMath.OUT_OF_BOUNDS_STUCK_TICKS + 20);
            } else {
                outOfBoundsTicks = 0;
            }
            if (tickCount % 20 == 0 && anchorPos != null) {
                var chunk = sl.getChunkSource().getChunkNow(anchorPos.getX() >> 4, anchorPos.getZ() >> 4);
                if (chunk == null
                        || !(chunk.getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be)
                        || !this.getUUID().equals(be.managedNpcUuid())) {
                    this.discard();
                }
            }
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (!level().isClientSide && player instanceof ServerPlayer sp && level() instanceof ServerLevel sl) {
            if (anchorPos != null) {
                var chunk = sl.getChunkSource().getChunkNow(anchorPos.getX() >> 4, anchorPos.getZ() >> 4);
                if (chunk != null && chunk.getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                    markInteracting(sp);
                    be.openPortMenu(sp);
                    return InteractionResult.CONSUME;
                }
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void die(DamageSource damageSource) {
        super.die(damageSource);
        if (!level().isClientSide && anchorPos != null && level() instanceof ServerLevel sl) {
            var chunk = sl.getChunkSource().getChunkNow(anchorPos.getX() >> 4, anchorPos.getZ() >> 4);
            if (chunk != null && chunk.getBlockEntity(anchorPos) instanceof AbstractPortNpcAnchorBlockEntity be) {
                be.onManagedNpcDied(this.getUUID(), sl);
            }
        }
    }
}
