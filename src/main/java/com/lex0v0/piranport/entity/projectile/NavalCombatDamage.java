package com.lex0v0.piranport.entity.projectile;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.registry.ModDamageTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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
import org.jetbrains.annotations.Nullable;

// 舰炮与深弹共用伤害结算工具：负责友伤过滤、PVP 倍率、碰撞箱测距溅射、瞬态 AP 穿甲与无二次伤人的纯破块爆炸。
public final class NavalCombatDamage {
    private static final AtomicLong AP_MODIFIER_SEQ = new AtomicLong();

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

    // 结算 AP 穿甲直击：临时扣除目标一定比例护甲并在 finally 立即移除修饰符，保证零残留。
    public static boolean hurtWithArmorPenetration(Level level, Entity direct, @Nullable Entity shooter,
                                                   Entity target, float damage, float armorIgnore) {
        if (isFriendlyOrImmune(target, shooter)) return false;
        float finalDmg = applyCombatMultiplier(shooter, target, damage, false);
        if (finalDmg <= 0.0F) return false;
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.NAVAL_SHELL, direct, shooter);

        if (target instanceof LivingEntity living && armorIgnore > 0.001F) {
            AttributeInstance armorAttr = living.getAttribute(Attributes.ARMOR);
            ResourceLocation modId = ResourceLocation.fromNamespaceAndPath(
                    PiranPort.MODID, "ap_pen_" + AP_MODIFIER_SEQ.incrementAndGet());
            boolean applied = false;
            if (armorAttr != null) {
                double currentArmor = living.getAttributeValue(Attributes.ARMOR);
                if (currentArmor > 0.0) {
                    armorAttr.addTransientModifier(new AttributeModifier(
                            modId, -currentArmor * Math.clamp(armorIgnore, 0.0F, 1.0F),
                            AttributeModifier.Operation.ADD_VALUE));
                    applied = true;
                }
            }
            try {
                return living.hurt(source, finalDmg);
            } finally {
                if (applied && armorAttr != null) {
                    armorAttr.removeModifier(modId);
                }
            }
        }
        return target.hurt(source, finalDmg);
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
        for (Entity target : targets) {
            double dist = distanceToHitbox(target, center);
            if (dist > radius || !canAffect.test(target)) continue;
            float falloff = (float) (1.0 - 0.65 * (dist / radius));
            float raw = baseDamage;
            if (underwaterBonus && target.isInWater()) {
                raw = underwaterDamage;
            } else if (aerialBonus && target.getType().is(ModDamageTypes.AERIAL_TARGETS)) {
                raw = baseDamage * aerialMultiplier;
            }
            float finalDmg = applyCombatMultiplier(shooter, target, raw * falloff, hostileShell);
            if (finalDmg > 0.0F && target.hurt(source, finalDmg)) {
                hitCount++;
                if (target == igniteOnHit) igniteOnHit.igniteForSeconds(3.0F);
            }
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
