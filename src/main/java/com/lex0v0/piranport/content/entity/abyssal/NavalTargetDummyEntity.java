package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.domain.abyssal.TargetDummyPreset;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// 海上/水下演习标靶（非 Enemy）：和平模式保留、不进副炮自动近防池、零经验零掉落；由演习靶场信标托管时不落盘、零玩家绑定，支持发光轮廓开关。
public final class NavalTargetDummyEntity extends AbstractNavalSurfaceEntity {
    public static final int BURST_SILENCE_TICKS = TargetDummyDamageTracker.BURST_SILENCE_TICKS;
    public static final int ROLLING_WINDOW_TICKS = TargetDummyDamageTracker.ROLLING_WINDOW_TICKS;
    private static final double ORBIT_RADIUS = 12.0;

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
                               float missileDamage, float otherDamage) {
        public StatsSummary(int burstHits, float burstDamage, int windowHits, float windowDamage,
                            float windowDps, float heDamage, float apDamage, float torpedoDamage, float otherDamage) {
            this(burstHits, burstDamage, windowHits, windowDamage, windowDps, heDamage, apDamage, torpedoDamage, 0.0F, otherDamage);
        }

        public StatsSummary(int burstHits, float burstDamage, int windowHits, float windowDamage,
                            float windowDps, float heDamage, float apDamage, float otherDamage) {
            this(burstHits, burstDamage, windowHits, windowDamage, windowDps, heDamage, apDamage, 0.0F, 0.0F, otherDamage);
        }
    }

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

    @Override
    public boolean shouldBeSaved() {
        // 由演习靶场信标方块托管的靶体绝不落盘，区块重载时由信标自动重建；刷怪蛋直刷靶体正常保存。
        return beaconPos == null && super.shouldBeSaved();
    }

    @Override
    public boolean isCurrentlyGlowing() {
        if (level().isClientSide && TargetBeaconConfig.isClientTargetGlowingEnabled()) {
            return true;
        }
        return super.isCurrentlyGlowing();
    }

    public TargetDummyPreset preset() {
        return TargetDummyPreset.fromOrdinal(entityData.get(DATA_PRESET));
    }

    @Override
    protected boolean isSubmergedNavigation() {
        return preset().submerged();
    }

    @Override
    protected double submergedTargetDepth() {
        return preset().submergedDepth();
    }

    public void setPreset(TargetDummyPreset preset) {
        TargetDummyPreset next = preset == null ? TargetDummyPreset.STATIC_UNARMORED : preset;
        entityData.set(DATA_PRESET, (byte) next.ordinal());
        applyArmorAttributes(next.armor(), next.armorToughness());
        setSavedSubmergedTargetY(Double.NaN);
        tracker.clear();
        if (!hasAnchor) {
            setAnchor(getX(), getZ());
        }
    }

    // 由演习靶场信标方块下发配置：应用域别、机动与精准护甲档位，并标记托管来源。
    public void configureFromBeacon(BlockPos sourceBeacon, boolean submerged, boolean cruising, TargetBeaconConfig.ArmorTier tier) {
        this.beaconPos = sourceBeacon.immutable();
        TargetDummyPreset mapped = TargetBeaconConfig.toNavalPreset(
                submerged ? TargetBeaconConfig.Domain.SUBMERGED : TargetBeaconConfig.Domain.SURFACE,
                cruising, tier);
        entityData.set(DATA_PRESET, (byte) mapped.ordinal());
        applyArmorAttributes(tier.armor(), tier.toughness());
        setSavedSubmergedTargetY(Double.NaN);
        tracker.clear();
        if (!hasAnchor) {
            setAnchor(sourceBeacon.getX() + 0.5, sourceBeacon.getZ() + 0.5);
        }
    }

    public @Nullable BlockPos beaconPos() {
        return beaconPos;
    }

    public void clearStats() {
        tracker.clear();
    }

    public void setAnchor(double x, double z) {
        this.anchorX = x;
        this.anchorZ = z;
        this.hasAnchor = true;
    }

    private void applyArmorAttributes(double armorValue, double toughnessValue) {
        AttributeInstance armor = getAttribute(Attributes.ARMOR);
        if (armor != null) armor.setBaseValue(armorValue);
        AttributeInstance toughness = getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (toughness != null) toughness.setBaseValue(toughnessValue);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean isPersistenceRequired() {
        return beaconPos == null;
    }

    @Override
    protected int getBaseExperienceReward() {
        return 0;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public void tick() {
        if (!level().isClientSide && beaconPos != null && level() instanceof ServerLevel sl && tickCount % 20 == 0) {
            if (!sl.isLoaded(beaconPos)
                    || !(sl.getBlockEntity(beaconPos) instanceof TargetBeaconBlockEntity be)
                    || !be.isActive()
                    || !getUUID().equals(be.managedTargetUuid())) {
                discard();
                return;
            }
        }
        super.tick();
        if (level().isClientSide) return;
        if (!hasAnchor) {
            setAnchor(getX(), getZ());
        }

        TargetDummyPreset current = preset();
        if (current.cruising() && (isSurfaceFloating() || current.submerged())) {
            driveOrbitCruise(current.cruiseSpeed(), current.submerged());
        } else {
            clearSurfaceDrive();
        }
    }

    private boolean hasActiveManagedBeacon() {
        if (beaconPos == null || !(level() instanceof ServerLevel sl)) return false;
        return sl.isLoaded(beaconPos)
                && sl.getBlockEntity(beaconPos) instanceof TargetBeaconBlockEntity be
                && be.isActive()
                && getUUID().equals(be.managedTargetUuid());
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(DamageTypes.IN_WALL) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (isInvulnerableTo(source)) {
            return false;
        }
        // 检测不到对应有效信标的游离靶体，受击一次直接消失。
        if (!level().isClientSide && isAlive() && !hasActiveManagedBeacon()) {
            if (!Float.isNaN(amount) && amount > 0.0F) {
                discard();
                return true;
            }
            return false;
        }
        return super.hurt(source, amount);
    }

    private void driveOrbitCruise(double speed, boolean submerged) {
        if (turnCooldownTicks > 0) turnCooldownTicks--;
        double dx = getX() - anchorX;
        double dz = getZ() - anchorZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (horizontalCollision && dist > 0.5) {
            double toAnchorX = -dx / dist;
            double toAnchorZ = -dz / dist;
            boolean clearAnchor = submerged ? hasClearSubmergedAhead(toAnchorX, toAnchorZ, 1.8)
                    : hasClearSurfaceAhead(toAnchorX, toAnchorZ, 1.8);
            if (clearAnchor) {
                setSurfaceDrive(toAnchorX * speed * 0.85, toAnchorZ * speed * 0.85);
                turnCooldownTicks = 20;
                return;
            }
            if (turnCooldownTicks == 0) {
                orbitClockwise = !orbitClockwise;
                turnCooldownTicks = 20;
            }
            clearSurfaceDrive();
            return;
        }
        double dirX;
        double dirZ;
        if (dist < 1.0) {
            dirX = 1.0;
            dirZ = 0.0;
        } else {
            double rx = dx / dist;
            double rz = dz / dist;
            double tx = orbitClockwise ? -rz : rz;
            double tz = orbitClockwise ? rx : -rx;
            double radialError = Mth.clamp((ORBIT_RADIUS - dist) * 0.12, -0.45, 0.45);
            dirX = tx + rx * radialError;
            dirZ = tz + rz * radialError;
        }
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return;
        double nx = dirX / len;
        double nz = dirZ / len;
        boolean clearForward = submerged ? hasClearSubmergedAhead(nx, nz, 2.0) : hasClearSurfaceAhead(nx, nz, 2.0);
        if (!clearForward) {
            if (turnCooldownTicks == 0) {
                orbitClockwise = !orbitClockwise;
                turnCooldownTicks = 20;
            }
            double revX = -nx;
            double revZ = -nz;
            boolean clearRev = submerged ? hasClearSubmergedAhead(revX, revZ, 2.0) : hasClearSurfaceAhead(revX, revZ, 2.0);
            if (clearRev) {
                setSurfaceDrive(revX * speed, revZ * speed);
            } else if (dist > 1.0) {
                double toAnchorX = -dx / dist;
                double toAnchorZ = -dz / dist;
                boolean clearAnchor = submerged ? hasClearSubmergedAhead(toAnchorX, toAnchorZ, 1.8)
                        : hasClearSurfaceAhead(toAnchorX, toAnchorZ, 1.8);
                if (clearAnchor) {
                    setSurfaceDrive(toAnchorX * speed * 0.85, toAnchorZ * speed * 0.85);
                } else {
                    clearSurfaceDrive();
                }
            } else {
                clearSurfaceDrive();
            }
            return;
        }
        setSurfaceDrive(nx * speed, nz * speed);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float damageAmount) {
        float healthBefore = getHealth();
        super.actuallyHurt(source, damageAmount);
        float finalDmg = healthBefore - getHealth();
        if (finalDmg <= 0.0F) return;
        setHealth(getMaxHealth());

        long now = level().getGameTime();
        TargetDummyDamageTracker.Bucket bucket = classifyBucket(source);
        Entity attacker = source.getEntity();
        UUID shooterId = attacker != null ? attacker.getUUID() : new UUID(0L, 0L);
        TargetDummyDamageTracker.Snapshot snap = tracker.record(shooterId, now, finalDmg, bucket);

        if (attacker instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.target_dummy.hit",
                    snap.burstHits(),
                    format1(snap.burstDamage()),
                    format1(finalDmg)), true);
        }
    }

    public StatsSummary statsFor(UUID shooterUuid) {
        TargetDummyDamageTracker.Snapshot s = tracker.snapshotFor(shooterUuid, level().getGameTime());
        return new StatsSummary(s.burstHits(), s.burstDamage(), s.windowHits(), s.windowDamage(),
                s.windowDps(), s.heDamage(), s.apDamage(), s.torpedoDamage(), s.missileDamage(), s.otherDamage());
    }

    public int aggregateWindowHits() {
        return tracker.aggregateWindowHits(level().getGameTime());
    }

    public float aggregateWindowDamage() {
        return tracker.aggregateWindowDamage(level().getGameTime());
    }

    public float aggregateWindowDps() {
        return tracker.aggregateWindowDps(level().getGameTime());
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;

        StatsSummary summary = statsFor(sp.getUUID());
        sp.displayClientMessage(Component.translatable(
                "message.piranport.target_dummy.summary_total",
                format1(summary.windowDamage()), summary.windowHits(), format1(summary.windowDps())), false);
        sp.displayClientMessage(Component.translatable(
                "message.piranport.target_dummy.summary_breakdown_missile",
                format1(summary.heDamage()), format1(summary.apDamage()),
                format1(summary.torpedoDamage()), format1(summary.missileDamage()), format1(summary.otherDamage())), false);
        return InteractionResult.SUCCESS;
    }

    private static TargetDummyDamageTracker.Bucket classifyBucket(DamageSource source) {
        if (source.is(ModDamageTypes.NAVAL_EXPLOSION)) return TargetDummyDamageTracker.Bucket.HE_EXPLOSION;
        if (source.is(ModDamageTypes.NAVAL_SHELL)) return TargetDummyDamageTracker.Bucket.AP_SHELL;
        if (source.is(ModDamageTypes.NAVAL_TORPEDO)) return TargetDummyDamageTracker.Bucket.TORPEDO;
        if (source.is(ModDamageTypes.NAVAL_MISSILE)) return TargetDummyDamageTracker.Bucket.MISSILE;
        return TargetDummyDamageTracker.Bucket.OTHER;
    }

    private static String format1(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Preset", (byte) preset().ordinal());
        tag.putDouble("AnchorX", anchorX);
        tag.putDouble("AnchorZ", anchorZ);
        tag.putBoolean("HasAnchor", hasAnchor);
        tag.putBoolean("OrbitClockwise", orbitClockwise);
        if (Double.isFinite(savedSubmergedTargetY)) {
            tag.putDouble("SubmergedTargetY", savedSubmergedTargetY);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        TargetDummyPreset loaded = TargetDummyPreset.fromOrdinal(tag.getByte("Preset"));
        entityData.set(DATA_PRESET, (byte) loaded.ordinal());
        applyArmorAttributes(loaded.armor(), loaded.armorToughness());
        if (tag.getBoolean("HasAnchor")) {
            anchorX = tag.getDouble("AnchorX");
            anchorZ = tag.getDouble("AnchorZ");
            hasAnchor = true;
        }
        orbitClockwise = !tag.contains("OrbitClockwise") || tag.getBoolean("OrbitClockwise");
        savedSubmergedTargetY = tag.contains("SubmergedTargetY") ? tag.getDouble("SubmergedTargetY") : Double.NaN;
    }
}
