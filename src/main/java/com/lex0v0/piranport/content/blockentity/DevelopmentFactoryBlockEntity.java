package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import com.lex0v0.piranport.registry.ModSounds;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.state.BlockState;

// 单工位开发装备并兼任瞬态装备维修；维修零新增方块实体持久状态，与开发任务完全互不干扰。
public final class DevelopmentFactoryBlockEntity extends ManufacturingBlockEntity<DevelopmentFactoryRecipe, FactoryBrowseState> {
    public static final int FUEL_CAPACITY = 16000;

    public DevelopmentFactoryBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.DEVELOPMENT_FACTORY.get(), pos, state, FUEL_CAPACITY); }

    @Override protected Item blueprintItem() { return ModItems.EQUIPMENT_BLUEPRINT.get(); }
    @Override protected RecipeType<DevelopmentFactoryRecipe> recipeType() { return ModRecipeTypes.DEVELOPMENT_FACTORY.get(); }
    @Override protected boolean permittedTarget(ItemStack blueprint, ResourceLocation entry) {
        var definition = FactoryCatalog.byId(entry);
        return definition != null && BlueprintRules.allowsType(blueprint, BlueprintType.forCategory(definition.category()));
    }
    @Override protected DevelopmentFactoryRecipe loadRecipe(CompoundTag snapshot) { return DevelopmentFactoryRecipe.fromSnapshot(snapshot); }
    @Override protected FactoryBrowseState newBrowseState() { return new FactoryBrowseState(); }
    @Override protected FactoryBrowseState loadBrowseState(CompoundTag tag) { return FactoryBrowseState.load(tag); }
    @Override protected DataComponentType<CustomData> storageComponent() { return ModDataComponents.DEVELOPMENT_FACTORY_STORAGE.get(); }

    public static int playerEngineeringLevel(Player player, ResourceLocation nodeId) {
        if (player == null || nodeId == null) return 0;
        return EngineeringAttributeApplier.bonusesFor(player, null).level(nodeId);
    }

    // 计算单件受损装备的维修费用（查询现行开发配方，缺配方回退默认；精确到钢/铝粒，接入精密维护效果值折扣）。
    public EquipmentSurvivalMath.RepairCost repairCostFor(ItemStack stack) {
        return repairCostForDelta(stack, 0.0);
    }

    public EquipmentSurvivalMath.RepairCost repairCostFor(ItemStack stack, int precisionMaintenanceLevel) {
        int lv = Math.clamp(precisionMaintenanceLevel, 0, EquipmentSurvivalMath.MAX_ENGINEERING_NODE_LEVEL);
        return repairCostForDelta(stack, -0.10 * lv);
    }

    public EquipmentSurvivalMath.RepairCost repairCostForDelta(ItemStack stack, double repairCostDelta) {
        if (stack == null || stack.isEmpty() || stack.getDamageValue() <= 0 || stack.getMaxDamage() <= 0) {
            return EquipmentSurvivalMath.RepairCost.ZERO;
        }
        var defOpt = EquipmentRules.definition(stack);
        if (defOpt.isEmpty()) return EquipmentSurvivalMath.RepairCost.ZERO;
        DevelopmentFactoryRecipe r = recipe(defOpt.get().id());
        int fuel = r != null ? r.fuel() : EquipmentSurvivalMath.DEFAULT_RECIPE_FUEL;
        int steel = r != null ? r.steel() : EquipmentSurvivalMath.DEFAULT_RECIPE_STEEL_INGOTS;
        int alum = r != null ? r.aluminum() : EquipmentSurvivalMath.DEFAULT_RECIPE_ALUMINUM_INGOTS;
        return EquipmentSurvivalMath.computeRepairCostWithDelta(
                stack.getDamageValue(), stack.getMaxDamage(), fuel, steel, alum, repairCostDelta);
    }

    // 计算单件耐久装备的解体金属粒回收（满耐久/半损/损毁均可解体，接入舰装解体回收效果值增幅）。
    public EquipmentSurvivalMath.SalvageMetalYield salvageMetalFor(ItemStack stack, int dismantlingLevel) {
        int lv = Math.clamp(dismantlingLevel, 0, EquipmentSurvivalMath.MAX_ENGINEERING_NODE_LEVEL);
        return salvageMetalForBonus(stack, 0.10 * lv);
    }

    public EquipmentSurvivalMath.SalvageMetalYield salvageMetalForBonus(ItemStack stack, double salvageMetalBonus) {
        if (!DevelopmentFactoryMenu.isDismantlableEquipment(stack)) {
            return EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        }
        var defOpt = EquipmentRules.definition(stack);
        if (defOpt.isEmpty()) return EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        DevelopmentFactoryRecipe r = recipe(defOpt.get().id());
        int steel = r != null ? r.steel() : EquipmentSurvivalMath.DEFAULT_RECIPE_STEEL_INGOTS;
        int alum = r != null ? r.aluminum() : EquipmentSurvivalMath.DEFAULT_RECIPE_ALUMINUM_INGOTS;
        return EquipmentSurvivalMath.computeSalvageMetalWithBonus(
                stack.getDamageValue(), stack.getMaxDamage(), steel, alum, salvageMetalBonus);
    }

    // 原子执行本轮所选在装与手动装备的瞬时修复：校验目标与材料充足后一次性扣料并修满，失败零副作用。
    public boolean executeAtomicRepair(ServerPlayer player, long expectedCoreGen,
                                       List<PlayerRiggingRules.EquippedRepairTarget> equippedTargets,
                                       Container manualContainer,
                                       List<Integer> manualSlots) {
        if (!usable() || player == null || player.isSpectator()) return false;
        List<PlayerRiggingRules.EquippedRepairTarget> eqList = equippedTargets == null ? List.of() : equippedTargets;
        List<Integer> manList = manualSlots == null ? List.of() : manualSlots;
        if (eqList.isEmpty() && manList.isEmpty()) return false;

        Set<Long> seenEq = new HashSet<>();
        for (var t : eqList) {
            if (t == null || !seenEq.add(((long) t.region().ordinal() << 32) | (t.slotIndex() & 0xFFFFFFFFL))) {
                return false;
            }
        }
        Set<Integer> seenMan = new HashSet<>();
        for (Integer slot : manList) {
            if (slot == null || manualContainer == null || slot < 0
                    || slot >= manualContainer.getContainerSize() || !seenMan.add(slot)) {
                return false;
            }
        }

        if (!eqList.isEmpty() && !PlayerRiggingRules.repairEquippedCoreSlots(player, expectedCoreGen, eqList, true)) {
            return false;
        }

        double repairCostDelta = EngineeringAttributeApplier.bonusesFor(player, null).effectValue("repair_cost");
        EquipmentSurvivalMath.RepairCost total = EquipmentSurvivalMath.RepairCost.ZERO;
        for (var t : eqList) {
            total = total.add(repairCostForDelta(PlayerRiggingRules.readRegionItem(player, t.region(), t.slotIndex()), repairCostDelta));
        }
        for (int slot : manList) {
            ItemStack cur = manualContainer.getItem(slot);
            if (!DevelopmentFactoryMenu.isRepairableEquipment(cur)) return false;
            total = total.add(repairCostForDelta(cur, repairCostDelta));
        }

        if (!player.isCreative() && !canSpendFuelAndMetals(total.fuelMb(), total.steelNuggets(), total.aluminumNuggets())) {
            return false;
        }
        if (!eqList.isEmpty() && !PlayerRiggingRules.repairEquippedCoreSlots(player, expectedCoreGen, eqList, false)) {
            return false;
        }
        if (!player.isCreative() && !spendFuelAndMetals(total.fuelMb(), total.steelNuggets(), total.aluminumNuggets(), player)) {
            return false;
        }
        for (int slot : manList) {
            ItemStack stack = manualContainer.getItem(slot);
            stack.set(DataComponents.DAMAGE, 0);
            manualContainer.setItem(slot, stack);
        }
        if (manualContainer != null && !manList.isEmpty()) {
            manualContainer.setChanged();
        }
        if (level != null) {
            level.playSound(null, worldPosition, ModSounds.REPAIR_COMPLETE.get(), SoundSource.BLOCKS, 0.65F, 1.05F);
        }
        ModLog.machine(ModLog.Event.FACTORY_REPAIR, this, "player", player.getUUID(),
                "equipped", eqList.size(), "manual", manList.size(),
                "fuel", player.isCreative() ? 0 : total.fuelMb(),
                "steelNuggets", player.isCreative() ? 0 : total.steelNuggets(),
                "aluminumNuggets", player.isCreative() ? 0 : total.aluminumNuggets());
        return true;
    }

    // 原子执行本轮装备解体：金属粒优先回填工厂 12 格缓存（溢出进背包/掉落），舾装图纸直发玩家背包/掉落，零耗油不扰开发。
    public boolean executeAtomicDismantle(ServerPlayer player, Container manualContainer, List<Integer> manualSlots) {
        if (!usable() || player == null || player.isSpectator() || manualContainer == null) return false;
        if (manualSlots == null || manualSlots.isEmpty()) return false;

        Set<Integer> seenSlots = new HashSet<>();
        for (Integer slot : manualSlots) {
            if (slot == null || slot < 0 || slot >= manualContainer.getContainerSize() || !seenSlots.add(slot)) {
                return false;
            }
        }

        var bonuses = EngineeringAttributeApplier.bonusesFor(player, null);
        int dismantleLv = bonuses.level(EngineeringTechMath.RIGGING_DISMANTLING);
        double salvageMetalBonus = bonuses.effectValue("salvage_metal");
        EquipmentSurvivalMath.SalvageMetalYield totalMetals = EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        int totalBlueprints = 0;

        for (int slot : manualSlots) {
            ItemStack cur = manualContainer.getItem(slot);
            if (!DevelopmentFactoryMenu.isDismantlableEquipment(cur)) return false;
            totalMetals = totalMetals.add(salvageMetalForBonus(cur, salvageMetalBonus));
        }

        for (int slot : manualSlots) {
            ItemStack cur = manualContainer.getItem(slot);
            var def = EquipmentRules.definition(cur).orElseThrow();
            totalBlueprints += EquipmentSurvivalMath.salvageBlueprintSpecWithBonus(
                    def.tier(), bonuses.salvageBlueprintBonus(def.tier())).roll(player.getRandom().nextDouble());
            manualContainer.setItem(slot, ItemStack.EMPTY);
        }
        manualContainer.setChanged();

        returnItemChunked(ModItems.STEEL_NUGGET.get(), totalMetals.steelNuggets(), player);
        returnItemChunked(ModItems.ALUMINUM_NUGGET.get(), totalMetals.aluminumNuggets(), player);
        giveBlueprintsChunked(player, totalBlueprints);
        changed();

        if (level != null) {
            level.playSound(null, worldPosition, ModSounds.REPAIR_COMPLETE.get(), SoundSource.BLOCKS, 0.65F, 1.22F);
        }
        player.displayClientMessage(Component.translatable("message.piranport.development_factory.dismantle_done",
                manualSlots.size(), totalMetals.steelNuggets(), totalMetals.aluminumNuggets(), totalBlueprints), true);
        ModLog.machine(ModLog.Event.FACTORY_DISMANTLE, this, "player", player.getUUID(),
                "count", manualSlots.size(), "dismantleLv", dismantleLv,
                "steelNuggets", totalMetals.steelNuggets(), "aluminumNuggets", totalMetals.aluminumNuggets(),
                "outfittingBlueprints", totalBlueprints);
        return true;
    }

    private void returnItemChunked(Item item, int totalCount, ServerPlayer actor) {
        int remaining = totalCount;
        while (remaining > 0) {
            int batch = Math.min(64, remaining);
            returnItem(new ItemStack(item, batch), actor);
            remaining -= batch;
        }
    }

    private static void giveBlueprintsChunked(ServerPlayer player, int totalCount) {
        int remaining = totalCount;
        while (remaining > 0) {
            int batch = Math.min(64, remaining);
            StarterShipPackItem.giveOrDrop(player, new ItemStack(ModItems.OUTFITTING_BLUEPRINT.get(), batch));
            remaining -= batch;
        }
    }

    @Override public Component getDisplayName() { return Component.translatable("block.piranport.development_factory"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return player.isSpectator() ? null : new DevelopmentFactoryMenu(id, playerInventory, this); }
}
