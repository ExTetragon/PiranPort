package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.rigging.PlayerRiggingSurvivalController;
import com.lex0v0.piranport.domain.combat.TorpedoBallisticsMath;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModMobEffects;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

// 舰炮与深弹共用伤害结算工具：负责友伤过滤、PVP 倍率、碰撞箱测距溅射、瞬态 AP 穿甲与无二次伤人的纯破块爆炸。
public final class NavalCombatDamage {
    private static final class ApContext {
        final LivingEntity target;
        final DamageSource source;
        final float armorIgnore;
        float actualPostDamage;
        boolean damageControlTriggered;

        ApContext(LivingEntity target, DamageSource source, float armorIgnore) {
            this.target = target;
            this.source = source;
            this.armorIgnore = armorIgnore;
        }
    }

    private static final ThreadLocal<java.util.ArrayDeque<ApContext>> ACTIVE_AP_STACK =
            ThreadLocal.withInitial(java.util.ArrayDeque::new);

    // 仅当受击实体与本次 DamageSource 完全匹配时返回 AP 穿甲比例，杜绝同线程嵌套伤害串用。
    public static float activeArmorIgnore(LivingEntity target, DamageSource source) {
        if (target == null || source == null) return 0.0F;
        for (ApContext ctx : ACTIVE_AP_STACK.get()) {
            if (ctx.target == target && ctx.source == source) {
                return ctx.armorIgnore;
            }
        }
        return 0.0F;
    }

    // 记录本次匹配伤害最终穿透护甲与吸收盾后的真实扣血量，供鱼雷进水门槛判定（全吸收不挂进水）。
    public static void recordPostDamage(LivingEntity target, DamageSource source, float actualDamage) {
        if (target == null || source == null || actualDamage <= 0.0F) return;
        for (ApContext ctx : ACTIVE_AP_STACK.get()) {
            if (ctx.target == target && ctx.source == source) {
                ctx.actualPostDamage += actualDamage;
                return;
            }
        }
    }

    // 标记本次致死伤害已触发损管免死，避免同一枚鱼雷在 hurt() 返回后立即重挂进水。
    public static void markDamageControlTriggered(LivingEntity target, DamageSource source) {
        if (target == null || source == null) return;
        for (ApContext ctx : ACTIVE_AP_STACK.get()) {
            if (ctx.target == target && ctx.source == source) {
                ctx.damageControlTriggered = true;
                return;
            }
        }
    }

    // 在 LivingIncomingDamageEvent 直接向本次 DamageContainer 绑定护甲减免覆写，绝不修改目标共享 Attributes.ARMOR。
    public static void attachArmorPenetrationModifier(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        float armorIgnore = activeArmorIgnore(target, source);
        if (armorIgnore <= 0.001F || source.is(DamageTypeTags.BYPASSES_ARMOR)) return;
        event.getContainer().addModifier(DamageContainer.Reduction.ARMOR, (container, vanillaReduction) -> {
            if (vanillaReduction <= 0.0F) return 0.0F;
            float preArmor = container.getNewDamage();
            if (preArmor <= 0.0F) return 0.0F;
            float armor = (float) target.getArmorValue();
            float toughness = (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            float apAfter = CombatRules.getDamageAfterAbsorb(
                    target, preArmor, source, armor * (1.0F - armorIgnore), toughness);
            return Math.clamp(preArmor - apAfter, 0.0F, preArmor);
        });
    }

    // 仅处理地形方块破坏，不重复对实体造成爆炸伤害或击退。
    public static final ExplosionDamageCalculator BLOCK_ONLY_CALCULATOR = new ExplosionDamageCalculator() {
        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
            return false;
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return 0.0F;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            return 0.0F;
        }
    };

    // 水下鱼雷撞底地形破坏计算器：穿透水体抗爆性以允许开启破块时炸碎海底低抗性方块，严守基岩/黑曜石抗爆且绝不二次伤人。
    public static final ExplosionDamageCalculator UNDERWATER_BLOCK_ONLY_CALCULATOR = new ExplosionDamageCalculator() {
        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
            return false;
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return 0.0F;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            return 0.0F;
        }

        @Override
        public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter reader, BlockPos pos,
                                                           BlockState state, FluidState fluid) {
            if (!fluid.isEmpty() && state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(reader, pos).isEmpty()) {
                return Optional.of(0.0F);
            }
            return super.getBlockExplosionResistance(explosion, reader, pos, state, fluid);
        }

        @Override
        public boolean shouldBlockExplode(Explosion explosion, BlockGetter reader, BlockPos pos, BlockState state, float power) {
            if (state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(reader, pos).isEmpty()) {
                return false;
            }
            return super.shouldBlockExplode(explosion, reader, pos, state, power);
        }
    };

    private NavalCombatDamage() {}

    public static @Nullable AbyssalFriendlyFireDecision evaluateFriendlyFire(
            @Nullable Level level, @Nullable Entity direct, @Nullable Entity shooter,
            Entity target, boolean hostile, boolean directHit) {
        if (!AbyssalFriendlyFirePolicy.isAbyssalFriendlyPair(shooter, target, hostile)) {
            return null;
        }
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
        if (target instanceof Player targetPlayer && shooter instanceof Player shooterPlayer) {
            if (!shooterPlayer.canHarmPlayer(targetPlayer)) return true;
        }
        if (target instanceof OwnableEntity ownable && shooter.getUUID().equals(ownable.getOwnerUUID())) {
            return true;
        }
        return false;
    }

    public static boolean isMobTargeting(Mob mob, @Nullable Entity shooter) {
        if (!(shooter instanceof LivingEntity living)) return false;
        if (mob.getTarget() == living) return true;
        var brain = mob.getBrain();
        return brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == living;
    }

    // 未对射手产生仇恨的中立生物（僵尸猪灵、末影人、穿金时的猪灵、白天蜘蛛及实现 NeutralMob 的模组生物）严禁被副炮主动惹恼。
    public static boolean isUnprovokedNeutral(Entity target, @Nullable Entity shooter) {
        if (target instanceof NeutralMob neutral) {
            boolean angry = shooter instanceof LivingEntity living && neutral.isAngryAt(living);
            boolean targeting = target instanceof Mob mob && isMobTargeting(mob, shooter);
            return !angry && !targeting;
        }
        if (target instanceof Piglin piglin) {
            return !isMobTargeting(piglin, shooter);
        }
        if (target instanceof Spider spider) {
            return spider.getLightLevelDependentMagicValue() >= 0.5F && !isMobTargeting(spider, shooter);
        }
        return false;
    }

    public static boolean isProtectedFromSecondaryFire(Entity target, @Nullable Entity shooter) {
        if (target instanceof NavalAircraftEntity aircraft) {
            return !aircraft.isHostileTo(shooter);
        }
        return target instanceof Player
                || target instanceof NavalTargetDummyEntity
                || target instanceof AerialTargetDummyEntity
                || target instanceof NavalTorpedoEntity
                || NavalFactionPolicy.isFriendlyOrNonCombatantNpc(target)
                || NavalFactionPolicy.isTamedFriendly(target, shooter)
                || isUnprovokedNeutral(target, shooter);
    }

    public enum AirTargetContext {
        SY1_SURFACE_LOCK,
        MK10_MANUAL,
        MK10_AUTO_INTERCEPT,
        CAP_INTERCEPT,
        EXERCISE
    }

    public static boolean isChunkLoaded(Level level, double x, double z) {
        if (!(level instanceof ServerLevel sl)) return true;
        return sl.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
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
                || (observer instanceof NavalMissileEntity obsMissile && obsMissile.isHostile())
                || (observer instanceof NavalShellEntity obsShell && obsShell.isHostile());
        if (missile.isHostile()) {
            return !observerAbyssal;
        }
        UUID missileOwnerUuid = missile.ownerUuid();
        if (missileOwnerUuid != null && missileOwnerUuid.equals(observer.getUUID())) return false;
        Entity owner = missile.getOwner();
        if (owner == null && missileOwnerUuid != null && missile.level() instanceof ServerLevel sl) {
            owner = sl.getEntity(missileOwnerUuid);
        }
        if (observer instanceof ServerPlayer obsSp && owner instanceof ServerPlayer shooterSp) {
            return isEligiblePvpPlayer(shooterSp, obsSp);
        }
        if (observerAbyssal) {
            return owner instanceof Player || !missile.isHostile();
        }
        return false;
    }

    // 统一空域目标资格过滤网：支持默认 IFF_SAFE 与轮盘 WEAPONS_FREE 自由交战双态。
    public static boolean isValidCombatAirTarget(Entity target, @Nullable Entity observer,
                                                 @Nullable UUID explicitLockUuid, AirTargetContext context) {
        return isValidCombatAirTarget(target, observer, explicitLockUuid, context, false);
    }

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
            return switch (context) {
                case MK10_MANUAL, CAP_INTERCEPT, EXERCISE -> aircraft.isHostileTo(observer);
                case SY1_SURFACE_LOCK, MK10_AUTO_INTERCEPT -> false;
            };
        }

        if (target instanceof AerialTargetDummyEntity) {
            return context != AirTargetContext.SY1_SURFACE_LOCK
                    && explicitLockUuid != null && target.getUUID().equals(explicitLockUuid);
        }
        if (target instanceof NavalTargetDummyEntity) {
            return context == AirTargetContext.SY1_SURFACE_LOCK
                    && explicitLockUuid != null && target.getUUID().equals(explicitLockUuid);
        }
        if (target instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractNavalSurfaceEntity) {
            return context == AirTargetContext.SY1_SURFACE_LOCK;
        }
        if (!(target instanceof LivingEntity living)) return false;
        if (target instanceof Player targetPlayer) {
            if (!(observer instanceof ServerPlayer shooterSp) || !isEligiblePvpPlayer(shooterSp, targetPlayer)) {
                return false;
            }
            if (context == AirTargetContext.SY1_SURFACE_LOCK) return true;
            return !targetPlayer.onGround() && !targetPlayer.isInWater();
        }
        if (!weaponsFree && NavalFactionPolicy.isProtectedFriendlyFor(target, observer, false)) {
            return false;
        }
        if (!weaponsFree && isFriendlyOrImmune(target, observer, false)) return false;
        if (context == AirTargetContext.CAP_INTERCEPT) {
            if (target instanceof Bee || target instanceof Bat || target instanceof Parrot || target instanceof Allay) {
                return false;
            }
            if (isUnprovokedNeutral(target, observer)) return false;
            if (living.isInWater() || !(target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE))) return false;
        }
        if (context == AirTargetContext.SY1_SURFACE_LOCK) {
            if (weaponsFree) return true;
            if (explicitLockUuid != null && target.getUUID().equals(explicitLockUuid)) return true;
            if (target instanceof Bee || target instanceof Bat || target instanceof Parrot || target instanceof Allay) return false;
            if (isUnprovokedNeutral(target, observer)) return false;
            return target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)
                    || (target instanceof Mob mob && isMobTargeting(mob, observer));
        }
        // MK10_MANUAL / EXERCISE：对空导弹严守空中高度边界（绝不抢打地面目标）；IFF_SAFE 下过滤蜜蜂/蝙蝠/鹦鹉/悦灵，WEAPONS_FREE 下放开任意空中生物。
        if (target instanceof Bee || target instanceof Bat || target instanceof Parrot || target instanceof Allay) {
            return weaponsFree;
        }
        if (living.isInWater()) return false;
        if (!weaponsFree) {
            if (isUnprovokedNeutral(target, observer)) return false;
            if (!(target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE))) return false;
        }
        if (target.getType().is(ModDamageTypes.AERIAL_TARGETS)) {
            return true;
        }
        if (living.onGround()) return false;
        return living.level().noCollision(living, living.getBoundingBox().move(0.0, -1.25, 0.0));
    }

    // 反舰导弹在轨实体直撞/近炸白名单：统一经由 NavalFactionPolicy，支持 IFF_SAFE 无损穿透与 WEAPONS_FREE 自由打击。
    public static boolean isValidAntiShipMissileImpactTarget(Entity target, @Nullable Entity owner,
                                                             @Nullable UUID authorizedDummyUuid, boolean hostile) {
        return isValidAntiShipMissileImpactTarget(target, owner, authorizedDummyUuid, hostile, false);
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
                || target instanceof AerialTargetDummyEntity) {
            return false;
        }
        if (owner != null && target.getUUID().equals(owner.getUUID())) {
            return false;
        }
        if (!weaponsFree && owner != null && owner.isAlliedTo(target)) {
            return false;
        }
        if (target instanceof NavalTargetDummyEntity) {
            return !hostile && authorizedDummyUuid != null && target.getUUID().equals(authorizedDummyUuid);
        }
        if (!(target instanceof LivingEntity)) return false;
        if (NavalFactionPolicy.isExemptFromProjectileOrProximity(target, owner, hostile, weaponsFree)) {
            return false;
        }
        if (!weaponsFree && isFriendlyOrImmune(direct, target, owner, hostile, true)) return false;
        if (hostile) {
            if (target instanceof Player targetPlayer) {
                return !targetPlayer.isCreative() && !targetPlayer.isSpectator();
            }
            return target.getType().is(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS)
                    || !(target instanceof Animal || target instanceof WaterAnimal || target instanceof AmbientCreature);
        }
        if (target instanceof Player targetPlayer) {
            return owner instanceof ServerPlayer shooterSp && isEligiblePvpPlayer(shooterSp, targetPlayer);
        }
        if (weaponsFree) return true;
        if (authorizedDummyUuid != null && target.getUUID().equals(authorizedDummyUuid)) return true;
        if (target instanceof Bee || target instanceof Bat || target instanceof Parrot || target instanceof Allay) {
            return false;
        }
        if (isUnprovokedNeutral(target, owner)) return false;
        return target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)
                || (target instanceof Mob mob && isMobTargeting(mob, owner));
    }

    public static boolean isEligibleTorpedoTarget(Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit) {
        return isEligibleTorpedoTarget(target, owner, explicitLockUuid, lockedWasExplicit, false, false);
    }

    public static boolean isEligibleTorpedoTarget(Entity target, @Nullable Entity owner,
                                                  @Nullable UUID explicitLockUuid, boolean lockedWasExplicit,
                                                  boolean hostile) {
        return isEligibleTorpedoTarget(target, owner, explicitLockUuid, lockedWasExplicit, hostile, false);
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
        // 统一先走阵营穿透门禁：修复原版敌方鱼雷分支先于村民/友好 NPC 保护返回的缺陷。
        if (directHit
                ? NavalFactionPolicy.isExemptFromProjectileOrProximity(target, owner, hostile, weaponsFree)
                : NavalFactionPolicy.isExemptFromSplashDamage(target, owner, hostile, weaponsFree)) {
            return false;
        }
        if (hostile) {
            if (target instanceof NavalTargetDummyEntity) return false;
            if (isFriendlyOrImmune(direct, target, owner, true, directHit)) return false;
            if (target instanceof Player targetPlayer) {
                return !targetPlayer.isCreative() && !targetPlayer.isSpectator();
            }
            return target instanceof LivingEntity
                    && (target.getType().is(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS)
                    || !(target instanceof Animal || target instanceof WaterAnimal || target instanceof AmbientCreature));
        }
        if (target instanceof NavalTargetDummyEntity) {
            return lockedWasExplicit && explicitLockUuid != null && target.getUUID().equals(explicitLockUuid);
        }
        if (target instanceof Player targetPlayer) {
            return owner instanceof ServerPlayer shooterSp && isEligiblePvpPlayer(shooterSp, targetPlayer);
        }
        if (weaponsFree) {
            return target instanceof LivingEntity;
        }
        if (isFriendlyOrImmune(target, owner)) return false;
        if (lockedWasExplicit && explicitLockUuid != null && target.getUUID().equals(explicitLockUuid)) {
            return target instanceof LivingEntity;
        }
        if (target.getType().is(ModDamageTypes.SENSOR_IGNORED_ENTITIES)) return false;
        MobCategory cat = target.getType().getCategory();
        if (cat == MobCategory.WATER_AMBIENT || cat == MobCategory.AMBIENT) return false;
        if (isUnprovokedNeutral(target, owner)) return false;
        if (target instanceof Enemy || target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)) return true;
        return target instanceof Mob mob && isMobTargeting(mob, owner);
    }

    // 统一无加载区块线段预检（2D 区块 DDA）：防止高速弹体与长距射线跨边界触发服务端同步强载。
    public static boolean isSegmentLoaded(Level level, Vec3 start, Vec3 end) {
        if (!(level instanceof ServerLevel sl)) return true;
        var source = sl.getChunkSource();
        return com.lex0v0.piranport.domain.combat.ZoomBallisticsMath.allTraversedChunksMatch(
                start.x, start.z, end.x, end.z,
                (cx, cz) -> source.getChunkNow(cx, cz) != null);
    }

    // 保留真正的线段与碰撞箱交点；原版此路径的实体命中默认用实体坐标。
    static HitResult traceImpact(Entity projectile, Predicate<Entity> canHit) {
        return traceImpactSegment(projectile, projectile.position(), projectile.getDeltaMovement(), canHit);
    }

    public static HitResult traceImpactSegment(Entity projectile, Vec3 start, Vec3 motion, Predicate<Entity> canHit) {
        Vec3 targetEnd = start.add(motion);
        if (!isSegmentLoaded(projectile.level(), start, targetEnd)) {
            return net.minecraft.world.phys.BlockHitResult.miss(
                    targetEnd, net.minecraft.core.Direction.UP, BlockPos.containing(targetEnd));
        }
        HitResult block = projectile.level().clip(new ClipContext(
                start, targetEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        Vec3 end = block.getLocation();
        HitResult first = block;
        double nearest = start.distanceToSqr(end);
        AABB sweptBox = projectile.getBoundingBox()
                .move(start.subtract(projectile.position()))
                .expandTowards(motion)
                .inflate(1.0);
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
        var fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && point.y < pos.getY() + fluid.getHeight(level, pos);
    }

    // 仅在射手与目标同为玩家时应用 PVP 倍率；深海敌弹独立应用 PVE 伤害倍率，互不污染。
    public static float applyCombatMultiplier(@Nullable Entity shooter, Entity target, float rawDamage, boolean hostileShell) {
        if (rawDamage <= 0.0F) return 0.0F;
        if (hostileShell) {
            return rawDamage * Config.ABYSSAL_DAMAGE_MULTIPLIER.get().floatValue();
        }
        if (target instanceof Player) {
            // 玩家弹的射手离线或换维度时，无法验证 PvP / 队伍权限。
            if (shooter == null) return 0.0F;
            if (shooter instanceof Player) return rawDamage * Config.PVP_DAMAGE_MULTIPLIER.get().floatValue();
        }
        return rawDamage;
    }

    // 计算点到目标碰撞箱的最短欧氏距离，确保命中高大实体表面时距离为 0 并吃满伤害。
    public static double distanceToHitbox(Entity target, Vec3 center) {
        AABB box = target.getBoundingBox();
        double cx = Math.clamp(center.x, box.minX, box.maxX);
        double cy = Math.clamp(center.y, box.minY, box.maxY);
        double cz = Math.clamp(center.z, box.minZ, box.maxZ);
        double dx = center.x - cx;
        double dy = center.y - cy;
        double dz = center.z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // 检查两点之间是否存在实心方块遮挡（严格校验线段经过区块已加载，绝不触发同步强载）。
    public static boolean hasClearBlockLine(Level level, Entity direct, Vec3 origin, Vec3 target) {
        if (!isSegmentLoaded(level, origin, target)) {
            return false;
        }
        HitResult clip = level.clip(new ClipContext(
                origin, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, direct));
        return clip.getType() != HitResult.Type.BLOCK;
    }

    // 检查爆心到目标质心之间是否存在实心方块遮挡（沿射线微推 0.1 格离开碰撞表面，防开阔地面误判自遮挡）。
    public static boolean hasClearBlastLine(Level level, Entity direct, Vec3 origin, Entity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 delta = center.subtract(origin);
        double distSqr = delta.lengthSqr();
        if (distSqr < 0.25) return true;
        if (!isSegmentLoaded(level, origin, center)) {
            return false;
        }
        Vec3 start = origin.add(delta.scale(0.1 / Math.sqrt(distSqr)));
        HitResult clip = level.clip(new ClipContext(
                start, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, direct));
        return clip.getType() != HitResult.Type.BLOCK;
    }

    // 结算 AP 穿甲直击：仅将 (target, source, armorIgnore) 压栈供本次 DamageContainer 消费，零共享属性改动。
    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore) {
        return hurtWithArmorPenetration(level, direct, shooter, target, damage, armorIgnore, false);
    }

    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore, boolean hostile) {
        return hurtWithCustomArmorPenetration(level, direct, shooter, target, damage, armorIgnore,
                ModDamageTypes.NAVAL_SHELL, hostile, RiggingHitFeedbackPayload.HIT_AP_PENETRATION);
    }

    // 结算导弹直击/近炸命中：严格使用 NAVAL_MISSILE 独立伤害类型，并同时应用 PVP/PVE 倍率与抗冲击层穿透。
    public static boolean hurtWithMissileDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, float armorIgnore, boolean hostile) {
        return hurtWithCustomArmorPenetration(level, direct, shooter, target, damage, armorIgnore,
                ModDamageTypes.NAVAL_MISSILE, hostile,
                armorIgnore > 0.001F ? RiggingHitFeedbackPayload.HIT_AP_PENETRATION : RiggingHitFeedbackPayload.HIT_NORMAL);
    }

    // 结算舰载机空战/扫射直击命中：使用 NAVAL_AIRCRAFT 基础伤害（0.0F 穿甲、走正常护甲与抗冲击层减伤、接入 PVP/PVE 倍率）。
    public static boolean hurtWithAircraftDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                 Entity target, float damage, boolean hostile) {
        return hurtWithCustomArmorPenetration(level, direct, shooter, target, damage, 0.0F,
                ModDamageTypes.NAVAL_AIRCRAFT, hostile, RiggingHitFeedbackPayload.HIT_NORMAL);
    }

    // 结算轰炸机与深海袭击机的清晰视线地面航空高爆弹溅射（永不破块，隔离友方与未显式授权标靶）。
    public static int applyAircraftBombSplash(Level level, Entity direct, @Nullable Entity shooter,
                                              Vec3 center, float radius, float baseDamage,
                                              @Nullable UUID authorizedDummyUuid, boolean hostile) {
        if (radius <= 0.05F || baseDamage <= 0.0F) return 0;
        AABB search = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<Entity> targets = level.getEntities(direct, search, e -> {
            if (!(e instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) return false;
            if (living instanceof AerialTargetDummyEntity) return false;
            if (living instanceof NavalTargetDummyEntity) {
                return !hostile && authorizedDummyUuid != null && living.getUUID().equals(authorizedDummyUuid);
            }
            if (isFriendlyOrImmune(direct, living, shooter, hostile, false)) return false;
            if (NavalFactionPolicy.isExemptFromSplashDamage(living, shooter, hostile, false)) return false;
            if (!hostile && isUnprovokedNeutral(living, shooter)) return false;
            return hasClearBlastLine(level, direct, center, living);
        });
        if (targets.isEmpty()) return 0;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_AIRCRAFT, direct, shooter);
        int hitCount = 0;
        boolean killedAny = false;
        float maxApplied = 0.0F;
        for (Entity target : targets) {
            double dist = distanceToHitbox(target, center);
            if (dist > radius) continue;
            float falloff = (float) Math.max(0.35, 1.0 - 0.55 * (dist / radius));
            float finalDmg = applyCombatMultiplier(shooter, target, baseDamage * falloff, hostile);
            AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostile, false);
            if (ff != null) {
                if (!ff.allowDamage()) continue;
                finalDmg *= ff.damageMultiplier();
            }
            if (finalDmg > 0.0F && target.hurt(source, finalDmg)) {
                hitCount++;
                maxApplied = Math.max(maxApplied, finalDmg);
                if (target instanceof LivingEntity living && living.isDeadOrDying()) {
                    killedAny = true;
                }
            }
        }
        if (!hostile && hitCount > 0 && shooter instanceof ServerPlayer sp) {
            PlayerRiggingNetworking.sendHitFeedback(sp,
                    killedAny ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_NORMAL,
                    maxApplied);
        }
        return hitCount;
    }

    private static boolean hurtWithCustomArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                          Entity target, float damage, float armorIgnore,
                                                          ResourceKey<DamageType> damageType, boolean hostile,
                                                          byte hitFeedbackKind) {
        // 舰载机实体直击统一委托 hurtAircraft 单次结算友伤与 PVE 倍率，杜绝双重相乘。
        if (target instanceof NavalAircraftEntity aircraft) {
            return aircraft.hurtAircraft(direct, shooter, damage, hostile);
        }
        if (isFriendlyOrImmune(direct, target, shooter, hostile, true)) return false;
        float finalDmg = applyCombatMultiplier(shooter, target, damage, hostile);
        AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostile, true);
        if (ff != null) {
            if (!ff.allowDamage()) return false;
            finalDmg *= ff.damageMultiplier();
        }
        if (finalDmg <= 0.0F) return false;
        DamageSource source = ModDamageTypes.source(level, damageType, direct, shooter);

        boolean hit;
        if (target instanceof LivingEntity living && armorIgnore > 0.001F) {
            ApContext ctx = new ApContext(living, source, Math.clamp(armorIgnore, 0.0F, 1.0F));
            var stack = ACTIVE_AP_STACK.get();
            stack.push(ctx);
            try {
                hit = living.hurt(source, finalDmg);
            } finally {
                stack.remove(ctx);
                if (stack.isEmpty()) ACTIVE_AP_STACK.remove();
            }
        } else {
            hit = target.hurt(source, finalDmg);
        }
        if (!hostile && hit && shooter instanceof ServerPlayer serverShooter) {
            boolean killed = target instanceof LivingEntity living && living.isDeadOrDying();
            byte kind = killed ? RiggingHitFeedbackPayload.HIT_KILL : hitFeedbackKind;
            PlayerRiggingNetworking.sendHitFeedback(serverShooter, kind, finalDmg);
        }
        return hit;
    }

    // 反舰导弹可选地形破坏：由发射瞬间冻结开关或 Config 控制，且严禁用于被拦截销毁的导弹。
    public static void triggerOptionalMissileTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                              Vec3 center, float radius) {
        triggerOptionalMissileTerrainExplosion(level, direct, shooter, center, radius,
                Config.ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION.get());
    }

    public static void triggerOptionalMissileTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                              Vec3 center, float radius, boolean allowTerrainDestruction) {
        if (!allowTerrainDestruction
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, shooter != null ? shooter : direct)) return;
        float blockPower = Math.clamp(radius * 0.55F, 0.8F, 2.2F);
        if (!areChunksLoadedInRadius(level, center, blockPower * 2.0 + 1.0)) {
            return;
        }
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_EXPLOSION, direct, shooter);
        level.explode(direct, source, BLOCK_ONLY_CALCULATOR, center.x, center.y, center.z,
                blockPower, false, Level.ExplosionInteraction.TNT);
    }

    // 结算鱼雷直击/水下近炸命中：现实水下爆破模型（50% 原版护甲穿透 + 50% 抗冲击层穿透），仅在实际扣血 > 0 且本击未触发损管免死时施加 1 级进水。
    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage) {
        return hurtWithTorpedoDirect(level, direct, shooter, target, damage, false);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, boolean hostile) {
        return hurtWithTorpedoDirect(level, direct, shooter, target, damage, hostile, 1.0);
    }

    public static boolean hurtWithTorpedoDirect(Level level, Entity direct, @Nullable Entity shooter,
                                                Entity target, float damage, boolean hostile,
                                                double floodingDurationMultiplier) {
        if (isFriendlyOrImmune(direct, target, shooter, hostile, true)) return false;
        float finalDmg = applyCombatMultiplier(shooter, target, damage, hostile);
        AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostile, true);
        if (ff != null) {
            if (!ff.allowDamage()) return false;
            finalDmg *= ff.damageMultiplier();
        }
        if (finalDmg <= 0.0F) return false;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_TORPEDO, direct, shooter);

        boolean hit;
        if (target instanceof LivingEntity living) {
            ApContext ctx = new ApContext(living, source, TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE);
            var stack = ACTIVE_AP_STACK.get();
            stack.push(ctx);
            try {
                hit = living.hurt(source, finalDmg);
            } finally {
                stack.remove(ctx);
                if (stack.isEmpty()) ACTIVE_AP_STACK.remove();
            }
            if (hit && living.isAlive() && ctx.actualPostDamage > 0.0F && !ctx.damageControlTriggered) {
                applyFloodingOnTorpedoHit(living, floodingDurationMultiplier);
            }
        } else {
            hit = target.hurt(source, finalDmg);
        }
        if (!hostile && hit && shooter instanceof ServerPlayer serverShooter) {
            boolean killed = target instanceof LivingEntity living && living.isDeadOrDying();
            byte kind = killed ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_AP_PENETRATION;
            PlayerRiggingNetworking.sendHitFeedback(serverShooter, kind, finalDmg);
        }
        return hit;
    }

    // 鱼雷有效命中后施加固定 1 级进水（只刷新不叠层），玩家首次生效时刻由生存总控登记供快修 6s 门槛判定。
    public static void applyFloodingOnTorpedoHit(LivingEntity target) {
        applyFloodingOnTorpedoHit(target, 1.0);
    }

    public static void applyFloodingOnTorpedoHit(LivingEntity target, double durationMultiplier) {
        if (target == null || !target.isAlive() || target.level().isClientSide) return;
        double mult = Double.isFinite(durationMultiplier) && durationMultiplier > 0.0 ? durationMultiplier : 1.0;
        int durationTicks = Math.max(40, (int) Math.round(Config.FLOODING_DURATION_SECONDS.get() * 20 * mult));
        boolean wasFlooded = target.hasEffect(ModMobEffects.FLOODING);
        target.addEffect(new MobEffectInstance(ModMobEffects.FLOODING, durationTicks, 0, false, true, true));
        if (target instanceof ServerPlayer serverPlayer && !wasFlooded) {
            PlayerRiggingSurvivalController.recordFloodingApplied(serverPlayer);
        }
    }

    // 鱼雷爆心水下溅射（不含直击主体，且溅射不附加进水状态），统一通过 canAffect 执行鱼雷保护名单与防强载门禁，隔实心墙按 0.25x 衰减。
    public static int applyTorpedoSplash(Level level, Entity direct, @Nullable Entity shooter,
                                         Vec3 center, float radius, float baseDamage,
                                         @Nullable Entity excludeDirectTarget, Predicate<Entity> canAffect) {
        return applyTorpedoSplash(level, direct, shooter, center, radius, baseDamage, excludeDirectTarget, canAffect, false);
    }

    public static int applyTorpedoSplash(Level level, Entity direct, @Nullable Entity shooter,
                                         Vec3 center, float radius, float baseDamage,
                                         @Nullable Entity excludeDirectTarget, Predicate<Entity> canAffect,
                                         boolean hostile) {
        if (radius <= 0.05F || baseDamage <= 0.0F) return 0;
        AABB search = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<Entity> targets = level.getEntities(direct, search,
                e -> e instanceof LivingEntity && e != excludeDirectTarget && canAffect.test(e));
        if (targets.isEmpty()) return 0;

        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_TORPEDO, direct, shooter);
        int hitCount = 0;
        boolean killedAny = false;
        float maxApplied = 0.0F;
        for (Entity target : targets) {
            if (!target.isInWater() && !isWaterAt(level, target.position().add(0.0, 0.2, 0.0))) continue;
            double dist = distanceToHitbox(target, center);
            if (dist > radius) continue;
            float ratio = (float) (TorpedoBallisticsMath.WATER_SPLASH_MAX_RATIO * (1.0 - 0.65 * (dist / radius)));
            if (dist > 0.25 && !hasClearBlastLine(level, direct, center, target)) {
                ratio *= 0.25F;
            }
            float finalDmg = applyCombatMultiplier(shooter, target, baseDamage * ratio, hostile);
            AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostile, false);
            if (ff != null) {
                if (!ff.allowDamage()) continue;
                finalDmg *= ff.damageMultiplier();
            }
            if (finalDmg <= 0.0F) continue;
            boolean hit;
            if (target instanceof LivingEntity living) {
                ApContext ctx = new ApContext(living, source, TorpedoBallisticsMath.TORPEDO_ARMOR_IGNORE);
                var stack = ACTIVE_AP_STACK.get();
                stack.push(ctx);
                try {
                    hit = living.hurt(source, finalDmg);
                } finally {
                    stack.remove(ctx);
                    if (stack.isEmpty()) ACTIVE_AP_STACK.remove();
                }
            } else {
                hit = target.hurt(source, finalDmg);
            }
            if (hit) {
                hitCount++;
                maxApplied = Math.max(maxApplied, finalDmg);
                if (target instanceof LivingEntity living && living.isDeadOrDying()) {
                    killedAny = true;
                }
            }
        }
        if (!hostile && hitCount > 0 && shooter instanceof ServerPlayer serverShooter) {
            byte kind = killedAny ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_NORMAL;
            PlayerRiggingNetworking.sendHitFeedback(serverShooter, kind, maxApplied);
        }
        return hitCount;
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

    // 鱼雷水下撞底/撞山丘时的可选地形破坏：与炮弹共用 shellTerrainDestruction 开关；爆炸前严格校验完整射线包络区块已加载，绝不触发同步强载。
    public static void triggerOptionalUnderwaterTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                                 Vec3 center, float radius) {
        if (!Config.SHELL_TERRAIN_DESTRUCTION.get()
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, shooter != null ? shooter : direct)) return;
        float blockPower = Math.clamp(radius * 0.75F, 1.2F, 2.8F);
        if (!areChunksLoadedInRadius(level, center, blockPower * 2.0 + 1.0)) {
            return;
        }
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_EXPLOSION, direct, shooter);
        level.explode(direct, source, UNDERWATER_BLOCK_ONLY_CALCULATOR, center.x, center.y, center.z,
                blockPower, false, Level.ExplosionInteraction.TNT);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit) {
        return applySplashDamage(level, direct, shooter, center, radius, baseDamage, damageType,
                aerialBonus, aerialMultiplier, underwaterBonus, underwaterDamage, canAffect, igniteOnHit, false);
    }

    // 按碰撞箱测距结算范围溅射伤害，支持区分空中/水下特攻倍率、深海敌弹独立 PVE 缩放及 IFF 交战保险。
    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        boolean hostileShell) {
        return applySplashDamage(level, direct, shooter, center, radius, baseDamage, damageType,
                aerialBonus, aerialMultiplier, underwaterBonus, underwaterDamage, canAffect, igniteOnHit,
                hostileShell, false);
    }

    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        boolean hostileShell, boolean weaponsFree) {
        if (radius <= 0.05F) return 0;
        AABB search = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<Entity> targets = level.getEntities(direct, search,
                e -> e instanceof LivingEntity
                        && !isFriendlyOrImmune(direct, e, shooter, hostileShell, false)
                        && !NavalFactionPolicy.isExemptFromSplashDamage(e, shooter, hostileShell, weaponsFree));
        if (targets.isEmpty()) return 0;

        DamageSource source = ModDamageTypes.source(level, damageType, direct, shooter);
        int hitCount = 0;
        boolean killedAny = false;
        float maxApplied = 0.0F;
        for (Entity target : targets) {
            double dist = distanceToHitbox(target, center);
            if (dist > radius || !canAffect.test(target)) continue;
            float falloff = (float) (1.0 - 0.65 * (dist / radius));
            // 非直击目标被实心方块墙体/甲板完全阻挡时，溅射伤害降至 25% 震荡伤，防止隔墙吃满伤。
            if (dist > 0.25 && target != igniteOnHit && !hasClearBlastLine(level, direct, center, target)) {
                falloff *= 0.25F;
            }
            float raw = baseDamage;
            if (underwaterBonus && target.isInWater()) {
                raw = underwaterDamage;
            } else if (aerialBonus && target.getType().is(ModDamageTypes.AERIAL_TARGETS)) {
                raw = baseDamage * aerialMultiplier;
            }
            float finalDmg = applyCombatMultiplier(shooter, target, raw * falloff, hostileShell);
            AbyssalFriendlyFireDecision ff = evaluateFriendlyFire(level, direct, shooter, target, hostileShell, false);
            if (ff != null) {
                if (!ff.allowDamage()) continue;
                finalDmg *= ff.damageMultiplier();
            }
            if (finalDmg > 0.0F && target.hurt(source, finalDmg)) {
                hitCount++;
                maxApplied = Math.max(maxApplied, finalDmg);
                if (target instanceof LivingEntity living && living.isDeadOrDying()) {
                    killedAny = true;
                }
                if (target == igniteOnHit) igniteOnHit.igniteForSeconds(3.0F);
                if (!hostileShell && direct instanceof NavalShellEntity shell
                        && shell.isCrossingTheTHeVulnerability()
                        && target instanceof LivingEntity living && living.isAlive()
                        && level.getServer() != null) {
                    com.lex0v0.piranport.rigging.CoreTacticRuntime.applyCrossingTheTVulnerability(
                            living, level.getServer().overworld().getGameTime());
                }
            }
        }
        if (!hostileShell && hitCount > 0 && shooter instanceof ServerPlayer serverShooter) {
            byte kind = killedAny ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_NORMAL;
            PlayerRiggingNetworking.sendHitFeedback(serverShooter, kind, maxApplied);
        }
        return hitCount;
    }

    // 仅在公共配置允许且未浸水时执行方块破坏爆炸，不触发二次实体伤害。
    public static void triggerOptionalTerrainExplosion(Level level, Entity direct, @Nullable Entity shooter,
                                                       Vec3 center, float radius, boolean inWater) {
        if (inWater || !Config.SHELL_TERRAIN_DESTRUCTION.get()
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, shooter != null ? shooter : direct)) return;
        float blockPower = Math.clamp(radius * 0.55F, 0.8F, 2.5F);
        if (!areChunksLoadedInRadius(level, center, blockPower * 2.0 + 1.0)) return;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_EXPLOSION, direct, shooter);
        level.explode(direct, source, BLOCK_ONLY_CALCULATOR, center.x, center.y, center.z,
                blockPower, false, Level.ExplosionInteraction.TNT);
    }
}
