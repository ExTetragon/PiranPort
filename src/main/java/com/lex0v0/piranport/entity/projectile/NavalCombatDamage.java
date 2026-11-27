package com.lex0v0.piranport.entity.projectile;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.network.PlayerRiggingNetworking;
import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.level.ClipContext;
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
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.npc.AbstractVillager;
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
    private record ApContext(LivingEntity target, DamageSource source, float armorIgnore) {}

    private static final ThreadLocal<java.util.ArrayDeque<ApContext>> ACTIVE_AP_STACK =
            ThreadLocal.withInitial(java.util.ArrayDeque::new);

    // 仅当受击实体与本次 DamageSource 完全匹配时返回 AP 穿甲比例，杜绝同线程嵌套伤害串用。
    public static float activeArmorIgnore(LivingEntity target, DamageSource source) {
        if (target == null || source == null) return 0.0F;
        for (ApContext ctx : ACTIVE_AP_STACK.get()) {
            if (ctx.target() == target && ctx.source() == source) {
                return ctx.armorIgnore();
            }
        }
        return 0.0F;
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

    private NavalCombatDamage() {}

    public static boolean isFriendlyOrImmune(Entity target, @Nullable Entity shooter) {
        return isFriendlyOrImmune(target, shooter, false);
    }

    public static boolean isFriendlyOrImmune(Entity target, @Nullable Entity shooter, boolean hostileShell) {
        if (target == null || !target.isAlive() || target.isSpectator()) return true;
        if (hostileShell && target.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)) return true;
        if (shooter == null) return false;
        if (target == shooter) return true;
        if (shooter.getType().is(ModDamageTypes.ABYSSAL_ENTITIES) && target.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)) {
            return true;
        }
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
        return target instanceof Player
                || target instanceof NavalTargetDummyEntity
                || target instanceof AbstractVillager
                || target instanceof IronGolem
                || (target instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null)
                || isUnprovokedNeutral(target, shooter);
    }

    // 保留真正的线段与碰撞箱交点；原版此路径的实体命中默认用实体坐标。
    static HitResult traceImpact(Entity projectile, Predicate<Entity> canHit) {
        Vec3 start = projectile.position();
        Vec3 motion = projectile.getDeltaMovement();
        HitResult block = projectile.level().clip(new ClipContext(
                start, start.add(motion), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        Vec3 end = block.getLocation();
        HitResult first = block;
        double nearest = start.distanceToSqr(end);
        for (Entity target : projectile.level().getEntities(projectile,
                projectile.getBoundingBox().expandTowards(motion).inflate(1.0), canHit)) {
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

    static boolean isWaterAt(Level level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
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

    public static float applyPvpMultiplier(@Nullable Entity shooter, Entity target, float rawDamage) {
        return applyCombatMultiplier(shooter, target, rawDamage, false);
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

    // 检查爆心到目标质心之间是否存在实心方块遮挡（沿射线微推 0.1 格离开碰撞表面，防开阔地面误判自遮挡）。
    public static boolean hasClearBlastLine(Level level, Entity direct, Vec3 origin, Entity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 delta = center.subtract(origin);
        double distSqr = delta.lengthSqr();
        if (distSqr < 0.25) return true;
        Vec3 start = origin.add(delta.scale(0.1 / Math.sqrt(distSqr)));
        HitResult clip = level.clip(new ClipContext(
                start, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, direct));
        return clip.getType() != HitResult.Type.BLOCK;
    }

    // 结算 AP 穿甲直击：仅将 (target, source, armorIgnore) 压栈供本次 DamageContainer 消费，零共享属性改动。
    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore) {
        if (isFriendlyOrImmune(target, shooter)) return false;
        float finalDmg = applyCombatMultiplier(shooter, target, damage, false);
        if (finalDmg <= 0.0F) return false;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_SHELL, direct, shooter);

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
        if (hit && shooter instanceof ServerPlayer serverShooter) {
            boolean killed = target instanceof LivingEntity living && living.isDeadOrDying();
            byte kind = killed ? RiggingHitFeedbackPayload.HIT_KILL : RiggingHitFeedbackPayload.HIT_AP_PENETRATION;
            PlayerRiggingNetworking.sendHitFeedback(serverShooter, kind, finalDmg);
        }
        return hit;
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

    // 按碰撞箱测距结算范围溅射伤害，支持区分空中/水下特攻倍率及深海敌弹独立 PVE 缩放。
    public static int applySplashDamage(Level level, Entity direct, @Nullable Entity shooter,
                                        Vec3 center, float radius, float baseDamage,
                                        ResourceKey<DamageType> damageType,
                                        boolean aerialBonus, float aerialMultiplier,
                                        boolean underwaterBonus, float underwaterDamage,
                                        Predicate<Entity> canAffect, @Nullable LivingEntity igniteOnHit,
                                        boolean hostileShell) {
        if (radius <= 0.05F) return 0;
        AABB search = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<Entity> targets = level.getEntities(direct, search,
                e -> e instanceof LivingEntity && !isFriendlyOrImmune(e, shooter, hostileShell));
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
            if (finalDmg > 0.0F && target.hurt(source, finalDmg)) {
                hitCount++;
                maxApplied = Math.max(maxApplied, finalDmg);
                if (target instanceof LivingEntity living && living.isDeadOrDying()) {
                    killedAny = true;
                }
                if (target == igniteOnHit) igniteOnHit.igniteForSeconds(3.0F);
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
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_EXPLOSION, direct, shooter);
        level.explode(direct, source, BLOCK_ONLY_CALCULATOR, center.x, center.y, center.z,
                blockPower, false, Level.ExplosionInteraction.TNT);
    }
}
