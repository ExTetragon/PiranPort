package com.lex0v0.piranport.content.blockentity;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

// 维度级港务驻员死亡重招区域冷却账本（半径 32 格），防止拆放港务联络台绕过重招冷却。
public final class HarborNpcCooldownSavedData extends SavedData {
    private static final String DATA_NAME = "piranport_npc_respawn_cooldowns";
    private static final double ZONE_RADIUS_SQR = 32.0D * 32.0D;

    private record Entry(BlockPos pos, long readyGameTime) {}

    private final List<Entry> entries = new ArrayList<>();

    public static HarborNpcCooldownSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(HarborNpcCooldownSavedData::new, HarborNpcCooldownSavedData::load),
                DATA_NAME);
    }

    public HarborNpcCooldownSavedData() {}

    private static HarborNpcCooldownSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        HarborNpcCooldownSavedData data = new HarborNpcCooldownSavedData();
        ListTag list = tag.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag row = list.getCompound(i);
            BlockPos pos = new BlockPos(row.getInt("X"), row.getInt("Y"), row.getInt("Z"));
            long readyAt = row.getLong("ReadyAt");
            data.entries.add(new Entry(pos, readyAt));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Entry e : entries) {
            CompoundTag row = new CompoundTag();
            row.putInt("X", e.pos().getX());
            row.putInt("Y", e.pos().getY());
            row.putInt("Z", e.pos().getZ());
            row.putLong("ReadyAt", e.readyGameTime());
            list.add(row);
        }
        tag.put("Entries", list);
        return tag;
    }

    public void recordCooldown(BlockPos pos, long readyGameTime, long nowGameTime) {
        pruneExpired(nowGameTime);
        entries.removeIf(e -> e.pos().distSqr(pos) <= ZONE_RADIUS_SQR);
        entries.add(new Entry(pos.immutable(), readyGameTime));
        setDirty();
    }

    public long remainingTicks(BlockPos pos, long nowGameTime) {
        pruneExpired(nowGameTime);
        long maxRemaining = 0L;
        for (Entry e : entries) {
            if (e.pos().distSqr(pos) <= ZONE_RADIUS_SQR) {
                long rem = e.readyGameTime() - nowGameTime;
                if (rem > maxRemaining) {
                    maxRemaining = rem;
                }
            }
        }
        return maxRemaining;
    }

    private void pruneExpired(long nowGameTime) {
        boolean removed = false;
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            if (it.next().readyGameTime() <= nowGameTime) {
                it.remove();
                removed = true;
            }
        }
        if (removed) {
            setDirty();
        }
    }
}
