package com.lex0v0.piranport.entity.abyssal;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

// 只保留尚未加载的撤销记录，以便主人离线或重启后也能清理旧靶。
final class TargetDummyRevocations extends SavedData {
    private static final Factory<TargetDummyRevocations> FACTORY =
            new Factory<>(TargetDummyRevocations::new, TargetDummyRevocations::load);
    private final Set<UUID> pending = new HashSet<>();

    static TargetDummyRevocations get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "piranport_target_dummy_revocations");
    }

    void revoke(UUID id) {
        if (pending.add(id)) setDirty();
    }

    boolean consume(UUID id) {
        if (!pending.remove(id)) return false;
        setDirty();
        return true;
    }

    private static TargetDummyRevocations load(CompoundTag tag, HolderLookup.Provider registries) {
        TargetDummyRevocations data = new TargetDummyRevocations();
        for (Tag id : tag.getList("Pending", Tag.TAG_INT_ARRAY)) {
            if (id instanceof net.minecraft.nbt.IntArrayTag array && array.size() == 4) {
                data.pending.add(NbtUtils.loadUUID(array));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag ids = new ListTag();
        for (UUID id : pending) ids.add(NbtUtils.createUUID(id));
        tag.put("Pending", ids);
        return tag;
    }
}
