package com.lex0v0.piranport.data.gen;

import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.registry.ModBlocks;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import java.util.List;
import java.util.Set;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.MatchTool;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

// 统一生成全部 43 个固体方块（矿物、燃料桶、演习信标、制造设施与 0.3.0～0.3.4 遗迹建材）的掉落表，消除手写与生成目录双轨分裂。
public final class ModBlockLoot extends BlockLootSubProvider {
    public ModBlockLoot(HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
    }

    @Override
    protected void generate() {
        HolderLookup.RegistryLookup<Enchantment> enchantments = this.registries.lookupOrThrow(Registries.ENCHANTMENT);

        add(ModBlocks.BAUXITE_ORE.get(), block -> createSilkTouchDispatchTable(block,
                applyExplosionDecay(block, LootItem.lootTableItem(ModItems.BAUXITE.get())
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 3.0F)))
                        .apply(ApplyBonusCount.addOreBonusCount(enchantments.getOrThrow(Enchantments.FORTUNE))))));

        add(ModBlocks.SALTPETER_BLOCK.get(), block -> createSilkTouchDispatchTable(block,
                applyExplosionDecay(block, LootItem.lootTableItem(ModItems.SALTPETER.get())
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(2.0F, 4.0F)))
                        .apply(SetItemCountFunction.setCount(ConstantValue.exactly(4.0F))
                                .when(MatchTool.toolMatches(ItemPredicate.Builder.item().of(ItemTags.SHOVELS)))))));

        dropSelf(ModBlocks.BAUXITE_BLOCK.get());
        dropSelf(ModBlocks.ALUMINUM_BLOCK.get());
        dropSelf(ModBlocks.STEEL_BLOCK.get());
        dropSelf(ModBlocks.TARGET_BEACON.get());
        dropSelf(ModBlocks.ABYSSAL_PORTAL_FRAME.get());
        add(ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get(), block -> createSilkTouchDispatchTable(block,
                applyExplosionDecay(block, LootItem.lootTableItem(ModItems.ABYSSAL_PORTAL_FRAGMENT.get())
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 2.0F))))));
        dropSelf(ModBlocks.ABYSSAL_STONE_BRICKS.get());
        dropSelf(ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get());
        add(ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.ABYSSAL_STONE_BRICK_WALL.get());
        dropSelf(ModBlocks.ABYSSAL_GLOW_STONE.get());
        dropSelf(ModBlocks.ABYSSAL_STEEL_DECK.get());
        dropSelf(ModBlocks.RUNWAY_MARKING_DECK.get());
        dropSelf(ModBlocks.ABYSSAL_WARNING_LAMP.get());
        dropSelf(ModBlocks.POLISHED_ABYSSAL_STONE.get());
        dropSelf(ModBlocks.POLISHED_ABYSSAL_STONE_STAIRS.get());
        add(ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.ABYSSAL_STONE_TILES.get());
        dropSelf(ModBlocks.ABYSSAL_STONE_TILES_STAIRS.get());
        add(ModBlocks.ABYSSAL_STONE_TILES_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.CHISELED_ABYSSAL_STONE.get());
        dropSelf(ModBlocks.ABYSSAL_STONE_PILLAR.get());
        dropSelf(ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get());
        dropSelf(ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get());
        dropSelf(ModBlocks.RED_ABYSSAL_DECK_LIGHT.get());
        dropSelf(ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get());
        dropSelf(ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get());
        dropSelf(ModBlocks.ABYSSAL_CONCRETE.get());
        dropSelf(ModBlocks.ABYSSAL_CONCRETE_STAIRS.get());
        add(ModBlocks.ABYSSAL_CONCRETE_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.ABYSSAL_STEEL_GRATE.get());
        dropSelf(ModBlocks.ABYSSAL_HULL_PLATE.get());
        dropSelf(ModBlocks.RUNWAY_THRESHOLD_DECK.get());
        dropSelf(ModBlocks.ABYSSAL_STEEL_DECK_STAIRS.get());
        add(ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.HAZARD_STRIPE_BLOCK.get());
        dropSelf(ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get());
        add(ModBlocks.ADMIRALTY.get(), block -> createSinglePropConditionTable(block, AdmiraltyBlock.HALF, DoubleBlockHalf.LOWER)
                .apply(CopyComponentsFunction.copyComponents(CopyComponentsFunction.Source.BLOCK_ENTITY)
                        .include(ModDataComponents.ADMIRALTY_STORAGE.get())
                        .include(DataComponents.CUSTOM_NAME)));
        dropSelf(ModBlocks.HARBOR_SHOP.get());
        machine(ModBlocks.HARBOR_CANTEEN.get(), ModDataComponents.CANTEEN_STORAGE.get());
        dropSelf(ModBlocks.ENGINEERING_BUREAU.get());
        dropSelf(ModBlocks.HARBOR_ACADEMY.get());
        dropSelf(ModBlocks.HOMING_BUOY.get());
        add(ModBlocks.FUEL_BARREL.get(), block -> createSingleItemTable(block).apply(
                CopyComponentsFunction.copyComponents(CopyComponentsFunction.Source.BLOCK_ENTITY)
                        .include(ModDataComponents.FLUID_CONTENT.get())));
        machine(ModBlocks.SHIPYARD.get(), ModDataComponents.SHIPYARD_STORAGE.get());
        machine(ModBlocks.DEVELOPMENT_FACTORY.get(), ModDataComponents.DEVELOPMENT_FACTORY_STORAGE.get());
        machine(ModBlocks.AMMUNITION_FACTORY.get(), ModDataComponents.AMMUNITION_FACTORY_STORAGE.get());
        machine(ModBlocks.OIL_REFINERY.get(), ModDataComponents.OIL_REFINERY_STORAGE.get());
        machine(ModBlocks.PORT_REFINERY.get(), ModDataComponents.PORT_REFINERY_STORAGE.get());
        add(ModBlocks.EXPEDITION_DESK.get(), block -> createSinglePropConditionTable(block,
                com.lex0v0.piranport.content.block.ExpeditionDeskBlock.HALF, DoubleBlockHalf.LOWER)
                .apply(CopyComponentsFunction.copyComponents(CopyComponentsFunction.Source.BLOCK_ENTITY)
                        .include(ModDataComponents.EXPEDITION_DESK_STORAGE.get())));
    }

    // 制造设施按容器完整掉落并携带缓存组件，避免爆炸衰减吞掉已保存的缓存。
    private void machine(Block machine, DataComponentType<?> storage) {
        add(machine, block -> LootTable.lootTable().withPool(LootPool.lootPool()
                .setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(block))).apply(
                CopyComponentsFunction.copyComponents(CopyComponentsFunction.Source.BLOCK_ENTITY).include(storage)));
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return List.of(
                ModBlocks.BAUXITE_ORE.get(),
                ModBlocks.SALTPETER_BLOCK.get(),
                ModBlocks.BAUXITE_BLOCK.get(),
                ModBlocks.ALUMINUM_BLOCK.get(),
                ModBlocks.STEEL_BLOCK.get(),
                ModBlocks.TARGET_BEACON.get(),
                ModBlocks.ABYSSAL_PORTAL_FRAME.get(),
                ModBlocks.CRACKED_ABYSSAL_PORTAL_FRAME.get(),
                ModBlocks.ABYSSAL_STONE_BRICKS.get(),
                ModBlocks.ABYSSAL_STONE_BRICK_STAIRS.get(),
                ModBlocks.ABYSSAL_STONE_BRICK_SLAB.get(),
                ModBlocks.ABYSSAL_STONE_BRICK_WALL.get(),
                ModBlocks.ABYSSAL_GLOW_STONE.get(),
                ModBlocks.ABYSSAL_STEEL_DECK.get(),
                ModBlocks.RUNWAY_MARKING_DECK.get(),
                ModBlocks.ABYSSAL_WARNING_LAMP.get(),
                ModBlocks.POLISHED_ABYSSAL_STONE.get(),
                ModBlocks.POLISHED_ABYSSAL_STONE_STAIRS.get(),
                ModBlocks.POLISHED_ABYSSAL_STONE_SLAB.get(),
                ModBlocks.ABYSSAL_STONE_TILES.get(),
                ModBlocks.ABYSSAL_STONE_TILES_STAIRS.get(),
                ModBlocks.ABYSSAL_STONE_TILES_SLAB.get(),
                ModBlocks.CHISELED_ABYSSAL_STONE.get(),
                ModBlocks.ABYSSAL_STONE_PILLAR.get(),
                ModBlocks.CRACKED_ABYSSAL_STONE_BRICKS.get(),
                ModBlocks.BARNACLED_ABYSSAL_STONE_BRICKS.get(),
                ModBlocks.RED_ABYSSAL_DECK_LIGHT.get(),
                ModBlocks.AMBER_ABYSSAL_DECK_LIGHT.get(),
                ModBlocks.GREEN_ABYSSAL_DECK_LIGHT.get(),
                ModBlocks.ABYSSAL_CONCRETE.get(),
                ModBlocks.ABYSSAL_CONCRETE_STAIRS.get(),
                ModBlocks.ABYSSAL_CONCRETE_SLAB.get(),
                ModBlocks.ABYSSAL_STEEL_GRATE.get(),
                ModBlocks.ABYSSAL_HULL_PLATE.get(),
                ModBlocks.RUNWAY_THRESHOLD_DECK.get(),
                ModBlocks.ABYSSAL_STEEL_DECK_STAIRS.get(),
                ModBlocks.ABYSSAL_STEEL_DECK_SLAB.get(),
                ModBlocks.HAZARD_STRIPE_BLOCK.get(),
                ModBlocks.RUSTED_ABYSSAL_STEEL_DECK.get(),
                ModBlocks.ADMIRALTY.get(),
                ModBlocks.HARBOR_SHOP.get(),
                ModBlocks.HARBOR_CANTEEN.get(),
                ModBlocks.ENGINEERING_BUREAU.get(),
                ModBlocks.HARBOR_ACADEMY.get(),
                ModBlocks.HOMING_BUOY.get(),
                ModBlocks.FUEL_BARREL.get(),
                ModBlocks.SHIPYARD.get(),
                ModBlocks.DEVELOPMENT_FACTORY.get(),
                ModBlocks.AMMUNITION_FACTORY.get(),
                ModBlocks.OIL_REFINERY.get(),
                ModBlocks.EXPEDITION_DESK.get(),
                ModBlocks.PORT_REFINERY.get());
    }
}
