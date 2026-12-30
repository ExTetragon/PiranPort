package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.combat.MissileBallisticsMath;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl.Slot;
import com.lex0v0.piranport.content.entity.combat.ApSalvo;
import com.lex0v0.piranport.content.entity.combat.DepthChargeEntity;
import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.entity.combat.NavalMissileEntity;
import com.lex0v0.piranport.content.entity.combat.NavalShellEntity;
import com.lex0v0.piranport.content.entity.combat.NavalTorpedoEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalAaMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponAnchorKind;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.campaign.CampaignOminousAffix;
import com.lex0v0.piranport.domain.combat.BallisticFcsSolver;
import com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath;
import com.lex0v0.piranport.domain.combat.ShellType;
import com.lex0v0.piranport.util.ModLog;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海舰船统一 6 槽模块化武器运行时（主炮 / 副炮与防空 / 扇面鱼雷 / 声呐深弹 / 反舰与防空导弹），零逐 tick 动态集合分配。
public final class AbyssalWeaponRuntime {
    private int mainCooldownTicks;
    private int mainTelegraphRemaining;
    private int mainVolleyShotsRemaining;
    private boolean firstMainShot;
    private @Nullable ApSalvo mainApSalvo;
    private int mainVolleyStaggerTimer;
    private ShellType pendingMainShellType = ShellType.HE;
    private float pendingMainExtraDispersionDeg;
    private @Nullable Vec3 lockedAimPoint;

    private int secondarySurfaceCooldownTicks = 20;
    private int aaCooldownTicks = 15;
    private int aaScanCooldown;
    private @Nullable Entity cachedAirThreat;

    private int torpedoCooldownTicks = 60;
    private int torpedoTelegraphRemaining;
    private @Nullable Vec3 lockedTorpedoDirection;

    private int depthChargeCooldownTicks = 40;

    private int antiShipMissileCooldownTicks = 100;
    private int antiShipMissileTelegraphRemaining;
    private final List<UUID> activeAntiShipMissileUuids = new ArrayList<>(2);
    private int antiAirMissileCooldownTicks = 10;
    private int samScanCooldown;
    private @Nullable Entity cachedSamThreat;

    private int postTorpedoEvadeTicks;
    private float silentWolfpackAccelRemainder;

    public AbyssalWeaponRuntime(int initialMainCooldown, int initialTorpedoCooldown) {
        this.mainCooldownTicks = Math.max(0, initialMainCooldown);
        this.torpedoCooldownTicks = Math.max(0, initialTorpedoCooldown);
    }

    public @Nullable Vec3 lockedAimPoint() {
        return lockedAimPoint;
    }

    public int torpedoCooldownTicks() {
        return torpedoCooldownTicks;
    }

    public void setTorpedoCooldownTicks(int ticks) {
        this.torpedoCooldownTicks = Math.max(0, ticks);
    }

    public void accelerateTorpedoCooldownFromSilentWolfpack() {
        if (torpedoCooldownTicks <= 1) {
            silentWolfpackAccelRemainder = 0.0F;
            return;
        }
        silentWolfpackAccelRemainder += (1.0F / 0.85F) - 1.0F;
        if (silentWolfpackAccelRemainder >= 1.0F) {
            int drop = (int) silentWolfpackAccelRemainder;
            silentWolfpackAccelRemainder -= drop;
            torpedoCooldownTicks = Math.max(1, torpedoCooldownTicks - drop);
        }
    }

    private static int scaleAffixCooldown(AbstractAbyssalShipEntity owner, int baseTicks, float extraMult) {
        if (baseTicks <= 0) return 0;
        float mult = extraMult;
        if (owner.activeOminousAffix() == CampaignOminousAffix.ABYSSAL_OFFENSIVE) {
            mult *= 0.92F;
        }
        int floor = baseTicks >= 10 ? 10 : Math.min(4, baseTicks);
        return Math.max(floor, Math.round(baseTicks * mult));
    }

    public int postTorpedoEvadeTicks() {
        return postTorpedoEvadeTicks;
    }

    public boolean isAnyTelegraphActive() {
        return mainTelegraphRemaining > 0
                || torpedoTelegraphRemaining > 0
                || antiShipMissileTelegraphRemaining > 0;
    }

    public void resetCombatCycles(AbstractAbyssalShipEntity owner) {
        mainTelegraphRemaining = 0;
        mainVolleyShotsRemaining = 0;
        mainApSalvo = null;
        mainVolleyStaggerTimer = 0;
        pendingMainExtraDispersionDeg = 0.0F;
        owner.fireControl.cancel(Slot.MAIN);
        owner.fireControl.cancel(Slot.SECONDARY);
        owner.fireControl.cancel(Slot.TUBE);
        owner.fireControl.cancel(Slot.DEPTH);
        owner.fireControl.cancel(Slot.MISSILE);
        lockedAimPoint = null;
        torpedoTelegraphRemaining = 0;
        lockedTorpedoDirection = null;
        antiShipMissileTelegraphRemaining = 0;
        cachedAirThreat = null;
        cachedSamThreat = null;
        owner.setChargingSalvo(false);
    }

    // 旗舰阵亡进入 SHAKEN 失调期：打断未完成的协同主炮蓄力并略延后装填，保留基础近防与自保能力。
    public void onSquadShaken(AbstractAbyssalShipEntity owner) {
        if (mainTelegraphRemaining > 0) {
            owner.fireControl.cancel(Slot.MAIN);
            mainTelegraphRemaining = 0;
            lockedAimPoint = null;
            mainCooldownTicks = Math.max(mainCooldownTicks, 20);
        }
        owner.setChargingSalvo(isAnyTelegraphActive());
    }

    // 补给舰轻度后勤维护：按比例缩减正在冷却的主炮/鱼雷装填时间（绝不回血）。
    public boolean applyLogisticsCooldownTrim(float ratio) {
        if (!Float.isFinite(ratio) || ratio <= 0.0F) return false;
        boolean trimmed = false;
        if (mainCooldownTicks > 4) {
            int cut = Math.max(1, Math.round(mainCooldownTicks * ratio));
            mainCooldownTicks = Math.max(1, mainCooldownTicks - cut);
            trimmed = true;
        }
        if (torpedoCooldownTicks > 6) {
            int cut = Math.max(1, Math.round(torpedoCooldownTicks * ratio));
            torpedoCooldownTicks = Math.max(1, torpedoCooldownTicks - cut);
            trimmed = true;
        }
        return trimmed;
    }

    public int mainCooldownTicks() {
        return mainCooldownTicks;
    }

    public void setMainCooldownTicks(int ticks) {
        this.mainCooldownTicks = Math.max(0, ticks);
    }

    public int antiShipMissileCooldownTicks() {
        return antiShipMissileCooldownTicks;
    }

    public void setAntiShipMissileCooldownTicks(int ticks) {
        this.antiShipMissileCooldownTicks = Math.max(0, ticks);
    }

    public int aaCooldownTicks() {
        return aaCooldownTicks;
    }

    public void setAaCooldownTicks(int ticks) {
        this.aaCooldownTicks = Math.max(0, ticks);
    }

    public void tickPassiveCooldowns(ServerLevel sl) {
        if (mainCooldownTicks > 0) mainCooldownTicks--;
        if (secondarySurfaceCooldownTicks > 0) secondarySurfaceCooldownTicks--;
        if (aaCooldownTicks > 0) aaCooldownTicks--;
        if (torpedoCooldownTicks > 0) torpedoCooldownTicks--;
        if (depthChargeCooldownTicks > 0) depthChargeCooldownTicks--;
        if (antiShipMissileCooldownTicks > 0) antiShipMissileCooldownTicks--;
        if (antiAirMissileCooldownTicks > 0) antiAirMissileCooldownTicks--;
        if (postTorpedoEvadeTicks > 0) postTorpedoEvadeTicks--;

        if (!activeAntiShipMissileUuids.isEmpty()) {
            Iterator<UUID> it = activeAntiShipMissileUuids.iterator();
            while (it.hasNext()) {
                Entity ent = sl.getEntity(it.next());
                if (!(ent instanceof NavalMissileEntity m) || m.isTerminated()) {
                    it.remove();
                }
            }
        }
    }

    // 槽位 1：主炮。中继射击由调用方传入额外散布。
    public void tickMainBattery(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            Vec3 targetVelocity, AbyssalShipSpec spec,
            Function<Boolean, Vec3> muzzleProvider,
            @Nullable String logAction) {
        tickMainBattery(sl, owner, target, targetVelocity, spec, muzzleProvider, logAction, 0.0F);
    }

    public void tickMainBattery(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            Vec3 targetVelocity, AbyssalShipSpec spec,
            Function<Boolean, Vec3> muzzleProvider,
            @Nullable String logAction,
            float extraDispersionDeg) {
        AbyssalWeaponLoadout.MainBatterySpec main = spec.weapons().mainBattery();
        if (main == null) return;
        owner.fireControl.contact(sl, Slot.MAIN);
        if ((mainTelegraphRemaining > 0 || mainVolleyShotsRemaining > 0)
                && !owner.fireControl.advance(sl, Slot.MAIN, target)) {
            mainTelegraphRemaining = mainVolleyShotsRemaining = mainVolleyStaggerTimer = 0;
            mainApSalvo = null;
            lockedAimPoint = null;
            owner.setChargingSalvo(isAnyTelegraphActive());
        }

        if (mainTelegraphRemaining > 0) {
            mainTelegraphRemaining--;
            if (mainTelegraphRemaining % 3 == 0) {
                Vec3 left = muzzleProvider.apply(false);
                Vec3 right = muzzleProvider.apply(true);
                var particle = pendingMainShellType == ShellType.AP ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME;
                sl.sendParticles(particle, left.x, left.y, left.z, 2, 0.10, 0.10, 0.10, 0.02);
                sl.sendParticles(particle, right.x, right.y, right.z, 2, 0.10, 0.10, 0.10, 0.02);
            }
            if (mainTelegraphRemaining > 0) {
                owner.setChargingSalvo(true);
                return;
            }
            owner.setChargingSalvo(isAnyTelegraphActive());
            beginMainVolley(main);
        }

        if (mainVolleyShotsRemaining > 0) {
            if (mainVolleyStaggerTimer > 0 && --mainVolleyStaggerTimer > 0) return;
            fireMainShell(sl, owner, spec, main, muzzleProvider.apply((mainVolleyShotsRemaining & 1) == 1), logAction);
            mainVolleyShotsRemaining--;
            mainVolleyStaggerTimer = main.volleyStaggerTicks();
            if (mainVolleyShotsRemaining == 0) {
                lockedAimPoint = null;
            }
            return;
        }

        if (mainCooldownTicks > 0) return;
        double dist = owner.distanceTo(target);
        double effectiveMaxRange = extraDispersionDeg > 0.0F
                ? Math.max(main.maxRange(), spec.sightRange() * AbyssalFleetSquad.SHARED_CONTACT_RANGE)
                : main.maxRange();
        if (dist < main.minRange() || dist > effectiveMaxRange) return;

        Vec3 muzzle = muzzleProvider.apply(true);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double approxTicks = Math.clamp(muzzle.distanceTo(targetCenter) / Math.max(0.5, main.shellSpeed()), 2.0, 45.0);
        Vec3 aim = targetCenter.add(targetVelocity.scale(approxTicks * main.leadFactor()));
        var arc = BallisticFcsSolver.solveLowArcStatic(muzzle, aim, main.shellSpeed(), main.shellGravity());
        int flight = ticks(arc.solvable() ? arc.flightTicks() : approxTicks);
        if (!owner.fireControl.ready(sl, Slot.MAIN, target, main.telegraphTicks() + flight,
                main.volleySize(), Math.max(1, main.volleyStaggerTicks()), main.damage())) return;
        lockedAimPoint = aim;
        pendingMainShellType = selectMainShellType(main, target);
        pendingMainExtraDispersionDeg = Math.max(0.0F, extraDispersionDeg);
        mainCooldownTicks = scaleAffixCooldown(owner, main.fireIntervalTicks(), 1.0F);

        if (main.telegraphTicks() <= 0) {
            beginMainVolley(main);
            fireMainShell(sl, owner, spec, main, muzzleProvider.apply((mainVolleyShotsRemaining & 1) == 1), logAction);
            mainVolleyShotsRemaining--;
            mainVolleyStaggerTimer = main.volleyStaggerTicks();
            if (mainVolleyShotsRemaining == 0) lockedAimPoint = null;
        } else {
            mainTelegraphRemaining = main.telegraphTicks();
            owner.setChargingSalvo(true);
            float pitch = pendingMainShellType == ShellType.AP ? 0.62F : 0.78F;
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.95F, pitch);
        }
    }

    private static ShellType selectMainShellType(AbyssalWeaponLoadout.MainBatterySpec main, LivingEntity target) {
        return switch (main.ammoPolicy()) {
            case HE_ONLY -> ShellType.HE;
            case AP_ONLY -> ShellType.AP;
            case ADAPTIVE_HE_AP -> target.getArmorValue() >= main.adaptiveArmorThreshold() ? ShellType.AP : ShellType.HE;
        };
    }

    private void beginMainVolley(AbyssalWeaponLoadout.MainBatterySpec main) {
        mainVolleyShotsRemaining = main.volleySize();
        mainVolleyStaggerTimer = 0;
        firstMainShot = true;
        mainApSalvo = pendingMainShellType == ShellType.AP ? new ApSalvo(main.damage()) : null;
    }

    private void fireMainShell(
            ServerLevel sl, AbstractAbyssalShipEntity owner, AbyssalShipSpec spec,
            AbyssalWeaponLoadout.MainBatterySpec main, Vec3 muzzle, @Nullable String logAction) {
        boolean primary = firstMainShot;
        firstMainShot = false;
        if (lockedAimPoint == null) return;
        // 炮口净空防穿薄墙：若横向伸出的炮口越过薄栏杆/墙面或落入未就绪区块，回退至舰眼发射确保弹道严格受阻于掩体。
        Vec3 eye = owner.getEyePosition();
        Vec3 spawnOrigin = (NavalCombatDamage.isChunkLoaded(sl, muzzle.x, muzzle.z)
                && NavalCombatDamage.hasClearBlockLine(sl, owner, eye, muzzle))
                ? muzzle : eye;
        BallisticFcsSolver.SolveResult solved = BallisticFcsSolver.solveLowArcStatic(
                spawnOrigin, lockedAimPoint, main.shellSpeed(), main.shellGravity());
        Vec3 launchDir = solved.solvable() ? solved.launchDirection() : lockedAimPoint.subtract(spawnOrigin).normalize();
        float totalDispersion = (main.dispersionDeg() + pendingMainExtraDispersionDeg)
                * owner.consumeBigGunsDispersionMultiplier();
        Vec3 dispersed = BallisticFcsSolver.applyAngularDispersion(launchDir, totalDispersion, ThreadLocalRandom.current());
        ShellType type = pendingMainShellType == null ? ShellType.HE : pendingMainShellType;
        float apIgnore = type == ShellType.AP ? main.apArmorIgnore() : 0.0F;
        if (type == ShellType.AP && owner.activeOminousAffix() == CampaignOminousAffix.BIG_GUNS) {
            AbyssalHullClass hull = spec.hullClass();
            if (hull == AbyssalHullClass.HEAVY_CRUISER
                    || hull == AbyssalHullClass.BATTLECRUISER
                    || hull == AbyssalHullClass.BATTLESHIP) {
                apIgnore = Math.min(0.58F, apIgnore + 0.05F);
            }
        }
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, owner, spawnOrigin, dispersed, type,
                main.shellSpeed(), main.shellGravity(), main.damage(), main.splashRadius(),
                apIgnore, 0.5F, main.visualScale(),
                main.friendlyFire(), main.terrainDestruction().allowsConfigTerrainDestruction()
                        && (type == ShellType.AP || primary));
        if (mainApSalvo != null) shell.joinApSalvo(mainApSalvo);
        if (mainVolleyShotsRemaining == 1) mainApSalvo = null;
        boolean launched = sl.addFreshEntity(shell);
        owner.fireControl.resolve(Slot.MAIN, launched);
        if (launched) {
            owner.markWeaponFired(sl.getGameTime());
            var pType = type == ShellType.AP ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME;
            sl.sendParticles(pType, spawnOrigin.x, spawnOrigin.y, spawnOrigin.z, 6, 0.18, 0.18, 0.18, 0.05);
            sl.sendParticles(ParticleTypes.SMOKE, spawnOrigin.x, spawnOrigin.y, spawnOrigin.z, 5, 0.18, 0.18, 0.18, 0.025);
            var fireSound = main.damage() >= 22.0F
                    ? com.lex0v0.piranport.registry.ModSounds.GUN_FIRE_HEAVY.get()
                    : main.damage() >= 13.0F
                            ? com.lex0v0.piranport.registry.ModSounds.GUN_FIRE_MEDIUM.get()
                            : com.lex0v0.piranport.registry.ModSounds.GUN_FIRE_LIGHT.get();
            sl.playSound(null, spawnOrigin.x, spawnOrigin.y, spawnOrigin.z, fireSound,
                    SoundSource.HOSTILE, main.damage() >= 22.0F ? 1.25F : 1.0F, type == ShellType.AP ? 0.94F : 1.02F);
            if (logAction != null) {
                ModLog.debug(ModLog.Event.ABYSSAL_COMBAT, "action", logAction, "spec", spec.id(), "shell", type.name(), "id", owner.getId());
            }
        }
    }

    // 槽位 2A：近距离自卫副炮（给战列/航母防贴脸）。
    public boolean tickCloseDefenseSecondary(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            AbyssalWeaponLoadout.SecondaryAaSpec sec, Vec3 muzzle) {
        if (sec == null || !sec.hasSurfaceDefense() || secondarySurfaceCooldownTicks > 0) return false;
        double dist = owner.distanceTo(target);
        if (dist > sec.surfaceCloseRange()) return false;
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        var solved = BallisticFcsSolver.solveLowArcLead(
                muzzle, targetCenter, Vec3.ZERO, sec.surfaceShellSpeed(), 0.028F);
        if (!owner.fireControl.ready(sl, Slot.SECONDARY, target,
                ticks(solved.solvable() ? solved.flightTicks() : dist / sec.surfaceShellSpeed()), 1, 0, sec.surfaceDamage())) return false;
        Vec3 dir = solved.solvable() ? solved.launchDirection() : targetCenter.subtract(muzzle).normalize();
        NavalShellEntity shell = NavalShellEntity.createHostile(
                sl, owner, muzzle, dir, ShellType.HE,
                sec.surfaceShellSpeed(), 0.028F, sec.surfaceDamage(), sec.surfaceSplashRadius(),
                0.0F, 0.5F, 0.72F, sec.friendlyFire(), sec.terrainDestruction().allowsConfigTerrainDestruction());
        shell.markSurfaceSecondary();
        boolean launched = sl.addFreshEntity(shell);
        owner.fireControl.resolve(Slot.SECONDARY, launched);
        if (launched) {
            secondarySurfaceCooldownTicks = scaleAffixCooldown(owner, sec.surfaceCooldownTicks(), 1.0F);
            sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 5, 0.14, 0.14, 0.14, 0.04);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                    com.lex0v0.piranport.registry.ModSounds.GUN_FIRE_LIGHT.get(), SoundSource.HOSTILE, 0.80F, 1.10F);
            return true;
        }
        return false;
    }

    // 槽位 2B：防空副炮（AA 近炸弹幕或瞬发高炮破片，优先拦截玩家舰载机与可选反舰导弹）。
    public @Nullable Entity tickAntiAirSecondary(
            ServerLevel sl, AbstractAbyssalShipEntity owner,
            @Nullable AbyssalWeaponLoadout.SecondaryAaSpec sec, Vec3 muzzle) {
        if (sec == null || !sec.hasAntiAir()) return null;
        Entity airTarget = resolveAirThreat(sl, owner, muzzle, sec.aaRange(), true, sec.interceptMissiles(), true);
        if (airTarget == null) return null;
        owner.fireControl.contact(sl, Slot.AA);
        if (aaCooldownTicks > 0) return airTarget;

        Vec3 dst = airTarget.getBoundingBox().getCenter();
        float aaDamage = sec.aaDamage();
        if (airTarget instanceof NavalAircraftEntity plane) {
            int rankIndex = computePooledAaRankIndex(sl, owner, sec, plane);
            double aaDecay = owner.activeOminousAffix() == CampaignOminousAffix.AIR_PRESSURE
                    ? NavalSalvoAndArmorMath.AIR_PRESSURE_POOLED_AA_DECAY
                    : NavalSalvoAndArmorMath.DEFAULT_POOLED_AA_DECAY;
            aaDamage = (float) (aaDamage * NavalSalvoAndArmorMath.pooledAaDamageFactor(rankIndex, aaDecay));
        }
        int flight = sec.aaMode() == AbyssalAaMode.FLAK_BURST ? 0 : ticks(muzzle.distanceTo(dst) / 1.95);
        if (!interceptReady(sl, owner, Slot.AA, airTarget, flight, sec.aaRange(), aaDamage)) return airTarget;
        boolean launched = false;
        if (sec.aaMode() == AbyssalAaMode.FLAK_BURST) {
            launched = true;
            for (int i = 1; i <= 6; i++) {
                double t = i / 6.0;
                sl.sendParticles(ParticleTypes.SMOKE,
                        Mth.lerp(t, muzzle.x, dst.x), Mth.lerp(t, muzzle.y, dst.y), Mth.lerp(t, muzzle.z, dst.z),
                        1, 0.08, 0.08, 0.08, 0.0);
            }
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, dst.x, dst.y, dst.z, 6, 0.5, 0.5, 0.5, 0.03);
            sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 5, 0.15, 0.15, 0.15, 0.04);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                    com.lex0v0.piranport.registry.ModSounds.AA_FIRE.get(), SoundSource.HOSTILE, 0.95F, 0.95F);
            if (airTarget instanceof NavalAircraftEntity plane) {
                plane.hurtAircraft(null, owner, aaDamage, true);
            } else if (airTarget instanceof NavalMissileEntity missile) {
                if (missile.terminateOnce(NavalMissileEntity.TerminationCause.INTERCEPTED)) {
                    sl.sendParticles(ParticleTypes.EXPLOSION, dst.x, dst.y, dst.z, 2, 0.2, 0.2, 0.2, 0.02);
                }
            }
        } else if (sec.aaMode() == AbyssalAaMode.AA_SHELL) {
            float aaSpeed = 1.95F;
            double leadTicks = Math.clamp(muzzle.distanceTo(dst) / aaSpeed, 1.0, 22.0);
            Vec3 aimPos = dst.add(airTarget.getDeltaMovement().scale(leadTicks * 0.65));
            Vec3 dir = aimPos.subtract(muzzle);
            if (dir.lengthSqr() > 1.0E-4) {
                Vec3 dispersed = BallisticFcsSolver.applyAngularDispersion(dir.normalize(), 1.8F, ThreadLocalRandom.current());
                NavalShellEntity aaShell = NavalShellEntity.createHostile(
                        sl, owner, muzzle, dispersed, ShellType.AA,
                        aaSpeed, 0.012F, aaDamage, 1.5F,
                        0.0F, Math.max(2.0F, sec.aaProximityRadius()), 0.72F,
                        sec.friendlyFire(), false);
                aaShell.setCanInterceptMissiles(sec.interceptMissiles());
                launched = sl.addFreshEntity(aaShell);
                if (launched) {
                    sl.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.12, 0.12, 0.12, 0.02);
                    sl.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                            com.lex0v0.piranport.registry.ModSounds.AA_FIRE.get(), SoundSource.HOSTILE, 0.85F, 1.05F);
                }
            }
        }
        owner.fireControl.resolve(Slot.AA, launched);
        aaCooldownTicks = scaleAffixCooldown(owner, sec.aaCooldownTicks(), 1.0F);
        return airTarget;
    }

    static int ticks(double duration) {
        return Math.max(1, (int) Math.ceil(duration));
    }

    // Direct interception destroys a missile rather than dealing a fictitious amount of damage.
    private static boolean interceptReady(ServerLevel level, AbstractAbyssalShipEntity owner, Slot slot,
                                          Entity target, int flight, double range, float damage) {
        if (target instanceof NavalMissileEntity) {
            owner.fireControl.cancel(slot);
            return true;
        }
        int deadline = AbyssalFireControl.interceptDeadline(owner, target, range, flight);
        return owner.fireControl.ready(level, slot, target, flight, 1, 0, damage, deadline);
    }

    // 确定性多舰重叠防空顺位：按对同一机群射程内所有敌舰副炮 AA DPS 降序排名（零全局 Map 泄漏、零区块强载）。
    private static int computePooledAaRankIndex(ServerLevel sl, AbstractAbyssalShipEntity self,
                                                AbyssalWeaponLoadout.SecondaryAaSpec selfSec,
                                                NavalAircraftEntity plane) {
        double selfDps = selfSec.aaDamage() * 20.0 / Math.max(1, selfSec.aaCooldownTicks());
        double scanRadius = Math.max(64.0, selfSec.aaRange());
        Vec3 planePos = plane.position();
        AABB box = AABB.ofSize(planePos, scanRadius * 2.0, scanRadius * 2.0, scanRadius * 2.0);
        int higherCount = 0;
        UUID selfId = self.getUUID();
        for (AbstractAbyssalShipEntity other : sl.getEntitiesOfClass(AbstractAbyssalShipEntity.class, box,
                s -> s != self && s.isAlive() && !s.isRemoved())) {
            var otherSec = other.activeSpec().weapons().secondaryAa();
            if (otherSec == null || !otherSec.hasAntiAir()) continue;
            if (other.distanceToSqr(plane) > otherSec.aaRange() * otherSec.aaRange()) continue;
            double otherDps = otherSec.aaDamage() * 20.0 / Math.max(1, otherSec.aaCooldownTicks());
            if (otherDps > selfDps + 1.0E-6
                    || (Math.abs(otherDps - selfDps) <= 1.0E-6 && other.getUUID().compareTo(selfId) < 0)) {
                higherCount++;
            }
        }
        return higherCount;
    }

    // 槽位 3：扇面/单发鱼雷管（驱逐 / 雷巡 / 重巡 / 潜艇通用）。返回 true 表示本 tick 完成发射。
    public boolean tickTorpedoTube(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            Vec3 targetVelocity, @Nullable AbyssalWeaponLoadout.TorpedoTubeSpec tt,
            boolean launchedUnderwater, Vec3 muzzle) {
        if (tt == null) return false;
        owner.fireControl.contact(sl, Slot.TUBE);
        if (torpedoTelegraphRemaining > 0 && !owner.fireControl.advance(sl, Slot.TUBE, target)) {
            torpedoTelegraphRemaining = 0;
            lockedTorpedoDirection = null;
            owner.setChargingSalvo(isAnyTelegraphActive());
        }
        float torpedoAffixMult = owner.activeOminousAffix() == CampaignOminousAffix.NIGHT_TORPEDO ? 0.80F : 1.0F;
        if (torpedoTelegraphRemaining > 0) {
            torpedoTelegraphRemaining--;
            owner.setChargingSalvo(true);
            if (lockedTorpedoDirection != null && torpedoTelegraphRemaining % 4 == 0) {
                Vec3 bow = owner.position().add(lockedTorpedoDirection.x * 1.65, 0.30, lockedTorpedoDirection.z * 1.65);
                sl.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, bow.x, bow.y, bow.z, 8, 0.35, 0.12, 0.35, 0.08);
            }
            if (torpedoTelegraphRemaining == 0) {
                owner.setChargingSalvo(isAnyTelegraphActive());
                boolean fired = fireTorpedoSalvo(sl, owner, target, targetVelocity, tt, launchedUnderwater, muzzle, lockedTorpedoDirection);
                lockedTorpedoDirection = null;
                torpedoCooldownTicks = scaleAffixCooldown(owner, tt.cooldownTicks(), torpedoAffixMult);
                if (fired) postTorpedoEvadeTicks = 60;
                return fired;
            }
            return false;
        }
        if (torpedoCooldownTicks > 0) return false;
        if (!launchedUnderwater && !owner.isSurfaceFloating()) return false;
        if (launchedUnderwater && !owner.isInWater()) return false;
        if (tt.requireWaterTarget()
                && !target.isInWater()
                && !NavalCombatDamage.isWaterAt(sl, target.position().add(0.0, -0.45, 0.0))) {
            return false;
        }
        double dist = owner.distanceTo(target);
        if (dist < tt.minRange() || dist > tt.maxRange()) return false;

        double entry = launchedUnderwater ? 0.0 : Math.max(0.0, muzzle.y - owner.getY()) / 0.35;
        if (!owner.fireControl.ready(sl, Slot.TUBE, target, tt.telegraphTicks() + ticks(entry + dist / tt.waterSpeed()),
                tt.salvoCount(), 0, tt.damage())) return false;
        if (tt.telegraphTicks() <= 0) {
            boolean fired = fireTorpedoSalvo(sl, owner, target, targetVelocity, tt, launchedUnderwater, muzzle, null);
            torpedoCooldownTicks = scaleAffixCooldown(owner, tt.cooldownTicks(), torpedoAffixMult);
            if (fired) postTorpedoEvadeTicks = 60;
            return fired;
        }
        lockedTorpedoDirection = computeTorpedoBaseDirection(target, targetVelocity, tt, launchedUnderwater, muzzle);
        torpedoTelegraphRemaining = tt.telegraphTicks();
        owner.setChargingSalvo(true);
        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE,
                SoundSource.HOSTILE, 1.05F, 0.68F);
        return false;
    }

    private static @Nullable Vec3 computeTorpedoBaseDirection(
            LivingEntity target, Vec3 targetVelocity, AbyssalWeaponLoadout.TorpedoTubeSpec tt,
            boolean launchedUnderwater, Vec3 muzzle) {
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double approxTicks = Math.clamp(muzzle.distanceTo(targetCenter) / Math.max(0.45, tt.waterSpeed()), 4.0, 55.0);
        Vec3 leadTarget = tt.guided() ? targetCenter : targetCenter.add(targetVelocity.scale(approxTicks * 0.55));
        Vec3 baseVec = launchedUnderwater
                ? leadTarget.subtract(muzzle)
                : new Vec3(leadTarget.x - muzzle.x, -0.08, leadTarget.z - muzzle.z);
        return baseVec.lengthSqr() < 1.0E-4 ? null : baseVec.normalize();
    }

    private boolean fireTorpedoSalvo(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target, Vec3 targetVelocity,
            AbyssalWeaponLoadout.TorpedoTubeSpec tt, boolean launchedUnderwater, Vec3 muzzle,
            @Nullable Vec3 prelockedDir) {
        Vec3 baseDir = prelockedDir != null
                ? prelockedDir
                : computeTorpedoBaseDirection(target, targetVelocity, tt, launchedUnderwater, muzzle);
        if (baseDir == null) {
            owner.fireControl.cancel(Slot.TUBE);
            return false;
        }

        double floodingMult = tt.floodingDurationMult()
                * (owner.activeOminousAffix() == CampaignOminousAffix.NIGHT_TORPEDO ? 1.25 : 1.0);
        int count = Math.max(1, tt.salvoCount());
        boolean anySpawned = false;
        for (int i = 0; i < count; i++) {
            double angleDeg = count <= 1 ? 0.0
                    : -tt.spreadAngleDeg() * 0.5 + (tt.spreadAngleDeg() * i / (count - 1));
            Vec3 dir = baseDir.yRot((float) Math.toRadians(angleDeg));
            NavalTorpedoEntity torpedo = NavalTorpedoEntity.createHostile(
                    sl, owner, muzzle, dir,
                    tt.damage(), tt.waterSpeed(), launchedUnderwater, tt.guided(), target.getUUID(),
                    tt.maxWaterTicks(), floodingMult,
                    tt.friendlyFire(), tt.terrainDestruction().allowsConfigTerrainDestruction());
            boolean launched = sl.addFreshEntity(torpedo);
            owner.fireControl.resolve(Slot.TUBE, launched);
            anySpawned |= launched;
        }
        if (anySpawned) {
            owner.markWeaponFired(sl.getGameTime());
            if (launchedUnderwater) {
                sl.sendParticles(ParticleTypes.BUBBLE_POP, muzzle.x, muzzle.y, muzzle.z, 12, 0.4, 0.4, 0.4, 0.08);
                sl.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.HOSTILE, 0.95F, 0.86F);
            } else {
                sl.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        com.lex0v0.piranport.registry.ModSounds.TORPEDO_LAUNCH.get(), SoundSource.HOSTILE, 1.0F, 1.0F);
            }
        }
        return anySpawned;
    }

    // 槽位 4：反潜深水炸弹（目标处于水下/水中且进入反潜射程时抛投目标定深深弹）。
    public boolean tickDepthCharge(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            Vec3 targetVelocity, @Nullable AbyssalWeaponLoadout.AswSuiteSpec asw) {
        if (asw == null || !asw.hasDepthCharge() || depthChargeCooldownTicks > 0) return false;
        if (!target.isInWater() && !target.isUnderWater()
                && !NavalCombatDamage.isWaterAt(sl, target.position().add(0.0, 0.25, 0.0))) {
            return false;
        }
        double horizDist = Math.hypot(target.getX() - owner.getX(), target.getZ() - owner.getZ());
        if (horizDist > asw.depthChargeRange()) return false;

        Vec3 muzzle = owner.resolveMountPoint(AbyssalWeaponAnchorKind.DEPTH_CHARGE, owner.tickCount & 1);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        float launchSpeed = 1.15F;
        double approxAirTicks = Math.clamp(horizDist / launchSpeed, 2.0, 26.0);
        Vec3 predicted = targetCenter.add(targetVelocity.scale(approxAirTicks * 0.65));
        double targetFuseY = targetCenter.y;
        // 瞄准目标正上方水表入水点解算抛物线，保证 18–20 格全射程内深弹落入目标正上方并垂直沉降至定深起爆。
        Vec3 waterEntryAim = new Vec3(predicted.x, Math.max(owner.getY() + 0.1, targetCenter.y), predicted.z);
        var solved = BallisticFcsSolver.solveLowArcStatic(muzzle, waterEntryAim, launchSpeed, 0.050F);
        int flight = ticks(solved.solvable() ? solved.flightTicks() : approxAirTicks);
        int sinking = ticks((waterEntryAim.y - targetFuseY) / DepthChargeEntity.UNDERWATER_SINK_SPEED);
        float damage = target.isInWater() || NavalCombatDamage.isWaterAt(sl, targetCenter)
                ? asw.underwaterDamage() : asw.landDamage();
        if (!owner.fireControl.ready(sl, Slot.DEPTH, target, flight + sinking, 1, 0, damage)) return false;
        Vec3 launchDir;
        if (solved.solvable()) {
            launchDir = solved.launchDirection();
        } else {
            Vec3 horiz = new Vec3(waterEntryAim.x - muzzle.x, 0.0, waterEntryAim.z - muzzle.z);
            launchDir = horiz.lengthSqr() > 1.0E-4
                    ? new Vec3(horiz.normalize().x * 0.78, 0.62, horiz.normalize().z * 0.78).normalize()
                    : new Vec3(0.0, 0.62, 0.78).normalize();
        }
        DepthChargeEntity dc = DepthChargeEntity.createHostile(
                sl, owner, muzzle, launchDir, launchSpeed,
                asw.landDamage(), asw.underwaterDamage(), asw.landRadius(), asw.underwaterRadius(),
                targetFuseY, asw.friendlyFire(), asw.terrainDestruction().allowsConfigTerrainDestruction());
        boolean launched = sl.addFreshEntity(dc);
        owner.fireControl.resolve(Slot.DEPTH, launched);
        if (launched) {
            owner.markWeaponFired(sl.getGameTime());
            depthChargeCooldownTicks = scaleAffixCooldown(owner, asw.depthChargeCooldownTicks(), 1.0F);
            sl.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, 0.2, 0.2, 0.2, 0.03);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, com.lex0v0.piranport.registry.ModSounds.DEPTH_CHARGE_LAUNCH.get(), SoundSource.HOSTILE, 0.90F, 0.92F);
            return true;
        }
        return false;
    }

    // 槽位 5A：敌方反舰导弹（0.3.10 试点装配 bb_xi_elite，触发玩家 MAWS + MK-10 拦截闭环）。
    public boolean tickAntiShipMissile(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            @Nullable AbyssalWeaponLoadout.MissilePodSpec pod) {
        return tickAntiShipMissile(sl, owner, target, pod, -1);
    }

    public boolean tickAntiShipMissile(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            @Nullable AbyssalWeaponLoadout.MissilePodSpec pod, int salvoCountOverride) {
        if (pod == null || pod.antiShip() == null) return false;
        AbyssalWeaponLoadout.AntiShipMissileSpec asm = pod.antiShip();

        owner.fireControl.contact(sl, Slot.MISSILE);
        if (antiShipMissileTelegraphRemaining > 0 && !owner.fireControl.advance(sl, Slot.MISSILE, target)) {
            antiShipMissileTelegraphRemaining = 0;
            owner.setChargingSalvo(isAnyTelegraphActive());
        }
        float ashmAffixMult = owner.activeOminousAffix() == CampaignOminousAffix.MISSILE_SCREEN ? 0.82F : 1.0F;
        if (antiShipMissileTelegraphRemaining > 0) {
            antiShipMissileTelegraphRemaining--;
            owner.setChargingSalvo(true);
            if (antiShipMissileTelegraphRemaining % 4 == 0) {
                Vec3 teleOrigin = owner.resolveMountPoint(AbyssalWeaponAnchorKind.MISSILE, 0);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, teleOrigin.x, teleOrigin.y, teleOrigin.z,
                        4, 0.35, 0.15, 0.35, 0.03);
            }
            if (antiShipMissileTelegraphRemaining == 0) {
                owner.setChargingSalvo(isAnyTelegraphActive());
                boolean fired = fireAntiShipMissiles(sl, owner, target, asm, salvoCountOverride);
                antiShipMissileCooldownTicks = scaleAffixCooldown(owner, asm.cooldownTicks(), ashmAffixMult);
                return fired;
            }
            return false;
        }

        if (antiShipMissileCooldownTicks > 0 || activeAntiShipMissileUuids.size() >= asm.maxActive()) return false;
        double dist = owner.distanceTo(target);
        if (dist < asm.minRange() || dist > asm.maxRange()) return false;
        Vec3 origin = owner.resolveMountPoint(AbyssalWeaponAnchorKind.MISSILE, 0);
        if (!NavalCombatDamage.hasClearBlockLine(sl, owner, origin, origin.add(0.0, 4.0, 0.0))) return false;

        double terminal = Math.min(dist, MissileBallisticsMath.SY1_TERMINAL_DIVE_RANGE);
        int eta = asm.telegraphTicks() + MissileBallisticsMath.SY1_CLIMB_TICKS
                + ticks((dist - terminal) / MissileBallisticsMath.SY1_CRUISE_SPEED + terminal / MissileBallisticsMath.SY1_DIVE_SPEED);
        if (!owner.fireControl.ready(sl, Slot.MISSILE, target, eta, availableMissiles(asm, salvoCountOverride),
                0, asm.damage())) return false;
        if (asm.telegraphTicks() <= 0) {
            boolean fired = fireAntiShipMissiles(sl, owner, target, asm, salvoCountOverride);
            antiShipMissileCooldownTicks = scaleAffixCooldown(owner, asm.cooldownTicks(), ashmAffixMult);
            return fired;
        }
        antiShipMissileTelegraphRemaining = asm.telegraphTicks();
        owner.setChargingSalvo(true);
        sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.95F, 0.68F);
        return false;
    }

    private int availableMissiles(AbyssalWeaponLoadout.AntiShipMissileSpec asm, int override) {
        int requested = override > 0 ? Math.min(override, asm.salvoCount()) : asm.salvoCount();
        return Math.min(requested, Math.max(0, asm.maxActive() - activeAntiShipMissileUuids.size()));
    }

    private boolean fireAntiShipMissiles(
            ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
            AbyssalWeaponLoadout.AntiShipMissileSpec asm, int salvoCountOverride) {
        Vec3 origin = owner.resolveMountPoint(AbyssalWeaponAnchorKind.MISSILE, 0);
        Vec3 horiz = new Vec3(target.getX() - origin.x, 0.0, target.getZ() - origin.z);
        Vec3 baseHoriz = horiz.lengthSqr() > 1.0E-4 ? horiz.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 launchDir = new Vec3(baseHoriz.x * 0.45, 0.89, baseHoriz.z * 0.45).normalize();
        boolean spawnedAny = false;
        int shots = availableMissiles(asm, salvoCountOverride);
        for (int i = 0; i < shots; i++) {
            Vec3 offset = new Vec3(-baseHoriz.z * (i - (shots - 1) * 0.5) * 0.8, 0.0, baseHoriz.x * (i - (shots - 1) * 0.5) * 0.8);
            NavalMissileEntity m = NavalMissileEntity.createHostileAntiShip(
                    sl, owner, origin.add(offset), launchDir, target.getUUID(),
                    asm.damage(), asm.armorIgnore(), asm.friendlyFire(),
                    asm.terrainDestruction().allowsConfigTerrainDestruction(),
                    asm.submarineLaunch() && owner.isInWater());
            boolean launched = sl.addFreshEntity(m);
            owner.fireControl.resolve(Slot.MISSILE, launched);
            if (launched) {
                activeAntiShipMissileUuids.add(m.getUUID());
                spawnedAny = true;
            }
        }
        owner.fireControl.cancel(Slot.MISSILE);
        if (spawnedAny) {
            owner.markWeaponFired(sl.getGameTime());
            owner.notifyFlagshipAntiShipMissileFired();
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, origin.x, origin.y, origin.z, 12, 0.45, 0.25, 0.45, 0.04);
            sl.playSound(null, origin.x, origin.y, origin.z, com.lex0v0.piranport.registry.ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 1.15F, 0.88F);
        }
        return spawnedAny;
    }

    // 槽位 5B：敌方防空导弹 SAM（0.3.10 试点装配 turret_dual_ii，拦截玩家舰载机与 SY-1 反舰导弹）。
    public @Nullable Entity tickAntiAirMissile(
            ServerLevel sl, AbstractAbyssalShipEntity owner,
            @Nullable AbyssalWeaponLoadout.MissilePodSpec pod, Vec3 origin) {
        if (pod == null || pod.antiAir() == null) return null;
        AbyssalWeaponLoadout.AntiAirMissileSpec sam = pod.antiAir();
        Entity threat = resolveAirThreat(sl, owner, origin, sam.range(), sam.interceptAircraft(), sam.interceptMissiles(), false);
        if (threat == null) return null;
        owner.fireControl.contact(sl, Slot.SAM);
        if (antiAirMissileCooldownTicks > 0) return threat;
        int flight = MissileBallisticsMath.MK10_ALIGN_TICKS
                + ticks(origin.distanceTo(threat.position()) / MissileBallisticsMath.MK10_PURSUIT_SPEED);
        if (!interceptReady(sl, owner, Slot.SAM, threat, flight, sam.range(), sam.damage())) return threat;

        Vec3 toThreat = threat.getBoundingBox().getCenter().subtract(origin);
        Vec3 horiz = new Vec3(toThreat.x, 0.0, toThreat.z);
        Vec3 launchDir = horiz.lengthSqr() > 1.0E-4
                ? new Vec3(horiz.normalize().x * 0.35, 0.93, horiz.normalize().z * 0.35).normalize()
                : new Vec3(0.0, 1.0, 0.0);
        NavalMissileEntity m = NavalMissileEntity.createHostileAntiAir(
                sl, owner, origin, launchDir, threat.getUUID(), sam.damage(), sam.friendlyFire());
        boolean launched = sl.addFreshEntity(m);
        owner.fireControl.resolve(Slot.SAM, launched);
        if (launched) {
            antiAirMissileCooldownTicks = scaleAffixCooldown(owner, sam.cooldownTicks(), 1.0F);
            sl.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 10, 0.35, 0.2, 0.35, 0.04);
            sl.playSound(null, origin.x, origin.y, origin.z, com.lex0v0.piranport.registry.ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 1.05F, 1.18F);
        }
        return threat;
    }

    private @Nullable Entity resolveAirThreat(
            ServerLevel sl, AbstractAbyssalShipEntity owner, Vec3 origin, double range,
            boolean interceptAircraft, boolean interceptMissiles, boolean isAaSlot) {
        Entity cached = isAaSlot ? cachedAirThreat : cachedSamThreat;
        if (cached != null && !isValidAirThreat(sl, owner, origin, cached, range, interceptAircraft, interceptMissiles)) {
            cached = null;
            if (isAaSlot) cachedAirThreat = null;
            else cachedSamThreat = null;
        }
        int cd = isAaSlot ? aaScanCooldown : samScanCooldown;
        if (cd > 0) {
            if (isAaSlot) aaScanCooldown = cd - 1;
            else samScanCooldown = cd - 1;
            return cached;
        }

        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        boolean checkMissiles = interceptMissiles
                && com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.hasMissiles(sl);
        boolean checkAircraft = interceptAircraft
                && com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.hasAircraft(sl);
        AABB box = (checkMissiles || checkAircraft) ? owner.getBoundingBox().inflate(range) : null;
        if (checkMissiles) {
            for (NavalMissileEntity m : com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.collectMissiles(sl, box,
                    cand -> !cand.isTerminated() && cand.isAntiShip() && !cand.isHostile())) {
                double d2 = owner.distanceToSqr(m);
                if (d2 > range * range) continue;
                if (!NavalCombatDamage.hasClearBlockLine(sl, owner, origin, m.position())) continue;
                // 反舰导弹威胁优先级高于舰载机（距离权重减半）。
                double score = d2 * 0.25;
                if (score < bestScore) {
                    bestScore = score;
                    best = m;
                }
            }
        }
        if (checkAircraft) {
            boolean isClaa = owner.specId().getPath().startsWith("cl_eta");
            for (NavalAircraftEntity plane : com.lex0v0.piranport.content.entity.combat.ActiveAirspaceIndex.collectAircraft(sl, box,
                    p -> !p.isTerminated() && !p.isHostile())) {
                double d2 = owner.distanceToSqr(plane);
                if (d2 > range * range) continue;
                double score = d2 * com.lex0v0.piranport.domain.abyssal.AbyssalTargetPriorityMath
                        .airThreatDistanceFactor(plane.role(), isClaa);
                if (score >= bestScore) continue;
                if (!NavalCombatDamage.hasClearBlockLine(sl, owner, origin, plane.position())) continue;
                bestScore = score;
                best = plane;
            }
        }
        int nextCd = 4 + (owner.getId() & 1);
        if (isAaSlot) {
            cachedAirThreat = best;
            aaScanCooldown = nextCd;
        } else {
            cachedSamThreat = best;
            samScanCooldown = nextCd;
        }
        return best;
    }

    private static boolean isValidAirThreat(
            ServerLevel sl, AbstractAbyssalShipEntity owner, Vec3 origin, Entity threat, double range,
            boolean interceptAircraft, boolean interceptMissiles) {
        if (threat == null || !threat.isAlive() || threat.level().dimension() != sl.dimension()) return false;
        if (owner.distanceToSqr(threat) > range * range) return false;
        if (threat instanceof NavalMissileEntity m) {
            return interceptMissiles && !m.isTerminated() && m.isAntiShip() && !m.isHostile()
                    && NavalCombatDamage.hasClearBlockLine(sl, owner, origin, m.position());
        }
        if (threat instanceof NavalAircraftEntity p) {
            return interceptAircraft && !p.isTerminated() && !p.isHostile()
                    && NavalCombatDamage.hasClearBlockLine(sl, owner, origin, p.position());
        }
        return false;
    }

    public void saveAdditional(CompoundTag tag) {
        tag.putInt("TorpedoCooldown", torpedoCooldownTicks);
        if (depthChargeCooldownTicks > 0) tag.putInt("DepthChargeCooldown", depthChargeCooldownTicks);
        if (antiShipMissileCooldownTicks > 0) tag.putInt("AsmCooldown", antiShipMissileCooldownTicks);
    }

    public void loadAdditional(CompoundTag tag) {
        if (tag.contains("TorpedoCooldown")) torpedoCooldownTicks = Math.max(0, tag.getInt("TorpedoCooldown"));
        if (tag.contains("DepthChargeCooldown")) depthChargeCooldownTicks = Math.max(0, tag.getInt("DepthChargeCooldown"));
        if (tag.contains("AsmCooldown")) antiShipMissileCooldownTicks = Math.max(0, tag.getInt("AsmCooldown"));
    }
}
