package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

// 维度级轻量编队管理器：纯内存运行 + 实体 NBT 自愈重建，零 SavedData 膨胀，随维度卸载与停服彻底清零。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalSquadManager {
    private static final int MAX_TRACKED_BROKEN_SQUADS = 512;
    private static final Map<ResourceKey<Level>, AbyssalSquadManager> MANAGERS = new ConcurrentHashMap<>();

    private final Map<UUID, AbyssalFleetSquad> squads = new LinkedHashMap<>();
    private final Set<UUID> brokenSquadIds = new LinkedHashSet<>();

    private AbyssalSquadManager() {}

    public static AbyssalSquadManager get(ServerLevel level) {
        return MANAGERS.computeIfAbsent(level.dimension(), k -> new AbyssalSquadManager());
    }

    public static void clearAll() {
        MANAGERS.clear();
    }

    public boolean isBroken(@Nullable UUID squadId) {
        return squadId != null && brokenSquadIds.contains(squadId);
    }

    public @Nullable AbyssalFleetSquad find(@Nullable UUID squadId) {
        return squadId == null ? null : squads.get(squadId);
    }

    public @Nullable AbyssalFleetSquad findFor(AbstractAbyssalShipEntity ship) {
        UUID sid = ship.squadId();
        return sid == null ? null : squads.get(sid);
    }

    public Collection<AbyssalFleetSquad> activeSquads() {
        return Collections.unmodifiableCollection(squads.values());
    }

    public AbyssalFleetSquad getOrCreate(
            UUID squadId,
            AbyssalFormationType formation,
            boolean allowHandover,
            AbyssalFriendlyFireSpec friendlyFireOverride) {
        brokenSquadIds.remove(squadId);
        return squads.computeIfAbsent(squadId,
                id -> new AbyssalFleetSquad(id, formation, allowHandover, friendlyFireOverride));
    }

    // 成员入世或首次 aiStep 自愈注册：若原编队已破阵则立即清空该残兵编队归属，防重载复活。
    public @Nullable AbyssalFleetSquad registerOrRejoin(AbstractAbyssalShipEntity ship) {
        UUID sid = ship.squadId();
        if (sid == null) return null;
        if (brokenSquadIds.contains(sid)) {
            ship.clearSquadMembership();
            return null;
        }
        AbyssalFleetSquad squad = squads.computeIfAbsent(sid,
                id -> new AbyssalFleetSquad(id, ship.squadFormation(), ship.squadAllowHandover(), ship.squadFriendlyFireOverride()));
        if (squad.state() == AbyssalSquadState.BROKEN) {
            markBroken(sid);
            ship.clearSquadMembership();
            return null;
        }
        squad.registerMember(ship);
        return squad;
    }

    public void onMemberUnloaded(AbstractAbyssalShipEntity ship) {
        UUID sid = ship.squadId();
        if (sid == null) return;
        AbyssalFleetSquad squad = squads.get(sid);
        if (squad != null) {
            squad.detachMemberOnUnload(ship.getUUID());
            if (squad.memberCount() == 0 && squad.state() == AbyssalSquadState.ACTIVE) {
                squads.remove(sid);
            }
        }
    }

    public void onMemberKilled(ServerLevel sl, AbstractAbyssalShipEntity ship) {
        UUID sid = ship.squadId();
        if (sid == null) return;
        AbyssalFleetSquad squad = squads.get(sid);
        if (squad != null) {
            squad.onMemberKilled(sl, ship);
            if (squad.state() == AbyssalSquadState.BROKEN) {
                squads.remove(sid);
                markBroken(sid);
            }
        }
    }

    public void tick(ServerLevel sl) {
        if (squads.isEmpty()) return;
        long now = sl.getGameTime();
        List<UUID> newlyBroken = null;
        Iterator<Map.Entry<UUID, AbyssalFleetSquad>> it = squads.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            AbyssalFleetSquad squad = entry.getValue();
            boolean broken = squad.tick(sl, now);
            if (broken) {
                it.remove();
                if (newlyBroken == null) newlyBroken = new ArrayList<>(2);
                newlyBroken.add(entry.getKey());
            } else if (squad.hasNoTrackedMembers()) {
                it.remove();
                if (squad.state() == AbyssalSquadState.SHAKEN) {
                    if (newlyBroken == null) newlyBroken = new ArrayList<>(2);
                    newlyBroken.add(entry.getKey());
                }
            }
        }
        if (newlyBroken != null) {
            for (UUID id : newlyBroken) {
                markBroken(id);
            }
        }
    }

    private void markBroken(UUID squadId) {
        if (brokenSquadIds.size() >= MAX_TRACKED_BROKEN_SQUADS) {
            Iterator<UUID> it = brokenSquadIds.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        brokenSquadIds.add(squadId);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            AbyssalSquadManager mgr = MANAGERS.get(sl.dimension());
            if (mgr != null) {
                mgr.tick(sl);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            MANAGERS.remove(sl.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }
}
