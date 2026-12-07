package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.domain.abyssal.TargetDummyPreset;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 海上/水下演习标靶（非 Enemy）：和平模式保留、不进副炮自动近防池、零经验零掉落；由演习靶场信标托管时不落盘、零玩家绑定，支持发光轮廓开关。
public final class NavalTargetDummyEntity extends AbstractNavalSurfaceEntity implements TargetDummy {
    public static final int BURST_SILENCE_TICKS = TargetDummyDamageTracker.BURST_SILENCE_TICKS;
    public static final int ROLLING_WINDOW_TICKS = TargetDummyDamageTracker.ROLLING_WINDOW_TICKS;
    private static final double ORBIT_RADIUS = 12.0;
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private static final EntityDataAccessor<Byte> DATA_PRESET =
            SynchedEntityData.defineId(NavalTargetDummyEntity.class, EntityDataSerializers.BYTE);

    private @Nullable BlockPos beaconPos;
    private double anchorX;
    private double anchorZ;
    private boolean hasAnchor;
    private boolean orbitClockwise = true;
    private int turnCooldownTicks;

    private final TargetDummyDamageTracker tracker = new TargetDummyDamageTracker(true);

    public record StatsSummary(int burstHits, float burstDamage, int windowHits, float windowDamage,
                               float windowDps, float heDamage, float apDamage, float torpedoDamage,
                               float missileDamage, float otherDamage) {}

    public NavalTargetDummyEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, AbyssalShipSpec.TARGET_DUMMY.maxHealth())
                .add(Attributes.ARMOR, 0.0)
                .add(Attributes.ARMOR_TOUGHNESS, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PRESET, (byte) 0);
    }

    @Override public boolean shouldBeSaved() { return beaconPos == null && super.shouldBeSaved(); }
    @Override public boolean isCurrentlyGlowing() { return TargetDummy.isClientGlowing(this) || super.isCurrentlyGlowing(); }
    public TargetDummyPreset preset() { return TargetDummyPreset.fromOrdinal(entityData.get(DATA_PRESET)); }
    @Override protected boolean isSubmergedNavigation() { return preset().submerged(); }
    @Override protected double submergedTargetDepth() { return preset().submergedDepth(); }
    public @Nullable BlockPos beaconPos() { return beaconPos; }
    public void clearStats() { tracker.clear(); }
    @Override public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }
    @Override public boolean isPersistenceRequired() { return beaconPos == null; }
    @Override protected int getBaseExperienceReward() { return 0; }
    @Override protected boolean shouldDropLoot() { return false; }

    public void setPreset(TargetDummyPreset preset) {
        TargetDummyPreset next = preset == null ? TargetDummyPreset.STATIC_UNARMORED : preset;
        applyPresetState(next, next.armor(), next.armorToughness(), getX(), getZ());
    }

    public void configureFromBeacon(BlockPos sourceBeacon, boolean submerged, boolean cruising, TargetBeaconConfig.ArmorTier tier) {
        this.beaconPos = sourceBeacon.immutable();
        TargetDummyPreset mapped = TargetBeaconConfig.toNavalPreset(
                submerged ? TargetBeaconConfig.Domain.SUBMERGED : TargetBeaconConfig.Domain.SURFACE, cruising, tier);
        applyPresetState(mapped, tier.armor(), tier.toughness(), sourceBeacon.getX() + 0.5, sourceBeacon.getZ() + 0.5);
    }

    private void applyPresetState(TargetDummyPreset next, double armor, double toughness, double defaultAx, double defaultAz) {
        entityData.set(DATA_PRESET, (byte) next.ordinal());
        TargetDummy.applyArmorAttributes(this, armor, toughness);
        setSavedSubmergedTargetY(Double.NaN);
        tracker.clear();
        if (!hasAnchor) setAnchor(defaultAx, defaultAz);
    }

    public void setAnchor(double x, double z) {
        this.anchorX = x;
        this.anchorZ = z;
        this.hasAnchor = true;
    }

    @Override
    public void tick() {
        if (TargetDummy.tickOrphanWatchdog(this, beaconPos)) return;
        super.tick();
        if (level().isClientSide) return;
        if (!hasAnchor) setAnchor(getX(), getZ());
        TargetDummyPreset current = preset();
        if (current.cruising() && (isSurfaceFloating() || current.submerged())) {
            driveOrbitCruise(current.cruiseSpeed(), current.submerged());
        } else {
            clearSurfaceDrive();
        }
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(DamageTypes.IN_WALL) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (isInvulnerableTo(source)) return false;
        if (!level().isClientSide && isAlive() && !TargetDummy.hasActiveManagedBeacon(this, beaconPos)) {
            return TargetDummy.discardOnPositiveHit(this, amount);
        }
        return super.hurt(source, amount);
    }

    private boolean isPathClear(boolean submerged, double dx, double dz, double dist) {
        return submerged ? hasClearSubmergedAhead(dx, dz, dist) : hasClearSurfaceAhead(dx, dz, dist);
    }

    private boolean tryReturnToAnchor(double dx, double dz, double dist, double speed, boolean submerged) {
        double ax = -dx / dist, az = -dz / dist;
        if (!isPathClear(submerged, ax, az, 1.8)) return false;
        setSurfaceDrive(ax * speed * 0.85, az * speed * 0.85);
        return true;
    }

    private void flipOrbitIfReady() {
        if (turnCooldownTicks == 0) {
            orbitClockwise = !orbitClockwise;
            turnCooldownTicks = 20;
        }
    }

    private void driveOrbitCruise(double speed, boolean submerged) {
        if (turnCooldownTicks > 0) turnCooldownTicks--;
        double dx = getX() - anchorX, dz = getZ() - anchorZ;
        double dist = Math.hypot(dx, dz);
        if (horizontalCollision && dist > 0.5) {
            if (tryReturnToAnchor(dx, dz, dist, speed, submerged)) {
                turnCooldownTicks = 20;
                return;
            }
            flipOrbitIfReady();
            clearSurfaceDrive();
            return;
        }
        double dirX = 1.0, dirZ = 0.0;
        if (dist >= 1.0) {
            double rx = dx / dist, rz = dz / dist;
            double radialError = Mth.clamp((ORBIT_RADIUS - dist) * 0.12, -0.45, 0.45);
            dirX = (orbitClockwise ? -rz : rz) + rx * radialError;
            dirZ = (orbitClockwise ? rx : -rx) + rz * radialError;
        }
        double len = Math.hypot(dirX, dirZ);
        if (len < 1.0E-4) return;
        double nx = dirX / len, nz = dirZ / len;
        if (isPathClear(submerged, nx, nz, 2.0)) {
            setSurfaceDrive(nx * speed, nz * speed);
            return;
        }
        flipOrbitIfReady();
        if (isPathClear(submerged, -nx, -nz, 2.0)) {
            setSurfaceDrive(-nx * speed, -nz * speed);
        } else if (dist <= 1.0 || !tryReturnToAnchor(dx, dz, dist, speed, submerged)) {
            clearSurfaceDrive();
        }
    }

    @Override
    protected void actuallyHurt(DamageSource source, float damageAmount) {
        float healthBefore = getHealth();
        super.actuallyHurt(source, damageAmount);
        float finalDmg = healthBefore - getHealth();
        if (finalDmg <= 0.0F) return;
        setHealth(getMaxHealth());

        Entity attacker = source.getEntity();
        UUID shooterId = attacker != null ? attacker.getUUID() : ZERO_UUID;
        TargetDummyDamageTracker.Snapshot snap = tracker.record(shooterId, level().getGameTime(), finalDmg, classifyBucket(source));
        if (attacker instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable("message.piranport.target_dummy.hit",
                    snap.burstHits(), TargetDummy.format1(snap.burstDamage()), TargetDummy.format1(finalDmg)), true);
        }
    }

    public StatsSummary statsFor(UUID shooterUuid) {
        TargetDummyDamageTracker.Snapshot s = tracker.snapshotFor(shooterUuid, level().getGameTime());
        return new StatsSummary(s.burstHits(), s.burstDamage(), s.windowHits(), s.windowDamage(),
                s.windowDps(), s.heDamage(), s.apDamage(), s.torpedoDamage(), s.missileDamage(), s.otherDamage());
    }

    public int aggregateWindowHits() { return tracker.aggregateWindowHits(level().getGameTime()); }
    public float aggregateWindowDamage() { return tracker.aggregateWindowDamage(level().getGameTime()); }
    public float aggregateWindowDps() { return tracker.aggregateWindowDps(level().getGameTime()); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        StatsSummary s = statsFor(sp.getUUID());
        sp.displayClientMessage(Component.translatable("message.piranport.target_dummy.summary_total",
                TargetDummy.format1(s.windowDamage()), s.windowHits(), TargetDummy.format1(s.windowDps())), false);
        sp.displayClientMessage(Component.translatable("message.piranport.target_dummy.summary_breakdown_missile",
                TargetDummy.format1(s.heDamage()), TargetDummy.format1(s.apDamage()),
                TargetDummy.format1(s.torpedoDamage()), TargetDummy.format1(s.missileDamage()),
                TargetDummy.format1(s.otherDamage())), false);
        return InteractionResult.SUCCESS;
    }

    private static TargetDummyDamageTracker.Bucket classifyBucket(DamageSource source) {
        if (source.is(ModDamageTypes.NAVAL_EXPLOSION)) return TargetDummyDamageTracker.Bucket.HE_EXPLOSION;
        if (source.is(ModDamageTypes.NAVAL_SHELL)) return TargetDummyDamageTracker.Bucket.AP_SHELL;
        if (source.is(ModDamageTypes.NAVAL_TORPEDO)) return TargetDummyDamageTracker.Bucket.TORPEDO;
        if (source.is(ModDamageTypes.NAVAL_MISSILE)) return TargetDummyDamageTracker.Bucket.MISSILE;
        return TargetDummyDamageTracker.Bucket.OTHER;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Preset", (byte) preset().ordinal());
        tag.putDouble("AnchorX", anchorX);
        tag.putDouble("AnchorZ", anchorZ);
        tag.putBoolean("HasAnchor", hasAnchor);
        tag.putBoolean("OrbitClockwise", orbitClockwise);
        if (Double.isFinite(savedSubmergedTargetY)) tag.putDouble("SubmergedTargetY", savedSubmergedTargetY);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        TargetDummyPreset loaded = TargetDummyPreset.fromOrdinal(tag.getByte("Preset"));
        entityData.set(DATA_PRESET, (byte) loaded.ordinal());
        TargetDummy.applyArmorAttributes(this, loaded.armor(), loaded.armorToughness());
        if (tag.getBoolean("HasAnchor")) setAnchor(tag.getDouble("AnchorX"), tag.getDouble("AnchorZ"));
        orbitClockwise = !tag.contains("OrbitClockwise") || tag.getBoolean("OrbitClockwise");
        savedSubmergedTargetY = tag.contains("SubmergedTargetY") ? tag.getDouble("SubmergedTargetY") : Double.NaN;
    }
}
