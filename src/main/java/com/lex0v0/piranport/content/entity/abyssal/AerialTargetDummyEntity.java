package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.blockentity.TargetBeaconBlockEntity;
import com.lex0v0.piranport.domain.abyssal.TargetBeaconConfig;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 空中演习标靶（非 Enemy）：无自然刷怪/零经验零掉落；自动防空（副炮/CAP/MK-10 自动反导）仍严格忽略，玩家任意手动武器命中均正常计伤。
public final class AerialTargetDummyEntity extends PathfinderMob {
    public static final int BURST_SILENCE_TICKS = NavalTargetDummyEntity.BURST_SILENCE_TICKS;
    public static final int ROLLING_WINDOW_TICKS = NavalTargetDummyEntity.ROLLING_WINDOW_TICKS;
    private static final double ORBIT_RADIUS = 14.0;
    private static final double ORBIT_SPEED = 0.28;

    private static final EntityDataAccessor<Boolean> DATA_ORBITING =
            SynchedEntityData.defineId(AerialTargetDummyEntity.class, EntityDataSerializers.BOOLEAN);

    private @Nullable BlockPos beaconPos;
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private boolean hasAnchor;

    private final TargetDummyDamageTracker tracker = new TargetDummyDamageTracker(false);

    public record StatsSummary(int burstHits, float burstDamage, int windowHits, float windowDamage,
                               float windowDps, float missileDamage, float otherDamage, int interceptCount) {}

    public AerialTargetDummyEntity(EntityType<? extends AerialTargetDummyEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
        this.setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0)
                .add(Attributes.ARMOR, 0.0)
                .add(Attributes.ARMOR_TOUGHNESS, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.30);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ORBITING, false);
    }

    @Override
    public boolean shouldBeSaved() {
        return beaconPos == null && super.shouldBeSaved();
    }

    @Override
    public boolean isCurrentlyGlowing() {
        if (level().isClientSide && TargetBeaconConfig.isClientTargetGlowingEnabled()) {
            return true;
        }
        return super.isCurrentlyGlowing();
    }

    public boolean isOrbiting() { return entityData.get(DATA_ORBITING); }

    public void setOrbiting(boolean orbiting) {
        entityData.set(DATA_ORBITING, orbiting);
        tracker.clear();
    }

    public void configureFromBeacon(BlockPos sourceBeacon, boolean orbiting, TargetBeaconConfig.ArmorTier tier) {
        this.beaconPos = sourceBeacon.immutable();
        entityData.set(DATA_ORBITING, orbiting);
        applyArmorAttributes(tier.armor(), tier.toughness());
        tracker.clear();
    }

    public @Nullable BlockPos beaconPos() {
        return beaconPos;
    }

    public void clearStats() {
        tracker.clear();
    }

    public void applyArmorAttributes(double armorValue, double toughnessValue) {
        AttributeInstance armor = getAttribute(Attributes.ARMOR);
        if (armor != null) armor.setBaseValue(armorValue);
        AttributeInstance toughness = getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (toughness != null) toughness.setBaseValue(toughnessValue);
    }

    public void setAnchor(double x, double y, double z) {
        this.anchorX = x;
        this.anchorY = y;
        this.anchorZ = z;
        this.hasAnchor = true;
    }

    public StatsSummary statsFor(UUID shooterUuid) {
        TargetDummyDamageTracker.Snapshot s = tracker.snapshotFor(shooterUuid, level().getGameTime());
        return new StatsSummary(s.burstHits(), s.burstDamage(), s.windowHits(), s.windowDamage(),
                s.windowDps(), s.missileDamage(), s.otherDamage(), s.interceptCount());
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

    public void recordInterceptEvent(@Nullable Entity shooter) {
        if (shooter != null) {
            tracker.recordIntercept(shooter.getUUID());
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean isPersistenceRequired() { return beaconPos == null; }

    @Override
    protected int getBaseExperienceReward() { return 0; }

    @Override
    protected boolean shouldDropLoot() { return false; }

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
        this.fallDistance = 0.0F;
        if (!hasAnchor) {
            setAnchor(getX(), getY(), getZ());
        }
        if (isOrbiting()) {
            driveAirOrbit();
        } else {
            Vec3 hold = new Vec3(anchorX, anchorY, anchorZ).subtract(position());
            Vec3 nextVel = hold.lengthSqr() > 0.01 ? hold.scale(0.15) : Vec3.ZERO;
            setDeltaMovement(nextVel);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        }
    }

    private void driveAirOrbit() {
        if (!(level() instanceof ServerLevel sl)) return;
        double dx = getX() - anchorX;
        double dz = getZ() - anchorZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double vx;
        double vz;
        if (dist < 1.0) {
            vx = ORBIT_SPEED;
            vz = 0.0;
        } else {
            double rx = dx / dist;
            double rz = dz / dist;
            double radialCorr = Mth.clamp((ORBIT_RADIUS - dist) * 0.12, -0.35, 0.35);
            vx = (-rz + rx * radialCorr) * ORBIT_SPEED;
            vz = (rx + rz * radialCorr) * ORBIT_SPEED;
        }
        double vy = (anchorY - getY()) * 0.15;
        Vec3 step = new Vec3(vx, vy, vz);
        if (!NavalCombatDamage.isChunkLoaded(sl, getX() + vx, getZ() + vz)) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        setDeltaMovement(step);
        move(net.minecraft.world.entity.MoverType.SELF, step);
        float targetYaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
        setYRot(targetYaw);
        yBodyRot = targetYaw;
        yHeadRot = targetYaw;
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
        return source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (level().isClientSide || !isAlive() || isInvulnerableTo(source)) return false;
        // 检测不到对应有效信标的游离靶机，受击一次直接消失。
        if (!hasActiveManagedBeacon()) {
            if (!Float.isNaN(amount) && amount > 0.0F) {
                discard();
                return true;
            }
            return false;
        }
        Entity attacker = source.getEntity();
        if (attacker == null || Float.isNaN(amount) || amount <= 0.0F) return false;
        // 开放任意手动发射武器与玩家直接命中计伤；副炮哨戒、CAP 巡逻与 MK-10 自动反导已在选敌阶段严格排除演习标靶。

        float hpBefore = getHealth();
        boolean applied = super.hurt(source, amount);
        if (!applied) return false;

        float actual = Math.max(0.0F, hpBefore - getHealth());
        setHealth(getMaxHealth());
        if (actual <= 0.0F) return true;

        TargetDummyDamageTracker.Bucket bucket = source.is(ModDamageTypes.NAVAL_MISSILE)
                ? TargetDummyDamageTracker.Bucket.MISSILE
                : TargetDummyDamageTracker.Bucket.OTHER;
        TargetDummyDamageTracker.Snapshot summary = tracker.record(attacker.getUUID(), level().getGameTime(), actual, bucket);

        if (attacker instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable(
                    "message.piranport.aerial_dummy.stats",
                    format1(actual),
                    summary.burstHits(),
                    format1(summary.burstDamage()),
                    format1(summary.windowDps()),
                    summary.interceptCount()), true);
        }
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        StatsSummary summary = statsFor(sp.getUUID());
        sp.displayClientMessage(Component.translatable(
                "message.piranport.aerial_dummy.stats",
                "0.0", summary.burstHits(), format1(summary.burstDamage()),
                format1(summary.windowDps()), summary.interceptCount()), true);
        return InteractionResult.SUCCESS;
    }

    private static String format1(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Orbiting", isOrbiting());
        tag.putDouble("AnchorX", anchorX);
        tag.putDouble("AnchorY", anchorY);
        tag.putDouble("AnchorZ", anchorZ);
        tag.putBoolean("HasAnchor", hasAnchor);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_ORBITING, tag.getBoolean("Orbiting"));
        if (tag.getBoolean("HasAnchor")) {
            anchorX = tag.getDouble("AnchorX");
            anchorY = tag.getDouble("AnchorY");
            anchorZ = tag.getDouble("AnchorZ");
            hasAnchor = true;
        }
    }
}
