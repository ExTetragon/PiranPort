package com.lex0v0.piranport.content.loot;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModLootFunctions;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

// 战利品函数：按数据驱动梯队（ship_tier: T1/T2/T3）或显式 ship_ids 动态初始化空油舰装核心（受 enableCoreLootDrops 开关控制）。
public final class SetRandomRiggingCoreFunction extends LootItemConditionalFunction {
    public static final MapCodec<SetRandomRiggingCoreFunction> CODEC = RecordCodecBuilder.mapCodec(instance ->
            commonFields(instance).and(instance.group(
                    Codec.STRING.optionalFieldOf("ship_tier", "").forGetter(f -> f.shipTier),
                    ResourceLocation.CODEC.listOf().optionalFieldOf("ship_ids", List.of()).forGetter(f -> f.shipIds)
            )).apply(instance, SetRandomRiggingCoreFunction::new));

    private final String shipTier;
    private final List<ResourceLocation> shipIds;

    private SetRandomRiggingCoreFunction(List<LootItemCondition> predicates, String shipTier, List<ResourceLocation> shipIds) {
        super(predicates);
        this.shipTier = shipTier == null ? "" : shipTier.trim().toUpperCase(java.util.Locale.ROOT);
        this.shipIds = shipIds == null ? List.of() : List.copyOf(shipIds);
    }

    @Override
    public LootItemFunctionType<? extends LootItemConditionalFunction> getType() {
        return ModLootFunctions.SET_RANDOM_RIGGING_CORE.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        if (!Config.ENABLE_CORE_LOOT_DROPS.get()) {
            return ItemStack.EMPTY;
        }
        List<ShipDefinition> candidates = resolveCandidates();
        if (candidates.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ShipDefinition picked = candidates.get(context.getRandom().nextInt(candidates.size()));
        return RiggingCoreRules.create(picked.id());
    }

    private List<ShipDefinition> resolveCandidates() {
        List<ShipDefinition> list = new ArrayList<>();
        if (!shipIds.isEmpty()) {
            for (ResourceLocation id : shipIds) {
                ShipDefinition def = ShipDefinitions.byId(id);
                if (def != null) list.add(def);
            }
            if (!list.isEmpty()) return list;
        }
        for (ShipDefinition ship : ShipDefinitions.all()) {
            if (matchesTier(ship, shipTier)) {
                list.add(ship);
            }
        }
        return list;
    }

    private static boolean matchesTier(ShipDefinition ship, String tier) {
        if (tier == null || tier.isBlank()) {
            return true;
        }
        return NavalTier.tryParse(tier).map(expected -> ship.tier() == expected).orElse(true);
    }

    public static LootItemConditionalFunction.Builder<?> forTier(String tier) {
        return simpleBuilder(conditions -> new SetRandomRiggingCoreFunction(conditions, tier, List.of()));
    }

    public static LootItemConditionalFunction.Builder<?> forShips(List<ResourceLocation> ids) {
        return simpleBuilder(conditions -> new SetRandomRiggingCoreFunction(conditions, "", ids));
    }
}
