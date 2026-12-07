package com.lex0v0.piranport.content.entity.combat;

import com.lex0v0.piranport.PiranPort;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

// 维度级空域活体实体索引：仅跟踪服务端已加载的 NavalMissileEntity 与 NavalAircraftEntity，
// 空域无目标时 O(1) 零分配早退，消除玩家 MAWS（192³）与深海防空/航母每 1–5 tick 的全区块段扫描。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class ActiveAirspaceIndex {
    private static final class Bucket {
        final LinkedHashSet<NavalMissileEntity> missiles = new LinkedHashSet<>();
        final LinkedHashSet<NavalAircraftEntity> aircraft = new LinkedHashSet<>();
    }

    private static final Map<ResourceKey<Level>, Bucket> BY_DIM = new ConcurrentHashMap<>();

    private ActiveAirspaceIndex() {}

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (entity instanceof NavalMissileEntity missile) {
            BY_DIM.computeIfAbsent(event.getLevel().dimension(), k -> new Bucket()).missiles.add(missile);
        } else if (entity instanceof NavalAircraftEntity plane) {
            BY_DIM.computeIfAbsent(event.getLevel().dimension(), k -> new Bucket()).aircraft.add(plane);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Bucket bucket = BY_DIM.get(event.getLevel().dimension());
        if (bucket == null) return;
        Entity entity = event.getEntity();
        if (entity instanceof NavalMissileEntity missile) {
            bucket.missiles.remove(missile);
        } else if (entity instanceof NavalAircraftEntity plane) {
            bucket.aircraft.remove(plane);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level lvl && !lvl.isClientSide()) {
            BY_DIM.remove(lvl.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BY_DIM.clear();
    }

    public static boolean hasMissiles(Level level) {
        if (level == null || level.isClientSide()) return false;
        Bucket b = BY_DIM.get(level.dimension());
        return b != null && !b.missiles.isEmpty();
    }

    public static boolean hasAircraft(Level level) {
        if (level == null || level.isClientSide()) return false;
        Bucket b = BY_DIM.get(level.dimension());
        return b != null && !b.aircraft.isEmpty();
    }

    public static List<NavalMissileEntity> collectMissiles(
            ServerLevel level, AABB box, Predicate<NavalMissileEntity> filter) {
        Bucket b = BY_DIM.get(level.dimension());
        if (b == null || b.missiles.isEmpty()) return List.of();
        List<NavalMissileEntity> out = null;
        for (NavalMissileEntity m : b.missiles) {
            if (m.isRemoved() || m.level() != level) continue;
            if (!m.getBoundingBox().intersects(box)) continue;
            if (!filter.test(m)) continue;
            if (out == null) out = new ArrayList<>(4);
            out.add(m);
        }
        return out == null ? List.of() : out;
    }

    public static List<NavalAircraftEntity> collectAircraft(
            ServerLevel level, AABB box, Predicate<NavalAircraftEntity> filter) {
        Bucket b = BY_DIM.get(level.dimension());
        if (b == null || b.aircraft.isEmpty()) return List.of();
        List<NavalAircraftEntity> out = null;
        for (NavalAircraftEntity p : b.aircraft) {
            if (p.isRemoved() || p.level() != level) continue;
            if (!p.getBoundingBox().intersects(box)) continue;
            if (!filter.test(p)) continue;
            if (out == null) out = new ArrayList<>(4);
            out.add(p);
        }
        return out == null ? List.of() : out;
    }

    public static boolean anyAircraft(Level level, AABB box, Predicate<NavalAircraftEntity> filter) {
        if (level == null || level.isClientSide()) return false;
        Bucket b = BY_DIM.get(level.dimension());
        if (b == null || b.aircraft.isEmpty()) return false;
        for (NavalAircraftEntity p : b.aircraft) {
            if (p.isRemoved() || p.level() != level) continue;
            if (p.getBoundingBox().intersects(box) && filter.test(p)) {
                return true;
            }
        }
        return false;
    }
}
