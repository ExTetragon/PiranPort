package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.block.PortRefineryBlock;
import com.lex0v0.piranport.content.harbor.HarborBoundMachine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.HarborRecord;
import com.lex0v0.piranport.content.item.harbor.SalvageCrateItem;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingSlotRules;
import com.lex0v0.piranport.content.menu.PortRefineryMenu;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath;
import com.lex0v0.piranport.domain.expedition.PortRefineryMath.BonusYieldRoll;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition.IngredientSpec;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.expedition.RouteOverrideRule;
import com.lex0v0.piranport.domain.expedition.SalvageCrateKind;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

// 港务分选精炼台：8,000 mB 燃油供热、12 入 / 12 出 / 1 格值班舰核槽（绝不对外部暴露，零磨损不占队数，最高 1.5× 速与每件粗矿 1.5× 颗粒微增殖）、0 耗油拆包 salvage_crate、8 大类 + 6 条精确物品/标签覆盖路由、支持野外独立运行。
public final class PortRefineryBlockEntity extends BlockEntity implements HarborBoundMachine, MenuProvider {
    public static final int INPUT_SLOTS = PortRefineryMath.INPUT_SLOTS;
    public static final int OUTPUT_SLOTS = PortRefineryMath.OUTPUT_SLOTS;
    public static final int MAX_OVERRIDES = PortRefineryMath.MAX_OVERRIDE_RULES;

    private final ItemStackHandler inputSlots = new ItemStackHandler(INPUT_SLOTS) {
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return RiggingSlotRules.canInsertIntoMachineInput(stack);
        }
        @Override protected void onContentsChanged(int slot) { workDirty = true; setChanged(); }
    };
    private final ItemStackHandler outputSlots = new ItemStackHandler(OUTPUT_SLOTS) {
        @Override protected void onContentsChanged(int slot) { notifyInventoryChanged(); }
    };
    private final ItemStackHandler dutyCoreSlot = new ItemStackHandler(1) {
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return ExpeditionDeskBlockEntity.isValidCoreStack(stack);
        }
        @Override protected void onContentsChanged(int slot) { workDirty = true; setChanged(); }
    };
    private final FluidTank fuelTank = new FluidTank(PortRefineryMath.FUEL_TANK_CAPACITY,
            s -> s.is(ModFluids.FUEL_OIL.get())) {
        @Override protected void onContentsChanged() { workDirty = true; setChanged(); }
    };

    private final IItemHandler externalItems = new ExternalItemHandler();
    private final IFluidHandler externalFluid = new FillOnlyFuelHandler();

    private final EnumMap<RouteCategory, Integer> routeTargets = new EnumMap<>(RouteCategory.class);
    private final List<RouteOverrideRule> overrides = new ArrayList<>(MAX_OVERRIDES);

    private @Nullable UUID boundHarborId;
    private String activeJobKey = "";
    private int progress;
    private int currentJobTicks = 1;
    private boolean harvestDrop;
    // P1 脏标与预编译配方索引缓存：空闲与加工中零扫描、零堆分配。
    private transient boolean workDirty = true;
    private transient long cachedCatalogRev = Long.MIN_VALUE;
    private transient long cachedTagEpoch = Long.MIN_VALUE;
    private transient @Nullable ActiveWork cachedWork;
    private final transient int[] inputCountScratch = new int[INPUT_SLOTS];
    private final transient int[] outCountScratch = new int[OUTPUT_SLOTS];
    private final transient Item[] outItemScratch = new Item[OUTPUT_SLOTS];

    private static final java.util.concurrent.atomic.AtomicLong TAG_EPOCH = new java.util.concurrent.atomic.AtomicLong();
    private static volatile @Nullable CompiledCatalog compiledCatalog;

    public static void invalidateCompiledCatalog() {
        TAG_EPOCH.incrementAndGet();
        compiledCatalog = null;
    }

    private record CompiledIngredient(@Nullable Item exactItem, @Nullable TagKey<Item> tag, int count) {
        boolean matches(ItemStack stack) {
            if (stack.isEmpty()) return false;
            if (exactItem != null) return stack.getItem() == exactItem;
            return tag != null && stack.is(tag);
        }
    }

    private record CompiledRecipe(
            PortRefineryRecipeDefinition def,
            List<CompiledIngredient> inputs,
            Item outputItem,
            @Nullable Item nuggetItem,
            int priority,
            String workKey) {}

    private static final class CompiledCatalog {
        final long catalogRev;
        final long tagEpoch;
        final List<CompiledRecipe> byPriorityDesc;
        final List<CompiledIngredient> singleInputMatchers;
        final java.util.Map<Item, Boolean> singleInputCoveredCache = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.Map<Item, java.util.Optional<PortRefineryRecipeDefinition>> foreignOreCache = new java.util.concurrent.ConcurrentHashMap<>();

        CompiledCatalog(long catalogRev, long tagEpoch, List<CompiledRecipe> byPriorityDesc,
                        List<CompiledIngredient> singleInputMatchers) {
            this.catalogRev = catalogRev;
            this.tagEpoch = tagEpoch;
            this.byPriorityDesc = byPriorityDesc;
            this.singleInputMatchers = singleInputMatchers;
        }

        static CompiledCatalog current(long catRev, long tEpoch) {
            CompiledCatalog cur = compiledCatalog;
            if (cur != null && cur.catalogRev == catRev && cur.tagEpoch == tEpoch) {
                return cur;
            }
            List<CompiledRecipe> list = new ArrayList<>();
            List<CompiledIngredient> singles = new ArrayList<>();
            for (PortRefineryRecipeDefinition r : PortRefineryCatalog.all()) {
                Item outItem = BuiltInRegistries.ITEM.get(r.outputItem());
                if (outItem == Items.AIR) continue;
                List<CompiledIngredient> cInputs = new ArrayList<>(r.inputs().size());
                int totalIn = 0;
                boolean valid = true;
                for (IngredientSpec sp : r.inputs()) {
                    totalIn += sp.count();
                    if (sp.itemId() != null) {
                        Item exact = BuiltInRegistries.ITEM.get(sp.itemId());
                        if (exact == Items.AIR) { valid = false; break; }
                        cInputs.add(new CompiledIngredient(exact, null, sp.count()));
                    } else if (sp.tagId() != null) {
                        ResourceLocation tid = ResourceLocation.tryParse(sp.tagId());
                        if (tid == null) { valid = false; break; }
                        cInputs.add(new CompiledIngredient(null, TagKey.create(Registries.ITEM, tid), sp.count()));
                    } else {
                        valid = false; break;
                    }
                }
                if (!valid) continue;
                if (cInputs.size() == 1) {
                    singles.add(cInputs.getFirst());
                }
                Item nug = resolveNuggetItem(r);
                int priority = (r.fuelCostMb() > 0 ? 1000 : 0) + r.inputs().size() * 100 + totalIn;
                list.add(new CompiledRecipe(r, List.copyOf(cInputs), outItem, nug, priority, "rec:" + r.id()));
            }
            // 按 priority 严格降序（保留原目录出现顺序作稳定平局），首个命中即最优解。
            list.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
            CompiledCatalog built = new CompiledCatalog(catRev, tEpoch, List.copyOf(list), List.copyOf(singles));
            compiledCatalog = built;
            return built;
        }

        boolean isCoveredBySingleInput(ItemStack stack) {
            Item item = stack.getItem();
            Boolean hit = singleInputCoveredCache.get(item);
            if (hit != null) return hit;
            boolean covered = false;
            for (CompiledIngredient ci : singleInputMatchers) {
                if (ci.matches(stack)) { covered = true; break; }
            }
            singleInputCoveredCache.put(item, covered);
            return covered;
        }

        @Nullable PortRefineryRecipeDefinition foreignRawOre(ItemStack stack) {
            Item item = stack.getItem();
            var hit = foreignOreCache.get(item);
            if (hit != null) return hit.orElse(null);
            PortRefineryRecipeDefinition resolved = resolveDynamicForeignRawOre(stack);
            foreignOreCache.put(item, java.util.Optional.ofNullable(resolved));
            return resolved;
        }
    }

    public PortRefineryBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PORT_REFINERY.get(), pos, state);
        for (int i = 0; i < MAX_OVERRIDES; i++) {
            overrides.add(new RouteOverrideRule(false, null, 0));
        }
    }

    public IItemHandler items(@Nullable Direction side) { return externalItems; }
    public IFluidHandler fluid(@Nullable Direction side) { return externalFluid; }
    public ItemStackHandler inputSlots() { return inputSlots; }
    public ItemStackHandler outputSlots() { return outputSlots; }
    public ItemStackHandler dutyCoreSlot() { return dutyCoreSlot; }
    public int fuelAmount() { return fuelTank.getFluidAmount(); }
    public int progress() { return progress; }
    public int currentJobTicks() { return Math.max(1, currentJobTicks); }

    public int fillFuelDirect(int mb) {
        if (mb <= 0) return 0;
        return fuelTank.fill(new FluidStack(ModFluids.FUEL_OIL.get(), mb), IFluidHandler.FluidAction.EXECUTE);
    }

    public boolean hasValidDutyCore() {
        return ExpeditionDeskBlockEntity.isValidCoreStack(dutyCoreSlot.getStackInSlot(0));
    }

    public int dutyProficiency() {
        ItemStack core = dutyCoreSlot.getStackInSlot(0);
        return ExpeditionDeskBlockEntity.isValidCoreStack(core) ? RiggingCoreRules.getProficiency(core) : 0;
    }

    public int routeTarget(RouteCategory category) {
        return routeTargets.getOrDefault(category, 0);
    }

    public void setRouteTarget(RouteCategory category, int nodeId) {
        if (category == null || category.isFluid()) return;
        int safe = Math.max(0, nodeId);
        if (safe == 0) routeTargets.remove(category);
        else routeTargets.put(category, safe);
        setChanged();
    }

    public List<RouteOverrideRule> overrides() {
        return List.copyOf(overrides);
    }

    public void setOverrideRule(int index, RouteOverrideRule rule) {
        if (index < 0 || index >= MAX_OVERRIDES) return;
        overrides.set(index, rule == null ? new RouteOverrideRule(false, null, 0) : rule);
        setChanged();
    }

    public void notifyInventoryChanged() {
        workDirty = true;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    public int comparatorOutput() {
        long cur = 0;
        long max = 0;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack s = outputSlots.getStackInSlot(i);
            cur += s.getCount();
            max += s.isEmpty() ? 64 : Math.max(1, s.getMaxStackSize());
        }
        return PortRefineryMath.comparatorOutput(cur, max);
    }

    @Override public @Nullable UUID boundHarborId() { return boundHarborId; }
    @Override public void setBoundHarborId(@Nullable UUID harborId) { this.boundHarborId = harborId; setChanged(); }
    public void prepareHarvest(boolean pack) { this.harvestDrop = pack; }
    public boolean harvestDrop() { return harvestDrop; }

    @Override
    public void onLoad() {
        super.onLoad();
        HarborRegistrySavedData.adoptOnLoad(this);
    }

    public void dropAllContents(Level lvl, BlockPos dropPos) {
        ItemStack core = dutyCoreSlot.getStackInSlot(0);
        if (!core.isEmpty()) {
            Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), core.copy());
            dutyCoreSlot.setStackInSlot(0, ItemStack.EMPTY);
        }
        for (int i = 0; i < INPUT_SLOTS; i++) {
            ItemStack s = inputSlots.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                inputSlots.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack s = outputSlots.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                outputSlots.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    private record ActiveWork(
            String key,
            int crateSlot,
            @Nullable SalvageCrateKind crateKind,
            @Nullable PortRefineryRecipeDefinition recipe,
            int baseTicks,
            int fuelCostMb) {}

    public static void serverTick(Level level, BlockPos pos, BlockState state, PortRefineryBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        long catRev = PortRefineryCatalog.revision();
        long tEpoch = TAG_EPOCH.get();
        if (be.workDirty || be.cachedCatalogRev != catRev || be.cachedTagEpoch != tEpoch) {
            be.cachedWork = be.findAvailableWork(CompiledCatalog.current(catRev, tEpoch), be.inputSlots, be.fuelAmount());
            be.cachedCatalogRev = catRev;
            be.cachedTagEpoch = tEpoch;
            be.workDirty = false;
        }
        ActiveWork work = be.cachedWork;
        boolean working = false;
        if (work != null) {
            boolean hasCore = be.hasValidDutyCore();
            int prof = hasCore ? be.dutyProficiency() : 0;
            int effTicks = PortRefineryMath.effectiveTicks(work.baseTicks(), prof, hasCore);
            if (!work.key().equals(be.activeJobKey)) {
                be.activeJobKey = work.key();
                be.progress = 0;
            }
            be.currentJobTicks = effTicks;
            working = true;
            be.progress++;
            if (be.progress >= effTicks) {
                be.workDirty = true;
                if (be.executeWork(work, hasCore, prof)) {
                    be.progress = 0;
                } else {
                    be.progress = effTicks; // 输出仓暂满，保底等待不丢料
                    working = false;
                }
            }
        } else if (be.progress != 0 || !be.activeJobKey.isEmpty()) {
            be.progress = 0;
            be.activeJobKey = "";
            be.currentJobTicks = 1;
        }

        if (state.hasProperty(PortRefineryBlock.LIT) && state.getValue(PortRefineryBlock.LIT) != working) {
            sl.setBlock(pos, state.setValue(PortRefineryBlock.LIT, working), Block.UPDATE_CLIENTS);
        }

        if (HarborLogisticsEngine.isStaggeredLogisticsTick(sl.getGameTime(), pos) && be.hasAnyOutput()) {
            be.pushOutputsToHarbor(sl);
        }
    }

    private boolean hasAnyOutput() {
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            if (!outputSlots.getStackInSlot(i).isEmpty()) return true;
        }
        return false;
    }

    public enum FillStatus { READY, OTHER_WORK, OUTPUT_FULL, INVALID_INPUT }

    // 预判和实际开工共用优先级、拆包、值班增产与输出容量检查。预判不触碰进度和工作缓存。
    public FillStatus checkFill(PortRefineryRecipeDefinition target, IItemHandler proposed, int fuelMb) {
        var catalog = CompiledCatalog.current(PortRefineryCatalog.revision(), TAG_EPOCH.get());
        if (progress > 0 && !activeJobKey.equals("rec:" + target.id())) return FillStatus.OTHER_WORK;
        var current = findAvailableWork(catalog, inputSlots, fuelMb);
        if (current != null && !target.equals(current.recipe())) return FillStatus.OTHER_WORK;
        var next = findAvailableWork(catalog, proposed, fuelMb);
        if (next != null) return target.equals(next.recipe()) ? FillStatus.READY : FillStatus.OTHER_WORK;
        for (var recipe : catalog.byPriorityDesc) {
            if (recipe.def().equals(target) && hasAllCompiledInputs(recipe.inputs(), proposed)) return FillStatus.OUTPUT_FULL;
        }
        return FillStatus.INVALID_INPUT;
    }

    private @Nullable ActiveWork findAvailableWork(CompiledCatalog catalog, IItemHandler inputSlots, int fuelMb) {
        // 0. 快速空仓早退
        boolean hasInput = false;
        for (int i = 0; i < INPUT_SLOTS; i++) {
            ItemStack s = inputSlots.getStackInSlot(i);
            if (s.isEmpty()) continue;
            hasInput = true;
            // 1. 优先 0 耗油拆包 salvage_crate
            if (s.getItem() instanceof SalvageCrateItem && countEmptyOutputSlots() >= PortRefineryMath.UNPACK_OUTPUT_SLOTS) {
                SalvageCrateKind kind = SalvageCrateItem.kindOf(s);
                return new ActiveWork("crate:" + kind.id(), i, kind, null,
                        PortRefineryMath.UNPACK_TICKS, PortRefineryMath.UNPACK_FUEL_MB);
            }
        }
        if (!hasInput) return null;

        // 2. 预编译数据包白名单配方（已按 priority 严格降序排列，首个命中即最优解）
        boolean hasCore = hasValidDutyCore();
        for (CompiledRecipe cr : catalog.byPriorityDesc) {
            PortRefineryRecipeDefinition recipe = cr.def();
            if (fuelMb < recipe.fuelCostMb()) continue;
            if (!hasAllCompiledInputs(cr.inputs(), inputSlots)) continue;
            Item nug = cr.nuggetItem();
            boolean mayBonus = recipe.allowBonusYield() && hasCore;
            int outCount = recipe.outputCount() + (mayBonus && nug == null ? 1 : 0);
            if (!canFitTwoPlainItems(cr.outputItem(), outCount, mayBonus ? nug : null, mayBonus && nug != null ? 5 : 0)) {
                continue;
            }
            return new ActiveWork(cr.workKey(), -1, null, recipe, recipe.baseTicks(), recipe.fuelCostMb());
        }

        // 3. 第三方 #c:raw_materials/<mat> -> #c:ingots/<mat> 动态回退（按 Item 记忆化，零每 tick stream 分配）
        if (fuelMb >= 25) {
            for (int i = 0; i < INPUT_SLOTS; i++) {
                ItemStack s = inputSlots.getStackInSlot(i);
                if (s.isEmpty() || catalog.isCoveredBySingleInput(s)) continue;
                PortRefineryRecipeDefinition dyn = catalog.foreignRawOre(s);
                if (dyn == null) continue;
                Item outItem = BuiltInRegistries.ITEM.get(dyn.outputItem());
                if (outItem == Items.AIR) continue;
                Item nug = resolveNuggetItem(dyn);
                int outCount = 1 + (hasCore && nug == null ? 1 : 0);
                if (canFitTwoPlainItems(outItem, outCount, hasCore ? nug : null, hasCore && nug != null ? 5 : 0)) {
                    return new ActiveWork("dyn:" + dyn.id(), -1, null, dyn, 40, 25);
                }
            }
        }
        return null;
    }

    private boolean hasAllCompiledInputs(List<CompiledIngredient> specs, IItemHandler inputSlots) {
        int[] virtualCounts = inputCountScratch;
        for (int i = 0; i < INPUT_SLOTS; i++) virtualCounts[i] = inputSlots.getStackInSlot(i).getCount();
        for (CompiledIngredient spec : specs) {
            int need = spec.count();
            for (int i = 0; i < INPUT_SLOTS && need > 0; i++) {
                if (virtualCounts[i] <= 0) continue;
                if (spec.matches(inputSlots.getStackInSlot(i))) {
                    int take = Math.min(need, virtualCounts[i]);
                    virtualCounts[i] -= take;
                    need -= take;
                }
            }
            if (need > 0) return false;
        }
        return true;
    }

    // 零拷贝模拟向 12 格输出仓放入最多 2 种无自定义组件的纯物品（替代 new ItemStackHandler(12) + 12× copy()）。
    private boolean canFitTwoPlainItems(Item item1, int count1, @Nullable Item item2, int count2) {
        Item[] items = outItemScratch;
        int[] counts = outCountScratch;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack cur = outputSlots.getStackInSlot(i);
            if (cur.isEmpty()) {
                items[i] = null;
                counts[i] = 0;
            } else if (cur.isComponentsPatchEmpty()) {
                items[i] = cur.getItem();
                counts[i] = cur.getCount();
            } else {
                // 含自定义组件的槽位绝不与纯产物合并，标记为不可叠放占位
                items[i] = Items.AIR;
                counts[i] = cur.getMaxStackSize();
            }
        }
        if (count1 > 0 && !simInsertPlain(items, counts, item1, count1)) return false;
        return count2 <= 0 || item2 == null || simInsertPlain(items, counts, item2, count2);
    }

    private static boolean simInsertPlain(Item[] items, int[] counts, Item target, int count) {
        int max = Math.max(1, target.getDefaultMaxStackSize());
        int left = count;
        for (int i = 0; i < OUTPUT_SLOTS && left > 0; i++) {
            if (items[i] == target && counts[i] < max) {
                int add = Math.min(left, max - counts[i]);
                counts[i] += add;
                left -= add;
            }
        }
        for (int i = 0; i < OUTPUT_SLOTS && left > 0; i++) {
            if (items[i] == null) {
                int add = Math.min(left, max);
                items[i] = target;
                counts[i] = add;
                left -= add;
            }
        }
        return left == 0;
    }

    private boolean executeWork(ActiveWork work, boolean hasCore, int prof) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (work.crateKind() != null) {
            ItemStack crate = inputSlots.getStackInSlot(work.crateSlot());
            if (crate.isEmpty() || !(crate.getItem() instanceof SalvageCrateItem)) return false;
            List<ItemStack> loot = SalvageCrateItem.rollLoot(work.crateKind(), rng);
            if (!canFitAll(loot)) return false;
            inputSlots.extractItem(work.crateSlot(), 1, false);
            insertAll(loot);
            return true;
        }
        PortRefineryRecipeDefinition recipe = work.recipe();
        if (recipe == null || fuelTank.getFluidAmount() < recipe.fuelCostMb() || !hasAllInputs(recipe.inputs())) {
            return false;
        }
        Item outItem = BuiltInRegistries.ITEM.get(recipe.outputItem());
        if (outItem == Items.AIR) return false;
        Item nuggetItem = resolveNuggetItem(recipe);
        BonusYieldRoll bonus = PortRefineryMath.rollBonusYield(
                recipe.allowBonusYield(), hasCore, prof, nuggetItem != null, rng);

        List<ItemStack> outputs = new ArrayList<>(2);
        addSplit(outputs, outItem, recipe.outputCount() + bonus.extraIngots());
        if (nuggetItem != null && bonus.extraNuggets() > 0) {
            addSplit(outputs, nuggetItem, bonus.extraNuggets());
        }
        if (!canFitAll(outputs)) return false;

        if (recipe.fuelCostMb() > 0) {
            fuelTank.drain(recipe.fuelCostMb(), IFluidHandler.FluidAction.EXECUTE);
        }
        consumeAllInputs(recipe.inputs());
        insertAll(outputs);
        return true;
    }

    private static void addSplit(List<ItemStack> target, Item item, int count) {
        int max = Math.max(1, item.getDefaultMaxStackSize());
        int left = count;
        while (left > 0) {
            int take = Math.min(left, max);
            target.add(new ItemStack(item, take));
            left -= take;
        }
    }

    private static @Nullable PortRefineryRecipeDefinition resolveDynamicForeignRawOre(ItemStack stack) {
        if (stack.is(Items.ANCIENT_DEBRIS)) return null;
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        // 拒绝已加工金属（锭/粒/块），防止第三方重叠标签绕过防永动白名单。
        for (TagKey<Item> tag : stack.getTags().toList()) {
            ResourceLocation tid = tag.location();
            if ("c".equals(tid.getNamespace())) {
                String p = tid.getPath();
                if (p.equals("ingots") || p.startsWith("ingots/")
                        || p.equals("nuggets") || p.startsWith("nuggets/")
                        || p.equals("storage_blocks") || p.startsWith("storage_blocks/")) {
                    return null;
                }
            }
        }
        for (TagKey<Item> tag : stack.getTags().toList()) {
            ResourceLocation tid = tag.location();
            if ("c".equals(tid.getNamespace()) && tid.getPath().startsWith("raw_materials/")) {
                String mat = tid.getPath().substring("raw_materials/".length());
                if (mat.isEmpty() || mat.contains("/")) continue;
                ResourceLocation ingotId = canonicalTagItem("c", "ingots/" + mat);
                if (ingotId == null || ingotId.equals(itemId)) continue;
                return new PortRefineryRecipeDefinition(
                        itemId,
                        List.of(new IngredientSpec(itemId, null, 1)),
                        ingotId, 1, null, "c:nuggets/" + mat, 40, 25, true);
            }
        }
        return null;
    }

    private static @Nullable ResourceLocation canonicalTagItem(String ns, String path) {
        TagKey<Item> key = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ns, path));
        var opt = BuiltInRegistries.ITEM.getTag(key);
        if (opt.isEmpty()) return null;
        List<ResourceLocation> ids = new ArrayList<>();
        for (Holder<Item> h : opt.get()) {
            ids.add(BuiltInRegistries.ITEM.getKey(h.value()));
        }
        return ExpeditionRewardMath.selectCanonicalTagItem(ids);
    }

    public static @Nullable Item resolveNuggetItem(PortRefineryRecipeDefinition recipe) {
        if (recipe.nuggetItem() != null) {
            Item item = BuiltInRegistries.ITEM.get(recipe.nuggetItem());
            return item == Items.AIR ? null : item;
        }
        if (recipe.nuggetTag() != null && !recipe.nuggetTag().isEmpty()) {
            ResourceLocation tid = ResourceLocation.tryParse(recipe.nuggetTag());
            if (tid != null) {
                ResourceLocation id = canonicalTagItem(tid.getNamespace(), tid.getPath());
                if (id != null) {
                    Item item = BuiltInRegistries.ITEM.get(id);
                    return item == Items.AIR ? null : item;
                }
            }
        }
        return null;
    }

    public static boolean matchesIngredient(ItemStack stack, IngredientSpec spec) {
        if (stack.isEmpty()) return false;
        if (spec.itemId() != null) {
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(spec.itemId());
        }
        ResourceLocation tid = ResourceLocation.tryParse(spec.tagId());
        return tid != null && stack.is(TagKey.create(Registries.ITEM, tid));
    }

    private boolean hasAllInputs(List<IngredientSpec> specs) {
        int[] virtualCounts = new int[INPUT_SLOTS];
        for (int i = 0; i < INPUT_SLOTS; i++) virtualCounts[i] = inputSlots.getStackInSlot(i).getCount();
        for (IngredientSpec spec : specs) {
            int need = spec.count();
            for (int i = 0; i < INPUT_SLOTS && need > 0; i++) {
                if (virtualCounts[i] <= 0) continue;
                if (matchesIngredient(inputSlots.getStackInSlot(i), spec)) {
                    int take = Math.min(need, virtualCounts[i]);
                    virtualCounts[i] -= take;
                    need -= take;
                }
            }
            if (need > 0) return false;
        }
        return true;
    }

    private void consumeAllInputs(List<IngredientSpec> specs) {
        for (IngredientSpec spec : specs) {
            int need = spec.count();
            for (int i = 0; i < INPUT_SLOTS && need > 0; i++) {
                ItemStack s = inputSlots.getStackInSlot(i);
                if (!s.isEmpty() && matchesIngredient(s, spec)) {
                    ItemStack extracted = inputSlots.extractItem(i, need, false);
                    need -= extracted.getCount();
                }
            }
        }
    }

    private int countEmptyOutputSlots() {
        int empty = 0;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            if (outputSlots.getStackInSlot(i).isEmpty()) empty++;
        }
        return empty;
    }

    private boolean canFitAll(List<ItemStack> stacks) {
        ItemStackHandler sim = new ItemStackHandler(OUTPUT_SLOTS);
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            sim.setStackInSlot(i, outputSlots.getStackInSlot(i).copy());
        }
        for (ItemStack s : stacks) {
            if (s.isEmpty()) continue;
            if (!ItemHandlerHelper.insertItemStacked(sim, s.copy(), false).isEmpty()) return false;
        }
        return true;
    }

    private void insertAll(List<ItemStack> stacks) {
        for (ItemStack s : stacks) {
            if (!s.isEmpty()) {
                ItemHandlerHelper.insertItemStacked(outputSlots, s.copy(), false);
            }
        }
    }

    private void pushOutputsToHarbor(ServerLevel sl) {
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, boundHarborId, worldPosition);
        if (rec == null) return;
        int overflowNode = routeTarget(RouteCategory.DEFAULT_OVERFLOW);
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack stack = outputSlots.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            RouteCategory cat = HarborLogisticsEngine.classifyItem(stack);
            int catNode = routeTarget(cat);
            final ItemStack probeStack = stack;
            int resolved = RouteOverrideRule.resolveNodeId(
                    overrides, itemId,
                    tagId -> probeStack.is(TagKey.create(Registries.ITEM, tagId)),
                    catNode, overflowNode);
            if (resolved > 0) {
                int moved = HarborLogisticsEngine.pushItemToNode(sl, rec, resolved, stack);
                if (moved > 0) {
                    outputSlots.extractItem(i, moved, false);
                    stack = outputSlots.getStackInSlot(i);
                }
            }
            if (!stack.isEmpty() && overflowNode > 0 && overflowNode != resolved) {
                int moved = HarborLogisticsEngine.pushItemToNode(sl, rec, overflowNode, stack);
                if (moved > 0) outputSlots.extractItem(i, moved, false);
            }
        }
    }

    private CompoundTag writeState(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("Inputs", inputSlots.serializeNBT(registries));
        tag.put("Outputs", outputSlots.serializeNBT(registries));
        tag.put("DutyCore", dutyCoreSlot.serializeNBT(registries));
        tag.putInt("FuelMb", fuelTank.getFluidAmount());
        CompoundTag rt = new CompoundTag();
        routeTargets.forEach((c, id) -> { if (id > 0) rt.putInt(c.id(), id); });
        tag.put("RouteTargets", rt);
        ListTag ovList = new ListTag();
        for (RouteOverrideRule r : overrides) {
            CompoundTag ot = new CompoundTag();
            ot.putBoolean("IsTag", r.isTag());
            if (r.targetId() != null) ot.putString("Target", r.targetId().toString());
            ot.putInt("NodeId", r.nodeId());
            ovList.add(ot);
        }
        tag.put("Overrides", ovList);
        return tag;
    }

    private void readState(CompoundTag tag, HolderLookup.Provider registries) {
        workDirty = true;
        if (tag.contains("Inputs", Tag.TAG_COMPOUND)) {
            inputSlots.deserializeNBT(registries, tag.getCompound("Inputs"));
            if (inputSlots.getSlots() != INPUT_SLOTS) inputSlots.setSize(INPUT_SLOTS);
        }
        if (tag.contains("Outputs", Tag.TAG_COMPOUND)) {
            outputSlots.deserializeNBT(registries, tag.getCompound("Outputs"));
            if (outputSlots.getSlots() != OUTPUT_SLOTS) outputSlots.setSize(OUTPUT_SLOTS);
        }
        if (tag.contains("DutyCore", Tag.TAG_COMPOUND)) {
            dutyCoreSlot.deserializeNBT(registries, tag.getCompound("DutyCore"));
            if (dutyCoreSlot.getSlots() != 1) dutyCoreSlot.setSize(1);
        }
        int fuel = Math.clamp(tag.getInt("FuelMb"), 0, PortRefineryMath.FUEL_TANK_CAPACITY);
        fuelTank.setFluid(fuel > 0 ? new FluidStack(ModFluids.FUEL_OIL.get(), fuel) : FluidStack.EMPTY);
        routeTargets.clear();
        CompoundTag rt = tag.getCompound("RouteTargets");
        for (String key : rt.getAllKeys()) {
            RouteCategory cat = RouteCategory.byId(key);
            int id = rt.getInt(key);
            if (cat != null && !cat.isFluid() && id > 0) routeTargets.put(cat, id);
        }
        ListTag ovList = tag.getList("Overrides", Tag.TAG_COMPOUND);
        for (int i = 0; i < MAX_OVERRIDES; i++) {
            if (i < ovList.size()) {
                CompoundTag ot = ovList.getCompound(i);
                ResourceLocation target = ot.contains("Target") ? ResourceLocation.tryParse(ot.getString("Target")) : null;
                overrides.set(i, new RouteOverrideRule(ot.getBoolean("IsTag"), target, Math.max(0, ot.getInt("NodeId"))));
            } else {
                overrides.set(i, new RouteOverrideRule(false, null, 0));
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (boundHarborId != null) tag.putUUID("BoundHarborId", boundHarborId);
        tag.put("RefineryState", writeState(registries));
        tag.putInt("Progress", progress);
        if (!activeJobKey.isEmpty()) tag.putString("ActiveJobKey", activeJobKey);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boundHarborId = tag.hasUUID("BoundHarborId") ? tag.getUUID("BoundHarborId") : null;
        if (tag.contains("RefineryState", Tag.TAG_COMPOUND)) {
            readState(tag.getCompound("RefineryState"), registries);
        }
        progress = Math.max(0, tag.getInt("Progress"));
        activeJobKey = progress > 0 ? tag.getString("ActiveJobKey") : "";
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level != null && hasNonDefaultState()) {
            components.set(ModDataComponents.PORT_REFINERY_STORAGE.get(),
                    CustomData.of(writeState(level.registryAccess())));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        CustomData cd = input.get(ModDataComponents.PORT_REFINERY_STORAGE.get());
        if (cd != null && !cd.isEmpty() && level != null) {
            readState(cd.copyTag(), level.registryAccess());
        }
    }

    public void restoreFromItemStack(ItemStack stack, HolderLookup.Provider registries) {
        CustomData cd = stack.get(ModDataComponents.PORT_REFINERY_STORAGE.get());
        if (cd != null && !cd.isEmpty()) {
            readState(cd.copyTag(), registries);
            setChanged();
        }
    }

    private boolean hasNonDefaultState() {
        if (fuelTank.getFluidAmount() > 0 || !dutyCoreSlot.getStackInSlot(0).isEmpty() || !routeTargets.isEmpty()) return true;
        for (RouteOverrideRule r : overrides) if (r.targetId() != null || r.nodeId() > 0) return true;
        for (int i = 0; i < INPUT_SLOTS; i++) if (!inputSlots.getStackInSlot(i).isEmpty()) return true;
        for (int i = 0; i < OUTPUT_SLOTS; i++) if (!outputSlots.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    @Override public Component getDisplayName() { return Component.translatable("gui.piranport.port_refinery.title"); }
    @Override public @Nullable AbstractContainerMenu createMenu(int cid, Inventory inv, Player p) {
        return p.isSpectator() ? null : new PortRefineryMenu(cid, inv, this);
    }

    // 外部自动化视图：仅暴露 12 输入（仅入）+ 12 输出（仅出），绝不暴露值班舰核槽。
    private final class ExternalItemHandler implements IItemHandler {
        @Override public int getSlots() { return INPUT_SLOTS + OUTPUT_SLOTS; }
        @Override public ItemStack getStackInSlot(int slot) {
            return slot < INPUT_SLOTS ? inputSlots.getStackInSlot(slot) : outputSlots.getStackInSlot(slot - INPUT_SLOTS);
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot < 0 || slot >= INPUT_SLOTS) return stack;
            return inputSlots.insertItem(slot, stack, simulate);
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot < INPUT_SLOTS || slot >= INPUT_SLOTS + OUTPUT_SLOTS) return ItemStack.EMPTY;
            return outputSlots.extractItem(slot - INPUT_SLOTS, amount, simulate);
        }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return slot >= 0 && slot < INPUT_SLOTS; }
    }

    private final class FillOnlyFuelHandler implements IFluidHandler {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int tank) { return fuelTank.getFluid(); }
        @Override public int getTankCapacity(int tank) { return PortRefineryMath.FUEL_TANK_CAPACITY; }
        @Override public boolean isFluidValid(int tank, FluidStack stack) { return stack.is(ModFluids.FUEL_OIL.get()); }
        @Override public int fill(FluidStack resource, FluidAction action) {
            return resource.is(ModFluids.FUEL_OIL.get()) ? fuelTank.fill(resource, action) : 0;
        }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int maxDrain, FluidAction action) { return FluidStack.EMPTY; }
    }
}
