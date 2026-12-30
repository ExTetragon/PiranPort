package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState.Mode;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalPatrolData;
import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.content.campaign.CampaignSiteTracker;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.damagesource.DamageSource;
import org.joml.Vector3f;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalMountPoints;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipClientVisualSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponAnchorKind;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.content.campaign.SeaEnvironmentModifier;
import com.lex0v0.piranport.domain.abyssal.AbyssalTargetPriorityMath;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import com.lex0v0.piranport.util.ModLog;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海舰船与要塞炮台共用抽象基类：统一具体型号 SpecId 客户端同步、骨架兼容校验、跨维度锚点清理、型号掉落/名称路由、BOSS 独占血条与高性能索敌。
public abstract class AbstractAbyssalShipEntity extends AbstractNavalSurfaceEntity implements Enemy {
    protected static final int RE_STEALTH_DROP_GRACE_TICKS = 80;
    private static final int MIN_NATURAL_WATER_DEPTH = 6;

    private static final EntityDataAccessor<String> DATA_SPEC_ID =
            SynchedEntityData.defineId(AbstractAbyssalShipEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_FLAGSHIP =
            SynchedEntityData.defineId(AbstractAbyssalShipEntity.class, EntityDataSerializers.BOOLEAN);

    private final ResourceLocation defaultSpecId;
    private final AbyssalShipSpec fallbackSpec;
    private final AbyssalHullClass expectedHullClass;
    protected ResourceLocation specId;
    private @Nullable String cachedSyncedSpecRaw;
    private @Nullable ResourceLocation cachedSyncedSpecId;
    private long syncedCatalogRevision = -1L;
    protected @Nullable BlockPos homeAnchor;
    protected @Nullable ResourceKey<Level> homeDimension;
    private @Nullable BlockPos campaignBuoyPos;
    private @Nullable UUID campaignRunId;
    private @Nullable CampaignOminousAffix campaignAffix;
    private boolean convoyTargetAo;
    private int campaignDisengageTicks;
    private long lastWeaponFireTick = -1000L;
    private int bigGunsCycleCooldown = 160;
    private int bigGunsChargeTicks;
    private int bigGunsFocusShotsRemaining;
    private int missileScreenCycleTicks = 480;
    private int missileScreenVulnTicks;
    private int campaignOrphanCheckCooldown;
    private @Nullable BlockPos decisiveBeaconPos;
    private @Nullable UUID decisiveRunId;
    private int decisiveOrphanCheckCooldown;
    private @Nullable ServerBossEvent bossEvent;
    private final Set<ServerPlayer> trackingPlayers = new HashSet<>();
    private AbyssalFriendlyFireMode runtimeFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float runtimeFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
    private final NavalWaterNavigationSupport.AvoidanceState navAvoidanceState = new NavalWaterNavigationSupport.AvoidanceState();
    private int taggedTargetScanCooldown;
    final AbyssalFireControl fireControl = new AbyssalFireControl(this instanceof AbyssalDecisiveBossEntity);
    private boolean pendingPatrol;
    private @Nullable UUID squadId;
    private transient @Nullable AbyssalFleetSquad registeredSquad;
    private AbyssalFormationRole formationRole = AbyssalFormationRole.MAIN_LINE;
    private int formationSlot;
    private AbyssalFormationType squadFormation = AbyssalFormationType.DOUBLE_LINE;
    private boolean squadAllowHandover;
    private AbyssalFriendlyFireMode squadFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
    private float squadFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;

    protected AbstractAbyssalShipEntity(EntityType<? extends PathfinderMob> type, Level level,
                                        ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec, int xpReward) {
        super(type, level);
        this.defaultSpecId = defaultSpecId;
        this.specId = defaultSpecId;
        this.fallbackSpec = fallbackSpec;
        this.expectedHullClass = fallbackSpec.hullClass();
        this.xpReward = xpReward;
        this.entityData.set(DATA_SPEC_ID, defaultSpecId.toString());
        syncAttributesFromSpec(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SPEC_ID, "");
        builder.define(DATA_FLAGSHIP, false);
    }

    public AbyssalHullClass expectedHullClass() {
        return expectedHullClass;
    }

    public ResourceLocation specId() {
        if (level().isClientSide) {
            String raw = entityData.get(DATA_SPEC_ID);
            if (raw == null || raw.isBlank()) {
                return defaultSpecId;
            }
            if (!raw.equals(cachedSyncedSpecRaw)) {
                cachedSyncedSpecRaw = raw;
                ResourceLocation parsed = ResourceLocation.tryParse(raw);
                cachedSyncedSpecId = parsed != null ? parsed : defaultSpecId;
            }
            return cachedSyncedSpecId != null ? cachedSyncedSpecId : defaultSpecId;
        }
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        var direct = AbyssalShipSpecCatalog.find(specId());
        if (direct.isPresent() && direct.get().hullClass() == expectedHullClass) {
            return direct.get();
        }
        var def = AbyssalShipSpecCatalog.find(defaultSpecId);
        if (def.isPresent() && def.get().hullClass() == expectedHullClass) {
            return def.get();
        }
        return fallbackSpec;
    }

    public @Nullable AbyssalShipClientVisualSpec activeClientVisual() {
        ResourceLocation sid = specId();
        var visOpt = AbyssalShipSpecCatalog.findClientVisual(sid);
        if (visOpt.isPresent() && visOpt.get().hullClass() == expectedHullClass) {
            return visOpt.get();
        }
        var defOpt = AbyssalShipSpecCatalog.findClientVisual(defaultSpecId);
        if (defOpt.isPresent() && defOpt.get().hullClass() == expectedHullClass) {
            return defOpt.get();
        }
        return fallbackSpec.toClientVisual();
    }

    public Vec3 resolveMountPoint(AbyssalWeaponAnchorKind kind, int sideIndex) {
        var clientVis = level().isClientSide ? activeClientVisual() : null;
        if (clientVis != null) {
            return AbyssalMountPoints.resolveWorldPos(
                    position(), yBodyRot, clientVis.visual().renderScale(),
                    clientVis.hullClass(), clientVis.id(), kind, sideIndex);
        }
        AbyssalShipSpec spec = activeSpec();
        return AbyssalMountPoints.resolveWorldPos(
                position(), yBodyRot, spec.visual().renderScale(),
                spec.hullClass(), spec.id(), kind, sideIndex);
    }

    public Vec3 resolveGunMuzzlePoint(boolean rightSide) {
        var clientVis = level().isClientSide ? activeClientVisual() : null;
        if (clientVis != null) {
            return AbyssalMountPoints.resolveGunMuzzle(
                    position(), yBodyRot, turretYawDeg(), clientVis.visual().renderScale(),
                    clientVis.hullClass(), clientVis.id(), rightSide);
        }
        AbyssalShipSpec spec = activeSpec();
        return AbyssalMountPoints.resolveGunMuzzle(
                position(), yBodyRot, turretYawDeg(), spec.visual().renderScale(),
                spec.hullClass(), spec.id(), rightSide);
    }

    public boolean isFlagship() {
        return entityData.get(DATA_FLAGSHIP);
    }

    public void setFlagship(boolean flagship) {
        entityData.set(DATA_FLAGSHIP, flagship);
    }

    public boolean hasActiveBossBar() {
        return bossEvent != null;
    }

    public NavalWaterNavigationSupport.AvoidanceState navAvoidanceState() {
        return navAvoidanceState;
    }

    public AbyssalFriendlyFireSpec runtimeFriendlyFireOverride() {
        return new AbyssalFriendlyFireSpec(runtimeFriendlyFireMode, runtimeFriendlyFireMultiplier);
    }

    public void setRuntimeFriendlyFireOverride(@Nullable AbyssalFriendlyFireMode mode, float multiplier) {
        this.runtimeFriendlyFireMode = mode == null ? AbyssalFriendlyFireMode.INHERIT : mode;
        if (!Float.isFinite(multiplier) || multiplier < 0.0F) {
            this.runtimeFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        } else {
            this.runtimeFriendlyFireMultiplier = Math.min(2.0F, multiplier);
        }
    }

    public @Nullable UUID squadId() {
        return squadId;
    }

    public AbyssalFormationRole formationRole() {
        return formationRole;
    }

    public int formationSlot() {
        return formationSlot;
    }

    public AbyssalFormationType squadFormation() {
        return squadFormation;
    }

    public boolean squadAllowHandover() {
        return squadAllowHandover;
    }

    public void setSquadAllowHandover(boolean allowHandover) {
        this.squadAllowHandover = allowHandover;
    }

    public AbyssalFriendlyFireSpec squadFriendlyFireOverride() {
        return new AbyssalFriendlyFireSpec(squadFriendlyFireMode, squadFriendlyFireMultiplier);
    }

    public void assignSquad(
            UUID squadId,
            AbyssalFormationType formation,
            AbyssalFormationRole role,
            int slot,
            boolean allowHandover,
            @Nullable AbyssalFriendlyFireSpec friendlyFireOverride) {
        this.squadId = squadId;
        this.registeredSquad = null;
        this.squadFormation = formation == null ? AbyssalFormationType.DOUBLE_LINE : formation;
        this.formationRole = role == null ? AbyssalFormationRole.MAIN_LINE : role;
        this.formationSlot = Math.max(0, slot);
        this.squadAllowHandover = allowHandover;
        if (friendlyFireOverride != null) {
            this.squadFriendlyFireMode = friendlyFireOverride.mode();
            this.squadFriendlyFireMultiplier = friendlyFireOverride.damageMultiplier();
        } else {
            this.squadFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
            this.squadFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        }
        setFlagship(this.formationRole == AbyssalFormationRole.FLAGSHIP);
        if (level() instanceof ServerLevel sl && isAlive() && !isRemoved() && sl.getEntity(getUUID()) == this) {
            ensureRegisteredSquad(sl);
        }
    }

    public void clearSquadMembership() {
        this.squadId = null;
        this.registeredSquad = null;
        this.formationRole = AbyssalFormationRole.MAIN_LINE;
        this.formationSlot = 0;
        this.squadAllowHandover = false;
        this.squadFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
        this.squadFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        setFlagship(false);
    }

    public @Nullable AbyssalFleetSquad activeSquad(ServerLevel sl) {
        if (squadId == null) return null;
        AbyssalFleetSquad squad = ensureRegisteredSquad(sl);
        if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            squad.refreshIfNeeded(sl, sl.getGameTime());
        }
        return squad;
    }

    private @Nullable AbyssalFleetSquad ensureRegisteredSquad(ServerLevel sl) {
        UUID sid = squadId;
        if (sid == null) {
            registeredSquad = null;
            return null;
        }
        AbyssalFleetSquad cached = registeredSquad;
        if (cached != null && sid.equals(cached.squadId()) && cached.state() != AbyssalSquadState.BROKEN) {
            return cached;
        }
        AbyssalFleetSquad resolved = AbyssalSquadManager.get(sl).registerOrRejoin(this);
        registeredSquad = resolved;
        return resolved;
    }

    protected void reportDirectContactToSquad(ServerLevel sl, @Nullable LivingEntity target) {
        if (target == null || !target.isAlive() || squadId == null) return;
        AbyssalFleetSquad squad = AbyssalSquadManager.get(sl).find(squadId);
        if (squad != null && squad.state() == AbyssalSquadState.ACTIVE) {
            boolean submerged = target.isUnderWater()
                    || (target instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp));
            squad.reportContact(getUUID(), target, submerged, sl.getGameTime());
        }
    }

    // 编队旗舰被击沉进入 SHAKEN 失调期时的单舰回调（子类可打断未完成协同齐射蓄力，保留基本避障自保）。
    protected void onSquadShaken() {}

    // 补给舰轻度后勤冷却维护钩子（子类覆写按比例缩减主炮/鱼雷冷却，绝不回血）。
    public boolean receiveSquadLogisticsBoost(float cooldownTrimRatio) {
        return false;
    }

    // 声呐反潜能力直接由当前具体型号的 weapons.asw_suite.has_sonar 驱动，无需子类硬编码。
    @Override
    public boolean canDetectSubmergedStealth() {
        return activeSpec().weapons().hasSonar();
    }

    // 友军误伤严禁触发深海间内斗仇恨（补给舰规避仍在 hurt 中独立响应真实伤害）。
    @Override
    public void setLastHurtByMob(@Nullable LivingEntity livingEntity) {
        if (livingEntity != null && livingEntity.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)) {
            return;
        }
        super.setLastHurtByMob(livingEntity);
    }

    public void applySpec(@Nullable ResourceLocation nextSpecId, boolean healToFull) {
        ResourceLocation targetId = nextSpecId == null ? defaultSpecId : nextSpecId;
        var candidate = AbyssalShipSpecCatalog.find(targetId);
        if (candidate.isPresent() && candidate.get().hullClass() != expectedHullClass) {
            ModLog.warn(ModLog.Event.ABYSSAL_COMBAT,
                    "action", "reject_incompatible_spec",
                    "entity", getType().toShortString(),
                    "expectedHull", expectedHullClass.name(),
                    "spec", targetId.toString(),
                    "actualHull", candidate.get().hullClass().name());
            targetId = defaultSpecId;
        }
        this.specId = targetId;
        this.entityData.set(DATA_SPEC_ID, targetId.toString());
        syncAttributesFromSpec(healToFull);
    }

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
        this.homeDimension = anchor == null ? null : level().dimension();
    }

    public void bindCampaignSite(BlockPos buoyPos, UUID runId) {
        bindCampaignSite(buoyPos, runId, null, false);
    }

    public void bindCampaignSite(BlockPos buoyPos, UUID runId,
                                 @Nullable CampaignOminousAffix ominousAffix, boolean convoyTargetAo) {
        this.campaignBuoyPos = buoyPos == null ? null : buoyPos.immutable();
        this.campaignRunId = runId;
        this.campaignAffix = (buoyPos != null && runId != null) ? ominousAffix : null;
        this.convoyTargetAo = (buoyPos != null && runId != null) && convoyTargetAo;
    }

    public boolean isCampaignEnemy() {
        return campaignBuoyPos != null && campaignRunId != null;
    }

    public @Nullable BlockPos campaignBuoyPos() {
        return campaignBuoyPos;
    }

    public @Nullable UUID campaignRunId() {
        return campaignRunId;
    }

    public @Nullable CampaignOminousAffix activeOminousAffix() {
        return isCampaignEnemy() ? campaignAffix : null;
    }

    public boolean isConvoyTargetAo() {
        return isCampaignEnemy() && convoyTargetAo;
    }

    public boolean isCampaignDisengaging() {
        return campaignDisengageTicks > 0;
    }

    public void beginCampaignDisengage(int ticks) {
        this.campaignDisengageTicks = Math.max(this.campaignDisengageTicks, Math.max(20, ticks));
        this.setTarget(null);
    }

    public void markWeaponFired(long gameTime) {
        this.lastWeaponFireTick = gameTime;
    }

    public boolean isNightTorpedoConcealedFrom(Vec3 observerPos, long nowGameTime) {
        if (activeOminousAffix() != CampaignOminousAffix.NIGHT_TORPEDO) {
            return false;
        }
        AbyssalShipSpec spec = activeSpec();
        boolean eligibleHull = spec.hullClass() == AbyssalHullClass.DESTROYER
                || spec.id().startsWith("cl_zeta");
        if (!eligibleHull || nowGameTime - lastWeaponFireTick <= 100L) {
            return false;
        }
        return position().distanceToSqr(observerPos) > 36.0 * 36.0;
    }

    public float consumeBigGunsDispersionMultiplier() {
        if (bigGunsFocusShotsRemaining > 0) {
            bigGunsFocusShotsRemaining--;
            return 0.75F;
        }
        return 1.0F;
    }

    public void notifyFlagshipAntiShipMissileFired() {
        if (activeOminousAffix() == CampaignOminousAffix.MISSILE_SCREEN
                && isFlagship()
                && missileScreenVulnTicks <= 0
                && missileScreenCycleTicks <= 80) {
            triggerMissileScreenVulnWindow();
        }
    }

    private void triggerMissileScreenVulnWindow() {
        this.missileScreenVulnTicks = 80;
        this.missileScreenCycleTicks = 480;
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 1.6, getZ(), 18, 0.7, 0.4, 0.7, 0.04);
            sl.playSound(null, getX(), getY(), getZ(),
                    com.lex0v0.piranport.registry.ModSounds.MAWS_ALERT.get(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.9F, 1.15F);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float effective = amount;
        if (!level().isClientSide && effective > 0.0F && level() instanceof ServerLevel sl) {
            CampaignOminousAffix affix = activeOminousAffix();
            if (affix == CampaignOminousAffix.ABYSSAL_OFFENSIVE && !isFlagship()) {
                AbyssalFleetSquad squad = activeSquad(sl);
                if (squad != null && squad.state() == AbyssalSquadState.ACTIVE && squad.activeFlagshipUuid() != null) {
                    var flag = sl.getEntity(squad.activeFlagshipUuid());
                    if (flag instanceof AbstractAbyssalShipEntity fs && fs.isAlive()
                            && fs.distanceToSqr(this) <= 32.0 * 32.0) {
                        effective *= 0.88F;
                    }
                }
            } else if (affix == CampaignOminousAffix.MISSILE_SCREEN && isFlagship() && missileScreenVulnTicks > 0) {
                effective *= 1.15F;
            }
        }
        return super.hurt(source, effective);
    }

    public void bindDecisiveRun(@Nullable BlockPos beaconPos, @Nullable UUID runId) {
        this.decisiveBeaconPos = beaconPos == null ? null : beaconPos.immutable();
        this.decisiveRunId = runId;
    }

    public boolean isDecisiveEnemy() {
        return decisiveBeaconPos != null && decisiveRunId != null;
    }

    public @Nullable BlockPos decisiveBeaconPos() {
        return decisiveBeaconPos;
    }

    public @Nullable UUID decisiveRunId() {
        return decisiveRunId;
    }

    protected boolean driveDecisiveReturnIfFar(AbyssalShipSpec spec) {
        if (!isDecisiveEnemy() || decisiveBeaconPos == null) {
            return false;
        }
        double dx = (decisiveBeaconPos.getX() + 0.5) - getX();
        double dz = (decisiveBeaconPos.getZ() + 0.5) - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist <= com.lex0v0.piranport.domain.decisive.DecisiveBossPhase.LEASH_RADIUS) {
            return false;
        }
        double spd = Math.max(0.08, spec.cruiseSpeed()) * 0.90;
        setSurfaceDrive((dx / dist) * spd, (dz / dist) * spd);
        return true;
    }

    protected void setBossBarColor(BossEvent.BossBarColor color) {
        if (bossEvent != null && color != null) {
            bossEvent.setColor(color);
        }
    }

    // 战役敌舰越出 96 格警戒圈时优先回归浮标中心，与常规编队机动分层互斥，不设遗迹 homeAnchor。
    protected boolean driveCampaignReturnIfFar(AbyssalShipSpec spec) {
        if (!isCampaignEnemy() || campaignBuoyPos == null) {
            return false;
        }
        double dx = (campaignBuoyPos.getX() + 0.5) - getX();
        double dz = (campaignBuoyPos.getZ() + 0.5) - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist <= CampaignRewardMath.ENEMY_RETURN_RADIUS) {
            return false;
        }
        if (dist > 1.0E-4) {
            setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.90, (dz / dist) * spec.cruiseSpeed() * 0.90);
        }
        return true;
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    protected boolean syncMoveSpeedFromSpec() {
        return true;
    }

    protected final void syncSpecIfCatalogChanged() {
        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean WARNED_MAX_HEALTH_CLAMP =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    protected void syncAttributesFromSpec(boolean healToFull) {
        this.syncedCatalogRevision = AbyssalShipSpecCatalog.revision();
        AbyssalShipSpec spec = activeSpec();
        double desiredHealth = Math.max(1.0, spec.maxHealth() * com.lex0v0.piranport.Config.abyssalHealthMultiplier());
        setAttrBase(Attributes.MAX_HEALTH, desiredHealth);
        if (desiredHealth > 1024.0 && getMaxHealth() <= 1024.01F
                && WARNED_MAX_HEALTH_CLAMP.compareAndSet(false, true)) {
            ModLog.warn(ModLog.Event.ABYSSAL_COMBAT,
                    "maxHealth", desiredHealth, "clampedTo", getMaxHealth(),
                    "reason", "Vanilla MAX_HEALTH cap, install AttributeFix to raise above 1024");
        }
        setAttrBase(Attributes.ARMOR, spec.armor());
        setAttrBase(Attributes.ARMOR_TOUGHNESS, spec.armorToughness());
        setAttrBase(Attributes.KNOCKBACK_RESISTANCE, spec.knockbackResistance());
        setAttrBase(Attributes.FOLLOW_RANGE, spec.sightRange());
        if (syncMoveSpeedFromSpec()) {
            setAttrBase(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
        }
        this.xpReward = spec.identity().xpReward();
        if (healToFull) {
            setHealth(getMaxHealth());
        } else if (getHealth() > getMaxHealth()) {
            setHealth(getMaxHealth());
        }
        refreshBossBarBinding(spec);
    }

    private void refreshBossBarBinding(AbyssalShipSpec spec) {
        if (level().isClientSide) return;
        boolean shouldShow = spec.tier().showsBossBar() && isAlive() && !isRemoved();
        if (shouldShow) {
            if (bossEvent == null) {
                bossEvent = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
                bossEvent.setDarkenScreen(false);
                trackingPlayers.removeIf(p -> p.isRemoved() || p.level() != level());
                for (ServerPlayer sp : trackingPlayers) {
                    bossEvent.addPlayer(sp);
                }
            }
            bossEvent.setName(getDisplayName());
            bossEvent.setProgress(getMaxHealth() > 0.0F ? Math.clamp(getHealth() / getMaxHealth(), 0.0F, 1.0F) : 0.0F);
        } else if (bossEvent != null) {
            bossEvent.removeAllPlayers();
            bossEvent = null;
        }
    }

    @Override
    protected Component getTypeName() {
        String key = null;
        if (level().isClientSide) {
            AbyssalShipClientVisualSpec vis = activeClientVisual();
            if (vis != null && !vis.displayNameKey().isBlank()) {
                key = vis.displayNameKey();
            }
        } else {
            AbyssalShipSpec spec = activeSpec();
            if (!spec.identity().displayNameKey().isBlank()) {
                key = spec.identity().displayNameKey();
            }
        }
        return key != null ? Component.translatable(key) : super.getTypeName();
    }

    @Override
    protected ResourceKey<LootTable> getDefaultLootTable() {
        if (!level().isClientSide) {
            ResourceLocation override = activeSpec().identity().lootTableOverride();
            if (override != null) {
                return ResourceKey.create(Registries.LOOT_TABLE, override);
            }
        }
        return super.getDefaultLootTable();
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        if (bossEvent != null) {
            bossEvent.setName(getDisplayName());
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        trackingPlayers.add(player);
        if (bossEvent != null) {
            bossEvent.addPlayer(player);
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        trackingPlayers.remove(player);
        if (bossEvent != null) {
            bossEvent.removePlayer(player);
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            if (isFlagship() && isAlive() && tickCount % 8 == 0) {
                double ox = (random.nextDouble() - 0.5) * 0.9;
                double oz = (random.nextDouble() - 0.5) * 0.9;
                level().addParticle(ParticleTypes.WAX_ON, getX() + ox, getY() + getBbHeight() + 0.15, getZ() + oz,
                        0.0, 0.02, 0.0);
            }
            return;
        }
        syncSpecIfCatalogChanged();
        if (squadId != null && isAlive() && level() instanceof ServerLevel sl) {
            ensureRegisteredSquad(sl);
        }
        if (homeAnchor != null && homeDimension != null && !level().dimension().equals(homeDimension)) {
            homeAnchor = null;
            homeDimension = null;
        }
        if (isCampaignEnemy() && level() instanceof ServerLevel sl && ++campaignOrphanCheckCooldown >= 20) {
            campaignOrphanCheckCooldown = 0;
            if (!CampaignSiteTracker.isRunActive(sl, campaignBuoyPos, campaignRunId)) {
                // 先通过 getChunkNow 区分「浮标区块未加载（保留等待）」与「已加载且无对应活跃场次（安全清理）」。
                if (sl.getChunkSource().getChunkNow(campaignBuoyPos.getX() >> 4, campaignBuoyPos.getZ() >> 4) != null) {
                    boolean stillMatches = sl.getBlockEntity(campaignBuoyPos) instanceof CampaignCommandBuoyBlockEntity be
                            && campaignRunId.equals(be.activeRunId())
                            && be.phase().isActive();
                    if (!stillMatches) {
                        discard();
                        return;
                    }
                }
            }
        }
        if (campaignDisengageTicks > 0 && !level().isClientSide) {
            campaignDisengageTicks--;
            if (campaignDisengageTicks <= 0) {
                discard();
                return;
            }
            if (campaignBuoyPos != null) {
                double dx = getX() - (campaignBuoyPos.getX() + 0.5);
                double dz = getZ() - (campaignBuoyPos.getZ() + 0.5);
                double len = Math.max(0.5, Math.hypot(dx, dz));
                double spd = activeSpec().cruiseSpeed() * 1.15;
                setSurfaceDrive((dx / len) * spd, (dz / len) * spd);
            }
        }
        if (isAlive() && level() instanceof ServerLevel sl) {
            tickCampaignAffixRuntime(sl);
        }
        if (isDecisiveEnemy() && level() instanceof ServerLevel sl && ++decisiveOrphanCheckCooldown >= 20) {
            decisiveOrphanCheckCooldown = 0;
            if (!com.lex0v0.piranport.content.decisive.DecisiveBattleTracker.isRunActive(sl, decisiveBeaconPos, decisiveRunId)) {
                discard();
                return;
            }
        }
        if (bossEvent != null) {
            bossEvent.setProgress(getMaxHealth() > 0.0F ? Math.clamp(getHealth() / getMaxHealth(), 0.0F, 1.0F) : 0.0F);
        }
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide && level() instanceof ServerLevel sl) {
            fireControl.clear();
            registeredSquad = null;
            AbyssalSquadManager.get(sl).onMemberKilled(sl, this);
        }
        if (bossEvent != null) {
            bossEvent.removeAllPlayers();
            bossEvent = null;
        }
        super.die(source);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (pendingPatrol && level() instanceof ServerLevel sl) {
            pendingPatrol = false;
            if (!AbyssalPatrolData.permits(sl, blockPosition(), getType(), getUUID())) {
                discard();
                return;
            }
        }
        if (squadId != null && level() instanceof ServerLevel sl) ensureRegisteredSquad(sl);
    }

    @Override
    public void onRemovedFromLevel() {
        if (!level().isClientSide && level() instanceof ServerLevel sl) {
            fireControl.clear();
            registeredSquad = null;
            AbyssalSquadManager.get(sl).onMemberUnloaded(this);
            if (getRemovalReason() != null && getRemovalReason().shouldDestroy()) {
                AbyssalPatrolData.removed(sl, getUUID());
            }
        }
        if (bossEvent != null) {
            bossEvent.removeAllPlayers();
            bossEvent = null;
        }
        trackingPlayers.clear();
        super.onRemovedFromLevel();
    }

    protected final void setAttrBase(Holder<Attribute> attr, double value) {
        AttributeInstance inst = getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(value);
        }
    }

    protected static AttributeSupplier.Builder createShipAttributes(AbyssalShipSpec spec, double knockbackRes) {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, knockbackRes)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    public static boolean checkAbyssalSurfaceNaturalSpawn(
            @org.jetbrains.annotations.Nullable EntityType<?> entityType,
            ServerLevelAccessor level, MobSpawnType spawnType, BlockPos pos) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION) {
            AbyssalSpawnGuard.SpawnZone zone = AbyssalSpawnGuard.classifySpawnZone(level, pos);
            if (zone == AbyssalSpawnGuard.SpawnZone.FORBIDDEN) return false;
            if (level.getLevel() instanceof ServerLevel sl
                    && CampaignSiteTracker.isInsideActiveCampaign(sl, pos, CampaignRewardMath.VISUAL_ARENA_RADIUS)) {
                return false;
            }
            if (zone == AbyssalSpawnGuard.SpawnZone.COMBAT) {
                if (entityType == com.lex0v0.piranport.registry.ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get()
                        || !isStructureRespawnWater(level, pos)) return false;
                return switch (Config.STRUCTURE_RESPAWN_MODE.get()) {
                    case DISABLED -> false;
                    case VANILLA -> true;
                    case LIMITED -> level instanceof ServerLevel sl && AbyssalPatrolData.permits(sl, pos, entityType, null);
                };
            }
            if (!Config.ENABLE_ABYSSAL_NATURAL_SPAWN.get()) return false;
            if (level.getLevel() instanceof ServerLevel sl
                    && sl.dimension() == Level.OVERWORLD
                    && com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.isWithinAnyHarborBuffer(sl, pos, 32)) {
                return false;
            }
            return isOpenDeepWater(level, pos);
        }
        return true;
    }

    // 遗迹结构重刷水域校验：只需 2 格水深与上方 2 格无碰撞净空，不要求天空暴露，原生兼容玩家自建水体刷怪塔。
    private static boolean isStructureRespawnWater(ServerLevelAccessor level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-1, -2, -1), pos.offset(1, 2, 1))) return false;
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return false;
        if (!level.getFluidState(pos.below()).is(FluidTags.WATER)) return false;
        return level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(pos.above(2)).getCollisionShape(level, pos.above(2)).isEmpty();
    }

    public static boolean isOpenDeepWater(ServerLevelAccessor level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-2, -5, -2), pos.offset(2, 1, 2)) || !level.canSeeSky(pos.above())) {
            return false;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < MIN_NATURAL_WATER_DEPTH; dy++) {
            cursor.set(pos.getX(), pos.getY() - dy, pos.getZ());
            if (!level.getFluidState(cursor).is(FluidTags.WATER)) return false;
        }
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                cursor.set(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                above.set(pos.getX() + dx, pos.getY() + 1, pos.getZ() + dz);
                if (!level.getFluidState(cursor).is(FluidTags.WATER)
                        || !level.getFluidState(above).isEmpty()
                        || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    // 通用 LivingEntity 索敌入口：优先 O(players) 扫描玩家，兼支持 lastHurtByMob 反击非深海战斗实体，并仅在 #abyssal_hostile_targets 非空时低频扫描标签实体。
    protected @Nullable LivingEntity findBestCombatTarget(
            ServerLevel sl, double sightRange, boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar) {
        LivingEntity best = findNearestPlayerTarget(
                sl, sightRange, requireLos, requireClearBlockLine, customOrigin, requireWater, hasSonar);
        double bestWeightedDist = best != null ? weightedTargetDistance(best) : Double.MAX_VALUE;

        LivingEntity retaliate = getLastHurtByMob();
        if (retaliate != null && tickCount - getLastHurtByMobTimestamp() <= 240
                && isValidCombatTarget(sl, retaliate, sightRange, requireLos, requireClearBlockLine, customOrigin, requireWater, hasSonar)) {
            double rWeighted = weightedTargetDistance(retaliate);
            if (best == null || rWeighted <= bestWeightedDist || tickCount - getLastHurtByMobTimestamp() <= 80) {
                best = retaliate;
                bestWeightedDist = rWeighted;
            }
        }

        if (taggedTargetScanCooldown > 0) {
            taggedTargetScanCooldown--;
        } else {
            taggedTargetScanCooldown = 8 + (getId() & 3);
            var entityRegistry = sl.registryAccess().registryOrThrow(Registries.ENTITY_TYPE);
            boolean hasTaggedTypes = entityRegistry.getTag(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS)
                    .map(t -> t.size() > 0).orElse(false);
            if (hasTaggedTypes) {
                AABB box = getBoundingBox().inflate(sightRange);
                List<LivingEntity> tagged = sl.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e.getType().is(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS));
                for (LivingEntity cand : tagged) {
                    if (!isValidCombatTarget(sl, cand, sightRange, requireLos, requireClearBlockLine, customOrigin, requireWater, hasSonar)) {
                        continue;
                    }
                    double wDist = weightedTargetDistance(cand);
                    if (wDist < bestWeightedDist) {
                        bestWeightedDist = wDist;
                        best = cand;
                    }
                }
            }
        }
        return best;
    }

    private double weightedTargetDistance(LivingEntity cand) {
        double dist = Math.sqrt(distanceToSqr(cand));
        if (!(cand instanceof ServerPlayer sp)) {
            return dist;
        }
        var size = com.lex0v0.piranport.rigging.PlayerRiggingRules.activeTransformedShipSize(sp);
        var type = com.lex0v0.piranport.rigging.PlayerRiggingRules.activeTransformedShipType(sp);
        boolean submerged = sp.isUnderWater() || RiggingTransformRules.isSubmarineStealthed(sp);
        Vec3 look = sp.getLookAngle();
        Vec3 toSelf = position().subtract(sp.position());
        double horizLookLen = Math.hypot(look.x, look.z);
        double horizToSelfLen = Math.hypot(toSelf.x, toSelf.z);
        boolean flankOrRear = horizLookLen > 1.0E-4 && horizToSelfLen > 1.0E-4
                && ((look.x / horizLookLen) * (toSelf.x / horizToSelfLen)
                + (look.z / horizLookLen) * (toSelf.z / horizToSelfLen)) < 0.25;
        double weight = AbyssalTargetPriorityMath.targetPriorityWeight(activeSpec(), size, type, submerged, flankOrRear);
        return dist / Math.max(0.25, weight);
    }

    private static final DustParticleOptions OFFENSIVE_AURA_DUST =
            new DustParticleOptions(new Vector3f(0.65F, 0.08F, 0.12F), 1.35F);

    private void tickCampaignAffixRuntime(ServerLevel sl) {
        CampaignOminousAffix affix = activeOminousAffix();
        if (affix == null || isCampaignDisengaging()) {
            bigGunsChargeTicks = 0;
            missileScreenVulnTicks = 0;
            return;
        }
        if (affix == CampaignOminousAffix.BIG_GUNS && isFlagship()) {
            if (bigGunsChargeTicks > 0) {
                bigGunsChargeTicks--;
                setChargingSalvo(true);
                if (bigGunsChargeTicks % 4 == 0) {
                    sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.85, getZ(), 8, 0.6, 0.25, 0.6, 0.03);
                }
                if (bigGunsChargeTicks == 0) {
                    setChargingSalvo(false);
                    var main = activeSpec().weapons().mainBattery();
                    bigGunsFocusShotsRemaining = Math.max(1, main != null ? main.volleySize() : 1);
                    bigGunsCycleCooldown = 360;
                }
            } else if (getTarget() != null) {
                if (bigGunsCycleCooldown > 0) {
                    bigGunsCycleCooldown--;
                } else {
                    bigGunsChargeTicks = 30;
                    setChargingSalvo(true);
                    sl.playSound(null, getX(), getY(), getZ(),
                            com.lex0v0.piranport.registry.ModSounds.GUN_FIRE_HEAVY.get(),
                            net.minecraft.sounds.SoundSource.HOSTILE, 1.15F, 0.58F);
                }
            }
        } else if (affix == CampaignOminousAffix.ABYSSAL_OFFENSIVE && isFlagship()) {
            if (tickCount % 8 == 0) {
                for (int i = 0; i < 6; i++) {
                    double angle = (Math.PI * 2.0 * i) / 6.0 + tickCount * 0.08;
                    sl.sendParticles(OFFENSIVE_AURA_DUST,
                            getX() + Math.cos(angle) * 1.4, getY() + 0.35, getZ() + Math.sin(angle) * 1.4,
                            1, 0.05, 0.05, 0.05, 0.0);
                }
            }
        } else if (affix == CampaignOminousAffix.MISSILE_SCREEN && isFlagship()) {
            if (missileScreenVulnTicks > 0) {
                missileScreenVulnTicks--;
                if (missileScreenVulnTicks % 4 == 0) {
                    sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 1.5, getZ(), 4, 0.5, 0.25, 0.5, 0.02);
                }
            } else if (getTarget() != null) {
                if (missileScreenCycleTicks > 0) {
                    missileScreenCycleTicks--;
                } else {
                    triggerMissileScreenVulnWindow();
                }
            }
        }
    }

    // 计算对水下隐匿潜艇的有效发现距离：无声呐为 0.3×视距，有声呐则严格按 asw_suite.sonar_range 封顶于视距（不再被更长视距覆盖）。
    protected final double effectiveStealthDetectionRange(double sightRange, boolean hasSonar) {
        double noSonar = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, false);
        if (!hasSonar) {
            return noSonar;
        }
        double sonarRange = activeSpec().weapons().effectiveSonarRange(sightRange);
        return Math.min(sightRange, Math.max(noSonar, sonarRange));
    }

    // 当舰体已锁住远距目标但近身受到另一合法非深海实体主动攻击（如铁傀儡贴脸）时，优先切换反击。
    protected @Nullable LivingEntity findCloserRetaliationTarget(
            ServerLevel sl, @Nullable LivingEntity currentTarget, double sightRange,
            boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar) {
        LivingEntity attacker = getLastHurtByMob();
        if (attacker == null || attacker == currentTarget) return null;
        if (tickCount - getLastHurtByMobTimestamp() > 60) return null;
        if (!isValidCombatTarget(sl, attacker, sightRange, requireLos, requireClearBlockLine, customOrigin, requireWater, hasSonar)) {
            return null;
        }
        if (currentTarget == null || distanceToSqr(attacker) < distanceToSqr(currentTarget)) {
            return attacker;
        }
        return null;
    }

    protected boolean isValidCombatTarget(
            ServerLevel sl, @Nullable LivingEntity cand, double maxRange,
            boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar) {
        return isValidCombatTarget(sl, cand, maxRange, requireLos, requireClearBlockLine,
                customOrigin, requireWater, hasSonar, true);
    }

    protected boolean isValidCombatTarget(
            ServerLevel sl, @Nullable LivingEntity cand, double maxRange,
            boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar,
            boolean enforceStealthRange) {
        if (cand == null || !cand.isAlive() || cand.isSpectator() || cand == this) return false;
        if (cand.level().dimension() != sl.dimension()) return false;
        if (cand.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)) return false;
        if (cand instanceof NavalTargetDummyEntity || cand instanceof AerialTargetDummyEntity) return false;
        if (cand instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        double envMult = isCampaignEnemy() ? SeaEnvironmentModifier.abyssalSurfaceDetectionMultiplier(sl, activeSpec()) : 1.0;
        double effectiveRange = maxRange * envMult;
        double d2 = distanceToSqr(cand);
        if (d2 > effectiveRange * effectiveRange) return false;
        if (enforceStealthRange && cand instanceof ServerPlayer sp && RiggingTransformRules.isSubmarineStealthed(sp)) {
            double stealthMax = effectiveStealthDetectionRange(effectiveRange, hasSonar);
            if (d2 > stealthMax * stealthMax) return false;
        }
        if (requireWater) {
            boolean inOrOnWater = cand.isInWater()
                    || NavalCombatDamage.isWaterAt(sl, cand.position().add(0.0, -0.45, 0.0));
            if (!inOrOnWater) return false;
        }
        Vec3 origin = customOrigin != null ? customOrigin : getEyePosition();
        if (requireClearBlockLine) {
            return NavalCombatDamage.hasClearBlockLine(sl, this, origin, cand.getEyePosition());
        }
        if (requireLos) {
            return isLoadedSegment(origin, cand.getEyePosition()) && hasLineOfSight(cand);
        }
        return isLoadedSegment(origin, cand.getEyePosition());
    }

    // 统一走 ServerLevel.players() 进行 O(players) 索敌：先用距离平方与潜艇隐匿距短路，最后才测区块加载与视线。
    protected @Nullable Player findNearestPlayerTarget(
            ServerLevel sl, double sightRange, boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar) {
        double envMult = isCampaignEnemy() ? SeaEnvironmentModifier.abyssalSurfaceDetectionMultiplier(sl, activeSpec()) : 1.0;
        double effectiveSight = sightRange * envMult;
        double maxDistSqr = effectiveSight * effectiveSight;
        Player nearest = null;
        double bestWeightedDist = Double.MAX_VALUE;
        Vec3 origin = customOrigin != null ? customOrigin : getEyePosition();
        for (ServerPlayer cand : sl.players()) {
            if (!cand.isAlive() || cand.isCreative() || cand.isSpectator()) continue;
            double d2 = distanceToSqr(cand);
            if (d2 > maxDistSqr) continue;
            if (RiggingTransformRules.isSubmarineStealthed(cand)) {
                double stealthMax = effectiveStealthDetectionRange(effectiveSight, hasSonar);
                if (d2 > stealthMax * stealthMax) continue;
            }
            if (requireWater) {
                boolean inOrOnWater = cand.isInWater()
                        || NavalCombatDamage.isWaterAt(sl, cand.position().add(0.0, -0.45, 0.0));
                if (!inOrOnWater) continue;
            }
            if (requireClearBlockLine) {
                if (!NavalCombatDamage.hasClearBlockLine(sl, this, origin, cand.getEyePosition())) continue;
            } else if (requireLos) {
                if (!isLoadedSegment(origin, cand.getEyePosition()) || !hasLineOfSight(cand)) continue;
            } else if (requireWater) {
                if (!isLoadedSegment(origin, cand.getEyePosition())) continue;
            }
            double wDist = weightedTargetDistance(cand);
            if (wDist < bestWeightedDist) {
                bestWeightedDist = wDist;
                nearest = cand;
            }
        }
        return nearest;
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                  MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        pendingPatrol = (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION)
                && level instanceof ServerLevel && Config.STRUCTURE_RESPAWN_MODE.get() == Mode.LIMITED
                && AbyssalSpawnGuard.isInsideCombatStructure(level, blockPosition());
        syncAttributesFromSpec(true);
        return data;
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.getFluidState(blockPosition()).is(FluidTags.WATER)
                ? level.noCollision(this) && level.isUnobstructed(this) : super.checkSpawnObstruction(level);
    }

    @Override
    protected double draftDepth() {
        return 0.02;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        if (isFlagship()) {
            tag.putBoolean("Flagship", true);
        }
        if (runtimeFriendlyFireMode.isConcrete()) {
            tag.putString("FriendlyFireMode", runtimeFriendlyFireMode.name());
        }
        if (runtimeFriendlyFireMultiplier >= 0.0F) {
            tag.putFloat("FriendlyFireMult", runtimeFriendlyFireMultiplier);
        }
        if (squadId != null) {
            tag.putUUID("SquadId", squadId);
            tag.putString("FormationRole", formationRole.name());
            tag.putInt("FormationSlot", formationSlot);
            tag.putString("SquadFormation", squadFormation.name());
            if (squadAllowHandover) {
                tag.putBoolean("SquadAllowHandover", true);
            }
            if (squadFriendlyFireMode.isConcrete()) {
                tag.putString("SquadFriendlyFireMode", squadFriendlyFireMode.name());
            }
            if (squadFriendlyFireMultiplier >= 0.0F) {
                tag.putFloat("SquadFriendlyFireMult", squadFriendlyFireMultiplier);
            }
        }
        if (homeAnchor != null) {
            tag.putInt("HomeX", homeAnchor.getX());
            tag.putInt("HomeY", homeAnchor.getY());
            tag.putInt("HomeZ", homeAnchor.getZ());
            if (homeDimension != null) {
                tag.putString("HomeDim", homeDimension.location().toString());
            }
        }
        if (campaignBuoyPos != null && campaignRunId != null) {
            CompoundTag campaignTag = new CompoundTag();
            campaignTag.putInt("BuoyX", campaignBuoyPos.getX());
            campaignTag.putInt("BuoyY", campaignBuoyPos.getY());
            campaignTag.putInt("BuoyZ", campaignBuoyPos.getZ());
            campaignTag.putUUID("RunId", campaignRunId);
            if (campaignAffix != null) {
                campaignTag.putString("Affix", campaignAffix.name());
            }
            if (convoyTargetAo) {
                campaignTag.putBoolean("ConvoyAO", true);
            }
            if (campaignDisengageTicks > 0) {
                campaignTag.putInt("DisengageTicks", campaignDisengageTicks);
            }
            tag.put("PiranPortCampaignSite", campaignTag);
        }
        if (decisiveBeaconPos != null && decisiveRunId != null) {
            CompoundTag decTag = new CompoundTag();
            decTag.putInt("BeaconX", decisiveBeaconPos.getX());
            decTag.putInt("BeaconY", decisiveBeaconPos.getY());
            decTag.putInt("BeaconZ", decisiveBeaconPos.getZ());
            decTag.putUUID("RunId", decisiveRunId);
            tag.put("PiranPortDecisiveSite", decTag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ResourceLocation parsedSpec = defaultSpecId;
        if (tag.contains("SpecId")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("SpecId"));
            if (parsed != null) parsedSpec = parsed;
        }
        setFlagship(tag.getBoolean("Flagship"));
        if (tag.contains("FriendlyFireMode")) {
            AbyssalFriendlyFireMode parsedFf = AbyssalFriendlyFireMode.tryParse(tag.getString("FriendlyFireMode"));
            runtimeFriendlyFireMode = parsedFf != null ? parsedFf : AbyssalFriendlyFireMode.INHERIT;
        } else {
            runtimeFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
        }
        runtimeFriendlyFireMultiplier = tag.contains("FriendlyFireMult")
                ? Math.clamp(tag.getFloat("FriendlyFireMult"), 0.0F, 2.0F)
                : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        registeredSquad = null;
        if (tag.hasUUID("SquadId")) {
            squadId = tag.getUUID("SquadId");
            AbyssalFormationRole parsedRole = AbyssalFormationRole.tryParse(tag.getString("FormationRole"));
            formationRole = parsedRole != null ? parsedRole : AbyssalFormationRole.MAIN_LINE;
            formationSlot = Math.max(0, tag.getInt("FormationSlot"));
            AbyssalFormationType parsedForm = AbyssalFormationType.tryParse(tag.getString("SquadFormation"));
            squadFormation = parsedForm != null ? parsedForm : AbyssalFormationType.DOUBLE_LINE;
            squadAllowHandover = tag.getBoolean("SquadAllowHandover");
            AbyssalFriendlyFireMode parsedSff = AbyssalFriendlyFireMode.tryParse(tag.getString("SquadFriendlyFireMode"));
            squadFriendlyFireMode = parsedSff != null ? parsedSff : AbyssalFriendlyFireMode.INHERIT;
            squadFriendlyFireMultiplier = tag.contains("SquadFriendlyFireMult")
                    ? Math.clamp(tag.getFloat("SquadFriendlyFireMult"), 0.0F, 2.0F)
                    : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        } else {
            squadId = null;
            formationRole = AbyssalFormationRole.MAIN_LINE;
            formationSlot = 0;
            squadFormation = AbyssalFormationType.DOUBLE_LINE;
            squadAllowHandover = false;
            squadFriendlyFireMode = AbyssalFriendlyFireMode.INHERIT;
            squadFriendlyFireMultiplier = AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        }
        applySpec(parsedSpec, false);
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
            if (tag.contains("HomeDim")) {
                ResourceLocation dimId = ResourceLocation.tryParse(tag.getString("HomeDim"));
                homeDimension = dimId != null ? ResourceKey.create(Registries.DIMENSION, dimId) : null;
            } else {
                homeDimension = level().dimension();
            }
        } else {
            homeAnchor = null;
            homeDimension = null;
        }
        if (tag.contains("PiranPortCampaignSite", CompoundTag.TAG_COMPOUND)) {
            CompoundTag campaignTag = tag.getCompound("PiranPortCampaignSite");
            if (campaignTag.hasUUID("RunId")) {
                campaignBuoyPos = new BlockPos(
                        campaignTag.getInt("BuoyX"),
                        campaignTag.getInt("BuoyY"),
                        campaignTag.getInt("BuoyZ"));
                campaignRunId = campaignTag.getUUID("RunId");
                if (campaignTag.contains("Affix")) {
                    try {
                        campaignAffix = CampaignOminousAffix.parse(campaignTag.getString("Affix"));
                    } catch (IllegalArgumentException ignored) {
                        campaignAffix = null;
                    }
                } else {
                    campaignAffix = null;
                }
                convoyTargetAo = campaignTag.getBoolean("ConvoyAO");
                campaignDisengageTicks = Math.max(0, campaignTag.getInt("DisengageTicks"));
            } else {
                campaignBuoyPos = null;
                campaignRunId = null;
                campaignAffix = null;
                convoyTargetAo = false;
                campaignDisengageTicks = 0;
            }
        } else {
            campaignBuoyPos = null;
            campaignRunId = null;
            campaignAffix = null;
            convoyTargetAo = false;
            campaignDisengageTicks = 0;
        }
        if (tag.contains("PiranPortDecisiveSite", CompoundTag.TAG_COMPOUND)) {
            CompoundTag decTag = tag.getCompound("PiranPortDecisiveSite");
            if (decTag.hasUUID("RunId")) {
                decisiveBeaconPos = new BlockPos(
                        decTag.getInt("BeaconX"),
                        decTag.getInt("BeaconY"),
                        decTag.getInt("BeaconZ"));
                decisiveRunId = decTag.getUUID("RunId");
            } else {
                decisiveBeaconPos = null;
                decisiveRunId = null;
            }
        } else {
            decisiveBeaconPos = null;
            decisiveRunId = null;
        }
    }
}
