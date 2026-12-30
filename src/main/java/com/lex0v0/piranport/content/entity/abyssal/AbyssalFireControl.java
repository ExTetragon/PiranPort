package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalFireSchedule;
import com.lex0v0.piranport.domain.abyssal.AbyssalFireSchedule.Round;
import com.lex0v0.piranport.domain.abyssal.AbyssalFireSchedule.Volley;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

/** Per-shooter handles. No entity references or squad membership in the target history. */
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalFireControl {
    public enum Slot { MAIN, SECONDARY, TUBE, DEPTH, MISSILE, WING, BARRAGE, AA, SAM, FIGHTER }
    private static final Map<ServerLevel, AbyssalFireSchedule> LEVELS = new ConcurrentHashMap<>();
    private final EnumMap<Slot, Round> plans = new EnumMap<>(Slot.class);
    private final boolean fixed;

    public AbyssalFireControl(boolean fixed) {
        this.fixed = fixed;
    }

    private final Engagement surface = new Engagement();
    private final Engagement air = new Engagement();

    private static final class Engagement {
        private int used;
        private long lastContact;

        void contact(long now) {
            if (now - lastContact > 100) used = 0;
            lastContact = now;
        }

        int allowance(Slot slot) {
            int bit = 1 << slot.ordinal();
            boolean opening = (used & bit) == 0;
            used |= bit;
            return opening ? AbyssalFireSchedule.OPENING : AbyssalFireSchedule.REPEAT;
        }
    }

    private Engagement group(Slot slot) {
        return switch (slot) {
            case AA, SAM, FIGHTER -> air;
            default -> surface;
        };
    }

    public void contact(ServerLevel level, Slot slot) {
        group(slot).contact(level.getGameTime());
    }

    private static boolean valid(ServerLevel level, Entity target) {
        return target.level() == level && target.isAlive() && !target.isSpectator()
                && !(target instanceof Player player && player.isCreative());
    }

    /** Conservative time left before either closing the gap or leaving the firing radius. */
    public static int interceptDeadline(Entity shooter, Entity target, double range, int flight) {
        Vec3 velocity = target.getDeltaMovement().subtract(shooter.getDeltaMovement());
        double speed = velocity.length();
        if (speed < 1.0E-4) return AbyssalFireSchedule.OPENING;
        double distance = shooter.distanceTo(target);
        return (int) Math.max(0, Math.min(range - distance, distance) / speed - flight - 1);
    }

    public boolean ready(ServerLevel level, Slot slot, Entity target, int eta, int count, int spacing, float damage) {
        return ready(level, slot, target, eta, count, spacing, damage, AbyssalFireSchedule.OPENING);
    }

    public boolean ready(ServerLevel level, Slot slot, Entity target, int eta, int count, int spacing,
                         float damage, int deadline) {
        long now = level.getGameTime();
        if (!valid(level, target) || count <= 0 || count > 256
                || !Float.isFinite(damage) || damage <= 0 || eta < 0 || spacing < 0) {
            cancel(slot);
            return false;
        }
        contact(level, slot);
        Round round = plans.get(slot);
        if (round != null && (!round.pending() || !round.target().equals(target.getUUID()))) {
            cancel(slot);
            round = null;
        }
        if (round == null) {
            int allowance = fixed ? 0 : Math.min(deadline, group(slot).allowance(slot));
            round = LEVELS.computeIfAbsent(level, ignored -> new AbyssalFireSchedule())
                    .plan(target.getUUID(), now, new Volley(eta, count, spacing, damage), allowance);
            plans.put(slot, round);
            return round.start() == now;
        }
        if (now < round.start() && round.start() - now <= deadline) {
            round.touch(now);
            return false;
        }
        round.confirm(now, new Volley(eta, count, spacing, damage));
        return true;
    }

    boolean keepLocked(ServerLevel level, Slot slot) {
        Round round = plans.get(slot);
        if (round == null || !round.pending()) return false;
        Entity locked = level.getEntity(round.target());
        if (locked == null || !valid(level, locked)) {
            cancel(slot);
            return false;
        }
        round.touch(level.getGameTime());
        return true;
    }

    /** A wind-up cannot silently resume against another target. */
    boolean advance(ServerLevel level, Slot slot, Entity target) {
        Round round = plans.get(slot);
        if (round == null || !round.pending() || !valid(level, target) || !round.target().equals(target.getUUID())) {
            cancel(slot);
            return false;
        }
        contact(level, slot);
        round.touch(level.getGameTime());
        return true;
    }

    public void resolve(Slot slot, boolean success) {
        Round round = plans.get(slot);
        if (round == null) return;
        round.resolve(success);
        if (!round.pending()) plans.remove(slot);
    }

    public void cancel(Slot slot) {
        Round round = plans.remove(slot);
        if (round != null) round.cancel();
    }

    public void clear() {
        plans.values().forEach(Round::cancel);
        plans.clear();
    }

    @Nullable Round take(Slot slot) {
        return plans.remove(slot);
    }

    @SubscribeEvent
    public static void endTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            AbyssalFireSchedule schedule = LEVELS.get(level);
            if (schedule != null) {
                schedule.finishTick(level.getGameTime());
                if (schedule.isEmpty()) LEVELS.remove(level);
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        LEVELS.clear();
    }
}
