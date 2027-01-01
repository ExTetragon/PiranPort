package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingMaterials;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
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
import org.jetbrains.annotations.Nullable;

// 单工位开发装备并兼任瞬态装备维修；维修零新增方块实体持久状态，与开发任务完全互不干扰。
public final class DevelopmentFactoryBlockEntity extends ManufacturingBlockEntity<DevelopmentFactoryRecipe, FactoryBrowseState> {
    public static final int FUEL_CAPACITY = 16000;

    public DevelopmentFactoryBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.DEVELOPMENT_FACTORY.get(), pos, state, FUEL_CAPACITY); }

    @Override protected Item blueprintItem() { return ModItems.EQUIPMENT_BLUEPRINT.get(); }
    @Override protected RecipeType<DevelopmentFactoryRecipe> recipeType() { return ModRecipeTypes.DEVELOPMENT_FACTORY.get(); }
    @Override public @Nullable BlueprintType requiredBlueprint(ResourceLocation entry) {
        var definition = FactoryCatalog.byId(entry);
        return definition == null ? null : BlueprintType.forCategory(definition.category());
    }
    @Override protected DevelopmentFactoryRecipe loadRecipe(CompoundTag snapshot) { return DevelopmentFactoryRecipe.fromSnapshot(snapshot); }
    @Override protected FactoryBrowseState newBrowseState() { return new FactoryBrowseState(); }
    @Override protected FactoryBrowseState loadBrowseState(CompoundTag tag) { return FactoryBrowseState.load(tag); }
    @Override protected DataComponentType<CustomData> storageComponent() { return ModDataComponents.DEVELOPMENT_FACTORY_STORAGE.get(); }

    // 计算单件受损装备的维修费用（查询现行开发配方，缺配方回退默认；精确到钢/铝粒，接入精密维护效果值折扣）。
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

    // 计算单件耐久装备的解体金属粒回收（满耐久/半损/损毁均可解体，仅返还基础钢/铝粒）。
    public EquipmentSurvivalMath.SalvageMetalYield salvageMetalFor(ItemStack stack) {
        if (!DevelopmentFactoryMenu.isDismantlableEquipment(stack)) {
            return EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        }
        var defOpt = EquipmentRules.definition(stack);
        if (defOpt.isEmpty()) return EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        DevelopmentFactoryRecipe r = recipe(defOpt.get().id());
        int steel = r != null ? r.steel() : EquipmentSurvivalMath.DEFAULT_RECIPE_STEEL_INGOTS;
        int alum = r != null ? r.aluminum() : EquipmentSurvivalMath.DEFAULT_RECIPE_ALUMINUM_INGOTS;
        return EquipmentSurvivalMath.computeSalvageMetal(
                stack.getDamageValue(), stack.getMaxDamage(), steel, alum);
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

        var payment = player.isCreative() ? null : planRepair(total.fuelMb(), total.steelNuggets(), total.aluminumNuggets());
        if (!player.isCreative() && payment == null) return false;
        if (!eqList.isEmpty() && !PlayerRiggingRules.repairEquippedCoreSlots(player, expectedCoreGen, eqList, false)) {
            return false;
        }
        if (payment != null) spendRepairMaterials(payment, (int) total.fuelMb(), player);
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

    // 0.6.5 战利品一键无料满修满油：瞬间修满身上穿戴核心与手动槽全部受损/缺油装备，0 耗油钢铝。
    public boolean executeTrophyFullRefit(ServerPlayer player, Container manualContainer) {
        if (!usable() || player == null || player.isSpectator()) return false;
        int eqCount = PlayerRiggingRules.countEquippedRefitTargets(player);
        java.util.List<Integer> manSlots = new java.util.ArrayList<>();
        if (manualContainer != null) {
            for (int i = 0; i < manualContainer.getContainerSize(); i++) {
                if (PlayerRiggingRules.needsEquipmentRefit(manualContainer.getItem(i))) {
                    manSlots.add(i);
                }
            }
        }
        int total = eqCount + manSlots.size();
        if (total <= 0) {
            player.displayClientMessage(Component.translatable("message.piranport.refit.none_needed"), true);
            return false;
        }
        int cost = PlayerRiggingRules.computeRefitTrophyCost(total);
        Item trophy = ModItems.NAVAL_TROPHY.get();
        if (!player.isCreative()) {
            int invCount = com.lex0v0.piranport.util.InventoryUtil.countMatching(player.getInventory(), s -> s.is(trophy));
            int cargoCount = PlayerRiggingRules.canModifyRegion(player, com.lex0v0.piranport.content.item.rigging.RiggingRegion.CARGO)
                    ? PlayerRiggingRules.countRegionMatching(player, com.lex0v0.piranport.content.item.rigging.RiggingRegion.CARGO, s -> s.is(trophy))
                    : 0;
            if ((long) invCount + cargoCount < cost) {
                player.displayClientMessage(Component.translatable("message.piranport.harbor_desk.insufficient_trophy"), true);
                return false;
            }
            int remaining = cost;
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && st.is(trophy)) {
                    int take = Math.min(remaining, st.getCount());
                    st.shrink(take);
                    remaining -= take;
                }
            }
            if (remaining < cost) inv.setChanged();
            if (remaining > 0) {
                PlayerRiggingRules.consumeRegionMatching(player,
                        com.lex0v0.piranport.content.item.rigging.RiggingRegion.CARGO, s -> s.is(trophy),
                        remaining, null, true);
            }
        }
        int done = eqCount > 0 ? PlayerRiggingRules.executeFullEquippedRefit(player) : 0;
        for (int slot : manSlots) {
            ItemStack st = manualContainer.getItem(slot);
            PlayerRiggingRules.refitEquipmentStackInPlace(st);
            manualContainer.setItem(slot, st);
            done++;
        }
        if (manualContainer != null && !manSlots.isEmpty()) {
            manualContainer.setChanged();
        }
        if (level != null) {
            level.playSound(null, worldPosition, ModSounds.REPAIR_COMPLETE.get(), SoundSource.BLOCKS, 0.70F, 1.12F);
        }
        player.displayClientMessage(player.isCreative()
                ? Component.translatable("message.piranport.refit.done", done)
                : Component.translatable("message.piranport.refit.trophy_done", done, cost), true);
        return true;
    }

    public record DismantleSummary(int count, EquipmentSurvivalMath.SalvageMetalYield metals, int returnedFuelMb, int xp) {
        public boolean canReturnMetals() {
            return metals.steelNuggets() + metals.aluminumNuggets() <= (long) count * ManufacturingMaterials.MAX_METAL_NUGGETS;
        }
    }

    public DismantleSummary summarizeDismantle(List<ItemStack> targets) {
        EquipmentSurvivalMath.SalvageMetalYield metals = EquipmentSurvivalMath.SalvageMetalYield.ZERO;
        long fuel = 0;
        int xp = 0;
        for (ItemStack stack : targets) {
            metals = metals.add(salvageMetalFor(stack));
            if (EquipmentRules.isAircraft(stack)) fuel += EquipmentRules.fuel(stack).getFluid().getAmount();
            double remaining = stack.getMaxDamage() <= 0 ? 0.0
                    : (double) (stack.getMaxDamage() - Math.clamp(stack.getDamageValue(), 0, stack.getMaxDamage())) / stack.getMaxDamage();
            xp += EquipmentSurvivalMath.computeSalvageXp(EquipmentRules.definition(stack).orElseThrow().tier(), remaining);
        }
        return new DismantleSummary(targets.size(), metals, (int) Math.min(Integer.MAX_VALUE, fuel), xp);
    }

    public boolean executeAtomicDismantle(ServerPlayer player, Container manualContainer, List<Integer> manualSlots) {
        if (!usable() || player == null || player.isSpectator() || manualContainer == null) return false;
        if (manualSlots == null || manualSlots.isEmpty()) return false;

        Set<Integer> seenSlots = new HashSet<>();
        for (Integer slot : manualSlots) {
            if (slot == null || slot < 0 || slot >= manualContainer.getContainerSize() || !seenSlots.add(slot)) {
                return false;
            }
        }

        List<ItemStack> targets = manualSlots.stream().map(manualContainer::getItem).toList();
        if (!targets.stream().allMatch(DevelopmentFactoryMenu::isDismantlableEquipment)) return false;
        var summary = summarizeDismantle(targets);
        if (!summary.canReturnMetals()) {
            player.displayClientMessage(Component.translatable("gui.piranport.development_factory.dismantle.too_large"), true);
            return false;
        }
        var totalMetals = summary.metals();
        int totalReturnedFuelMb = summary.returnedFuelMb();
        int totalXp = summary.xp();

        for (int slot : manualSlots) {
            manualContainer.setItem(slot, ItemStack.EMPTY);
        }
        manualContainer.setChanged();

        returnItemChunked(ModItems.STEEL_NUGGET.get(), totalMetals.steelNuggets(), player);
        returnItemChunked(ModItems.ALUMINUM_NUGGET.get(), totalMetals.aluminumNuggets(), player);
        int absorbedFuel = fillFuelDirect(totalReturnedFuelMb);
        if (totalXp > 0) {
            player.giveExperiencePoints(totalXp);
        }
        changed();

        if (level != null) {
            level.playSound(null, worldPosition, ModSounds.REPAIR_COMPLETE.get(), SoundSource.BLOCKS, 0.65F, 1.22F);
        }
        if (absorbedFuel > 0) {
            player.displayClientMessage(Component.translatable("message.piranport.development_factory.dismantle_done_full",
                    manualSlots.size(), totalMetals.steelNuggets(), totalMetals.aluminumNuggets(), absorbedFuel, totalXp), false);
        } else {
            player.displayClientMessage(Component.translatable("message.piranport.development_factory.dismantle_done_xp",
                    manualSlots.size(), totalMetals.steelNuggets(), totalMetals.aluminumNuggets(), totalXp), false);
        }
        ModLog.machine(ModLog.Event.FACTORY_DISMANTLE, this, "player", player.getUUID(),
                "count", manualSlots.size(),
                "steelNuggets", totalMetals.steelNuggets(), "aluminumNuggets", totalMetals.aluminumNuggets(),
                "returnedFuelMb", absorbedFuel, "xp", totalXp);
        return true;
    }

    private void returnItemChunked(Item item, long remaining, ServerPlayer actor) {
        while (remaining > 0) {
            int batch = (int) Math.min(64, remaining);
            returnItem(new ItemStack(item, batch), actor);
            remaining -= batch;
        }
    }

    @Override public Component getDisplayName() { return Component.translatable("block.piranport.development_factory"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return player.isSpectator() ? null : new DevelopmentFactoryMenu(id, playerInventory, this); }
}
