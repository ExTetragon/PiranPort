package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl.Slot;
import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.content.entity.combat.ApSalvo;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponAnchorKind;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.decisive.DecisiveBossPhase;
import com.lex0v0.piranport.domain.decisive.DecisiveBossVariant;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModSounds;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

// 深海决战三院长统一实体（帕奇娜 / 信浓 / 艾莉卡）：
// 同架构共享编队宿主、三向避障与零原版免疫，按 specId 分派各院长阶段特化与可打破窗口机制。
public final class AbyssalDecisiveBossEntity extends AbstractAbyssalShipEntity implements AbyssalCarrierHost {
    private static final EntityDataAccessor<Byte> DATA_BOSS_PHASE =
            SynchedEntityData.defineId(AbyssalDecisiveBossEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_P3_PULSE_ACTIVE =
            SynchedEntityData.defineId(AbyssalDecisiveBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ERIKA_SUBMERGED =
            SynchedEntityData.defineId(AbyssalDecisiveBossEntity.class, EntityDataSerializers.BOOLEAN);

    private static final int SCAN_INTERVAL_TICKS = 15;
    private static final double PACHINA_FRONT_COS_55 = Math.cos(Math.toRadians(55.0));
    private static final float PACHINA_P3_INTERRUPT_DAMAGE = 80.0F;
    private static final int SHINANO_P2_RAID_INTERVAL_TICKS = 400;
    private static final int SHINANO_P3_TELEGRAPH_START = 80;
    private static final int SHINANO_P3_CHARGE_TICKS = 140;
    private static final int SHINANO_P3_REARM_SAM_OFF_END = 260;
    private static final int SHINANO_P3_CYCLE_TICKS = 360;
    private static final float SHINANO_DECK_DETONATION_WEIGHTED_THRESHOLD = 55.0F;
    private static final float SHINANO_DECK_OTHER_SCALE = 55.0F / 90.0F;
    private static final float SHINANO_DECK_DETONATION_DAMAGE = 35.0F;
    private static final int ERIKA_SUBMERGED_WINDOW_TICKS = 320;
    private static final int ERIKA_SURFACE_WINDOW_TICKS = 100;
    private static final int ERIKA_EVADE_DEEP_TICKS = 110;
    private static final int ERIKA_FORCED_SURFACE_TICKS = 120;
    private static final float ERIKA_FORCED_SURFACE_THRESHOLD = 45.0F;
    private static final double ERIKA_TURRET_SONAR_SHARE_RADIUS = 48.0;

    private static final DustParticleOptions P2_AURA_DUST = new DustParticleOptions(new Vector3f(0.68F, 0.42F, 0.92F), 1.15F);
    private static final DustParticleOptions P3_AURA_DUST = new DustParticleOptions(new Vector3f(0.84F, 0.12F, 0.20F), 1.30F);
    private static final DustParticleOptions SHINANO_AURA_DUST = new DustParticleOptions(new Vector3f(0.18F, 0.77F, 0.71F), 1.20F);
    private static final DustParticleOptions ERIKA_AURA_DUST = new DustParticleOptions(new Vector3f(0.48F, 0.17F, 0.75F), 1.20F);

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(30, 70);
    private final AbyssalAirWingController airWingController = new AbyssalAirWingController(4);
    private DecisiveBossPhase currentPhase = DecisiveBossPhase.PHASE_1;
    private byte liveWeakenedMask;
    private boolean rematchFullPower;
    private int p3CycleTick;
    private float p3MechanicDamageAccum;
    private int shinanoRaidCooldownTicks = SHINANO_P2_RAID_INTERVAL_TICKS;
    private int shinanoDetonatedWavesCut;
    private boolean erikaSubmergedMode = true;
    private int erikaModeTimerTicks = ERIKA_SUBMERGED_WINDOW_TICKS;
    private int erikaEvadeDeepTicks;
    private int erikaForcedSurfaceTicks;
    private float erikaDiveDepthChargeAccum;
    private boolean erikaP3DiveAlertedThisWindow;
    private boolean processingBonusDetonation;
    private static final float BARRAGE_SPEED = 1.85F;
    private static final float BARRAGE_GRAVITY = 0.022F;
    private static final float BARRAGE_DAMAGE = 22.0F;
    private @Nullable Vec3 p3LockedAimPoint;
    private int scanCooldownTicks;
    private @Nullable LivingEntity combatTarget;
    private boolean orbitClockwise = true;
    private int orbitFlipCooldown = 140;

    public AbyssalDecisiveBossEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.BOSS_PACHINA_ID, AbyssalShipSpec.BOSS_PACHINA, 260);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createShipAttributes(AbyssalShipSpec.BOSS_PACHINA, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_BOSS_PHASE, (byte) 1);
        builder.define(DATA_P3_PULSE_ACTIVE, false);
        builder.define(DATA_ERIKA_SUBMERGED, false);
    }

    public static boolean isWaterNavigable(ServerLevel sl, double x, double y, double z) {
        return NavalWaterNavigationSupport.isWaterNavigable(sl, x, y, z);
    }

    public DecisiveBossVariant variant() {
        return DecisiveBossVariant.bySpecId(specId());
    }

    public DecisiveBossPhase currentPhase() {
        return currentPhase;
    }

    public DecisiveBossPhase syncedBossPhase() {
        int ord = Math.clamp(entityData.get(DATA_BOSS_PHASE) - 1, 0, DecisiveBossPhase.values().length - 1);
        return DecisiveBossPhase.values()[ord];
    }

    public byte syncedBossPhaseNumber() {
        return entityData.get(DATA_BOSS_PHASE);
    }

    public boolean isP3PulseActive() {
        return entityData.get(DATA_P3_PULSE_ACTIVE);
    }

    public boolean isErikaSubmergedMode() {
        return variant() == DecisiveBossVariant.ERIKA && entityData.get(DATA_ERIKA_SUBMERGED);
    }

    public boolean isErikaForcedSurfaced() {
        return variant() == DecisiveBossVariant.ERIKA && erikaForcedSurfaceTicks > 0;
    }

    @Override
    protected boolean isSubmergedNavigation() {
        return variant() == DecisiveBossVariant.ERIKA && entityData.get(DATA_ERIKA_SUBMERGED);
    }

    @Override
    protected double submergedTargetDepth() {
        return erikaEvadeDeepTicks > 0 ? 6.5 : 3.5;
    }

    public byte effectiveWeakenedMask() {
        return rematchFullPower ? (byte) 0 : liveWeakenedMask;
    }

    public void configureDecisiveState(byte weakenedMask, boolean rematchFullPower) {
        this.rematchFullPower = rematchFullPower;
        this.liveWeakenedMask = rematchFullPower ? (byte) 0 : (byte) (weakenedMask & DecisiveSubNodeType.ALL_WEAKENED_MASK);
    }

    public void updateLiveWeakenedMask(byte weakenedMask) {
        if (!rematchFullPower) {
            this.liveWeakenedMask = (byte) (weakenedMask & DecisiveSubNodeType.ALL_WEAKENED_MASK);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (amount <= 0.0F || processingBonusDetonation) {
            return super.hurt(source, amount);
        }
        // 零原版伤害源免疫：接受一切原版武器/TNT/红石/铁傀儡与舰装武器。
        DecisiveBossVariant var = variant();
        float scaled = amount;
        boolean bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        boolean subCWeakened = DecisiveSubNodeType.SUB_C_PORT.isWeakened(effectiveWeakenedMask());

        if (!bypass) {
            if (var == DecisiveBossVariant.PACHINA && currentPhase == DecisiveBossPhase.PHASE_3 && isP3PulseActive()) {
                double factor = computePachinaDirectionalScale(source, subCWeakened);
                scaled = (float) Math.max(0.25, amount * factor);
            } else if (var == DecisiveBossVariant.ERIKA) {
                double baseScale = DecisiveBossPhase.willDamageScale(subCWeakened, false);
                if (erikaForcedSurfaceTicks > 0) {
                    scaled = (float) Math.max(0.25, amount * baseScale * 1.15);
                } else if (isErikaSubmergedMode() && isDepthChargeOrAswDamage(source)) {
                    scaled = (float) Math.max(0.25, amount * baseScale * 1.50);
                } else {
                    scaled = (float) Math.max(0.25, amount * baseScale);
                }
            } else {
                double factor = DecisiveBossPhase.willDamageScale(subCWeakened, isP3PulseActive());
                scaled = (float) Math.max(0.25, amount * factor);
            }
        }

        boolean hurtApplied = super.hurt(source, scaled);
        if (hurtApplied && !level().isClientSide && level() instanceof ServerLevel sl && !bypass) {
            handleBossMechanicOnHurt(sl, var, source, scaled);
        }
        return hurtApplied;
    }

    private double computePachinaDirectionalScale(DamageSource source, boolean subCWeakened) {
        boolean aerialOrSubmerged = source.is(ModDamageTypes.NAVAL_AIRCRAFT)
                || source.is(ModDamageTypes.NAVAL_TORPEDO)
                || source.getDirectEntity() instanceof NavalAircraftEntity
                || source.getDirectEntity() instanceof NavalTorpedoEntity
                || (source.getEntity() != null && source.getEntity().isUnderWater());
        if (aerialOrSubmerged) {
            return 1.35;
        }
        Vec3 srcPos = source.getSourcePosition();
        if (srcPos == null && source.getDirectEntity() != null) {
            srcPos = source.getDirectEntity().position();
        } else if (srcPos == null && source.getEntity() != null) {
            srcPos = source.getEntity().position();
        }
        if (srcPos == null) {
            return subCWeakened ? 0.80 : 0.70;
        }
        double dx = srcPos.x - getX();
        double dz = srcPos.z - getZ();
        double len = Math.hypot(dx, dz);
        if (len <= 1.0E-4) {
            return subCWeakened ? 0.72 : 0.55;
        }
        float rad = (float) Math.toRadians(getYRot());
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double dot = fx * (dx / len) + fz * (dz / len);
        if (dot >= PACHINA_FRONT_COS_55) {
            return subCWeakened ? 0.72 : 0.55;
        }
        return 1.35;
    }

    private void handleBossMechanicOnHurt(ServerLevel sl, DecisiveBossVariant var, DamageSource source, float scaled) {
        if (var == DecisiveBossVariant.PACHINA && currentPhase == DecisiveBossPhase.PHASE_3 && isP3PulseActive()) {
            p3MechanicDamageAccum += scaled;
            if (p3MechanicDamageAccum >= PACHINA_P3_INTERRUPT_DAMAGE) {
                awardCounterBreak(source);
                p3MechanicDamageAccum = 0.0F;
                p3CycleTick = DecisiveBossPhase.P3_PULSE_TICKS;
                fireControl.cancel(Slot.BARRAGE);
                p3LockedAimPoint = null;
                entityData.set(DATA_P3_PULSE_ACTIVE, false);
                setChargingSalvo(false);
                sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 1.8, getZ(), 6, 0.8, 0.5, 0.8, 0.05);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.CAMPAIGN_ALERT.get(), SoundSource.HOSTILE, 1.25F, 1.05F);
            }
        } else if (var == DecisiveBossVariant.SHINANO && currentPhase == DecisiveBossPhase.PHASE_3 && isShinanoDeckTelegraph()) {
            boolean heOrAerial = source.is(ModDamageTypes.NAVAL_AIRCRAFT)
                    || source.getDirectEntity() instanceof NavalAircraftEntity
                    || (source.getDirectEntity() instanceof NavalShellEntity sh && sh.shellType() == ShellType.HE);
            p3MechanicDamageAccum += heOrAerial ? scaled : scaled * SHINANO_DECK_OTHER_SCALE;
            if (p3MechanicDamageAccum >= SHINANO_DECK_DETONATION_WEIGHTED_THRESHOLD) {
                p3MechanicDamageAccum = 0.0F;
                awardCounterBreak(source);
                shinanoDetonatedWavesCut = 2;
                p3CycleTick = SHINANO_P3_CHARGE_TICKS + 1;
                entityData.set(DATA_P3_PULSE_ACTIVE, false);
                setChargingSalvo(false);
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.8, getZ(), 1, 0.0, 0.0, 0.0, 0.0);
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.4F, 0.85F);
                processingBonusDetonation = true;
                int prevInvuln = this.invulnerableTime;
                try {
                    this.invulnerableTime = 0;
                    super.hurt(damageSources().sonicBoom(source.getEntity()), SHINANO_DECK_DETONATION_DAMAGE);
                } finally {
                    this.invulnerableTime = Math.max(prevInvuln, this.invulnerableTime);
                    processingBonusDetonation = false;
                }
            }
        } else if (var == DecisiveBossVariant.ERIKA && isErikaSubmergedMode() && erikaForcedSurfaceTicks <= 0
                && isDepthChargeOrAswDamage(source)) {
            erikaDiveDepthChargeAccum += scaled;
            if (erikaDiveDepthChargeAccum >= ERIKA_FORCED_SURFACE_THRESHOLD) {
                erikaDiveDepthChargeAccum = 0.0F;
                awardCounterBreak(source);
                erikaForcedSurfaceTicks = ERIKA_FORCED_SURFACE_TICKS;
                erikaEvadeDeepTicks = 0;
                erikaSubmergedMode = false;
                entityData.set(DATA_ERIKA_SUBMERGED, false);
                sl.sendParticles(ParticleTypes.BUBBLE_POP, getX(), getY() + 1.0, getZ(), 24, 0.9, 0.5, 0.9, 0.08);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.SUBMARINE_SURFACE.get(), SoundSource.HOSTILE, 1.25F, 1.05F);
            }
        }
    }

    private void awardCounterBreak(DamageSource source) {
        if (isDecisiveEnemy() && source.getEntity() instanceof ServerPlayer player) {
            ModAdvancements.grant(player, ModAdvancements.DECISIVE_COUNTER_BREAK);
        }
    }

    private static boolean isDepthChargeOrAswDamage(DamageSource source) {
        return source.is(ModDamageTypes.DEPTH_CHARGE)
                || source.getDirectEntity() instanceof DepthChargeEntity
                || (source.getDirectEntity() instanceof NavalTorpedoEntity torp && torp.isHostile() != true);
    }

    private boolean isShinanoDeckTelegraph() {
        int cyclePos = Math.floorMod(p3CycleTick, SHINANO_P3_CYCLE_TICKS);
        return cyclePos >= SHINANO_P3_TELEGRAPH_START && cyclePos < SHINANO_P3_CHARGE_TICKS;
    }

    @Override
    public void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause) {
        AbyssalShipSpec spec = activeSpec();
        var airWing = spec.weapons().airWing();
        int interval = airWing != null ? airWing.launchCooldownTicks() : 160;
        int maxWaves = airWing != null ? Math.clamp(airWing.maxConcurrentWaves(), 1, 4) : 2;
        boolean subAWeakened = DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(effectiveWeakenedMask());
        airWingController.onMissionAircraftEnded(aircraftUuid, interval, maxWaves,
                DecisiveBossPhase.airWingCooldownMultiplier(subAWeakened));
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (this.isDeadOrDying()) {
            airWingController.clearAll(this);
            weaponRuntime.resetCombatCycles(this);
            if (!level().isClientSide && level() instanceof ServerLevel sl && isDecisiveEnemy()) {
                DecisiveBattleTracker.onBossDied(sl, this, source);
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        airWingController.clearAll(this);
        super.remove(reason);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            emitClientVisualParticles();
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isAlive() || isNoAi() || sl.getDifficulty() == Difficulty.PEACEFUL) {
            combatTarget = null;
            setTarget(null);
            airWingController.clearAll(this);
            weaponRuntime.resetCombatCycles(this);
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            entityData.set(DATA_ERIKA_SUBMERGED, false);
            return;
        }

        syncSpecIfCatalogChanged();
        if (isDecisiveEnemy() && tickCount % 20 == 0) {
            Byte runMask = DecisiveBattleTracker.activeRunWeakenedMask(sl, decisiveBeaconPos(), decisiveRunId());
            if (runMask != null) {
                updateLiveWeakenedMask(runMask);
            }
        }

        DecisiveBossVariant var = variant();
        AbyssalShipSpec spec = activeSpec();
        byte mask = effectiveWeakenedMask();
        boolean subAWeakened = DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(mask);
        boolean subBWeakened = DecisiveSubNodeType.SUB_B_FORTRESS.isWeakened(mask);

        updatePhaseTransitions(sl);
        weaponRuntime.tickPassiveCooldowns(sl);

        if (var == DecisiveBossVariant.ERIKA) {
            tickErikaDiveState();
        } else {
            entityData.set(DATA_ERIKA_SUBMERGED, false);
        }

        AbyssalWeaponLoadout.AirWingSpec airWing = spec.weapons().airWing();
        int maxWaves = airWing != null ? Math.clamp(airWing.maxConcurrentWaves(), 1, 4) : 2;
        int airInterval = airWing != null ? airWing.launchCooldownTicks() : 160;
        double airCdMult = DecisiveBossPhase.airWingCooldownMultiplier(subAWeakened);
        airWingController.pruneEnded(sl, airInterval, maxWaves, airCdMult);

        // 阶段自卫与常驻防空/反导（信浓 P3 整备前 6s 关闭 SAM 并降速 AA）
        Vec3 aaOrigin = resolveMountPoint(AbyssalWeaponAnchorKind.SECONDARY_AA, 0);
        boolean shinanoRearmWeakened = false;
        boolean shinanoSamDisabled = false;
        if (var == DecisiveBossVariant.SHINANO && currentPhase == DecisiveBossPhase.PHASE_3) {
            int sc = Math.floorMod(p3CycleTick, SHINANO_P3_CYCLE_TICKS);
            shinanoSamDisabled = sc >= SHINANO_P3_CHARGE_TICKS && sc < SHINANO_P3_REARM_SAM_OFF_END;
            shinanoRearmWeakened = shinanoSamDisabled;
        }
        if (!shinanoSamDisabled) {
            weaponRuntime.tickAntiAirMissile(sl, this, spec.weapons().missilePod(), aaOrigin);
        }
        int prevAaCd = weaponRuntime.aaCooldownTicks();
        weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), aaOrigin);
        if (shinanoRearmWeakened && weaponRuntime.aaCooldownTicks() > prevAaCd) {
            weaponRuntime.setAaCooldownTicks(Math.round(weaponRuntime.aaCooldownTicks() / 0.60F));
        }

        validateOrRescanTarget(sl, spec, var);
        setTarget(combatTarget);
        if (combatTarget == null) {
            weaponRuntime.resetCombatCycles(this);
            airWingController.cancelTelegraph(this);
            fireControl.cancel(Slot.BARRAGE);
            p3LockedAimPoint = null;
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            navAvoidanceState().reset();
            if (!isSubmergedNavigation() && isSurfaceFloating() && !driveDecisiveReturnIfFar(spec)) {
                clearSurfaceDrive();
            }
            return;
        }

        Vec3 toTarget = combatTarget.position().subtract(position());
        double horizDist = Math.hypot(toTarget.x, toTarget.z);
        float desiredYaw = (float) (Mth.atan2(-toTarget.x, toTarget.z) * Mth.RAD_TO_DEG);
        setYRot(Mth.approachDegrees(getYRot(), desiredYaw, 10.0F));
        this.yBodyRot = getYRot();
        this.yHeadRot = getYRot();

        if (isSubmergedNavigation() || !isSurfaceFloating() || !driveDecisiveReturnIfFar(spec)) {
            steerBayOrbit(sl, spec, toTarget, horizDist);
        } else {
            navAvoidanceState().reset();
        }

        boolean p3CoolingWindow = false;
        if (var == DecisiveBossVariant.PACHINA) {
            p3CoolingWindow = tickPachinaPhase3Cycle(sl, spec);
        } else if (var == DecisiveBossVariant.SHINANO) {
            tickShinanoAirCycle(sl, airWing, subAWeakened, horizDist, spec.sightRange(), airCdMult);
        } else {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
        }

        // 主炮（帕奇娜散热窗减频、艾莉卡深潜中/被逼浮出主炮离线）
        double weaponCdMult = DecisiveBossPhase.weaponCooldownMultiplier(subBWeakened);
        boolean mainGunAllowed = !p3CoolingWindow
                && (var != DecisiveBossVariant.ERIKA || (!isErikaSubmergedMode() && erikaForcedSurfaceTicks <= 0));
        if (mainGunAllowed) {
            int prevMainCd = weaponRuntime.mainCooldownTicks();
            weaponRuntime.tickMainBattery(sl, this, combatTarget, Vec3.ZERO, spec,
                    right -> computeBatteryMuzzle(right), var == DecisiveBossVariant.PACHINA ? "boss_pachina_main" : "boss_main");
            int nextMainCd = weaponRuntime.mainCooldownTicks();
            if (nextMainCd > prevMainCd && weaponCdMult < 0.99) {
                weaponRuntime.setMainCooldownTicks(Math.max(15, (int) Math.round(nextMainCd * weaponCdMult)));
            }
        }

        // 鱼雷管（艾莉卡发射后触发深潜 6.5m 撤离躲深弹）
        boolean underwaterLaunch = var == DecisiveBossVariant.ERIKA && isErikaSubmergedMode() && isInWater();
        boolean firedTorp = weaponRuntime.tickTorpedoTube(sl, this, combatTarget, Vec3.ZERO,
                spec.weapons().torpedoTube(), underwaterLaunch,
                resolveMountPoint(AbyssalWeaponAnchorKind.TORPEDO, tickCount & 1));
        if (firedTorp && var == DecisiveBossVariant.ERIKA) {
            erikaEvadeDeepTicks = ERIKA_EVADE_DEEP_TICKS;
        }

        var sec = spec.weapons().secondaryAa();
        if (sec != null && sec.hasSurfaceDefense() && !isErikaSubmergedMode() && horizDist <= sec.surfaceCloseRange()) {
            weaponRuntime.tickCloseDefenseSecondary(sl, this, combatTarget, sec, getEyePosition());
        }

        // 航空与反舰导弹：帕奇娜 P2/P3 解锁；信浓全阶段按档位放飞；艾莉卡 Sub-A 削弱时少 1 发导弹。
        if (var != DecisiveBossVariant.SHINANO && (currentPhase == DecisiveBossPhase.PHASE_2 || currentPhase == DecisiveBossPhase.PHASE_3)) {
            if (airWing != null) {
                airWingController.tickLaunch(sl, this, combatTarget, airWing, maxWaves, horizDist, spec.sightRange(), airCdMult);
            }
            int salvoOverride = (var == DecisiveBossVariant.ERIKA && subAWeakened) ? 1 : -1;
            int prevMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            weaponRuntime.tickAntiShipMissile(sl, this, combatTarget, spec.weapons().missilePod(), salvoOverride);
            int nextMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            if (nextMisCd > prevMisCd && weaponCdMult < 0.99) {
                weaponRuntime.setAntiShipMissileCooldownTicks(Math.max(60, (int) Math.round(nextMisCd * weaponCdMult)));
            }
        } else if (var == DecisiveBossVariant.SHINANO && currentPhase != DecisiveBossPhase.PHASE_1) {
            int prevMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            weaponRuntime.tickAntiShipMissile(sl, this, combatTarget, spec.weapons().missilePod(), -1);
            int nextMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            if (nextMisCd > prevMisCd && weaponCdMult < 0.99) {
                weaponRuntime.setAntiShipMissileCooldownTicks(Math.max(60, (int) Math.round(nextMisCd * weaponCdMult)));
            }
        }
    }

    private void emitClientVisualParticles() {
        DecisiveBossVariant var = variant();
        if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
            level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.08, getZ(), 0.0, 0.06, 0.0);
        }
        if (var == DecisiveBossVariant.ERIKA && isErikaSubmergedMode() && tickCount % 4 == 0) {
            level().addParticle(ParticleTypes.BUBBLE, getX(), getY() + 0.9, getZ(), 0.0, 0.04, 0.0);
        }
        DecisiveBossPhase syncedPhase = syncedBossPhase();
        DustParticleOptions dust = switch (var) {
            case SHINANO -> SHINANO_AURA_DUST;
            case ERIKA -> ERIKA_AURA_DUST;
            case PACHINA -> syncedPhase == DecisiveBossPhase.PHASE_3 ? P3_AURA_DUST : P2_AURA_DUST;
        };
        if (syncedPhase != DecisiveBossPhase.PHASE_1 && tickCount % (syncedPhase == DecisiveBossPhase.PHASE_3 ? 3 : 5) == 0) {
            double a = random.nextDouble() * Math.PI * 2.0;
            double r = 0.95 + random.nextDouble() * 0.7;
            double py = getY() + 0.85 + random.nextDouble() * 0.8;
            level().addParticle(dust, getX() + Math.cos(a) * r, py, getZ() + Math.sin(a) * r, 0.0, 0.025, 0.0);
        }
        if (isP3PulseActive() && tickCount % 2 == 0) {
            double angle = (tickCount * 0.45) % (Math.PI * 2.0);
            double r = 1.65;
            level().addParticle(var == DecisiveBossVariant.SHINANO ? ParticleTypes.FLAME : ParticleTypes.WITCH,
                    getX() + Math.cos(angle) * r, getY() + 1.35, getZ() + Math.sin(angle) * r, 0.0, 0.04, 0.0);
        }
    }

    private void tickErikaDiveState() {
        if (erikaEvadeDeepTicks > 0) {
            erikaEvadeDeepTicks--;
        }
        if (erikaForcedSurfaceTicks > 0) {
            erikaForcedSurfaceTicks--;
            erikaSubmergedMode = false;
            entityData.set(DATA_ERIKA_SUBMERGED, false);
            if (tickCount % 6 == 0 && level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 1.2, getZ(), 2, 0.3, 0.2, 0.3, 0.02);
            }
            if (erikaForcedSurfaceTicks == 0) {
                erikaDiveDepthChargeAccum = 0.0F;
                erikaSubmergedMode = true;
                erikaModeTimerTicks = ERIKA_SUBMERGED_WINDOW_TICKS;
            }
            erikaP3DiveAlertedThisWindow = false;
            return;
        }
        if (--erikaModeTimerTicks <= 0) {
            erikaSubmergedMode = !erikaSubmergedMode;
            erikaDiveDepthChargeAccum = 0.0F;
            erikaModeTimerTicks = erikaSubmergedMode ? ERIKA_SUBMERGED_WINDOW_TICKS : ERIKA_SURFACE_WINDOW_TICKS;
        }
        boolean submergedNow = erikaSubmergedMode && isInWater();
        entityData.set(DATA_ERIKA_SUBMERGED, submergedNow);
        if (currentPhase == DecisiveBossPhase.PHASE_3 && submergedNow && erikaForcedSurfaceTicks <= 0) {
            if (!erikaP3DiveAlertedThisWindow && level() instanceof ServerLevel sl) {
                sendP3WindowActionBar(sl, "message.piranport.decisive.erika.p3_window");
                erikaP3DiveAlertedThisWindow = true;
            }
        } else if (!submergedNow) {
            erikaP3DiveAlertedThisWindow = false;
        }
    }

    private void sendP3WindowActionBar(ServerLevel sl, String msgKey) {
        double maxR2 = (double) DecisiveBossPhase.TERMINAL_JAM_RADIUS * DecisiveBossPhase.TERMINAL_JAM_RADIUS;
        net.minecraft.network.chat.Component msg = net.minecraft.network.chat.Component.translatable(msgKey)
                .withStyle(net.minecraft.ChatFormatting.GOLD);
        for (ServerPlayer sp : sl.players()) {
            if (sp.isAlive() && distanceToSqr(sp) <= maxR2) {
                sp.displayClientMessage(msg, true);
            }
        }
    }

    private boolean tickPachinaPhase3Cycle(ServerLevel sl, AbyssalShipSpec spec) {
        if (currentPhase != DecisiveBossPhase.PHASE_3) {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            p3MechanicDamageAccum = 0.0F;
            return false;
        }
        int cyclePos = Math.floorMod(p3CycleTick, DecisiveBossPhase.P3_CYCLE_TICKS);
        if (cyclePos == 0) {
            p3MechanicDamageAccum = 0.0F;
        }
        boolean pulse = DecisiveBossPhase.isP3PulseActive(cyclePos);
        entityData.set(DATA_P3_PULSE_ACTIVE, pulse);
        boolean coolingWindow = !pulse;
        if (pulse) {
            if (cyclePos == 0) {
                p3LockedAimPoint = combatTarget.getBoundingBox().getCenter();
                Vec3 muzzle = position().add(0.0, 2.2, 0.0);
                var arc = BallisticFcsSolver.solveLowArcStatic(muzzle, p3LockedAimPoint, BARRAGE_SPEED, BARRAGE_GRAVITY);
                int flight = AbyssalWeaponRuntime.ticks(arc.solvable() ? arc.flightTicks()
                        : muzzle.distanceTo(p3LockedAimPoint) / BARRAGE_SPEED);
                fireControl.ready(sl, Slot.BARRAGE, combatTarget, DecisiveBossPhase.P3_TELEGRAPH_TICKS + flight,
                        7, 0, BARRAGE_DAMAGE, 0);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_CHARGE.get(), SoundSource.HOSTILE, 1.25F, 1.0F);
                sendP3WindowActionBar(sl, "message.piranport.decisive.pachina.p3_window");
            }
            if (cyclePos <= DecisiveBossPhase.P3_TELEGRAPH_TICKS && !fireControl.keepLocked(sl, Slot.BARRAGE)) {
                p3LockedAimPoint = null;
                setChargingSalvo(false);
                p3CycleTick = DecisiveBossPhase.P3_PULSE_TICKS;
                entityData.set(DATA_P3_PULSE_ACTIVE, false);
                return true;
            }
            if (cyclePos < DecisiveBossPhase.P3_TELEGRAPH_TICKS) {
                setChargingSalvo(true);
                if (cyclePos % 5 == 0) {
                    sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 2.0, getZ(), 8, 0.7, 0.4, 0.7, 0.03);
                }
            } else if (cyclePos == DecisiveBossPhase.P3_TELEGRAPH_TICKS) {
                if (p3LockedAimPoint != null) fireSaturatedAbyssalBarrage(sl, p3LockedAimPoint, spec);
                p3LockedAimPoint = null;
                setChargingSalvo(weaponRuntime.isAnyTelegraphActive());
            }
        } else {
            p3LockedAimPoint = null;
        }
        p3CycleTick++;
        return coolingWindow;
    }

    private void tickShinanoAirCycle(ServerLevel sl, @Nullable AbyssalWeaponLoadout.AirWingSpec airWing,
                                     boolean subAWeakened, double horizDist, double sightRange, double airCdMult) {
        if (airWing == null) {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            return;
        }
        int cap = switch (currentPhase) {
            case PHASE_1 -> 2;
            case PHASE_2 -> 3;
            case PHASE_3 -> subAWeakened ? 3 : 4;
        };
        if (currentPhase != DecisiveBossPhase.PHASE_3) {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            p3MechanicDamageAccum = 0.0F;
            boolean raid = currentPhase == DecisiveBossPhase.PHASE_2 && --shinanoRaidCooldownTicks <= 0;
            if (raid) shinanoRaidCooldownTicks = SHINANO_P2_RAID_INTERVAL_TICKS;
            airWingController.tickLaunch(sl, this, combatTarget, airWing,
                    raid ? Math.min(4, cap + 1) : cap, horizDist, sightRange, raid ? 0.0 : airCdMult);
            return;
        }
        int sc = Math.floorMod(p3CycleTick, SHINANO_P3_CYCLE_TICKS);
        if (sc == 0) {
            p3MechanicDamageAccum = 0.0F;
            shinanoDetonatedWavesCut = 0;
        }
        boolean telegraph = sc >= SHINANO_P3_TELEGRAPH_START && sc < SHINANO_P3_CHARGE_TICKS;
        entityData.set(DATA_P3_PULSE_ACTIVE, telegraph);
        if (telegraph) {
            if (sc == SHINANO_P3_TELEGRAPH_START) {
                sendP3WindowActionBar(sl, "message.piranport.decisive.shinano.p3_window");
            }
            setChargingSalvo(true);
            if (sc % 4 == 0) {
                sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.9, getZ(), 8, 0.75, 0.35, 0.75, 0.03);
                sl.sendParticles(ParticleTypes.LAVA, getX(), getY() + 2.1, getZ(), 3, 0.55, 0.25, 0.55, 0.02);
            }
        } else if (sc == SHINANO_P3_CHARGE_TICKS) {
            int massCap = Math.max(1, cap - shinanoDetonatedWavesCut);
            setChargingSalvo(false);
            airWingController.tickLaunch(sl, this, combatTarget, airWing, massCap, horizDist, sightRange, 0.0);
        } else {
            int steadyCap = Math.max(1, cap - shinanoDetonatedWavesCut);
            airWingController.tickLaunch(sl, this, combatTarget, airWing, steadyCap, horizDist, sightRange, airCdMult);
        }
        p3CycleTick++;
    }

    private void updatePhaseTransitions(ServerLevel sl) {
        double ratio = getMaxHealth() > 0.0F ? (getHealth() / getMaxHealth()) : 0.0;
        DecisiveBossPhase desired = DecisiveBossPhase.fromHealthRatio(ratio);
        if (desired.ordinal() <= currentPhase.ordinal()) {
            return;
        }
        while (currentPhase.ordinal() < desired.ordinal()) {
            currentPhase = DecisiveBossPhase.values()[currentPhase.ordinal() + 1];
            entityData.set(DATA_BOSS_PHASE, (byte) (currentPhase.ordinal() + 1));
            if (currentPhase == DecisiveBossPhase.PHASE_2) {
                setBossBarColor(BossEvent.BossBarColor.PURPLE);
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.5, getZ(), 1, 0.0, 0.0, 0.0, 0.0);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_ROAR.get(), SoundSource.HOSTILE, 1.35F, 1.0F);
            } else if (currentPhase == DecisiveBossPhase.PHASE_3) {
                p3CycleTick = 0;
                p3MechanicDamageAccum = 0.0F;
                shinanoDetonatedWavesCut = 0;
                setBossBarColor(BossEvent.BossBarColor.PINK);
                sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 1.8, getZ(), 32, 1.4, 0.8, 1.4, 0.08);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_ROAR.get(), SoundSource.HOSTILE, 1.45F, 0.88F);
            }
            DecisiveBattleTracker.onBossPhaseAdvanced(sl, this, currentPhase);
        }
    }

    // 帕奇娜 Phase 3「深渊饱和毁灭齐射」：单发直击伤害 22.0F（0.5.5 平衡定稿），7 发留 8° 规避空档。
    private void fireSaturatedAbyssalBarrage(ServerLevel sl, Vec3 aimPoint, AbyssalShipSpec spec) {
        Vec3 origin = position().add(0.0, 2.2, 0.0);
        float shellSpeed = BARRAGE_SPEED;
        float shellGravity = BARRAGE_GRAVITY;
        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcStatic(origin, aimPoint, shellSpeed, shellGravity);
        Vec3 baseDir;
        if (solved.solvable()) {
            baseDir = solved.launchDirection();
        } else {
            Vec3 toTarget = aimPoint.subtract(origin);
            baseDir = toTarget.lengthSqr() > 1.0E-4 ? toTarget.normalize() : new Vec3(0.0, 0.05, 1.0).normalize();
        }
        boolean terrain = spec.weapons().mainBattery() != null
                && spec.weapons().mainBattery().terrainDestruction().allowsConfigTerrainDestruction();
        float volleyDamage = BARRAGE_DAMAGE;
        ApSalvo salvo = new ApSalvo(volleyDamage);
        for (int i = -3; i <= 3; i++) {
            float yawRad = (float) Math.toRadians(i * 8.0);
            Vec3 dir = baseDir.yRot(yawRad);
            NavalShellEntity shell = NavalShellEntity.createHostile(
                    sl, this, origin, dir, ShellType.AP,
                    shellSpeed, shellGravity, volleyDamage, 2.8F, 0.35F, 0.5F, 1.55F,
                    spec.friendlyFire(), terrain);
            shell.joinApSalvo(salvo);
            fireControl.resolve(Slot.BARRAGE, sl.addFreshEntity(shell));
        }
        sl.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 24, 0.8, 0.4, 0.8, 0.08);
        sl.playSound(null, origin.x, origin.y, origin.z, ModSounds.GUN_FIRE_HEAVY.get(), SoundSource.HOSTILE, 1.5F, 0.90F);
    }

    private Vec3 computeBatteryMuzzle(boolean rightSide) {
        return resolveGunMuzzlePoint(rightSide);
    }

    private void validateOrRescanTarget(ServerLevel sl, AbyssalShipSpec spec, DecisiveBossVariant var) {
        boolean hasSonar = canDetectSubmergedStealth();
        if (combatTarget != null
                && !isValidCombatTarget(sl, combatTarget, spec.sightRange() + 24.0, false, false, null, false, hasSonar, false)) {
            combatTarget = null;
        }
        if (scanCooldownTicks > 0) {
            scanCooldownTicks--;
            return;
        }
        scanCooldownTicks = SCAN_INTERVAL_TICKS;
        if (combatTarget == null) {
            combatTarget = findBestCombatTarget(sl, spec.sightRange(), false, false, null, false, hasSonar);
        }
        if (combatTarget == null && var == DecisiveBossVariant.ERIKA && decisiveRunId() != null) {
            combatTarget = findTurretSharedSonarTarget(sl, spec.sightRange() + 24.0);
        }
    }

    private @Nullable LivingEntity findTurretSharedSonarTarget(ServerLevel sl, double bossRange) {
        UUID runId = decisiveRunId();
        if (runId == null) return null;
        AABB search = AABB.ofSize(position(), 220.0, 64.0, 220.0);
        var turrets = sl.getEntitiesOfClass(AbyssalFortressTurretEntity.class, search,
                t -> t.isAlive() && !t.isOverloadedDisabled() && runId.equals(t.decisiveRunId()));
        if (turrets.isEmpty()) return null;
        double turretR2 = ERIKA_TURRET_SONAR_SHARE_RADIUS * ERIKA_TURRET_SONAR_SHARE_RADIUS;
        double bossR2 = bossRange * bossRange;
        LivingEntity best = null;
        double bestDist2 = Double.MAX_VALUE;
        for (ServerPlayer sp : sl.players()) {
            if (!isValidCombatTarget(sl, sp, bossRange, false, false, null, false, true, false)) {
                continue;
            }
            if (distanceToSqr(sp) > bossR2) continue;
            for (AbyssalFortressTurretEntity t : turrets) {
                if (t.distanceToSqr(sp) <= turretR2) {
                    double d2 = distanceToSqr(sp);
                    if (d2 < bestDist2) {
                        bestDist2 = d2;
                        best = sp;
                    }
                    break;
                }
            }
        }
        return best;
    }

    private void steerBayOrbit(ServerLevel sl, AbyssalShipSpec spec, Vec3 toTarget, double horizDist) {
        boolean submerged = isSubmergedNavigation();
        if (!submerged && !isSurfaceFloating() && !isInWater()) {
            navAvoidanceState().reset();
            return;
        }
        if (--orbitFlipCooldown <= 0) {
            orbitClockwise = !orbitClockwise;
            orbitFlipCooldown = 120 + random.nextInt(80);
        }
        Vec3 forward = horizDist > 1.0E-4
                ? new Vec3(toTarget.x / horizDist, 0.0, toTarget.z / horizDist)
                : new Vec3(0.0, 0.0, 1.0);
        Vec3 tangent = new Vec3(-forward.z, 0.0, forward.x).scale(orbitClockwise ? 0.75 : -0.75);

        Vec3 desired;
        if (horizDist < spec.minEngageRange()) {
            desired = forward.scale(-0.55).add(tangent);
        } else if (horizDist > spec.maxEngageRange()) {
            desired = forward.scale(0.80).add(tangent.scale(0.45));
        } else {
            desired = tangent;
        }
        NavalWaterNavigationSupport.ClearanceResult steered = NavalWaterNavigationSupport.steerWithThreeWayClearance(
                sl, position(), desired.x, desired.z, submerged, navAvoidanceState());
        if (steered.flipStrafe()) {
            orbitClockwise = !orbitClockwise;
            orbitFlipCooldown = 120 + random.nextInt(80);
        }
        setSurfaceDrive(steered.dirX() * spec.cruiseSpeed(), steered.dirZ() * spec.cruiseSpeed());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BossPhase", currentPhase.name());
        tag.putByte("WeakenedMask", liveWeakenedMask);
        tag.putBoolean("RematchFullPower", rematchFullPower);
        tag.putInt("P3CycleTick", p3CycleTick);
        tag.putFloat("P3MechanicAccum", p3MechanicDamageAccum);
        tag.putBoolean("ErikaSubmergedMode", erikaSubmergedMode);
        tag.putInt("ErikaModeTimer", erikaModeTimerTicks);
        tag.putInt("ErikaForcedSurfaceTicks", erikaForcedSurfaceTicks);
        tag.putFloat("ErikaDiveDcAccum", erikaDiveDepthChargeAccum);
        weaponRuntime.saveAdditional(tag);
        airWingController.saveAdditional(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        try {
            currentPhase = tag.contains("BossPhase")
                    ? DecisiveBossPhase.valueOf(tag.getString("BossPhase"))
                    : DecisiveBossPhase.PHASE_1;
        } catch (IllegalArgumentException ignored) {
            currentPhase = DecisiveBossPhase.PHASE_1;
        }
        entityData.set(DATA_BOSS_PHASE, (byte) (currentPhase.ordinal() + 1));
        liveWeakenedMask = (byte) (tag.getByte("WeakenedMask") & DecisiveSubNodeType.ALL_WEAKENED_MASK);
        rematchFullPower = tag.getBoolean("RematchFullPower");
        p3CycleTick = Math.max(0, tag.getInt("P3CycleTick"));
        p3MechanicDamageAccum = Math.max(0.0F, tag.getFloat("P3MechanicAccum"));
        if (tag.contains("ErikaSubmergedMode")) {
            erikaSubmergedMode = tag.getBoolean("ErikaSubmergedMode");
        }
        if (tag.contains("ErikaModeTimer")) {
            erikaModeTimerTicks = Math.max(0, tag.getInt("ErikaModeTimer"));
        }
        erikaForcedSurfaceTicks = Math.max(0, tag.getInt("ErikaForcedSurfaceTicks"));
        erikaDiveDepthChargeAccum = Math.max(0.0F, tag.getFloat("ErikaDiveDcAccum"));
        entityData.set(DATA_ERIKA_SUBMERGED, erikaSubmergedMode && variant() == DecisiveBossVariant.ERIKA && isInWater());
        weaponRuntime.loadAdditional(tag);
        airWingController.loadAdditional(tag);
    }
}
