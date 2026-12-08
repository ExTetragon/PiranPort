package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.decisive.DecisiveBattleTracker;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.decisive.DecisiveBossPhase;
import com.lex0v0.piranport.domain.decisive.DecisiveSubNodeType;
import com.lex0v0.piranport.registry.ModSounds;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 首期深海决战区域 Boss「帕奇娜（Pachina）」：三阶段固定节奏状态机、共享舰载机联队宿主契约、零原版伤害源免疫、三副岛实时削弱。
public final class AbyssalDecisiveBossEntity extends AbstractAbyssalShipEntity implements AbyssalCarrierHost {
    private static final EntityDataAccessor<Byte> DATA_BOSS_PHASE =
            SynchedEntityData.defineId(AbyssalDecisiveBossEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_P3_PULSE_ACTIVE =
            SynchedEntityData.defineId(AbyssalDecisiveBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int SCAN_INTERVAL_TICKS = 15;
    private static final int ORBIT_STUCK_THRESHOLD_TICKS = 35;
    private static final int ORBIT_UNSTUCK_DURATION_TICKS = 25;
    private static final double ORBIT_STUCK_DISP_SQR = 0.0009;
    private static final float ORBIT_PROBE_ANGLE_RAD = (float) Math.toRadians(35.0);
    private static final DustParticleOptions P2_AURA_DUST = new DustParticleOptions(new Vector3f(0.68F, 0.42F, 0.92F), 1.15F);
    private static final DustParticleOptions P3_AURA_DUST = new DustParticleOptions(new Vector3f(0.84F, 0.12F, 0.20F), 1.30F);

    private final AbyssalWeaponRuntime weaponRuntime = new AbyssalWeaponRuntime(30, 70);
    private final AbyssalAirWingController airWingController = new AbyssalAirWingController(3);
    private DecisiveBossPhase currentPhase = DecisiveBossPhase.PHASE_1;
    private byte liveWeakenedMask;
    private boolean rematchFullPower;
    private int p3CycleTick;
    private @Nullable Vec3 p3LockedAimPoint;
    private int scanCooldownTicks;
    private @Nullable LivingEntity combatTarget;
    private boolean orbitClockwise = true;
    private int orbitFlipCooldown = 140;
    private double lastOrbitX;
    private double lastOrbitZ;
    private boolean hasLastOrbitPos;
    private int orbitStuckTicks;
    private int orbitUnstuckTicks;
    private @Nullable Vec3 orbitUnstuckDir;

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

    public boolean isOrbitClockwise() {
        return orbitClockwise;
    }

    public boolean isP3PulseActive() {
        return entityData.get(DATA_P3_PULSE_ACTIVE);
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
        if (amount <= 0.0F) {
            return super.hurt(source, amount);
        }
        // 零原版伤害源免疫：接受一切原版武器/TNT/红石/铁傀儡与舰装武器，仅按 Sub-C 意志护壁与 P3 脉冲窗缩放。
        float scaled = amount;
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            boolean subCWeakened = DecisiveSubNodeType.SUB_C_PORT.isWeakened(effectiveWeakenedMask());
            double factor = DecisiveBossPhase.willDamageScale(subCWeakened, isP3PulseActive());
            scaled = (float) Math.max(0.25, amount * factor);
        }
        return super.hurt(source, scaled);
    }

    @Override
    public void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause) {
        AbyssalShipSpec spec = activeSpec();
        var airWing = spec.weapons().airWing();
        int interval = airWing != null ? airWing.launchCooldownTicks() : 160;
        int maxWaves = airWing != null ? Math.clamp(airWing.maxConcurrentWaves(), 1, 3) : 2;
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
            if (isSurfaceFloating() && getDeltaMovement().horizontalDistanceSqr() > 0.002 && tickCount % 4 == 0) {
                level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.08, getZ(), 0.0, 0.06, 0.0);
            }
            DecisiveBossPhase syncedPhase = syncedBossPhase();
            if (syncedPhase == DecisiveBossPhase.PHASE_2 && tickCount % 5 == 0) {
                double a = random.nextDouble() * Math.PI * 2.0;
                double r = 0.9 + random.nextDouble() * 0.65;
                level().addParticle(P2_AURA_DUST,
                        getX() + Math.cos(a) * r, getY() + 0.9 + random.nextDouble() * 0.7, getZ() + Math.sin(a) * r,
                        0.0, 0.02, 0.0);
            } else if (syncedPhase == DecisiveBossPhase.PHASE_3 && tickCount % 3 == 0) {
                double a = random.nextDouble() * Math.PI * 2.0;
                double r = 1.0 + random.nextDouble() * 0.75;
                double py = getY() + 0.85 + random.nextDouble() * 0.9;
                level().addParticle(P3_AURA_DUST,
                        getX() + Math.cos(a) * r, py, getZ() + Math.sin(a) * r,
                        0.0, 0.03, 0.0);
                if (tickCount % 6 == 0) {
                    level().addParticle(ParticleTypes.SMOKE,
                            getX() - Math.cos(a) * (r * 0.8), py + 0.15, getZ() - Math.sin(a) * (r * 0.8),
                            0.0, 0.025, 0.0);
                }
            }
            if (isP3PulseActive() && tickCount % 2 == 0) {
                double angle = (tickCount * 0.45) % (Math.PI * 2.0);
                double r = 1.65;
                level().addParticle(ParticleTypes.WITCH,
                        getX() + Math.cos(angle) * r, getY() + 1.35, getZ() + Math.sin(angle) * r,
                        0.0, 0.04, 0.0);
            }
            return;
        }
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isAlive() || isNoAi() || sl.getDifficulty() == Difficulty.PEACEFUL) {
            combatTarget = null;
            setTarget(null);
            airWingController.clearAll(this);
            weaponRuntime.resetCombatCycles(this);
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            return;
        }

        syncSpecIfCatalogChanged();
        if (isDecisiveEnemy() && tickCount % 20 == 0) {
            Byte runMask = DecisiveBattleTracker.activeRunWeakenedMask(sl, decisiveBeaconPos(), decisiveRunId());
            if (runMask != null) {
                updateLiveWeakenedMask(runMask);
            }
        }
        AbyssalShipSpec spec = activeSpec();
        byte mask = effectiveWeakenedMask();
        boolean subAWeakened = DecisiveSubNodeType.SUB_A_AIRFIELD.isWeakened(mask);
        boolean subBWeakened = DecisiveSubNodeType.SUB_B_FORTRESS.isWeakened(mask);

        updatePhaseTransitions(sl);
        weaponRuntime.tickPassiveCooldowns(sl);

        AbyssalWeaponLoadout.AirWingSpec airWing = spec.weapons().airWing();
        int maxWaves = airWing != null ? Math.clamp(airWing.maxConcurrentWaves(), 1, 3) : 2;
        int airInterval = airWing != null ? airWing.launchCooldownTicks() : 160;
        double airCdMult = DecisiveBossPhase.airWingCooldownMultiplier(subAWeakened);
        airWingController.pruneEnded(sl, airInterval, maxWaves, airCdMult);

        // 全阶段常驻防空/反导自卫
        Vec3 aaOrigin = position().add(0.0, 2.0, 0.0);
        weaponRuntime.tickAntiAirMissile(sl, this, spec.weapons().missilePod(), aaOrigin);
        weaponRuntime.tickAntiAirSecondary(sl, this, spec.weapons().secondaryAa(), aaOrigin);

        validateOrRescanTarget(sl, spec);
        setTarget(combatTarget);
        if (combatTarget == null) {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
            resetOrbitStuckState();
            if (isSurfaceFloating() && !driveDecisiveReturnIfFar(spec)) {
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

        if (!isSurfaceFloating() || !driveDecisiveReturnIfFar(spec)) {
            steerBayOrbit(sl, spec, toTarget, horizDist);
        } else {
            resetOrbitStuckState();
        }

        // Phase 3 固定 14s 节奏（6s 脉冲含 3.5s 长前兆饱和毁灭齐射 + 8s 散热输出窗）
        boolean p3CoolingWindow = false;
        if (currentPhase == DecisiveBossPhase.PHASE_3) {
            int cyclePos = Math.floorMod(p3CycleTick, DecisiveBossPhase.P3_CYCLE_TICKS);
            boolean pulse = DecisiveBossPhase.isP3PulseActive(cyclePos);
            entityData.set(DATA_P3_PULSE_ACTIVE, pulse);
            if (pulse) {
                if (cyclePos == 0) {
                    p3LockedAimPoint = combatTarget.getBoundingBox().getCenter();
                    sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_CHARGE.get(), SoundSource.HOSTILE, 1.25F, 1.0F);
                }
                if (cyclePos < DecisiveBossPhase.P3_TELEGRAPH_TICKS) {
                    setChargingSalvo(true);
                    if (cyclePos % 5 == 0) {
                        sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 2.0, getZ(), 8, 0.7, 0.4, 0.7, 0.03);
                    }
                } else if (cyclePos == DecisiveBossPhase.P3_TELEGRAPH_TICKS) {
                    Vec3 aimPoint = p3LockedAimPoint != null ? p3LockedAimPoint : combatTarget.getBoundingBox().getCenter();
                    fireSaturatedAbyssalBarrage(sl, aimPoint, spec);
                    p3LockedAimPoint = null;
                    setChargingSalvo(weaponRuntime.isAnyTelegraphActive());
                }
            } else {
                p3LockedAimPoint = null;
                p3CoolingWindow = true;
            }
            p3CycleTick++;
        } else {
            entityData.set(DATA_P3_PULSE_ACTIVE, false);
        }

        // 主炮（散热窗期间放缓主炮节奏给玩家明确爆发窗；Sub-B 未削弱享 0.85× 装填加速）
        double weaponCdMult = DecisiveBossPhase.weaponCooldownMultiplier(subBWeakened);
        if (!p3CoolingWindow) {
            int prevMainCd = weaponRuntime.mainCooldownTicks();
            weaponRuntime.tickMainBattery(sl, this, combatTarget, Vec3.ZERO, spec,
                    right -> computeBatteryMuzzle(right), "boss_pachina_main");
            int nextMainCd = weaponRuntime.mainCooldownTicks();
            if (nextMainCd > prevMainCd && weaponCdMult < 0.99) {
                weaponRuntime.setMainCooldownTicks(Math.max(15, (int) Math.round(nextMainCd * weaponCdMult)));
            }
        }

        // 中距鱼雷扇面 + 近距自卫副炮
        weaponRuntime.tickTorpedoTube(sl, this, combatTarget, Vec3.ZERO, spec.weapons().torpedoTube(),
                false, position().add(0.0, 0.45, 0.0));
        var sec = spec.weapons().secondaryAa();
        if (sec != null && sec.hasSurfaceDefense() && horizDist <= sec.surfaceCloseRange()) {
            weaponRuntime.tickCloseDefenseSecondary(sl, this, combatTarget, sec, getEyePosition());
        }

        // Phase 2 & 3：解锁全航空联队（通过 AbyssalCarrierHost）+ 双发 SY-1 反舰导弹齐射
        if (currentPhase == DecisiveBossPhase.PHASE_2 || currentPhase == DecisiveBossPhase.PHASE_3) {
            if (airWing != null) {
                airWingController.tickLaunch(sl, this, combatTarget, airWing, maxWaves,
                        horizDist, spec.sightRange(), airCdMult);
            }
            int prevMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            weaponRuntime.tickAntiShipMissile(sl, this, combatTarget, spec.weapons().missilePod());
            int nextMisCd = weaponRuntime.antiShipMissileCooldownTicks();
            if (nextMisCd > prevMisCd && weaponCdMult < 0.99) {
                weaponRuntime.setAntiShipMissileCooldownTicks(Math.max(60, (int) Math.round(nextMisCd * weaponCdMult)));
            }
        }
    }

    private void updatePhaseTransitions(ServerLevel sl) {
        double ratio = getMaxHealth() > 0.0F ? (getHealth() / getMaxHealth()) : 0.0;
        DecisiveBossPhase desired = DecisiveBossPhase.fromHealthRatio(ratio);
        if (desired.ordinal() <= currentPhase.ordinal()) {
            return;
        }
        // 支持单次高伤直跨 P1 -> P3 时逐相补齐切相演出与增援
        while (currentPhase.ordinal() < desired.ordinal()) {
            currentPhase = DecisiveBossPhase.values()[currentPhase.ordinal() + 1];
            entityData.set(DATA_BOSS_PHASE, (byte) (currentPhase.ordinal() + 1));
            if (currentPhase == DecisiveBossPhase.PHASE_2) {
                setBossBarColor(BossEvent.BossBarColor.PURPLE);
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.5, getZ(), 1, 0.0, 0.0, 0.0, 0.0);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_ROAR.get(), SoundSource.HOSTILE, 1.35F, 1.0F);
            } else if (currentPhase == DecisiveBossPhase.PHASE_3) {
                p3CycleTick = 0;
                setBossBarColor(BossEvent.BossBarColor.PINK);
                sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 1.8, getZ(), 32, 1.4, 0.8, 1.4, 0.08);
                sl.playSound(null, getX(), getY(), getZ(), ModSounds.BOSS_ROAR.get(), SoundSource.HOSTILE, 1.45F, 0.88F);
            }
            DecisiveBattleTracker.onBossPhaseAdvanced(sl, this, currentPhase);
        }
    }

    // Phase 3 高辨识度宽扇区「深渊饱和毁灭齐射」：前兆开始锁存瞄点，复用低伸弹道解算，7 发间留 8° 规避空档，可被岛礁/掩体阻挡。
    private void fireSaturatedAbyssalBarrage(ServerLevel sl, Vec3 aimPoint, AbyssalShipSpec spec) {
        Vec3 origin = position().add(0.0, 2.2, 0.0);
        float shellSpeed = 1.85F;
        float shellGravity = 0.022F;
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
        for (int i = -3; i <= 3; i++) {
            float yawRad = (float) Math.toRadians(i * 8.0);
            Vec3 dir = baseDir.yRot(yawRad);
            NavalShellEntity shell = NavalShellEntity.createHostile(
                    sl, this, origin, dir, ShellType.AP,
                    shellSpeed, shellGravity, 26.0F, 2.8F, 0.35F, 0.5F, 1.55F,
                    spec.friendlyFire(), terrain);
            sl.addFreshEntity(shell);
        }
        sl.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 24, 0.8, 0.4, 0.8, 0.08);
        sl.playSound(null, origin.x, origin.y, origin.z, ModSounds.GUN_FIRE_HEAVY.get(), SoundSource.HOSTILE, 1.5F, 0.90F);
    }

    private Vec3 computeBatteryMuzzle(boolean rightSide) {
        float rad = (float) Math.toRadians(getYRot());
        double rx = -Math.cos(rad) * (rightSide ? 0.95 : -0.95);
        double rz = -Math.sin(rad) * (rightSide ? 0.95 : -0.95);
        return position().add(rx, 1.95, rz);
    }

    private void validateOrRescanTarget(ServerLevel sl, AbyssalShipSpec spec) {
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
    }

    private void resetOrbitStuckState() {
        hasLastOrbitPos = false;
        orbitStuckTicks = 0;
        orbitUnstuckTicks = 0;
        orbitUnstuckDir = null;
    }

    // 严守零区块强载：仅探测已加载区块的水体通航性与船体净空。
    public static boolean isWaterNavigable(ServerLevel sl, double x, double y, double z) {
        BlockPos body = BlockPos.containing(x, y, z);
        if (sl.getChunkSource().getChunkNow(body.getX() >> 4, body.getZ() >> 4) == null) {
            return false;
        }
        BlockPos below = body.below();
        boolean hasWater = sl.getFluidState(body).is(FluidTags.WATER) || sl.getFluidState(below).is(FluidTags.WATER);
        if (!hasWater) {
            return false;
        }
        return sl.getBlockState(body).getCollisionShape(sl, body).isEmpty()
                && sl.getBlockState(body.above()).getCollisionShape(sl, body.above()).isEmpty();
    }

    private static int probeWaterClearance(ServerLevel sl, Vec3 origin, Vec3 dir) {
        int score = 0;
        for (double dist : new double[]{1.5, 3.0, 4.8}) {
            if (!isWaterNavigable(sl, origin.x + dir.x * dist, origin.y, origin.z + dir.z * dist)) {
                break;
            }
            score++;
        }
        return score;
    }

    private static Vec3 findOpenWaterEscape(ServerLevel sl, Vec3 origin, Vec3 preferred) {
        Vec3 bestDir = preferred.lengthSqr() > 1.0E-4 ? preferred.normalize() : new Vec3(0.0, 0.0, 1.0);
        int bestScore = -1;
        for (int i = 0; i < 8; i++) {
            float angle = (float) (i * (Math.PI * 0.25));
            Vec3 cand = bestDir.yRot(angle);
            int score = probeWaterClearance(sl, origin, cand);
            if (score > bestScore) {
                bestScore = score;
                bestDir = cand;
            }
        }
        return bestDir;
    }

    private void steerBayOrbit(ServerLevel sl, AbyssalShipSpec spec, Vec3 toTarget, double horizDist) {
        if (!isSurfaceFloating() && !isInWater()) {
            resetOrbitStuckState();
            return;
        }
        if (hasLastOrbitPos) {
            double dx = getX() - lastOrbitX;
            double dz = getZ() - lastOrbitZ;
            if (dx * dx + dz * dz < ORBIT_STUCK_DISP_SQR) {
                orbitStuckTicks++;
            } else {
                orbitStuckTicks = Math.max(0, orbitStuckTicks - 2);
            }
        }
        lastOrbitX = getX();
        lastOrbitZ = getZ();
        hasLastOrbitPos = true;

        if (--orbitFlipCooldown <= 0) {
            orbitClockwise = !orbitClockwise;
            orbitFlipCooldown = 120 + random.nextInt(80);
        }
        Vec3 forward = horizDist > 1.0E-4
                ? new Vec3(toTarget.x / horizDist, 0.0, toTarget.z / horizDist)
                : new Vec3(0.0, 0.0, 1.0);
        Vec3 tangent = new Vec3(-forward.z, 0.0, forward.x).scale(orbitClockwise ? 0.75 : -0.75);
        Vec3 origin = position();

        if (orbitStuckTicks >= ORBIT_STUCK_THRESHOLD_TICKS) {
            orbitClockwise = !orbitClockwise;
            orbitFlipCooldown = 120 + random.nextInt(80);
            orbitStuckTicks = 0;
            Vec3 flippedTangent = new Vec3(-forward.z, 0.0, forward.x).scale(orbitClockwise ? 1.0 : -1.0);
            orbitUnstuckDir = findOpenWaterEscape(sl, origin, flippedTangent.add(forward.scale(-0.4)));
            orbitUnstuckTicks = ORBIT_UNSTUCK_DURATION_TICKS;
        }

        if (orbitUnstuckTicks > 0 && orbitUnstuckDir != null) {
            orbitUnstuckTicks--;
            if (probeWaterClearance(sl, origin, orbitUnstuckDir) == 0) {
                orbitUnstuckDir = findOpenWaterEscape(sl, origin, orbitUnstuckDir.scale(-1.0));
            }
            setSurfaceDrive(orbitUnstuckDir.x * spec.cruiseSpeed(), orbitUnstuckDir.z * spec.cruiseSpeed());
            return;
        }

        Vec3 desired;
        if (horizDist < spec.minEngageRange()) {
            desired = forward.scale(-0.55).add(tangent);
        } else if (horizDist > spec.maxEngageRange()) {
            desired = forward.scale(0.80).add(tangent.scale(0.45));
        } else {
            desired = tangent;
        }
        Vec3 norm = desired.lengthSqr() > 1.0E-4 ? desired.normalize() : Vec3.ZERO;
        if (norm.lengthSqr() > 1.0E-4) {
            int centerClear = probeWaterClearance(sl, origin, norm);
            if (centerClear < 2) {
                Vec3 left = norm.yRot(ORBIT_PROBE_ANGLE_RAD);
                Vec3 right = norm.yRot(-ORBIT_PROBE_ANGLE_RAD);
                int leftClear = probeWaterClearance(sl, origin, left);
                int rightClear = probeWaterClearance(sl, origin, right);
                if (leftClear > centerClear && leftClear >= rightClear) {
                    norm = left;
                } else if (rightClear > centerClear) {
                    norm = right;
                } else if (centerClear == 0) {
                    Vec3 escape = findOpenWaterEscape(sl, origin, norm.scale(-1.0));
                    if (escape.dot(tangent) < -0.25) {
                        orbitClockwise = !orbitClockwise;
                        orbitFlipCooldown = 120 + random.nextInt(80);
                    }
                    norm = escape;
                }
            }
        }
        setSurfaceDrive(norm.x * spec.cruiseSpeed(), norm.z * spec.cruiseSpeed());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BossPhase", currentPhase.name());
        tag.putByte("WeakenedMask", liveWeakenedMask);
        tag.putBoolean("RematchFullPower", rematchFullPower);
        tag.putInt("P3CycleTick", p3CycleTick);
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
        weaponRuntime.loadAdditional(tag);
        airWingController.loadAdditional(tag);
    }
}
