package com.lex0v0.piranport.domain.food;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

// 纯领域食物附加效果与舰娘续航增益定义（由 NeoForge DataMap data/<ns>/data_maps/item/food_effects.json 驱动，零实体依赖）。
public record FoodBonusData(
        List<EffectEntry> effects,
        int diveRestoreTicks,
        float transformedBonusHeal) {

    public static final FoodBonusData EMPTY = new FoodBonusData(List.of(), 0, 0.0F);

    public record EffectEntry(
            ResourceLocation effectId,
            int durationTicks,
            int amplifier,
            float probability,
            boolean transformedOnly) {

        public static final Codec<EffectEntry> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                ResourceLocation.CODEC.fieldOf("effect").forGetter(EffectEntry::effectId),
                Codec.INT.optionalFieldOf("duration_ticks", 200).forGetter(EffectEntry::durationTicks),
                Codec.INT.optionalFieldOf("amplifier", 0).forGetter(EffectEntry::amplifier),
                Codec.FLOAT.optionalFieldOf("probability", 1.0F).forGetter(EffectEntry::probability),
                Codec.BOOL.optionalFieldOf("transformed_only", false).forGetter(EffectEntry::transformedOnly)
        ).apply(inst, EffectEntry::new));

        public EffectEntry {
            Objects.requireNonNull(effectId, "effectId");
            durationTicks = Math.max(1, durationTicks);
            amplifier = Math.clamp(amplifier, 0, 127);
            probability = Float.isFinite(probability) ? Math.clamp(probability, 0.0F, 1.0F) : 1.0F;
        }
    }

    public static final Codec<FoodBonusData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            EffectEntry.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(FoodBonusData::effects),
            Codec.INT.optionalFieldOf("dive_restore_ticks", 0).forGetter(FoodBonusData::diveRestoreTicks),
            Codec.FLOAT.optionalFieldOf("transformed_bonus_heal", 0.0F).forGetter(FoodBonusData::transformedBonusHeal)
    ).apply(inst, FoodBonusData::new));

    public FoodBonusData {
        effects = effects == null ? List.of() : List.copyOf(effects);
        diveRestoreTicks = Math.max(0, diveRestoreTicks);
        transformedBonusHeal = Float.isFinite(transformedBonusHeal) ? Math.max(0.0F, transformedBonusHeal) : 0.0F;
    }

    public boolean isEmpty() {
        return effects.isEmpty() && diveRestoreTicks <= 0 && transformedBonusHeal <= 0.0F;
    }
}
