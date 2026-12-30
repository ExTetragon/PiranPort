package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalAirWingProfile;
import com.lex0v0.piranport.domain.abyssal.AbyssalMountPoints;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFireControl.Slot;
import com.lex0v0.piranport.domain.abyssal.AbyssalWeaponLoadout;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import com.lex0v0.piranport.domain.combat.DeckTakeoffPose;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海航母系与区域 Boss 帕奇娜共享舰载机联队放飞、存活追踪、冷却缩放与回收控制器（确保 NavalAircraftEntity 宿主校验一致）。
public final class AbyssalAirWingController {
    private final List<UUID> activeMissionAircraftUuids;
    private int waveCooldownTicks = 40;
    private int launchTelegraphTicks;
    private int sortieCycleIndex;
    private @Nullable UUID launchTarget;

    public AbyssalAirWingController(int initialCapacity) {
        this.activeMissionAircraftUuids = new ArrayList<>(Math.max(1, initialCapacity));
    }

    public int activeCount() {
        return activeMissionAircraftUuids.size();
    }

    public @Nullable UUID firstActiveUuid() {
        return activeMissionAircraftUuids.isEmpty() ? null : activeMissionAircraftUuids.getFirst();
    }

    public int waveCooldownTicks() {
        return waveCooldownTicks;
    }

    public boolean hasActive() {
        return !activeMissionAircraftUuids.isEmpty();
    }

    public boolean isTelegraphActive() {
        return launchTelegraphTicks > 0;
    }

    public void onSquadShaken(AbstractAbyssalShipEntity owner) {
        if (launchTelegraphTicks > 0) {
            cancelTelegraph(owner);
            waveCooldownTicks = Math.max(waveCooldownTicks, 25);
        }
    }

    public void cancelTelegraph(AbstractAbyssalShipEntity owner) {
        launchTelegraphTicks = 0;
        launchTarget = null;
        owner.fireControl.cancel(Slot.WING);
        owner.setChargingSalvo(false);
    }

    public void onMissionAircraftEnded(UUID aircraftUuid, int fullInterval, int maxWaves, double cooldownMultiplier) {
        if (activeMissionAircraftUuids.remove(aircraftUuid)) {
            int scaled = scaleCooldown(fullInterval, cooldownMultiplier);
            if (maxWaves <= 1) {
                waveCooldownTicks = scaled;
            } else {
                waveCooldownTicks = Math.max(waveCooldownTicks, scaled / 2);
            }
        }
    }

    public void pruneEnded(ServerLevel sl, int fullInterval, int maxWaves, double cooldownMultiplier) {
        Iterator<UUID> it = activeMissionAircraftUuids.iterator();
        while (it.hasNext()) {
            Entity ent = sl.getEntity(it.next());
            if (!(ent instanceof NavalAircraftEntity plane) || plane.isTerminated()) {
                it.remove();
                int scaled = scaleCooldown(fullInterval, cooldownMultiplier);
                waveCooldownTicks = maxWaves <= 1 ? scaled : Math.max(waveCooldownTicks, scaled / 2);
            }
        }
    }

    public void clearAll(AbstractAbyssalShipEntity owner) {
        cancelTelegraph(owner);
        if (!activeMissionAircraftUuids.isEmpty() && owner.level() instanceof ServerLevel sl) {
            List<UUID> copy = List.copyOf(activeMissionAircraftUuids);
            activeMissionAircraftUuids.clear();
            for (UUID id : copy) {
                Entity ent = sl.getEntity(id);
                if (ent instanceof NavalAircraftEntity plane && !plane.isTerminated()) {
                    plane.discard();
                }
            }
        } else {
            activeMissionAircraftUuids.clear();
        }
    }

    public boolean tickLaunch(ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
                              AbyssalWeaponLoadout.AirWingSpec airWing, int maxWaves,
                              double horizDist, double maxRange, double cooldownMultiplier) {
        if (airWing == null || activeMissionAircraftUuids.size() >= maxWaves) {
            return false;
        }
        if (waveCooldownTicks > 0) {
            waveCooldownTicks--;
            return false;
        }
        var cycle = airWing.sortieCycle();
        AircraftRole role = cycle.get(Math.floorMod(sortieCycleIndex, cycle.size()));
        if (launchTelegraphTicks > 0 && (!target.getUUID().equals(launchTarget)
                || role.isAttackWave() && !owner.fireControl.advance(sl, Slot.WING, target))) {
            cancelTelegraph(owner);
        }
        if (launchTelegraphTicks > 0) {
            launchTelegraphTicks--;
            owner.setChargingSalvo(true);
            if (owner.tickCount % 3 == 0) {
                sl.sendParticles(ParticleTypes.CLOUD, owner.getX(), owner.getY() + 2.15, owner.getZ(),
                        4, 0.48, 0.16, 0.48, 0.02);
            }
            if (launchTelegraphTicks == 0) {
                owner.setChargingSalvo(false);
                return launchMissionWave(sl, owner, target, airWing, maxWaves, cooldownMultiplier);
            }
            return false;
        }
        if (horizDist <= maxRange) {
            int tele = airWing.telegraphTicks();
            if (role.isAttackWave()) {
                AbyssalAirWingProfile profile = airWing.profileFor(role);
                boolean torpedo = role == AircraftRole.TORPEDO_BOMBER;
                int eta = NavalAircraftEntity.estimateAbyssalArrival(torpedo, horizDist, profile.speed(), torpedo ? 4.5 : 10.0, 8);
                if (!owner.fireControl.ready(sl, Slot.WING, target, tele + eta,
                        Math.max(1, profile.payloadCount()), torpedo ? 4 : 3, Math.max(torpedo ? 4 : 1, profile.damage()))) {
                    return false;
                }
            }
            launchTarget = target.getUUID();
            if (tele <= 0) {
                return launchMissionWave(sl, owner, target, airWing, maxWaves, cooldownMultiplier);
            }
            launchTelegraphTicks = tele;
            owner.setChargingSalvo(true);
            sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    com.lex0v0.piranport.registry.ModSounds.AIRCRAFT_LAUNCH.get(),
                    SoundSource.HOSTILE, maxWaves > 1 ? 0.70F : 0.65F, 0.88F);
        }
        return false;
    }

    private boolean launchMissionWave(ServerLevel sl, AbstractAbyssalShipEntity owner, LivingEntity target,
                                     AbyssalWeaponLoadout.AirWingSpec airWing, int maxWaves,
                                     double cooldownMultiplier) {
        if (target == null || activeMissionAircraftUuids.size() >= maxWaves) return false;
        List<AircraftRole> cycle = airWing.sortieCycle();
        int waveSideIndex = sortieCycleIndex;
        AircraftRole role = cycle.get(Math.floorMod(sortieCycleIndex, cycle.size()));
        sortieCycleIndex = (sortieCycleIndex + 1) % cycle.size();
        AbyssalAirWingProfile profile = airWing.profileFor(role);

        AbyssalShipSpec spec = owner.activeSpec();
        Vec3 toTarget = target.position().subtract(owner.position()).multiply(1.0, 0.0, 1.0);
        float initYaw = toTarget.lengthSqr() > 1.0E-4
                ? (float) (Mth.atan2(-toTarget.x, toTarget.z) * Mth.RAD_TO_DEG)
                : owner.yBodyRot;
        DeckTakeoffPose takeoff = AbyssalMountPoints.resolveAircraftTakeoff(
                owner.position(), owner.yBodyRot, initYaw,
                spec.visual().renderScale(), spec.hullClass(), spec.id(), waveSideIndex);
        NavalAircraftEntity plane = NavalAircraftEntity.createAbyssalMissionAircraft(
                sl, owner, profile, target, takeoff, waveSideIndex);
        if (sl.addFreshEntity(plane)) {
            activeMissionAircraftUuids.add(plane.getUUID());
            if (role.isAttackWave()) plane.attachAbyssalMission(owner.fireControl.take(Slot.WING));
            if (maxWaves > 1) {
                int stagger = airWing.staggerCooldownTicks() > 0 ? airWing.staggerCooldownTicks() : 45;
                int baseCd = activeMissionAircraftUuids.size() < maxWaves ? stagger : airWing.launchCooldownTicks();
                waveCooldownTicks = scaleCooldown(baseCd, cooldownMultiplier);
            }
            Vec3 smokePos = takeoff.deckStartPos();
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, smokePos.x, smokePos.y, smokePos.z,
                    9, 0.42, 0.16, 0.42, 0.02);
            sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    com.lex0v0.piranport.registry.ModSounds.AIRCRAFT_LAUNCH.get(),
                    SoundSource.HOSTILE, 1.0F, 0.96F);
            return true;
        }
        owner.fireControl.cancel(Slot.WING);
        return false;
    }

    private static int scaleCooldown(int baseTicks, double multiplier) {
        double safe = Double.isFinite(multiplier) && multiplier > 0.0 ? multiplier : 1.0;
        return Math.max(10, (int) Math.round(baseTicks * safe));
    }

    public void saveAdditional(CompoundTag tag) {
        tag.putInt("WaveCooldown", waveCooldownTicks);
        tag.putInt("SortieCycleIndex", sortieCycleIndex);
    }

    public void loadAdditional(CompoundTag tag) {
        if (tag.contains("WaveCooldown")) waveCooldownTicks = Math.max(0, tag.getInt("WaveCooldown"));
        if (tag.contains("SortieCycleIndex")) {
            sortieCycleIndex = Math.max(0, tag.getInt("SortieCycleIndex"));
        } else if (tag.contains("NextWaveEscort")) {
            sortieCycleIndex = tag.getBoolean("NextWaveEscort") ? 1 : 0;
        }
    }
}
