package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.domain.npc.FactionDisposition;
import com.lex0v0.piranport.registry.ModDamageTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

// 全模组唯一 IFF 敌我识别与非战斗保护策略出口（ArchUnit R9 守护：严禁在战斗路径散写村民/NPC 类型特判）。
public final class NavalFactionPolicy {
    private NavalFactionPolicy() {}

    public static boolean isFriendlyOrNonCombatantNpc(Entity target) {
        if (target == null) return false;
        return target.getType().is(ModDamageTypes.FRIENDLY_NPCS)
                || target.getType().is(ModDamageTypes.NON_COMBATANT_NPCS)
                || target instanceof AbstractVillager
                || target instanceof IronGolem;
    }

    public static boolean isTamedFriendly(Entity target, @Nullable Entity observer) {
        if (!(target instanceof OwnableEntity ownable) || ownable.getOwnerUUID() == null) {
            return false;
        }
        if (observer == null) return true;
        if (observer.getUUID().equals(ownable.getOwnerUUID())) return true;
        return observer instanceof Player && !(observer instanceof ServerPlayer sp
                && target instanceof LivingEntity living && living.getTeam() != null
                && sp.getTeam() != null && sp.getTeam() != living.getTeam());
    }

    // 统一四级 IFF 判定：标签覆写 > 友方/非战斗 NPC > 玩家/宠物/靶船/敌舰 > 通用原版及第三方生物推导。
    public static FactionDisposition dispositionOf(Entity target, @Nullable Entity observer) {
        if (target == null) return FactionDisposition.NEUTRAL;
        if (target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)) {
            return FactionDisposition.HOSTILE;
        }
        if (observer != null && target == observer) {
            return FactionDisposition.FRIENDLY;
        }
        if (target.getType().is(ModDamageTypes.FRIENDLY_NPCS)
                || target instanceof AbstractVillager
                || target instanceof IronGolem) {
            return FactionDisposition.FRIENDLY;
        }
        if (target.getType().is(ModDamageTypes.NON_COMBATANT_NPCS)) {
            return FactionDisposition.NEUTRAL;
        }
        if (isTamedFriendly(target, observer)) {
            return FactionDisposition.FRIENDLY;
        }
        if (target instanceof Player targetPlayer) {
            if (observer instanceof ServerPlayer sp && NavalCombatDamage.isEligiblePvpPlayer(sp, targetPlayer)) {
                return FactionDisposition.HOSTILE;
            }
            return FactionDisposition.FRIENDLY;
        }
        if (target instanceof NavalTargetDummyEntity || target instanceof AerialTargetDummyEntity) {
            return FactionDisposition.HOSTILE;
        }
        if (target instanceof NavalAircraftEntity aircraft) {
            return aircraft.isHostileTo(observer) ? FactionDisposition.HOSTILE : FactionDisposition.FRIENDLY;
        }
        if (target.getType().is(ModDamageTypes.ABYSSAL_ENTITIES) || target instanceof Enemy) {
            return FactionDisposition.HOSTILE;
        }
        if (target instanceof Mob mob && NavalCombatDamage.isMobTargeting(mob, observer)) {
            return FactionDisposition.HOSTILE;
        }
        if (target instanceof NeutralMob || target instanceof Piglin) {
            return FactionDisposition.NEUTRAL;
        }
        if (target instanceof Animal || target instanceof WaterAnimal || target instanceof AmbientCreature) {
            return FactionDisposition.PASSIVE;
        }
        MobCategory cat = target.getType().getCategory();
        if (cat == MobCategory.CREATURE || cat == MobCategory.WATER_CREATURE
                || cat == MobCategory.WATER_AMBIENT || cat == MobCategory.AMBIENT
                || cat == MobCategory.AXOLOTLS || cat == MobCategory.UNDERGROUND_WATER_CREATURE) {
            return FactionDisposition.PASSIVE;
        }
        // 不实现 Enemy 且非动物的第三方生物（Boss/海怪/特殊 NPC）归入 NEUTRAL，避免漏扫。
        return FactionDisposition.NEUTRAL;
    }

    // 感知探测过滤：扩大至全部存活 LivingEntity，仅排除自身、旁观、隐身玩家与显式黑名单装饰实体。
    public static boolean isEligibleForAnySensor(ServerPlayer observer, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity == observer || entity.isSpectator()) return false;
        if (entity.getType().is(ModDamageTypes.SENSOR_IGNORED_ENTITIES)) return false;
        if (entity instanceof ServerPlayer other) {
            return !other.isCreative() && !other.isSpectator() && !other.isInvisibleTo(observer);
        }
        return true;
    }

    // 自动近防/自动反导/无锁舰载机索敌：严禁主动惹恼中立生物与友方 NPC，在 isMobTargeting 之前短路防反水。
    public static boolean canAutoTarget(Entity target, @Nullable Entity observer) {
        if (target == null || !target.isAlive() || target.isSpectator()) return false;
        if (observer != null && (target == observer || observer.isAlliedTo(target))) return false;
        if (isFriendlyOrNonCombatantNpc(target) || isTamedFriendly(target, observer)) return false;
        if (target instanceof Player
                || target instanceof EndCrystal
                || target instanceof NavalTargetDummyEntity
                || target instanceof AerialTargetDummyEntity
                || target instanceof NavalTorpedoEntity) {
            return false;
        }
        if (target instanceof NavalAircraftEntity aircraft) {
            return aircraft.isHostileTo(observer);
        }
        if (NavalCombatDamage.isUnprovokedNeutral(target, observer)) return false;
        if (target.getType().is(ModDamageTypes.IFF_FORCE_HOSTILE)) return true;
        if (target instanceof Enemy) return true;
        return target instanceof Mob mob && NavalCombatDamage.isMobTargeting(mob, observer);
    }

    // 末影水晶是主炮手动瞄准唯一支持的非生物实体。
    public static boolean isMainGunTargetType(Entity target) {
        return target instanceof LivingEntity || target instanceof EndCrystal;
    }

    // 手动火控锁定（鼠标中键）：IFF_SAFE 跳过友方与非战斗保护 NPC，玩家始终走 PvP 校验。
    public static boolean canManualLock(Entity target, ServerPlayer player, boolean weaponsFree) {
        if (!isMainGunTargetType(target) || !target.isAlive() || target.isSpectator() || target == player) return false;
        if (target instanceof EndCrystal && target.isInvulnerable()) return false;
        if (target instanceof Player targetPlayer) {
            return NavalCombatDamage.isEligiblePvpPlayer(player, targetPlayer);
        }
        if (weaponsFree) return true;
        if (isFriendlyOrNonCombatantNpc(target) || isTamedFriendly(target, player)) {
            return false;
        }
        return !NavalCombatDamage.isFriendlyOrImmune(target, player, false);
    }

    // IFF_SAFE 下是否属于受保护友军（WEAPONS_FREE 解除保险时返回 false，尊重沙盒打击自由）。
    public static boolean isProtectedFriendlyFor(Entity target, @Nullable Entity shooter, boolean weaponsFree) {
        if (target == null || weaponsFree) return false;
        if (isFriendlyOrNonCombatantNpc(target)) return true;
        return isTamedFriendly(target, shooter);
    }

    // 直击、近炸与溅射共用阵营保护。深海反击和敌对标签仍可命中，具体友伤倍率由伤害结算决定。
    public static boolean isExemptFromWeaponHit(
            Entity target, @Nullable Entity shooter, boolean hostile, boolean weaponsFree) {
        if (target == null) return true;
        if (hostile) {
            return isProtectedFromHostileFire(target, shooter);
        }
        return isProtectedFriendlyFor(target, shooter, weaponsFree);
    }

    private static boolean isProtectedFromHostileFire(Entity target, @Nullable Entity shooter) {
        if (target.getType().is(ModDamageTypes.ABYSSAL_HOSTILE_TARGETS)) {
            return false;
        }
        if (shooter instanceof Mob mob && mob.getTarget() == target) {
            return false;
        }
        return isFriendlyOrNonCombatantNpc(target);
    }
}
