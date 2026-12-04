package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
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

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingTacticsData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingTacticsData decode(RegistryFriendlyByteBuf buf) {
            int rem = buf.readVarInt();
            int learnedCount = Math.clamp(buf.readVarInt(), 0, 256);
            List<ResourceLocation> learned = new ArrayList<>(learnedCount);
            for (int i = 0; i < learnedCount; i++) {
                learned.add(buf.readResourceLocation());
            }
            int equippedCount = Math.clamp(buf.readVarInt(), 0, 64);
            List<ResourceLocation> equipped = new ArrayList<>(equippedCount);
            for (int i = 0; i < equippedCount; i++) {
                equipped.add(buf.readResourceLocation());
            }
            Optional<ActiveTraining> training = buf.readBoolean()
                    ? Optional.of(ActiveTraining.STREAM_CODEC.decode(buf))
                    : Optional.empty();
            return new RiggingTacticsData(rem, learned, equipped, training);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingTacticsData value) {
            buf.writeVarInt(value.proficiencyRemainder());
            buf.writeVarInt(value.learnedTactics().size());
            for (ResourceLocation id : value.learnedTactics()) {
                buf.writeResourceLocation(id);
            }
            buf.writeVarInt(value.equippedTactics().size());
            for (ResourceLocation id : value.equippedTactics()) {
                buf.writeResourceLocation(id);
            }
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
