package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.domain.abyssal.AbyssalGarrisonSite;
import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState;
import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState.Kind;
import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState.Mode;
import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState.Snapshot;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.util.SavedDataCodecs;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

/** One overworld ledger. Only the server thread changes it, including reports from world generation. */
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalPatrolData extends SavedData {
    private static final Codec<Snapshot> CODEC = RecordCodec.of(Snapshot.class);
    private static final Factory<AbyssalPatrolData> FACTORY =
            new Factory<>(AbyssalPatrolData::new, AbyssalPatrolData::load, DataFixTypes.LEVEL);
    private final Map<Long, AbyssalPatrolState> sites = new HashMap<>();
    private final Map<UUID, AbyssalPatrolState> owners = new HashMap<>();

    private static AbyssalPatrolData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "piranport_abyssal_patrols");
    }

    private static AbyssalPatrolData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new AbyssalPatrolData();
        for (Snapshot snapshot : SavedDataCodecs.readList(tag, "Sites", CODEC)) {
            var site = AbyssalPatrolState.restore(snapshot);
            data.sites.put(snapshot.key(), site);
            for (var member : snapshot.members()) data.owners.put(member.id(), site);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        SavedDataCodecs.writeList(tag, "Sites", CODEC,
                sites.entrySet().stream().map(e -> e.getValue().snapshot(e.getKey())).toList());
        return tag;
    }

    // The structure and all its pieces use the same full-box X/Z center, independent of Y and squad ID.
    private static long key(BlockPos center) {
        return ChunkPos.asLong(center.getX(), center.getZ());
    }

    static void placed(ServerLevel level, BoundingBox box, ChunkPos chunk) {
        if (level.dimension() != Level.OVERWORLD) return;
        level.getServer().execute(() -> recordPlacement(level, box, chunk, level.getGameTime()));
    }

    static void recordPlacement(ServerLevel level, BoundingBox box, ChunkPos chunk, long time) {
        int required = ((box.maxX() >> 4) - (box.minX() >> 4) + 1)
                * ((box.maxZ() >> 4) - (box.minZ() >> 4) + 1);
        var data = get(level);
        data.sites.computeIfAbsent(key(box.getCenter()), ignored -> new AbyssalPatrolState())
                .placed(chunk.toLong(), required, time);
        data.setDirty();
    }

    static void guard(ServerLevel level, BlockPos center, UUID id) {
        if (level.dimension() != Level.OVERWORLD) return;
        long key = key(center);
        level.getServer().execute(() -> {
            var data = get(level);
            var site = data.sites.computeIfAbsent(key, ignored -> new AbyssalPatrolState());
            site.guard(id);
            data.owners.put(id, site);
            data.setDirty();
        });
    }

    public static void removed(ServerLevel level, UUID id) {
        var data = get(level);
        var site = data.owners.remove(id);
        if (site != null) {
            site.removed(id, level.getServer().overworld().getGameTime());
            data.setDirty();
        }
    }

    private static Kind kind(EntityType<?> type) {
        if (type == ModEntityTypes.ABYSSAL_SUBMARINE.get()) return Kind.SUBMARINE;
        if (type == ModEntityTypes.ABYSSAL_BATTLECRUISER.get()) return Kind.BATTLECRUISER;
        return Kind.PATROL;
    }

    // Vanilla checks membership again before creating the entity. Reuse the exact SpawnerData instances.
    private static final class BasePool {
        static final List<SpawnerData> ENTRIES = List.of(
                new SpawnerData(ModEntityTypes.ABYSSAL_DESTROYER.get(), 35, 1, 1),
                new SpawnerData(ModEntityTypes.ABYSSAL_LIGHT_CRUISER.get(), 30, 1, 1),
                new SpawnerData(ModEntityTypes.ABYSSAL_CRUISER.get(), 20, 1, 1),
                new SpawnerData(ModEntityTypes.ABYSSAL_BATTLECRUISER.get(), 5, 1, 1),
                new SpawnerData(ModEntityTypes.ABYSSAL_SUBMARINE.get(), 10, 1, 1));
    }

    @SubscribeEvent
    public static void potentialSpawns(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() != MobCategory.MONSTER || !(event.getLevel() instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD || Config.STRUCTURE_RESPAWN_MODE.get() != Mode.LIMITED) return;
        var original = event.getSpawnerDataList();
        if (original.stream().noneMatch(s -> s.type == ModEntityTypes.ABYSSAL_DESTROYER.get())) return;
        var entry = AbyssalSpawnGuard.combatStart(level, event.getPos());
        if (entry == null || !(entry.structure() instanceof AbyssalBaseStructure)) return;
        for (SpawnerData spawn : original) {
            if (spawn.type == ModEntityTypes.ABYSSAL_BATTLESHIP.get()
                    || spawn.type == ModEntityTypes.ABYSSAL_LIGHT_CARRIER.get()
                    || spawn.type == ModEntityTypes.ABYSSAL_CARRIER.get()
                    || BasePool.ENTRIES.stream().anyMatch(e -> e.type == spawn.type)) {
                event.removeSpawnerData(spawn);
            }
        }
        BasePool.ENTRIES.forEach(event::addSpawnerData);
    }

    /** Called during placement checks, then again on actual admission. Failed joins never consume a slot. */
    public static boolean permits(ServerLevel level, BlockPos pos, @Nullable EntityType<?> type, @Nullable UUID joining) {
        if (level.dimension() != Level.OVERWORLD || type == null || !level.getServer().isSameThread()) return false;
        var entry = AbyssalSpawnGuard.combatStart(level, pos);
        if (entry == null || !(entry.structure() instanceof AbyssalCombatStructure)) return false;
        AbyssalGarrisonSite site = entry.structure() instanceof AbyssalBaseStructure ? AbyssalGarrisonSite.BASE
                : entry.structure() instanceof AbyssalSupplyStationStructure ? AbyssalGarrisonSite.SUPPLY_STATION
                : AbyssalGarrisonSite.OUTPOST;
        if (site == AbyssalGarrisonSite.BASE && BasePool.ENTRIES.stream().noneMatch(e -> e.type == type)) return false;
        var box = new BoundingBox(entry.minX(), entry.minY(), entry.minZ(), entry.maxX(), entry.maxY(), entry.maxZ());
        var data = get(level);
        var state = data.sites.get(key(box.getCenter()));
        int difficulty = level.getDifficulty().getId();
        long now = level.getGameTime();
        if (state == null || !state.permits(site, difficulty, kind(type), now)) return false;
        // Include the original guard perimeter. Only already loaded, active combatants count.
        int margin = switch (site) {
            case SUPPLY_STATION -> 24;
            case OUTPOST -> 30;
            case BASE -> 38;
        };
        var nearby = level.getEntitiesOfClass(AbstractAbyssalShipEntity.class,
                AABB.of(box).inflate(margin, 24, margin),
                ship -> ship.isAlive() && !ship.isNoAi() && !ship.isRemoved() && !ship.getUUID().equals(joining)
                        && !(ship instanceof AbyssalFortressTurretEntity turret && turret.isOverloadedDisabled()));
        if (nearby.size() >= AbyssalPatrolState.cap(site, difficulty)) return false;
        if (joining == null) return true;
        if (!state.admit(site, difficulty, kind(type), joining, now)) return false;
        data.owners.put(joining, state);
        data.setDirty();
        return true;
    }
}
