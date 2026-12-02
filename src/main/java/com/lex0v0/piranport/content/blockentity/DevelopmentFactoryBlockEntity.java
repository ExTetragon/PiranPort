package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import com.lex0v0.piranport.content.blockentity.manufacturing.FactoryBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.ManufacturingBlockEntity;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu;
import com.lex0v0.piranport.content.recipe.DevelopmentFactoryRecipe;
import com.lex0v0.piranport.content.recipe.FactoryCatalog;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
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

    public record ManualRepairTarget(int manualSlot, ResourceLocation expectedModelId, int expectedDamage, ItemStack expectedSnapshot) {}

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

    // 计算单件受损装备的维修费用（查询现行开发配方，缺配方回退默认；精确到钢/铝粒）。
    public EquipmentSurvivalMath.RepairCost repairCostFor(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getDamageValue() <= 0 || stack.getMaxDamage() <= 0) {
            return EquipmentSurvivalMath.RepairCost.ZERO;
        }
        var defOpt = EquipmentRules.definition(stack);
        if (defOpt.isEmpty()) return EquipmentSurvivalMath.RepairCost.ZERO;
        DevelopmentFactoryRecipe r = recipe(defOpt.get().id());
        int fuel = r != null ? r.fuel() : EquipmentSurvivalMath.DEFAULT_RECIPE_FUEL;
        int steel = r != null ? r.steel() : EquipmentSurvivalMath.DEFAULT_RECIPE_STEEL_INGOTS;
        int alum = r != null ? r.aluminum() : EquipmentSurvivalMath.DEFAULT_RECIPE_ALUMINUM_INGOTS;
        return EquipmentSurvivalMath.computeRepairCost(stack.getDamageValue(), stack.getMaxDamage(), fuel, steel, alum);
    }

    // 原子执行本轮所选在装与手动装备的瞬时修复：先全量模拟验签与验资，全部通过后一次性扣料并修满，失败零副作用。
    public boolean executeAtomicRepair(ServerPlayer player, long expectedCoreGen,
                                       List<PlayerRiggingRules.EquippedRepairTarget> equippedTargets,
                                       Container manualContainer,
                                       List<ManualRepairTarget> manualTargets) {
        if (!usable() || player == null || player.isSpectator()) return false;
        List<PlayerRiggingRules.EquippedRepairTarget> eqList = equippedTargets == null ? List.of() : equippedTargets;
        List<ManualRepairTarget> manList = manualTargets == null ? List.of() : manualTargets;
        if (eqList.isEmpty() && manList.isEmpty()) return false;

        // 防止客户端伪造重复槽位导致重复计费或越界。
        Set<Long> seenEq = new HashSet<>();
        for (var t : eqList) {
            if (t == null || !seenEq.add(((long) t.region().ordinal() << 32) | (t.slotIndex() & 0xFFFFFFFFL))) {
                return false;
            }
        }
        Set<Integer> seenMan = new HashSet<>();
        for (var t : manList) {
            if (t == null || manualContainer == null || t.manualSlot() < 0
                    || t.manualSlot() >= manualContainer.getContainerSize() || !seenMan.add(t.manualSlot())) {
                return false;
            }
        }

        // 1. 模拟核验身上配装目标（世代、槽位、型号、耐久与除耐久外组件签名）。
        if (!eqList.isEmpty() && !PlayerRiggingRules.repairEquippedCoreSlots(player, expectedCoreGen, eqList, true)) {
            return false;
        }

        // 2. 模拟核验手动槽目标并汇总全部维修费用。
        EquipmentSurvivalMath.RepairCost total = EquipmentSurvivalMath.RepairCost.ZERO;
        for (var t : eqList) {
            ItemStack cur = PlayerRiggingRules.readRegionItem(player, t.region(), t.slotIndex());
            total = total.add(repairCostFor(cur));
        }
        for (var t : manList) {
            ItemStack cur = manualContainer.getItem(t.manualSlot());
            if (cur.isEmpty() || cur.getDamageValue() <= 0) return false;
            var defOpt = EquipmentRules.definition(cur);
            if (defOpt.isEmpty() || !defOpt.get().id().equals(t.expectedModelId())) return false;
            if (cur.getDamageValue() != t.expectedDamage()) return false;
            if (t.expectedSnapshot() == null || !ItemStack.matches(cur, t.expectedSnapshot())) return false;
            total = total.add(repairCostFor(cur));
        }

        // 3. 创造模式免扣料；非创造模式先纯模拟验资，确认资源足够再执行提交，避免核心写回失败造成白扣材料。
        if (!player.isCreative() && !canSpendFuelAndMetals(total.fuelMb(), total.steelNuggets(), total.aluminumNuggets())) {
            return false;
        }

        // 4. 提交在装修复：核心写回若因任意校验失败立即中止，此时尚未扣料且手动槽未动。
        if (!eqList.isEmpty() && !PlayerRiggingRules.repairEquippedCoreSlots(player, expectedCoreGen, eqList, false)) {
            return false;
        }

        // 5. 扣除工厂燃油与钢/铝缓存并修满手动槽（保留身份、自定义名与飞机燃油）。
        if (!player.isCreative()) {
            if (!spendFuelAndMetals(total.fuelMb(), total.steelNuggets(), total.aluminumNuggets(), player)) {
                return false;
            }
        }
        for (var t : manList) {
            ItemStack stack = manualContainer.getItem(t.manualSlot());
            stack.set(DataComponents.DAMAGE, 0);
            manualContainer.setItem(t.manualSlot(), stack);
        }
        if (manualContainer != null && !manList.isEmpty()) {
            manualContainer.setChanged();
        }
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.55F, 1.25F);
        }
        ModLog.machine(ModLog.Event.FACTORY_REPAIR, this, "player", player.getUUID(),
                "equipped", eqList.size(), "manual", manList.size(),
                "fuel", player.isCreative() ? 0 : total.fuelMb(),
                "steelNuggets", player.isCreative() ? 0 : total.steelNuggets(),
                "aluminumNuggets", player.isCreative() ? 0 : total.aluminumNuggets());
        return true;
    }

    @Override public Component getDisplayName() { return Component.translatable("block.piranport.development_factory"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return new DevelopmentFactoryMenu(id, playerInventory, this); }
}
