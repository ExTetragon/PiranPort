package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 单枚舰装核心持久化战术组件：保存千分比熟练度余数、已习得/当前装配战术（热重载移除目录时完整保留 ID 不删档）与进行中的研修进度。
public record RiggingTacticsData(
        int proficiencyRemainder,
        List<ResourceLocation> learnedTactics,
        List<ResourceLocation> equippedTactics,
        Optional<ActiveTraining> activeTraining) {

    public record ActiveTraining(ResourceLocation tacticId, int progress) {
        public static final Codec<ActiveTraining> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                ResourceLocation.CODEC.fieldOf("tactic_id").forGetter(ActiveTraining::tacticId),
                Codec.INT.optionalFieldOf("progress", 0).forGetter(ActiveTraining::progress)
        ).apply(inst, ActiveTraining::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, ActiveTraining> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public ActiveTraining decode(RegistryFriendlyByteBuf buf) {
                return new ActiveTraining(buf.readResourceLocation(), buf.readVarInt());
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, ActiveTraining value) {
                buf.writeResourceLocation(value.tacticId());
                buf.writeVarInt(value.progress());
            }
        };

        public ActiveTraining {
            Objects.requireNonNull(tacticId, "tacticId");
            progress = Math.clamp(progress, 0, CoreTacticMath.TRAINING_MAX);
        }
    }

    public static final RiggingTacticsData EMPTY = new RiggingTacticsData(0, List.of(), List.of(), Optional.empty());

    public static final Codec<RiggingTacticsData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.INT.optionalFieldOf("proficiency_remainder", 0).forGetter(RiggingTacticsData::proficiencyRemainder),
            ResourceLocation.CODEC.listOf().optionalFieldOf("learned_tactics", List.of()).forGetter(RiggingTacticsData::learnedTactics),
            ResourceLocation.CODEC.listOf().optionalFieldOf("equipped_tactics", List.of()).forGetter(RiggingTacticsData::equippedTactics),
            ActiveTraining.CODEC.optionalFieldOf("active_training").forGetter(RiggingTacticsData::activeTraining)
    ).apply(inst, RiggingTacticsData::new));

    // 核心组件与玩家摘要共用同一线格式。声明数量必须与实际 ID 数量一致。
    public static final StreamCodec<RegistryFriendlyByteBuf, List<ResourceLocation>> LEARNED_IDS = tacticIds(256);
    public static final StreamCodec<RegistryFriendlyByteBuf, List<ResourceLocation>> EQUIPPED_IDS = tacticIds(64);

    private static StreamCodec<RegistryFriendlyByteBuf, List<ResourceLocation>> tacticIds(int limit) {
        return StreamCodec.of((buf, ids) -> {
            if (ids.size() > limit) throw new IllegalArgumentException("Too many tactics: " + ids.size());
            buf.writeVarInt(ids.size());
            ids.forEach(buf::writeResourceLocation);
        }, buf -> {
            int count = RecordStreamCodec.readBoundedCount(buf, limit);
            List<ResourceLocation> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) ids.add(buf.readResourceLocation());
            return ids;
        });
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingTacticsData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingTacticsData decode(RegistryFriendlyByteBuf buf) {
            int rem = buf.readVarInt();
            var learned = LEARNED_IDS.decode(buf);
            var equipped = EQUIPPED_IDS.decode(buf);
            Optional<ActiveTraining> training = buf.readBoolean()
                    ? Optional.of(ActiveTraining.STREAM_CODEC.decode(buf))
                    : Optional.empty();
            return new RiggingTacticsData(rem, learned, equipped, training);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingTacticsData value) {
            buf.writeVarInt(value.proficiencyRemainder());
            LEARNED_IDS.encode(buf, value.learnedTactics());
            EQUIPPED_IDS.encode(buf, value.equippedTactics());
            buf.writeBoolean(value.activeTraining().isPresent());
            value.activeTraining().ifPresent(t -> ActiveTraining.STREAM_CODEC.encode(buf, t));
        }
    };

    public RiggingTacticsData {
        proficiencyRemainder = Math.clamp(proficiencyRemainder, 0, CoreTacticMath.PROFICIENCY_MILLI_UNIT - 1);
        Set<ResourceLocation> learnedSet = new LinkedHashSet<>();
        if (learnedTactics != null) {
            for (ResourceLocation id : learnedTactics) {
                if (id != null) learnedSet.add(id);
            }
        }
        learnedTactics = List.copyOf(learnedSet);
        Set<ResourceLocation> equippedSet = new LinkedHashSet<>();
        if (equippedTactics != null) {
            for (ResourceLocation id : equippedTactics) {
                if (id != null && learnedSet.contains(id)) {
                    equippedSet.add(id);
                }
            }
        }
        equippedTactics = List.copyOf(equippedSet);
        if (activeTraining == null || activeTraining.isEmpty() || learnedSet.contains(activeTraining.get().tacticId())) {
            activeTraining = Optional.empty();
        }
    }

    public boolean isEmpty() {
        return proficiencyRemainder == 0 && learnedTactics.isEmpty()
                && equippedTactics.isEmpty() && activeTraining.isEmpty();
    }

    public boolean hasLearned(@Nullable ResourceLocation tacticId) {
        return tacticId != null && learnedTactics.contains(tacticId);
    }

    public boolean hasEquipped(@Nullable ResourceLocation tacticId) {
        return tacticId != null && equippedTactics.contains(tacticId);
    }

    public RiggingTacticsData withProficiencyRemainder(int nextRemainder) {
        return new RiggingTacticsData(nextRemainder, learnedTactics, equippedTactics, activeTraining);
    }

    public RiggingTacticsData withActiveTraining(@Nullable ActiveTraining training) {
        return new RiggingTacticsData(proficiencyRemainder, learnedTactics, equippedTactics, Optional.ofNullable(training));
    }

    public RiggingTacticsData withGraduate(ResourceLocation tacticId, int slotLimit) {
        List<ResourceLocation> nextLearned = new ArrayList<>(learnedTactics);
        if (!nextLearned.contains(tacticId)) {
            nextLearned.add(tacticId);
        }
        List<ResourceLocation> nextEquipped = new ArrayList<>(equippedTactics);
        if (!nextEquipped.contains(tacticId) && nextEquipped.size() < Math.max(1, slotLimit)) {
            nextEquipped.add(tacticId);
        }
        return new RiggingTacticsData(proficiencyRemainder, nextLearned, nextEquipped, Optional.empty());
    }

    public RiggingTacticsData withToggleEquip(ResourceLocation tacticId, int slotLimit) {
        if (tacticId == null || !hasLearned(tacticId)) {
            return this;
        }
        List<ResourceLocation> nextEquipped = new ArrayList<>(equippedTactics);
        if (nextEquipped.contains(tacticId)) {
            nextEquipped.remove(tacticId);
            return new RiggingTacticsData(proficiencyRemainder, learnedTactics, nextEquipped, activeTraining);
        }
        if (nextEquipped.size() >= Math.max(1, slotLimit)) {
            return this;
        }
        nextEquipped.add(tacticId);
        return new RiggingTacticsData(proficiencyRemainder, learnedTactics, nextEquipped, activeTraining);
    }
}
