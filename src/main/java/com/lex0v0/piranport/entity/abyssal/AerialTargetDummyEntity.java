package com.lex0v0.piranport.entity.abyssal;

import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.entity.projectile.NavalCombatDamage;
import com.lex0v0.piranport.entity.projectile.NavalMissileEntity;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModItems;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 空中演习标靶（非 Enemy）：无自然刷怪/零经验零掉落，默认不触发 MAWS/自动反导；仅显式锁定计入实战伤害、拦截次数与 30s DPS。
public final class AerialTargetDummyEntity extends PathfinderMob {
    public static final int BURST_SILENCE_TICKS = NavalTargetDummyEntity.BURST_SILENCE_TICKS;
    public static final int ROLLING_WINDOW_TICKS = NavalTargetDummyEntity.ROLLING_WINDOW_TICKS;
    private static final double ORBIT_RADIUS = 14.0;
    private static final double ORBIT_SPEED = 0.28;

    private static final EntityDataAccessor<Boolean> DATA_ORBITING =
            SynchedEntityData.defineId(AerialTargetDummyEntity.class, EntityDataSerializers.BOOLEAN);

    private @Nullable UUID ownerUuid;
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private boolean hasAnchor;
    private boolean reclaimed;

    private final Map<UUID, ShooterStats> statsByShooter = new HashMap<>();

    public record StatsSummary(int burstHits, float burstDamage, int windowHits, float windowDamage,
                               float windowDps, float missileDamage, float otherDamage, int interceptCount) {}

    private record HitRecord(long tick, float damage, boolean missile) {}

    private static final class ShooterStats {
        long burstLastHitTick = Long.MIN_VALUE;
        int burstHits;
        float burstDamage;
        int interceptCount;
        final Deque<HitRecord> window = new ArrayDeque<>();

        void record(long now, float damage, boolean missile) {
            if (burstLastHitTick == Long.MIN_VALUE || now - burstLastHitTick > BURST_SILENCE_TICKS) {
                burstHits = 0;
                burstDamage = 0.0F;
            }
            burstLastHitTick = now;
            burstHits++;
            burstDamage += damage;
            window.addLast(new HitRecord(now, damage, missile));
            prune(now);
        }

        void recordIntercept() {
            interceptCount++;
        }

        void prune(long now) {
            while (!window.isEmpty() && now - window.peekFirst().tick() > ROLLING_WINDOW_TICKS) {
                window.removeFirst();
            }
        }

        StatsSummary summarize(long now) {
            prune(now);
            float total = 0.0F;
            float missileDmg = 0.0F;
            float otherDmg = 0.0F;
            for (HitRecord rec : window) {
                total += rec.damage();
                if (rec.missile()) missileDmg += rec.damage();
                else otherDmg += rec.damage();
            }
            float dps = total / (ROLLING_WINDOW_TICKS / 20.0F);
            return new StatsSummary(burstHits, burstDamage, window.size(), total, dps, missileDmg, otherDmg, interceptCount);
        }
    }

    public AerialTargetDummyEntity(EntityType<? extends AerialTargetDummyEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
        this.setNoGravity(true);
        this.setPersistenceRequired();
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

    public boolean isOrbiting() { return entityData.get(DATA_ORBITING); }

    public void setOrbiting(boolean orbiting) {
        entityData.set(DATA_ORBITING, orbiting);
        statsByShooter.clear();
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) { this.ownerUuid = ownerUuid; }
    public @Nullable UUID ownerUuid() { return ownerUuid; }

    public void setAnchor(double x, double y, double z) {
        this.anchorX = x;
        this.anchorY = y;
        this.anchorZ = z;
        this.hasAnchor = true;
    }

    public StatsSummary statsFor(UUID shooterUuid) {
        ShooterStats stats = statsByShooter.get(shooterUuid);
        return stats != null ? stats.summarize(level().getGameTime())
                : new StatsSummary(0, 0.0F, 0, 0.0F, 0.0F, 0.0F, 0.0F, 0);
    }

    public void recordInterceptEvent(@Nullable Entity shooter) {
        if (shooter != null) {
            statsByShooter.computeIfAbsent(shooter.getUUID(), ignored -> new ShooterStats()).recordIntercept();
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean isPersistenceRequired() { return true; }

    @Override
    protected int getBaseExperienceReward() { return 0; }

    @Override
    protected boolean shouldDropLoot() { return false; }

    @Override
    public void tick() {
        if (ownerUuid != null && level() instanceof ServerLevel sl && tickCount % 20 == 0) {
            ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(ownerUuid);
            if (TargetDummyRevocations.get(sl).consume(getUUID())
                    || (owner != null && !getUUID().equals(PlayerRiggingRules.activeTargetDummy(owner)))) {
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
        if (!NavalCombatDamage.areSegmentMarginChunksLoaded(sl, position(), position().add(step), 0.5)) {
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

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (level().isClientSide || !isAlive() || reclaimed) return false;
        Entity attacker = source.getEntity();
        if (attacker == null || Float.isNaN(amount) || amount <= 0.0F) return false;
        boolean explicitMissileHit = source.getDirectEntity() instanceof NavalMissileEntity missile
                && missile.authorizesDummy(getUUID());
        boolean explicitLockedPlayer = attacker instanceof ServerPlayer sp
                && PlayerRiggingRules.isExplicitlyLocking(sp, getUUID());
        if (!explicitMissileHit && !explicitLockedPlayer) {
            return false;
        }

        float hpBefore = getHealth();
        boolean applied = super.hurt(source, amount);
        if (!applied) return false;

        float actual = Math.max(0.0F, hpBefore - getHealth());
        setHealth(getMaxHealth());
        if (actual <= 0.0F) return true;

        boolean isMissile = source.is(ModDamageTypes.NAVAL_MISSILE);
        ShooterStats stats = statsByShooter.computeIfAbsent(attacker.getUUID(), ignored -> new ShooterStats());
        stats.record(level().getGameTime(), actual, isMissile);

        if (attacker instanceof ServerPlayer player) {
            StatsSummary summary = stats.summarize(level().getGameTime());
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
    public boolean skipAttackInteraction(Entity attacker) {
        if (attacker instanceof ServerPlayer sp && sp.isShiftKeyDown()) {
            performReclaim(sp);
            return true;
        }
        return false;
    }

    private boolean performReclaim(ServerPlayer sp) {
        if (reclaimed || !isAlive()) return true;
        boolean allowed = sp.isCreative() || (ownerUuid != null && ownerUuid.equals(sp.getUUID())
                && getUUID().equals(PlayerRiggingRules.activeTargetDummy(sp)));
        if (!allowed) {
            sp.displayClientMessage(Component.translatable("message.piranport.target_dummy.not_owner"), true);
            return false;
        }
        reclaimed = true;
        if (getUUID().equals(PlayerRiggingRules.activeTargetDummy(sp))) {
            PlayerRiggingRules.setActiveTargetDummy(sp, null);
        }
        discard();
        if (!sp.isCreative()) {
            ItemStack buoy = new ItemStack(ModItems.NAVAL_TARGET_BUOY.get());
            if (!sp.getInventory().add(buoy)) {
                sp.drop(buoy, false);
            }
        }
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.1F);
        sp.displayClientMessage(Component.translatable("message.piranport.aerial_dummy.reclaimed"), true);
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;

        if (sp.isShiftKeyDown()) {
            return performReclaim(sp) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }

        boolean nextOrbit = !isOrbiting();
        setOrbiting(nextOrbit);
        sp.displayClientMessage(Component.translatable(
                nextOrbit ? "message.piranport.aerial_dummy.mode.orbit" : "message.piranport.aerial_dummy.mode.hover"), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy() && ownerUuid != null && level() instanceof ServerLevel sl) {
            ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(ownerUuid);
            if (owner != null && getUUID().equals(PlayerRiggingRules.activeTargetDummy(owner))) {
                PlayerRiggingRules.setActiveTargetDummy(owner, null);
            }
        }
        super.remove(reason);
    }

    private static String format1(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Orbiting", isOrbiting());
        if (ownerUuid != null) tag.putUUID("OwnerUuid", ownerUuid);
        tag.putDouble("AnchorX", anchorX);
        tag.putDouble("AnchorY", anchorY);
        tag.putDouble("AnchorZ", anchorZ);
        tag.putBoolean("HasAnchor", hasAnchor);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_ORBITING, tag.getBoolean("Orbiting"));
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
        if (tag.getBoolean("HasAnchor")) {
            anchorX = tag.getDouble("AnchorX");
            anchorY = tag.getDouble("AnchorY");
            anchorZ = tag.getDouble("AnchorZ");
            hasAnchor = true;
        }
    }
}
