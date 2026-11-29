package com.lex0v0.piranport.entity.abyssal;

import com.lex0v0.piranport.attachment.PlayerRiggingRules;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.TargetDummyPreset;
import com.lex0v0.piranport.logging.ModLog;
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
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 海上演习标靶（非 Enemy）：和平模式保留、不进副炮自动近防池、零经验零掉落，支持四档预设、实时本轮齐射统计、30s DPS 与回收。
public final class NavalTargetDummyEntity extends AbstractNavalSurfaceEntity {
    public static final int BURST_SILENCE_TICKS = 60;
    public static final int ROLLING_WINDOW_TICKS = 600;
    private static final double ORBIT_RADIUS = 12.0;

    private static final EntityDataAccessor<Byte> DATA_PRESET =
            SynchedEntityData.defineId(NavalTargetDummyEntity.class, EntityDataSerializers.BYTE);

    private @Nullable UUID ownerUuid;
    private double anchorX;
    private double anchorZ;
    private boolean hasAnchor;
    private boolean orbitClockwise = true;
    private boolean reclaimed;

    // 按射手 UUID 隔离的瞬态伤害统计（服务端权威，切换预设时清空）。
    private final Map<UUID, ShooterStats> statsByShooter = new HashMap<>();

    private enum DamageBucket { HE_EXPLOSION, AP_SHELL, TORPEDO, MISSILE, OTHER }

    private record HitRecord(long tick, float damage, DamageBucket bucket) {}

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

    private static final class ShooterStats {
        long burstLastHitTick = Long.MIN_VALUE;
        int burstHits;
        float burstDamage;
        final Deque<HitRecord> window = new ArrayDeque<>();

        void record(long now, float damage, DamageBucket bucket) {
            if (burstLastHitTick == Long.MIN_VALUE || now - burstLastHitTick > BURST_SILENCE_TICKS) {
                burstHits = 0;
                burstDamage = 0.0F;
            }
            burstLastHitTick = now;
            burstHits++;
            burstDamage += damage;
            window.addLast(new HitRecord(now, damage, bucket));
            prune(now);
        }

        void prune(long now) {
            while (!window.isEmpty() && now - window.peekFirst().tick() > ROLLING_WINDOW_TICKS) {
                window.removeFirst();
            }
        }

        StatsSummary summarize(long now) {
            prune(now);
            float total = 0.0F;
            float he = 0.0F;
            float ap = 0.0F;
            float torpedo = 0.0F;
            float missile = 0.0F;
            float other = 0.0F;
            for (HitRecord rec : window) {
                total += rec.damage();
                switch (rec.bucket()) {
                    case HE_EXPLOSION -> he += rec.damage();
                    case AP_SHELL -> ap += rec.damage();
                    case TORPEDO -> torpedo += rec.damage();
                    case MISSILE -> missile += rec.damage();
                    case OTHER -> other += rec.damage();
                }
            }
            float spanSec = 1.0F;
            if (window.size() >= 2) {
                long ticks = Math.max(20L, window.peekLast().tick() - window.peekFirst().tick());
                spanSec = ticks / 20.0F;
            } else if (!window.isEmpty()) {
                spanSec = 1.0F;
            }
            float dps = window.isEmpty() ? 0.0F : total / spanSec;
            int activeBurstHits = (burstLastHitTick != Long.MIN_VALUE && now - burstLastHitTick <= BURST_SILENCE_TICKS) ? burstHits : 0;
            float activeBurstDmg = activeBurstHits > 0 ? burstDamage : 0.0F;
            return new StatsSummary(activeBurstHits, activeBurstDmg, window.size(), total, dps, he, ap, torpedo, missile, other);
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
        applyPresetAttributes(next);
        setSavedSubmergedTargetY(Double.NaN);
        statsByShooter.clear();
        if (!hasAnchor) {
            setAnchor(getX(), getZ());
        }
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public @Nullable UUID ownerUuid() {
        return ownerUuid;
    }

    public void setAnchor(double x, double z) {
        this.anchorX = x;
        this.anchorZ = z;
        this.hasAnchor = true;
    }

    private void applyPresetAttributes(TargetDummyPreset preset) {
        AttributeInstance armor = getAttribute(Attributes.ARMOR);
        if (armor != null) armor.setBaseValue(preset.armor());
        AttributeInstance toughness = getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (toughness != null) toughness.setBaseValue(preset.armorToughness());
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean isPersistenceRequired() {
        return true;
    }

    @Override
    protected int getBaseExperienceReward() {
        return 0;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    public static void revokeDeployment(ServerPlayer owner, UUID dummyId) {
        for (ServerLevel level : owner.serverLevel().getServer().getAllLevels()) {
            Entity existing = level.getEntity(dummyId);
            if (existing instanceof NavalTargetDummyEntity dummy && owner.getUUID().equals(dummy.ownerUuid)) {
                dummy.discard();
                return;
            }
            if (existing instanceof AerialTargetDummyEntity airDummy && owner.getUUID().equals(airDummy.ownerUuid())) {
                airDummy.discard();
                return;
            }
        }
        TargetDummyRevocations.get(owner.serverLevel()).revoke(dummyId);
        PlayerRiggingRules.setActiveTargetDummy(owner, null);
    }

    @Override
    public void tick() {
        if (ownerUuid != null && level() instanceof ServerLevel serverLevel && tickCount % 20 == 0) {
            ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(ownerUuid);
            if (TargetDummyRevocations.get(serverLevel).consume(getUUID())
                    || (owner != null && !getUUID().equals(PlayerRiggingRules.activeTargetDummy(owner)))) {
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

    private void driveOrbitCruise(double speed, boolean submerged) {
        double dx = getX() - anchorX;
        double dz = getZ() - anchorZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double dirX;
        double dirZ;
        if (dist < 1.0) {
            dirX = 1.0;
            dirZ = 0.0;
        } else {
            double rx = dx / dist;
            double rz = dz / dist;
            // 切向绕圆巡航 + 轻微径向修正，维持在 ORBIT_RADIUS 半径附近。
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
            orbitClockwise = !orbitClockwise;
            double revX = -nx;
            double revZ = -nz;
            boolean clearRev = submerged ? hasClearSubmergedAhead(revX, revZ, 2.0) : hasClearSurfaceAhead(revX, revZ, 2.0);
            if (clearRev) {
                setSurfaceDrive(revX * speed, revZ * speed);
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
        // 在 LivingEntity.hurt 检查死亡之前复原，保留原版与 NeoForge 的伤害结算。
        setHealth(getMaxHealth());

        long now = level().getGameTime();
        DamageBucket bucket = classifyBucket(source);
        Entity attacker = source.getEntity();
        UUID shooterId = attacker != null ? attacker.getUUID() : new UUID(0L, 0L);
        ShooterStats stats = statsByShooter.computeIfAbsent(shooterId, ignored -> new ShooterStats());
        stats.record(now, finalDmg, bucket);

        if (attacker instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.target_dummy.hit",
                    stats.burstHits,
                    format1(stats.burstDamage),
                    format1(finalDmg)), true);
        }
    }

    public StatsSummary statsFor(UUID shooterUuid) {
        ShooterStats stats = statsByShooter.get(shooterUuid);
        if (stats == null) {
            return new StatsSummary(0, 0.0F, 0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        }
        return stats.summarize(level().getGameTime());
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        if (attacker instanceof ServerPlayer sp && sp.isShiftKeyDown()
                && (sp.getMainHandItem().isEmpty() || sp.getMainHandItem().is(ModItems.NAVAL_TARGET_BUOY.get()))) {
            return tryReclaim(sp);
        }
        return false;
    }

    public boolean tryReclaim(ServerPlayer player) {
        if (reclaimed || !isAlive()) return true;
        boolean allowed = player.isCreative() || (player.getUUID().equals(ownerUuid)
                && getUUID().equals(PlayerRiggingRules.activeTargetDummy(player)));
        if (!allowed) {
            player.displayClientMessage(Component.translatable("message.piranport.target_dummy.not_owner"), true);
            return true;
        }
        reclaimed = true;
        if (getUUID().equals(PlayerRiggingRules.activeTargetDummy(player))) {
            PlayerRiggingRules.setActiveTargetDummy(player, null);
        }
        discard();
        if (!player.isCreative()) {
            ItemStack buoy = new ItemStack(ModItems.NAVAL_TARGET_BUOY.get());
            if (!player.getInventory().add(buoy)) {
                player.drop(buoy, false);
            }
        }
        level().playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.15F);
        player.displayClientMessage(Component.translatable("message.piranport.target_dummy.reclaimed"), true);
        ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", "reclaim_dummy", "player", player.getUUID());
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;

        if (sp.isShiftKeyDown()) {
            if (sp.getMainHandItem().isEmpty()) {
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
            return InteractionResult.PASS;
        }

        TargetDummyPreset next = preset().next();
        setPreset(next);
        level().playSound(null, blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6F, 1.2F);
        sp.displayClientMessage(Component.translatable(
                "message.piranport.target_dummy.preset_switched",
                Component.translatable(next.translationKey()),
                (int) next.armor()), true);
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

    private static DamageBucket classifyBucket(DamageSource source) {
        if (source.is(ModDamageTypes.NAVAL_EXPLOSION)) return DamageBucket.HE_EXPLOSION;
        if (source.is(ModDamageTypes.NAVAL_SHELL)) return DamageBucket.AP_SHELL;
        if (source.is(ModDamageTypes.NAVAL_TORPEDO)) return DamageBucket.TORPEDO;
        if (source.is(ModDamageTypes.NAVAL_MISSILE)) return DamageBucket.MISSILE;
        return DamageBucket.OTHER;
    }

    private static String format1(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Preset", (byte) preset().ordinal());
        if (ownerUuid != null) tag.putUUID("OwnerUuid", ownerUuid);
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
        applyPresetAttributes(loaded);
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
        if (tag.getBoolean("HasAnchor")) {
            anchorX = tag.getDouble("AnchorX");
            anchorZ = tag.getDouble("AnchorZ");
            hasAnchor = true;
        }
        orbitClockwise = !tag.contains("OrbitClockwise") || tag.getBoolean("OrbitClockwise");
        savedSubmergedTargetY = tag.contains("SubmergedTargetY") ? tag.getDouble("SubmergedTargetY") : Double.NaN;
    }
}
