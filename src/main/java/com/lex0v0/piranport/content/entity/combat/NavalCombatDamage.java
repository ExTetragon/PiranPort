package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.combat.NavalArmorClass;
import com.lex0v0.piranport.domain.combat.NavalArmorClass.NavalDamageChannel;
import com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModMobEffects;
import com.lex0v0.piranport.rigging.CoreTacticRuntime;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.rigging.PlayerRiggingSurvivalController;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

// 舰炮与深弹共用伤害结算工具：负责友伤过滤、PVP 倍率、碰撞箱测距溅射、瞬态 AP 穿甲与无二次伤人的纯破块爆炸。
public final class NavalCombatDamage {
    private static final class ApContext {
        final LivingEntity target;
        final DamageSource source;
        final float armorIgnore;
        final float referenceScale;
        final float epfPierce;
        float actualPostDamage;
        boolean damageControlTriggered;
        boolean hit;

        ApContext(LivingEntity target, DamageSource source, float armorIgnore, float referenceScale, float epfPierce) {
            this.target = target;
            this.source = source;
            this.armorIgnore = armorIgnore;
            this.referenceScale = Math.max(1.0F, referenceScale);
            this.epfPierce = Math.clamp(epfPierce, 0.0F, 0.90F);
        }
    }

    @FunctionalInterface
    private interface SplashDamageFn {
        float computeRaw(Entity target, double dist);
    }

    private static class BlockOnlyCalculator extends ExplosionDamageCalculator {
        @Override public boolean shouldDamageEntity(Explosion explosion, Entity entity) { return false; }
        @Override public float getKnockbackMultiplier(Entity entity) { return 0.0F; }
        @Override public float getEntityDamageAmount(Explosion explosion, Entity entity) { return 0.0F; }
    }

    private static final ThreadLocal<ArrayDeque<ApContext>> ACTIVE_AP_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    private static @Nullable ApContext findActiveAp(@Nullable LivingEntity target, @Nullable DamageSource source) {
        if (target == null || source == null) return null;
        for (ApContext ctx : ACTIVE_AP_STACK.get()) {
            if (ctx.target == target && ctx.source == source) return ctx;
        }
        return null;
    }

    // 仅当受击实体与本次 DamageSource 完全匹配时返回 AP 穿甲比例，杜绝同线程嵌套伤害串用。
    public static float activeArmorIgnore(LivingEntity target, DamageSource source) {
        ApContext ctx = findActiveAp(target, source);
        return ctx != null ? ctx.armorIgnore : 0.0F;
    }

    public static boolean isPositiveFinite(float value) {
        return Float.isFinite(value) && value > 0.0F;
    }

    // 记录本次匹配伤害最终穿透护甲与吸收盾后的真实扣血量，供鱼雷进水门槛判定（全吸收不挂进水）。
    public static void recordPostDamage(LivingEntity target, DamageSource source, float actualDamage) {
        if (!isPositiveFinite(actualDamage)) return;
        ApContext ctx = findActiveAp(target, source);
        if (ctx != null) ctx.actualPostDamage += actualDamage;
    }

    // 标记本次致死伤害已触发损管免死，避免同一枚鱼雷在 hurt() 返回后立即重挂进水。
    public static void markDamageControlTriggered(LivingEntity target, DamageSource source) {
        ApContext ctx = findActiveAp(target, source);
        if (ctx != null) ctx.damageControlTriggered = true;
    }

    // 在 LivingIncomingDamageEvent 绑定护甲穿透/整轮参考保底、深海 Boss 抗冲击减伤与零 Mixin 温和 EPF 穿透，绝不修改共享 Attributes.ARMOR。
    public static void attachArmorPenetrationModifier(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        ApContext ctx = findActiveAp(target, source);

        if (target instanceof AbstractAbyssalShipEntity abyssal
                && !source.is(DamageTypeTags.BYPASSES_ARMOR)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            double bossImpact = abyssal.activeSpec().bossImpactPoints();
            if (bossImpact > 0.0 && isPositiveFinite(event.getAmount())) {
                float ignore = ctx != null ? ctx.armorIgnore : 0.0F;
                event.setAmount(EquipmentSurvivalMath.applyNavalMitigation(event.getAmount(), bossImpact, ignore));
            }
        }

        if (target instanceof ServerPlayer
                && Config.isAbyssalEpfPierceEnabled()
                && !source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            float epfPierce = ctx != null ? ctx.epfPierce : 0.0F;
            if (epfPierce <= 0.001F && source.getEntity() instanceof AbstractAbyssalShipEntity ab) {
                epfPierce = NavalArmorClass.epfPierceForTier(ab.activeSpec().tier());
            }
            if (Float.isFinite(epfPierce) && epfPierce > 0.001F) {
                float safeEpf = Math.clamp(epfPierce, 0.0F, 0.90F);
                event.getContainer().addModifier(DamageContainer.Reduction.ENCHANTMENTS,
                        (container, vanillaReduction) -> isPositiveFinite(vanillaReduction)
                                ? vanillaReduction * (1.0F - safeEpf) : 0.0F);
            }
        }

        if (ctx == null || source.is(DamageTypeTags.BYPASSES_ARMOR)) return;
        float armorIgnore = ctx.armorIgnore;
        float refScale = ctx.referenceScale;
        if ((!Float.isFinite(armorIgnore) || armorIgnore <= 0.001F) && refScale <= 1.001F) return;
        float safeIgnore = Float.isFinite(armorIgnore) ? Math.clamp(armorIgnore, 0.0F, 1.0F) : 0.0F;
        event.getContainer().addModifier(DamageContainer.Reduction.ARMOR, (container, vanillaReduction) -> {
            if (!isPositiveFinite(vanillaReduction)) return 0.0F;
            float preArmor = container.getNewDamage();
            if (!isPositiveFinite(preArmor)) return 0.0F;
            float armor = (float) target.getArmorValue();
            float toughness = (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            float refPreArmor = refScale > 1.001F ? preArmor * refScale : preArmor;
            float refAfter = CombatRules.getDamageAfterAbsorb(
                    target, refPreArmor, source, armor * (1.0F - safeIgnore), toughness);
            float scaledAfter = NavalSalvoAndArmorMath.scaledAfterArmorDamage(preArmor, refPreArmor, refAfter);
            return Math.clamp(preArmor - scaledAfter, 0.0F, preArmor);
        });
    }

    public static @Nullable NavalArmorClass resolveArmorClass(@Nullable Entity target) {
        if (target == null || target instanceof NavalTargetDummyEntity || target instanceof AerialTargetDummyEntity) {
            return null;
        }
        if (target instanceof Player player) {
            return NavalArmorClass.fromShipType(PlayerRiggingRules.activeTransformedShipType(player));
        }
        if (target instanceof AbstractAbyssalShipEntity abyssal) {
            return NavalArmorClass.fromAbyssalHull(abyssal.activeSpec().hullClass());
        }
        return null;
    }

    public static float resolveArmorClassMultiplier(@Nullable Entity target, @Nullable NavalDamageChannel channel) {
        if (channel == null || channel == NavalDamageChannel.AA) return 1.00F;
        return NavalArmorClass.multiplier(resolveArmorClass(target), channel);
    }

    public static boolean isNavalCombatTarget(@Nullable Entity target) {
        return target instanceof AbstractAbyssalShipEntity;
    }

    // 重型 AP 过穿护甲读数：变身玩家仅读取舰装纯护甲（shipArmor + equipArmor），避免穿原版铁/钻甲反而关闭过穿保护。
    public static float navalOverpenArmor(@Nullable Entity target) {
        if (target instanceof Player player) {
            double navalArmor = PlayerRiggingRules.activeNavalArmor(player);
            if (Double.isFinite(navalArmor)) {
                return (float) navalArmor;
            }
        }
        return target instanceof LivingEntity living ? (float) living.getArmorValue() : Float.MAX_VALUE;
    }

    private static float resolveHostileEpfPierce(@Nullable Entity direct, @Nullable Entity shooter, boolean hostile) {
        if (!hostile || !Config.isAbyssalEpfPierceEnabled()) return 0.0F;
        if (shooter instanceof AbstractAbyssalShipEntity ab) {
            return NavalArmorClass.epfPierceForTier(ab.activeSpec().tier());
        }
        if (direct instanceof NavalAircraftEntity plane && plane.ownerUuid() != null
                && plane.level() instanceof ServerLevel sl
                && sl.getEntity(plane.ownerUuid()) instanceof AbstractAbyssalShipEntity ab) {
            return NavalArmorClass.epfPierceForTier(ab.activeSpec().tier());
        }
        return 0.0F;
    }

    private static boolean isSubmarineAswTarget(Entity target) {
        if (target instanceof AbstractAbyssalShipEntity ab) {
            return ab.activeSpec().hullClass() == AbyssalHullClass.SUBMARINE
                    || (ab.isUnderWater() && ab.activeSpec().identity().tags().contains("submarine"));
        }
        if (target instanceof Player player) {
            return player.isInWater() && PlayerRiggingRules.activeTransformedShipType(player) == ShipType.SUBMARINE;
        }
        return false;
    }

    // 0.5.2-D：重型 AP 过穿仅限海战小型轻甲目标（玩家 SMALL 变身态 / 深海驱逐·潜艇·补给船），严禁波及原版生物与靶船。
    public static boolean isLightSmallNavalTarget(@Nullable Entity target) {
        if (target == null || target instanceof NavalTargetDummyEntity || target instanceof AerialTargetDummyEntity) {
            return false;
        }
        if (target instanceof Player player) {
            return PlayerRiggingRules.activeTransformedShipSize(player) == ShipSize.SMALL;
        }
        if (target instanceof AbstractAbyssalShipEntity abyssal) {
            return NavalSalvoAndArmorMath.isLightSmallAbyssalHull(abyssal.activeSpec().hullClass());
        }
        return false;
    }

    // 仅处理地形方块破坏，不重复对实体造成爆炸伤害或击退。
    public static final ExplosionDamageCalculator BLOCK_ONLY_CALCULATOR = new BlockOnlyCalculator();

    // 水下鱼雷撞底地形破坏计算器：穿透水体抗爆性以允许开启破块时炸碎海底低抗性方块，严守基岩/黑曜石抗爆且绝不二次伤人。
    public static final ExplosionDamageCalculator UNDERWATER_BLOCK_ONLY_CALCULATOR = new BlockOnlyCalculator() {
        private static boolean isOpenWater(BlockGetter reader, BlockPos pos, BlockState state) {
            return state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(reader, pos).isEmpty();
        }

        @Override
        public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter reader, BlockPos pos,
                                                           BlockState state, FluidState fluid) {
            if (!fluid.isEmpty() && isOpenWater(reader, pos, state)) return Optional.of(0.0F);
            return super.getBlockExplosionResistance(explosion, reader, pos, state, fluid);
        }

        @Override
        public boolean shouldBlockExplode(Explosion explosion, BlockGetter reader, BlockPos pos, BlockState state, float power) {
            return !isOpenWater(reader, pos, state) && super.shouldBlockExplode(explosion, reader, pos, state, power);
        }
    };

    private NavalCombatDamage() {}

    private static boolean isPassiveAmbientAirMob(Entity target) {
        return target instanceof Bee || target instanceof Bat || target instanceof Parrot || target instanceof Allay;
    }

    private static boolean isStandardHostileTarget(Entity target, @Nullable Entity observer) {
        return target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)
                || (target instanceof Mob mob && isMobTargeting(mob, observer));
    }

    private static boolean isAbyssalHostileNonPlayer(Entity target) {
        return target.getType().is(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS)
                || !(target instanceof Animal || target instanceof WaterAnimal || target instanceof AmbientCreature);
    }

    private static float resolveFinalDamage(Level level, @Nullable Entity direct, @Nullable Entity shooter,
                                            Entity target, float rawDamage, boolean hostile, boolean directHit,
                                            @Nullable NavalDamageChannel channel) {
        float adjusted = rawDamage * resolveArmorClassMultiplier(target, channel);
        float finalDmg = applyCombatMultiplier(shooter, target, adjusted, hostile);
        AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostile, directHit);
        if (ff != null) {
            if (!ff.allowDamage()) return 0.0F;
            finalDmg *= ff.damageMultiplier();
        }
        return finalDmg;
    }

    private static @Nullable ApContext hurtWithOptionalAp(Entity target, DamageSource source, float amount,
                                                          float armorIgnore, float referenceScale,
                                                          float epfPierce, boolean forceTrack) {
        float safeIgnore = Float.isFinite(armorIgnore) ? Math.clamp(armorIgnore, 0.0F, 1.0F) : 0.0F;
        float safeRef = Float.isFinite(referenceScale) && referenceScale > 1.0F ? referenceScale : 1.0F;
        float safeEpf = Float.isFinite(epfPierce) ? Math.clamp(epfPierce, 0.0F, 0.90F) : 0.0F;
        if (target instanceof LivingEntity living
                && (forceTrack || safeIgnore > 0.001F || safeRef > 1.001F || safeEpf > 0.001F)) {
            ApContext ctx = new ApContext(living, source, safeIgnore, safeRef, safeEpf);
            ArrayDeque<ApContext> stack = ACTIVE_AP_STACK.get();
            stack.push(ctx);
            try {
                ctx.hit = living.hurt(source, amount);
            } finally {
                stack.remove(ctx);
            }
            return ctx;
        }
        return null;
    }

    private static boolean hurtApplyingAp(Entity target, DamageSource source, float amount,
                                          float armorIgnore, float referenceScale, float epfPierce) {
        ApContext ctx = hurtWithOptionalAp(target, source, amount, armorIgnore, referenceScale, epfPierce, false);
        return ctx != null ? ctx.hit : target.hurt(source, amount);
    }

    private static void sendPlayerHitFeedback(boolean hostile, @Nullable Entity shooter,
                                              boolean killed, byte normalKind, float amount) {
        if (!hostile && shooter instanceof ServerPlayer sp) {
            PlayerRiggingNetworking.sendHitFeedback(sp, killed ? RiggingHitFeedbackPayload.HIT_KILL : normalKind, amount);
        }
    }

    public static @Nullable AbyssalFriendlyFireDecision evaluateFriendlyFire(
            @Nullable Level level, @Nullable Entity direct, @Nullable Entity shooter,
            Entity target, boolean hostile, boolean directHit) {
        if (!AbyssalFriendlyFirePolicy.isAbyssalFriendlyPair(shooter, target, hostile)) return null;
        AbyssalFriendlyFireMode mode = direct instanceof AbyssalProjectileContext ctx
                ? ctx.friendlyFireMode() : AbyssalFriendlyFireMode.INHERIT;
        float mult = direct instanceof AbyssalProjectileContext ctx
                ? ctx.friendlyFireDamageMultiplier() : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
        return AbyssalFriendlyFirePolicy.evaluate(level, shooter, target, directHit, mode, mult);
    }

    public static boolean isFriendlyOrImmune(Entity target, @Nullable Entity shooter) {
        return isFriendlyOrImmune(null, target, shooter, false, true);
    }

    public static boolean isFriendlyOrImmune(Entity target, @Nullable Entity shooter, boolean hostileShell) {
        return isFriendlyOrImmune(null, target, shooter, hostileShell, true);
    }

    public static boolean isFriendlyOrImmune(@Nullable Entity direct, Entity target, @Nullable Entity shooter,
                                             boolean hostileShell, boolean directHit) {
        if (target == null || !target.isAlive() || target.isSpectator()) return true;
        if (shooter != null && target == shooter) return true;
        if (AbyssalFriendlyFirePolicy.isAbyssalFriendlyPair(shooter, target, hostileShell)) {
            AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(target.level(), direct, shooter, target, hostileShell, directHit);
            return ff == null || !ff.allowDamage();
        }
        if (shooter == null) return false;
        if (target instanceof Player tp && shooter instanceof Player sp && !sp.canHarmPlayer(tp)) return true;
        return target instanceof OwnableEntity ownable && shooter.getUUID().equals(ownable.getOwnerUUID());
    }

    public static boolean isMobTargeting(Mob mob, @Nullable Entity shooter) {
        if (!(shooter instanceof LivingEntity living)) return false;
        if (mob.getTarget() == living) return true;
        var brain = mob.getBrain();
        return brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == living;
    }

    // 未对射手产生仇恨的中立生物严禁被副炮主动惹恼。
    public static boolean isUnprovokedNeutral(Entity target, @Nullable Entity shooter) {
        if (target instanceof NeutralMob neutral) {
            boolean angry = shooter instanceof LivingEntity living && neutral.isAngryAt(living);
            boolean targeting = target instanceof Mob mob && isMobTargeting(mob, shooter);
            return !angry && !targeting;
        }
        if (target instanceof Piglin piglin) return !isMobTargeting(piglin, shooter);
        if (target instanceof Spider spider) {
            return spider.getLightLevelDependentMagicValue() >= 0.5F && !isMobTargeting(spider, shooter);
        }
        return false;
    }

    public static boolean isProtectedFromSecondaryFire(Entity target, @Nullable Entity shooter) {
        if (target instanceof NavalAircraftEntity aircraft) return !aircraft.isHostileTo(shooter);
        return target instanceof Player
                || target instanceof NavalTargetDummyEntity
                || target instanceof AerialTargetDummyEntity
                || target instanceof NavalTorpedoEntity
                || NavalFactionPolicy.isFriendlyOrNonCombatantNpc(target)
                || NavalFactionPolicy.isTamedFriendly(target, shooter)
                || isUnprovokedNeutral(target, shooter);
    }

    public enum AirTargetContext {
        SY1_SURFACE_LOCK, MK10_MANUAL, MK10_AUTO_INTERCEPT, CAP_INTERCEPT, EXERCISE
    }

    public static boolean isChunkLoaded(Level level, double x, double z) {
        return !(level instanceof ServerLevel sl)
                || sl.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
    }

    public static boolean isEligiblePvpPlayer(@Nullable ServerPlayer shooterSp, Player targetPlayer) {
        if (shooterSp == null || !(targetPlayer instanceof ServerPlayer targetSp)) return false;
        if (targetSp == shooterSp || targetSp.isCreative() || targetSp.isSpectator()) return false;
        if (targetSp.getTeam() != null && targetSp.getTeam() == shooterSp.getTeam()) return false;
        if (shooterSp.isAlliedTo(targetSp)) return false;
        var server = targetSp.getServer();
        return server != null && server.isPvpAllowed() && shooterSp.canHarmPlayer(targetSp);
    }

    public static boolean isMissileHostileTo(NavalMissileEntity missile, @Nullable Entity observer) {
        if (missile == null || missile.isTerminated() || observer == null) return false;
        boolean observerAbyssal = observer.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)
                || (observer instanceof AbstractNavalProjectile obsProj && obsProj.isHostile());
        if (missile.isHostile()) return !observerAbyssal;
        UUID missileOwnerUuid = missile.ownerUuid();
        if (missileOwnerUuid != null && missileOwnerUuid.equals(observer.getUUID())) return false;
        Entity owner = missile.getOwner();
        if (owner == null && missileOwnerUuid != null && missile.level() instanceof ServerLevel sl) {
            owner = sl.getEntity(missileOwnerUuid);
        }
        if (observer instanceof ServerPlayer obsSp && owner instanceof ServerPlayer shooterSp) {
            return isEligiblePvpPlayer(shooterSp, obsSp);
        }
        return observerAbyssal && (owner instanceof Player || !missile.isHostile());
    }

    public static boolean isValidCombatAirTarget(Entity target, @Nullable Entity observer,
                                                 @Nullable UUID explicitLockUuid, AirTargetContext context) {
        return isValidCombatAirTarget(target, observer, explicitLockUuid, context, false);
    }

    // 统一空域目标资格过滤网：支持默认 IFF_SAFE 与轮盘 WEAPONS_FREE 自由交战双态。
    public static boolean isValidCombatAirTarget(Entity target, @Nullable Entity observer,
                                                 @Nullable UUID explicitLockUuid, AirTargetContext context,
                                                 boolean weaponsFree) {
        if (target == null || !target.isAlive() || target.isSpectator()) return false;
        if (observer != null && (target.getUUID().equals(observer.getUUID()) || (!weaponsFree && observer.isAlliedTo(target)))) {
            return false;
        }
        if (target instanceof NavalMissileEntity missile) {
            return switch (context) {
                case MK10_AUTO_INTERCEPT -> missile.canBeAutoInterceptedBy(observer);
                case MK10_MANUAL, EXERCISE -> missile.isAntiShip() && missile.canBeAutoInterceptedBy(observer);
                case SY1_SURFACE_LOCK, CAP_INTERCEPT -> false;
            };
        }
        if (context == AirTargetContext.MK10_AUTO_INTERCEPT) return false;
        if (target instanceof NavalAircraftEntity aircraft) {
            return context != AirTargetContext.SY1_SURFACE_LOCK && aircraft.isHostileTo(observer);
        }
        if (target instanceof AerialTargetDummyEntity) {
            return context != AirTargetContext.SY1_SURFACE_LOCK && target.getUUID().equals(explicitLockUuid);
        }
        if (target instanceof NavalTargetDummyEntity) {
            return context == AirTargetContext.SY1_SURFACE_LOCK && target.getUUID().equals(explicitLockUuid);
        }
        if (target instanceof AbstractNavalSurfaceEntity) return context == AirTargetContext.SY1_SURFACE_LOCK;
        if (!(target instanceof LivingEntity living)) return false;
        if (target instanceof Player targetPlayer) {
            if (!(observer instanceof ServerPlayer shooterSp) || !isEligiblePvpPlayer(shooterSp, targetPlayer)) return false;
            return context == AirTargetContext.SY1_SURFACE_LOCK || (!targetPlayer.onGround() && !targetPlayer.isInWater());
        }
        if (!weaponsFree && (NavalFactionPolicy.isProtectedFriendlyFor(target, observer, false)
                || isFriendlyOrImmune(target, observer, false))) {
            return false;
        }
        if (context == AirTargetContext.CAP_INTERCEPT) {
            if (isPassiveAmbientAirMob(target) || isUnprovokedNeutral(target, observer) || living.isInWater()) return false;
            if (!(target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE))) return false;
        }
        if (context == AirTargetContext.SY1_SURFACE_LOCK) {
            if (weaponsFree || target.getUUID().equals(explicitLockUuid)) return true;
            return !isPassiveAmbientAirMob(target) && !isUnprovokedNeutral(target, observer)
                    && isStandardHostileTarget(target, observer);
        }
        if (isPassiveAmbientAirMob(target)) return weaponsFree;
        if (living.isInWater()) return false;
        if (!weaponsFree && (isUnprovokedNeutral(target, observer)
                || !(target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)))) {
            return false;
        }
        if (target.getType().is(ModDamageTypes.AERIAL_TARGETS)) return true;
        return !living.onGround() && living.level().noCollision(living, living.getBoundingBox().move(0.0, -1.25, 0.0));
    }

    public static boolean isValidAntiShipMissileImpactTarget(Entity target, @Nullable Entity owner,
                                                             @Nullable UUID authorizedDummyUuid, boolean hostile) {
        return isValidAntiShipMissileImpactTarget(null, target, owner, authorizedDummyUuid, hostile, false);
    }

    public static boolean isValidAntiShipMissileImpactTarget(Entity target, @Nullable Entity owner,
                                                             @Nullable UUID authorizedDummyUuid, boolean hostile,
                                                             boolean weaponsFree) {
        return isValidAntiShipMissileImpactTarget(null, target, owner, authorizedDummyUuid, hostile, weaponsFree);
    }

    public static boolean isValidAntiShipMissileImpactTarget(@Nullable Entity direct, Entity target, @Nullable Entity owner,
                                                             @Nullable UUID authorizedDummyUuid, boolean hostile,
                                                             boolean weaponsFree) {
        if (target == null || !target.isAlive() || target.isSpectator()) return false;
        if (target instanceof NavalMissileEntity || target instanceof NavalTorpedoEntity
                || target instanceof AerialTargetDummyEntity) return false;
        if (owner != null && (target.getUUID().equals(owner.getUUID()) || (!weaponsFree && owner.isAlliedTo(target)))) {
            return false;
        }
        if (target instanceof NavalTargetDummyEntity) {
            return !hostile && target.getUUID().equals(authorizedDummyUuid);
        }
        if (!(target instanceof LivingEntity)) return false;
        if (NavalFactionPolicy.isExemptFromProjectileOrProximity(target, owner, hostile, weaponsFree)) return false;
        if (!weaponsFree && isFriendlyOrImmune(direct, target, owner, hostile, true)) return false;
        if (hostile) {
            return target instanceof Player tp ? (!tp.isCreative() && !tp.isSpectator()) : isAbyssalHostileNonPlayer(target);
        }
        if (target instanceof Player tp) return owner instanceof ServerPlayer sp && isEligiblePvpPlayer(sp, tp);
        if (weaponsFree || target.getUUID().equals(authorizedDummyUuid)) return true;
        return !isPassiveAmbientAirMob(target) && !isUnprovokedNeutral(target, owner)
                && isStandardHostileTarget(target, owner);
    }

    public static boolean isEligibleTorpedoTarget(Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit) {
        return isEligibleTorpedoTarget(null, target, owner, explicitLockUuid, lockedWasExplicit, false, false, true);
    }

    public static boolean isEligibleTorpedoTarget(Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit,
                                                  boolean hostile) {
        return isEligibleTorpedoTarget(null, target, owner, explicitLockUuid, lockedWasExplicit, hostile, false, true);
    }

    public static boolean isEligibleTorpedoTarget(Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit,
                                                  boolean hostile, boolean weaponsFree) {
        return isEligibleTorpedoTarget(null, target, owner, explicitLockUuid, lockedWasExplicit, hostile, weaponsFree, true);
    }

    public static boolean isEligibleTorpedoTarget(@Nullable Entity direct, Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit,
                                                  boolean hostile, boolean weaponsFree, boolean directHit) {
        if (target == null || !target.isAlive() || target.isSpectator()) return false;
        if (target instanceof NavalTorpedoEntity || target instanceof NavalMissileEntity
                || target instanceof AerialTargetDummyEntity) return false;
        if (owner != null && target.getUUID().equals(owner.getUUID())) return false;
        if (directHit
                ? NavalFactionPolicy.isExemptFromProjectileOrProximity(target, owner, hostile, weaponsFree)
                : NavalFactionPolicy.isExemptFromSplashDamage(target, owner, hostile, weaponsFree)) {
            return false;
        }
        if (hostile) {
            if (target instanceof NavalTargetDummyEntity || isFriendlyOrImmune(direct, target, owner, true, directHit)) return false;
            if (target instanceof Player tp) return !tp.isCreative() && !tp.isSpectator();
            return target instanceof LivingEntity && isAbyssalHostileNonPlayer(target);
        }
        if (target instanceof NavalTargetDummyEntity) return lockedWasExplicit && target.getUUID().equals(explicitLockUuid);
        if (target instanceof Player tp) return owner instanceof ServerPlayer sp && isEligiblePvpPlayer(sp, tp);
        if (weaponsFree) return target instanceof LivingEntity;
        if (isFriendlyOrImmune(target, owner)) return false;
        if (lockedWasExplicit && target.getUUID().equals(explicitLockUuid)) return target instanceof LivingEntity;
        if (target.getType().is(ModDamageTypes.SENSOR_IGNORED_ENTITIES)) return false;
        MobCategory cat = target.getType().getCategory();
        if (cat == MobCategory.WATER_AMBIENT || cat == MobCategory.AMBIENT) return false;
        return !isUnprovokedNeutral(target, owner) && isStandardHostileTarget(target, owner);
    }

    // 统一无加载区块线段预检（2D 区块 DDA）：防止高速弹体与长距射线跨边界触发服务端同步强载。
    public static boolean isSegmentLoaded(Level level, Vec3 start, Vec3 end) {
        if (!(level instanceof ServerLevel sl)) return true;
        var source = sl.getChunkSource();
        return ZoomBallisticsMath.allTraversedChunksMatch(
                start.x, start.z, end.x, end.z, (cx, cz) -> source.getChunkNow(cx, cz) != null);
    }

    static HitResult traceImpact(Entity projectile, Predicate<Entity> canHit) {
        return traceImpactSegment(projectile, projectile.position(), projectile.getDeltaMovement(), canHit);
    }

    public static HitResult traceImpactSegment(Entity projectile, Vec3 start, Vec3 motion, Predicate<Entity> canHit) {
        Vec3 targetEnd = start.add(motion);
        if (!isSegmentLoaded(projectile.level(), start, targetEnd)) {
            return BlockHitResult.miss(targetEnd, Direction.UP, BlockPos.containing(targetEnd));
        }
        HitResult block = projectile.level().clip(new ClipContext(
                start, targetEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        Vec3 end = block.getLocation();
        HitResult first = block;
        double nearest = start.distanceToSqr(end);
        AABB sweptBox = projectile.getBoundingBox().move(start.subtract(projectile.position())).expandTowards(motion).inflate(1.0);
        for (Entity target : projectile.level().getEntities(projectile, sweptBox, canHit)) {
            AABB hitbox = target.getBoundingBox();
            Vec3 point = hitbox.contains(start) ? start : hitbox.clip(start, end).orElse(null);
            if (point == null) continue;
            double distance = start.distanceToSqr(point);
            if (distance < nearest) {
                first = new EntityHitResult(target, point);
                nearest = distance;
            }
        }
        return first;
    }

    public static boolean isWaterAt(Level level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        if (level instanceof ServerLevel sl && sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            return false;
        }
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && point.y < pos.getY() + fluid.getHeight(level, pos);
    }

    // 向上扫描当前水柱水面高度（最多 16 格，绝不触碰未加载区块，复用 MutableBlockPos 零分配）。
    public static double findWaterSurfaceY(ServerLevel level, Vec3 pos, boolean checkBelowIfDry) {
        int bx = Mth.floor(pos.x), by = Mth.floor(pos.y), bz = Mth.floor(pos.z);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return Double.NaN;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, by, bz);
        if (checkBelowIfDry) {
            FluidState fluid = level.getFluidState(cursor);
            if (!fluid.is(FluidTags.WATER)) {
                cursor.set(bx, by - 1, bz);
                FluidState below = level.getFluidState(cursor);
                return below.is(FluidTags.WATER) ? (by - 1) + below.getHeight(level, cursor) : Double.NaN;
            }
            for (int dy = 0; dy <= 16; dy++) {
                int y = by + dy;
                cursor.set(bx, y + 1, bz);
                FluidState above = level.getFluidState(cursor);
                if (!above.is(FluidTags.WATER)) {
                    cursor.set(bx, y, bz);
                    return y + fluid.getHeight(level, cursor);
                }
                fluid = above;
            }
            return Double.NaN;
        }
        int topWaterY = Integer.MIN_VALUE;
        for (int dy = 0; dy <= 16; dy++) {
            int y = by + dy;
            cursor.set(bx, y, bz);
            FluidState fluid = level.getFluidState(cursor);
            if (fluid.is(FluidTags.WATER)) {
                topWaterY = y;
                cursor.set(bx, y + 1, bz);
                if (!level.getFluidState(cursor).is(FluidTags.WATER)) {
                    cursor.set(bx, y, bz);
                    return y + fluid.getHeight(level, cursor);
                }
            } else if (topWaterY != Integer.MIN_VALUE) {
                cursor.set(bx, topWaterY, bz);
                return topWaterY + level.getFluidState(cursor).getHeight(level, cursor);
            }
        }
        return Double.NaN;
    }

    public static float applyCombatMultiplier(@Nullable Entity shooter, Entity target, float rawDamage, boolean hostileShell) {
        if (!isPositiveFinite(rawDamage)) return 0.0F;
        float scaled = rawDamage;
        if (hostileShell) {
            scaled = rawDamage * Config.ABYSSAL_DAMAGE_MULTIPLIER.get().floatValue();
        } else if (target instanceof Player) {
            if (shooter == null) return 0.0F;
            if (shooter instanceof Player) scaled = rawDamage * Config.PVP_DAMAGE_MULTIPLIER.get().floatValue();
        } else if (isNavalCombatTarget(target)) {
            scaled = rawDamage * (float) Config.playerNavalDamageMultiplier();
        } else if (!(target instanceof NavalTargetDummyEntity || target instanceof AerialTargetDummyEntity)) {
            scaled = rawDamage * (float) Config.nonNavalTargetDamageMultiplier();
        }
        if (!hostileShell && shooter instanceof LivingEntity livingShooter) {
            var rationFp = livingShooter.getEffect(ModMobEffects.RATION_FIREPOWER);
            if (rationFp != null) {
                scaled *= com.lex0v0.piranport.content.effect.NavalRationMobEffect
                        .firepowerMultiplier(rationFp.getAmplifier());
            }
        }
        return isPositiveFinite(scaled) ? scaled : 0.0F;
    }

    public static double distanceToHitbox(Entity target, Vec3 center) {
        AABB box = target.getBoundingBox();
        double dx = center.x - Math.clamp(center.x, box.minX, box.maxX);
        double dy = center.y - Math.clamp(center.y, box.minY, box.maxY);
        double dz = center.z - Math.clamp(center.z, box.minZ, box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static boolean hasClearBlockLine(Level level, Entity direct, Vec3 origin, Vec3 target) {
        if (!isSegmentLoaded(level, origin, target)) return false;
        return level.clip(new ClipContext(origin, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, direct))
                .getType() != HitResult.Type.BLOCK;
    }

    public static boolean hasClearBlastLine(Level level, Entity direct, Vec3 origin, Entity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 delta = center.subtract(origin);
        double distSqr = delta.lengthSqr();
        if (distSqr < 0.25) return true;
        if (!isSegmentLoaded(level, origin, center)) return false;
        Vec3 start = origin.add(delta.scale(0.1 / Math.sqrt(distSqr)));
        return level.clip(new ClipContext(start, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, direct))
                .getType() != HitResult.Type.BLOCK;
    }

    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore) {
        return hurtWithArmorPenetration(level, direct, shooter, target, damage, armorIgnore, false);
    }

    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore, boolean hostile) {
        return hurtWithArmorPenetration(level, direct, shooter, target, damage, armorIgnore, hostile,
                1.0F, RiggingHitFeedbackPayload.HIT_AP_PENETRATION);
    }

    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore, boolean hostile,
                                                   float referenceScale, byte hitFeedbackKind) {
        NavalDamageChannel ch = direct instanceof NavalShellEntity shell
                ? (shell.shellType() == ShellType.HE ? NavalDamageChannel.HE
                        : shell.shellType() == ShellType.AP ? NavalDamageChannel.AP : null)
                : NavalDamageChannel.AP;
        return hurtDirect(level, direct, shooter, target, damage, armorIgnore, referenceScale,
                ModDamageTypes.NAVAL_SHELL, hostile, hitFeedbackKind, true, ch, null);
    }

    public static boolean hurtWithMissileDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, float armorIgnore, boolean hostile) {
        byte kind = armorIgnore > 0.001F ? RiggingHitFeedbackPayload.HIT_AP_PENETRATION : RiggingHitFeedbackPayload.HIT_NORMAL;
        return hurtDirect(level, direct, shooter, target, damage, armorIgnore, 1.0F,
                ModDamageTypes.NAVAL_MISSILE, hostile, kind, true, NavalDamageChannel.MISSILE, null);
    }

    public static boolean hurtWithAircraftDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                 Entity target, float damage, boolean hostile) {
        return hurtWithAircraftDirect(level, direct, shooter, target, damage, 1.0F, hostile);
    }

    public static boolean hurtWithAircraftDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                 Entity target, float damage, float referenceScale, boolean hostile) {
        return hurtDirect(level, direct, shooter, target, damage, 0.0F, referenceScale,
                ModDamageTypes.NAVAL_AIRCRAFT, hostile, RiggingHitFeedbackPayload.HIT_NORMAL, true, null, null);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage) {
        return hurtWithTorpedoDirect(level, direct, shooter, target, damage, false, 1.0);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, boolean hostile) {
        return hurtWithTorpedoDirect(level, direct, shooter, target, damage, hostile, 1.0);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, boolean hostile,
                                                double floodingDurationMultiplier) {
        return hurtWithTorpedoDirect(level, direct, shooter, target, damage,
                TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE, 1.0F, hostile, floodingDurationMultiplier);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, float armorIgnore, float referenceScale,
                                                boolean hostile, double floodingDurationMultiplier) {
        return hurtDirect(level, direct, shooter, target, damage, armorIgnore, referenceScale,
                ModDamageTypes.NAVAL_TORPEDO, hostile, RiggingHitFeedbackPayload.HIT_AP_PENETRATION, false,
                NavalDamageChannel.TORPEDO,
                ctx -> {
                    if (ctx.hit && ctx.target.isAlive() && ctx.actualPostDamage > 0.0F && !ctx.damageControlTriggered) {
                        applyFloodingOnTorpedoHit(ctx.target, floodingDurationMultiplier);
                    }
                });
    }

    private static boolean hurtDirect(Level level, Entity direct, @Nullable Entity shooter,
                                      Entity target, float damage, float armorIgnore, float referenceScale,
                                      ResourceKey<DamageType> damageType, boolean hostile, byte hitFeedbackKind,
                                      boolean delegateAircraft, @Nullable NavalDamageChannel channel,
                                      @Nullable Consumer<ApContext> onApComplete) {
        if (delegateAircraft && target instanceof NavalAircraftEntity aircraft) {
            return aircraft.hurtAircraft(direct, shooter, damage, hostile);
        }
        if (isFriendlyOrImmune(direct, target, shooter, hostile, true)) return false;
        float finalDmg = resolveFinalDamage(level, direct, shooter, target, damage, hostile, true, channel);
        if (!isPositiveFinite(finalDmg)) return false;
        DamageSource source = ModDamageTypes.source(level, damageType, direct, shooter);
        float epfPierce = resolveHostileEpfPierce(direct, shooter, hostile);
        ApContext ctx = hurtWithOptionalAp(target, source, finalDmg, armorIgnore, referenceScale,
                epfPierce, onApComplete != null);
        boolean hit = ctx != null ? ctx.hit : target.hurt(source, finalDmg);
        if (ctx != null && onApComplete != null) onApComplete.accept(ctx);
        if (hit) {
            boolean killed = target instanceof LivingEntity living && living.isDeadOrDying();
            sendPlayerHitFeedback(hostile, shooter, killed, hitFeedbackKind, finalDmg);
        }
        return hit;
    }

    public static void applyFloodingOnTorpedoHit(LivingEntity target) {
        applyFloodingOnTorpedoHit(target, 1.0);
    }

    public static void applyFloodingOnTorpedoHit(LivingEntity target, double durationMultiplier) {
        if (target == null || !target.isAlive() || target.level().isClientSide) return;
        double mult = Double.isFinite(durationMultiplier) && durationMultiplier > 0.0 ? durationMultiplier : 1.0;
        if (target instanceof ServerPlayer sp && PlayerRiggingRules.hasData(sp)) {
            PlayerRiggingData data = sp.getData(ModAttachments.PLAYER_RIGGING);
            if (data.transformed() && data.hasCore()) {
                double red = data.effectiveSnapshot(PlayerRiggingRules.overworldGameTime(sp)).floodingDurationReduction();
                mult *= Math.clamp(1.0 - red, 0.10, 1.0);
            }
        }
        var rationDc = target.getEffect(ModMobEffects.RATION_DAMAGE_CONTROL);
        if (rationDc != null) {
            mult *= com.lex0v0.piranport.content.effect.NavalRationMobEffect
                    .damageControlHazardMultiplier(rationDc.getAmplifier());
        }
        int durationTicks = Math.max(40, (int) Math.round(Config.FLOODING_DURATION_SECONDS.get() * 20 * mult));
        boolean wasFlooded = target.hasEffect(ModMobEffects.FLOODING);
        target.addEffect(new MobEffectInstance(ModMobEffects.FLOODING, durationTicks, 0, false, true, true));
        if (target instanceof ServerPlayer serverPlayer && !wasFlooded) {
            PlayerRiggingSurvivalController.recordFloodingApplied(serverPlayer);
        }
    }

    private static float resolveSplashReferenceScale(@Nullable Entity direct) {
        if (direct instanceof NavalShellEntity shell) return shell.armorReferenceScale();
        if (direct instanceof AerialBombEntity bomb) return bomb.armorReferenceScale();
        if (direct instanceof NavalTorpedoEntity torp) return torp.armorReferenceScale();
        return 1.0F;
    }

    private static int dispatchSplash(Level level, Entity direct, @Nullable Entity shooter,
                                      Vec3 center, float radius, ResourceKey<DamageType> damageType,
                                      boolean hostile, float armorIgnore, @Nullable NavalDamageChannel channel,
                                      Predicate<Entity> entityFilter,
                                      SplashDamageFn rawDamageFn, @Nullable Consumer<Entity> onHit) {
        return dispatchSplash(level, direct, shooter, center, radius, damageType, hostile, armorIgnore, channel,
                entityFilter, rawDamageFn, null, onHit == null ? null : (target, ctx) -> onHit.accept(target));
    }

    private static int dispatchSplash(Level level, Entity direct, @Nullable Entity shooter,
                                      Vec3 center, float radius, ResourceKey<DamageType> damageType,
                                      boolean hostile, float armorIgnore, @Nullable NavalDamageChannel channel,
                                      Predicate<Entity> entityFilter,
                                      SplashDamageFn rawDamageFn,
                                      @Nullable Entity forceTrackTarget,
                                      @Nullable BiConsumer<Entity, @Nullable ApContext> onHit) {
        if (!Float.isFinite(radius) || radius <= 0.05F) return 0;
        List<Entity> targets = level.getEntities(direct, AABB.ofSize(center, radius * 2.0, radius * 2.0, radius * 2.0), entityFilter);
        if (targets.isEmpty()) return 0;
        DamageSource source = ModDamageTypes.source(level, damageType, direct, shooter);
        int hitCount = 0;
        boolean killedAny = false;
        float maxApplied = 0.0F;
        float referenceScale = resolveSplashReferenceScale(direct);
        float epfPierce = resolveHostileEpfPierce(direct, shooter, hostile);
        for (Entity target : targets) {
            double dist = distanceToHitbox(target, center);
            if (dist > radius) continue;
            float raw = rawDamageFn.computeRaw(target, dist);
            if (!isPositiveFinite(raw)) continue;
            float finalDmg = resolveFinalDamage(level, direct, shooter, target, raw, hostile, false, channel);
            if (!isPositiveFinite(finalDmg)) continue;
            boolean forceTrack = forceTrackTarget != null && target == forceTrackTarget;
            ApContext ctx = hurtWithOptionalAp(target, source, finalDmg, armorIgnore, referenceScale, epfPierce, forceTrack);
            boolean hit = ctx != null ? ctx.hit : target.hurt(source, finalDmg);
            if (hit) {
                hitCount++;
                maxApplied = Math.max(maxApplied, finalDmg);
                if (target instanceof LivingEntity living && living.isDeadOrDying()) killedAny = true;
                if (onHit != null) onHit.accept(target, ctx);
            }
        }
        if (hitCount > 0) sendPlayerHitFeedback(hostile, shooter, killedAny, RiggingHitFeedbackPayload.HIT_NORMAL, maxApplied);
        return hitCount;
    }

    // 结算轰炸机与深海袭击机的清晰视线地面航空高爆弹溅射（永不破块，隔离友方与未显式授权标靶；支持反潜轰炸机倍率）。
    public static int applyAircraftBombSplash(Level level, Entity direct, @Nullable Entity shooter,
                                              Vec3 center, float radius, float baseDamage,
                                              @Nullable UUID authorizedDummyUuid, boolean hostile) {
        return applyAircraftBombSplash(level, direct, shooter, center, radius, baseDamage,
                authorizedDummyUuid, hostile, 1.0F);
    }

    public static int applyAircraftBombSplash(Level level, Entity direct, @Nullable Entity shooter,
                                              Vec3 center, float radius, float baseDamage,
                                              @Nullable UUID authorizedDummyUuid, boolean hostile,
                                              float aswDamageMultiplier) {
        if (!isPositiveFinite(baseDamage)) return 0;
        float safeAsw = Float.isFinite(aswDamageMultiplier) && aswDamageMultiplier > 0.0F ? aswDamageMultiplier : 1.0F;
        return dispatchSplash(level, direct, shooter, center, radius, ModDamageTypes.NAVAL_AIRCRAFT, hostile, 0.0F,
                NavalDamageChannel.BOMB,
                e -> {
                    if (!(e instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) return false;
                    if (living instanceof AerialTargetDummyEntity) return false;
                    if (living instanceof NavalTargetDummyEntity) return !hostile && living.getUUID().equals(authorizedDummyUuid);
                    if (isFriendlyOrImmune(direct, living, shooter, hostile, false)
                            || NavalFactionPolicy.isExemptFromSplashDamage(living, shooter, hostile, false)) return false;
                    return hostile || !isUnprovokedNeutral(living, shooter);
                },
                (target, dist) -> {
                    if (!(target instanceof NavalTargetDummyEntity) && !hasClearBlastLine(level, direct, center, target)) {
                        return 0.0F;
                    }
                    float falloff = (float) Math.max(0.35, 1.0 - 0.55 * (dist / radius));
                    float mult = (Math.abs(safeAsw - 1.0F) > 0.001F && isSubmarineAswTarget(target)) ? safeAsw : 1.0F;
                    return baseDamage * falloff * mult;
                },
                null);
    }

    public static int applyTorpedoSplash(Level level, Entity direct, @Nullable Entity shooter,
                                         Vec3 center, float radius, float baseDamage,
                                         @Nullable Entity excludeDirectTarget, Predicate<Entity> canAffect) {
        return applyTorpedoSplash(level, direct, shooter, center, radius, baseDamage, excludeDirectTarget, canAffect, false);
    }

    public static int applyTorpedoSplash(Level level, Entity direct, @Nullable Entity shooter,
                                         Vec3 center, float radius, float baseDamage,
                                         @Nullable Entity excludeDirectTarget, Predicate<Entity> canAffect,
                                         boolean hostile) {
        if (!isPositiveFinite(baseDamage)) return 0;
        float ignore = direct instanceof NavalTorpedoEntity torp
                ? torp.armorIgnore() : TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE;
        return dispatchSplash(level, direct, shooter, center, radius, ModDamageTypes.NAVAL_TORPEDO,
                hostile, ignore, NavalDamageChannel.TORPEDO,
                e -> e instanceof LivingEntity && e != excludeDirectTarget && canAffect.test(e),
                (target, dist) -> {
                    if (!target.isInWater() && !isWaterAt(level, target.position().add(0.0, 0.2, 0.0))) return 0.0F;
                    float ratio = (float) (TorpedoBallisticsMath.WATER_SPLASH_MAX_RATIO * (1.0 - 0.65 * (dist / radius)));
                    if (dist > 0.25 && !hasClearBlastLine(level, direct, center, target)) ratio *= 0.25F;
                    return baseDamage * ratio;
                },
                null);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit) {
        return applySplashDamage(level, direct, shooter, center, radius, baseDamage, damageType,
                aerialBonus, aerialMultiplier, underwaterBonus, underwaterDamage, canAffect, igniteOnHit, false, false);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        boolean hostileShell) {
        return applySplashDamage(level, direct, shooter, center, radius, baseDamage, damageType,
                aerialBonus, aerialMultiplier, underwaterBonus, underwaterDamage, canAffect, igniteOnHit, hostileShell, false);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        boolean hostileShell, boolean weaponsFree) {
        return applySplashDamage(level, direct, shooter, center, radius, baseDamage, damageType,
                aerialBonus, aerialMultiplier, underwaterBonus, underwaterDamage, canAffect,
                igniteOnHit, igniteOnHit != null ? 3.0F : 0.0F, hostileShell, weaponsFree);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        float igniteSeconds, boolean hostileShell, boolean weaponsFree) {
        boolean crossingVuln = !hostileShell && direct instanceof NavalShellEntity shell && shell.isCrossingTheTHeVulnerability();
        NavalDamageChannel ch = (direct instanceof NavalShellEntity shell && shell.shellType() == ShellType.HE)
                ? NavalDamageChannel.HE : null;
        float safeIgniteSeconds = isPositiveFinite(igniteSeconds) ? igniteSeconds : 0.0F;
        LivingEntity trackedIgnite = (hostileShell && igniteOnHit != null && safeIgniteSeconds > 0.0F) ? igniteOnHit : null;
        return dispatchSplash(level, direct, shooter, center, radius, damageType, hostileShell, 0.0F, ch,
                e -> e instanceof LivingEntity
                        && !isFriendlyOrImmune(direct, e, shooter, hostileShell, false)
                        && !NavalFactionPolicy.isExemptFromSplashDamage(e, shooter, hostileShell, weaponsFree),
                (target, dist) -> {
                    if (!canAffect.test(target)) return 0.0F;
                    float falloff = (float) (1.0 - 0.65 * (dist / radius));
                    if (dist > 0.25 && target != igniteOnHit && !hasClearBlastLine(level, direct, center, target)) {
                        falloff *= 0.25F;
                    }
                    float raw = (underwaterBonus && target.isInWater()) ? underwaterDamage
                            : (aerialBonus && target.getType().is(ModDamageTypes.AERIAL_TARGETS)) ? baseDamage * aerialMultiplier
                            : baseDamage;
                    return raw * falloff;
                },
                trackedIgnite,
                (igniteOnHit == null && !crossingVuln) ? null : (target, ctx) -> {
                    if (target == igniteOnHit && safeIgniteSeconds > 0.0F) {
                        if (!hostileShell) {
                            igniteOnHit.igniteForSeconds(safeIgniteSeconds);
                        } else if (ctx != null && ctx.actualPostDamage > 0.0F && !ctx.damageControlTriggered && igniteOnHit.isAlive()) {
                            applyHostileIgnition(level, igniteOnHit, safeIgniteSeconds);
                        }
                    }
                    if (crossingVuln && target instanceof LivingEntity living && living.isAlive() && level.getServer() != null) {
                        CoreTacticRuntime.applyCrossingTheTVulnerability(living, level.getServer().overworld().getGameTime());
                    }
                });
    }

    public static void applyHostileIgnition(Level level, LivingEntity target, float baseSeconds) {
        if (target == null || !target.isAlive() || !isPositiveFinite(baseSeconds)) return;
        int baseTicks = Math.max(1, Math.round(baseSeconds * 20.0F));
        int weatherTicks = com.lex0v0.piranport.content.campaign.SeaEnvironmentModifier.adjustFlammableDuration(level, baseTicks);
        var rationDc = target.getEffect(ModMobEffects.RATION_DAMAGE_CONTROL);
        if (rationDc != null) {
            weatherTicks = Math.max(5, (int) Math.round(weatherTicks
                    * com.lex0v0.piranport.content.effect.NavalRationMobEffect
                            .damageControlHazardMultiplier(rationDc.getAmplifier())));
        }
        float effectiveSeconds = Math.max(0.25F, weatherTicks / 20.0F);
        target.igniteForSeconds(effectiveSeconds);
    }

    public static boolean areChunksLoadedInRadius(Level level, Vec3 center, double radius) {
        if (!(level instanceof ServerLevel sl)) return true;
        int minCx = Mth.floor(center.x - radius) >> 4, maxCx = Mth.floor(center.x + radius) >> 4;
        int minCz = Mth.floor(center.z - radius) >> 4, maxCz = Mth.floor(center.z + radius) >> 4;
        var source = sl.getChunkSource();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (source.getChunkNow(cx, cz) == null) return false;
            }
        }
        return true;
    }

    private static void triggerBlockExplosion(Level level, Entity direct, @Nullable Entity shooter, Vec3 center,
                                              boolean enabled, float blockPower, ExplosionDamageCalculator calculator) {
        if (!enabled || !EventHooks.canEntityGrief(level, shooter != null ? shooter : direct)) return;
        if (!areChunksLoadedInRadius(level, center, blockPower * 2.0 + 1.0)) return;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_EXPLOSION, direct, shooter);
        level.explode(direct, source, calculator, center.x, center.y, center.z, blockPower, false, Level.ExplosionInteraction.TNT);
    }

    public static void triggerOptionalMissileTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                              Vec3 center, float radius) {
        triggerOptionalMissileTerrainExplosion(level, direct, shooter, center, radius,
                Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get());
    }

    public static void triggerOptionalMissileTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                              Vec3 center, float radius, boolean allowTerrainDestruction) {
        triggerBlockExplosion(level, direct, shooter, center, allowTerrainDestruction,
                Math.clamp(radius * 0.55F, 0.8F, 2.2F), BLOCK_ONLY_CALCULATOR);
    }

    public static void triggerOptionalUnderwaterTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                                 Vec3 center, float radius) {
        triggerBlockExplosion(level, direct, shooter, center, Config.SHELL_TERRAIN_DESTRUCTION.get(),
                Math.clamp(radius * 0.75F, 1.2F, 2.8F), UNDERWATER_BLOCK_ONLY_CALCULATOR);
    }

    public static void triggerOptionalTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                       Vec3 center, float radius, boolean inWater) {
        triggerBlockExplosion(level, direct, shooter, center, !inWater && Config.SHELL_TERRAIN_DESTRUCTION.get(),
                Math.clamp(radius * 0.55F, 0.8F, 2.5F), BLOCK_ONLY_CALCULATOR);
    }
}
