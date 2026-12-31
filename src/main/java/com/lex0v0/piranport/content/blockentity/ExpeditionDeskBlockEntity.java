package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.harbor.HarborBoundMachine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.ActiveExpeditionSlot;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.HarborRecord;
import com.lex0v0.piranport.content.item.AmmunitionItem;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.menu.ExpeditionDeskMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.expedition.AmmoPointMath;
import com.lex0v0.piranport.domain.expedition.AmmoPointMath.AmmoDeductionPlan;
import com.lex0v0.piranport.domain.expedition.AmmoPointMath.AmmoSlotView;
import com.lex0v0.piranport.domain.expedition.ExpeditionCatalog;
import com.lex0v0.piranport.domain.expedition.ExpeditionMemberSnapshot;
import com.lex0v0.piranport.domain.expedition.ExpeditionRequirementMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionRequirementMath.RejectReason;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath.ExpeditionRollResult;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath.RolledBlueprint;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath.RolledItem;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition;
import com.lex0v0.piranport.domain.expedition.ExpeditionSynergyMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionSynergyMath.SynergySummary;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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
import net.neoforged.neoforge.fluids.FluidActionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

// 远征调度台核心方块实体（1×2 LOWER 主锚）：6 编队（24 核槽绝不对外部自动化暴露）、32k 燃油/16k 原油储罐、4 弹药槽+余点、18 格输出仓、按主世界 gameTime 单次结算与零丢失暂存、每 20t 无线推送。
public final class ExpeditionDeskBlockEntity extends BlockEntity implements HarborBoundMachine, MenuProvider {
    public static final int TEAM_COUNT = 6;
    public static final int CORES_PER_TEAM = 4;
    public static final int TOTAL_CORE_SLOTS = TEAM_COUNT * CORES_PER_TEAM;
    public static final int AMMO_SLOTS = 4;
    public static final int OUTPUT_SLOTS = 18;
    public static final int FUEL_CAPACITY = 32_000;
    public static final int CRUDE_CAPACITY = 16_000;
    public static final int DEFAULT_WATERMARK = 8_000;
    public static final float WHEEL_SPIN_DEG_PER_TICK = 3.0F;
    public static final float WHEEL_ACCEL_DEG_PER_TICK_SQ = 0.15F;
    private static final String TAG_HAS_RUNNING = "HasRunningExpedition";

    private static final ResourceLocation DEFAULT_ROUTE_ID =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "1_1");
    public static final ResourceLocation ADV_ENTER_ABYSSAL_WILL =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/enter_abyssal_will");
    private static final ResourceLocation ADV_FIRST_EXPEDITION =
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "exploration/first_expedition");

    public enum TeamState { IDLE, RUNNING, PENDING_CLAIM, PAUSED }

    public static final class TeamSlot {
        public TeamState state = TeamState.IDLE;
        public @Nullable UUID taskId;
        public ResourceLocation routeId = DEFAULT_ROUTE_ID;
        public long startGameTime;
        public long endGameTime;
        public int frozenRemainingTicks;
        public boolean autoRepeat;
        public boolean visitedAbyssalWillCached;
        public double engDurationMultCached = 1.0D;
        public SynergySummary frozenSynergy = new SynergySummary(0.0, 0.0, 0.0, 1.0, 200, 0.15);
        public final List<ItemStack> pendingItems = new ArrayList<>();
        public int pendingCrudeMb;

        public boolean isLocked() {
            return state == TeamState.RUNNING || state == TeamState.PAUSED;
        }
    }

    private final TeamSlot[] teams = new TeamSlot[TEAM_COUNT];
    private final ItemStackHandler coreSlots = new ItemStackHandler(TOTAL_CORE_SLOTS) {
        @Override
        public int getSlotLimit(int slot) { return 1; }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return isValidCoreStack(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            if (!suppressSlotAuthReset) {
                int teamIdx = slot / CORES_PER_TEAM;
                if (teamIdx >= 0 && teamIdx < TEAM_COUNT && teams[teamIdx] != null && !teams[teamIdx].isLocked()) {
                    resetAuthorizationCache(teams[teamIdx]);
                }
            }
            setChanged();
        }
    };
    private final ItemStackHandler ammoSlots = new ItemStackHandler(AMMO_SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !stack.isEmpty() && stack.getItem() instanceof AmmunitionItem;
        }

        @Override
        protected void onContentsChanged(int slot) { setChanged(); }
    };
    private final ItemStackHandler outputSlots = new ItemStackHandler(OUTPUT_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            updateComparator();
        }
    };

    private final FluidTank fuelTank = new FluidTank(FUEL_CAPACITY, s -> s.is(ModFluids.FUEL_OIL.get())) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank crudeTank = new FluidTank(CRUDE_CAPACITY, s -> s.is(ModFluids.CRUDE_OIL.get())) {
        @Override protected void onContentsChanged() { setChanged(); }
    };

    // 外部自动化视图：严格只暴露 4 弹药（仅入）+ 18 输出（仅出），绝不暴露 24 舰装核心槽！
    private final IItemHandler externalItems = new ExternalItemHandler();
    private final IFluidHandler externalFluids = new ExternalFluidHandler();

    private final EnumMap<RouteCategory, Integer> routeTargets = new EnumMap<>(RouteCategory.class);
    private @Nullable UUID boundHarborId;
    private int residualAmmoPoints;
    private int fuelWatermarkMb = DEFAULT_WATERMARK;
    private boolean harvestDrop;
    private boolean suppressSlotAuthReset;
    private boolean syncedRunning;
    private boolean clientHasRunningExpedition;
    private float prevWheelAngleDeg;
    private float wheelAngleDeg;
    private float wheelSpeedDegPerTick;

    private static void resetAuthorizationCache(TeamSlot team) {
        team.visitedAbyssalWillCached = false;
        team.engDurationMultCached = 1.0D;
        team.autoRepeat = false;
    }

    public ExpeditionDeskBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.EXPEDITION_DESK.get(), pos, state);
        for (int i = 0; i < TEAM_COUNT; i++) {
            teams[i] = new TeamSlot();
        }
    }

    public static boolean isValidCoreStack(ItemStack stack) {
        return RiggingCoreRules.isCore(stack) && RiggingCoreRules.status(stack) == RiggingCoreRules.IdentityStatus.VALID;
    }

    public IItemHandler items(@Nullable Direction side) { return externalItems; }
    public IFluidHandler fluid(@Nullable Direction side) { return externalFluids; }
    public ItemStackHandler coreSlots() { return coreSlots; }
    public ItemStackHandler ammoSlots() { return ammoSlots; }
    public ItemStackHandler outputSlots() { return outputSlots; }
    public int fuelAmount() { return fuelTank.getFluidAmount(); }
    public int crudeAmount() { return crudeTank.getFluidAmount(); }
    public int residualAmmoPoints() { return residualAmmoPoints; }
    public int fuelWatermarkMb() { return fuelWatermarkMb; }

    public TeamSlot team(int idx) {
        return teams[Math.clamp(idx, 0, TEAM_COUNT - 1)];
    }

    public boolean isTeamCoreLocked(int teamIdx) {
        return teamIdx >= 0 && teamIdx < TEAM_COUNT && teams[teamIdx].isLocked();
    }

    public int totalAvailableAmmoPoints() {
        return AmmoPointMath.totalAvailablePoints(residualAmmoPoints, buildAmmoViews());
    }

    public int routeTarget(RouteCategory category) {
        return routeTargets.getOrDefault(category, 0);
    }

    public void setRouteTarget(RouteCategory category, int nodeId) {
        if (category == null || category == RouteCategory.FUEL_OIL) return;
        int safe = Math.max(0, nodeId);
        if (safe == 0) {
            routeTargets.remove(category);
        } else {
            routeTargets.put(category, safe);
        }
        setChanged();
    }

    public void setFuelWatermarkMb(int watermarkMb) {
        int clamped = Math.clamp(watermarkMb, 0, FUEL_CAPACITY);
        if (this.fuelWatermarkMb != clamped) {
            this.fuelWatermarkMb = clamped;
            setChanged();
        }
    }

    public void setTeamRoute(int teamIdx, ResourceLocation routeId) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT || routeId == null) return;
        TeamSlot slot = teams[teamIdx];
        if (slot.state == TeamState.RUNNING || slot.state == TeamState.PAUSED) return;
        if (ExpeditionCatalog.find(routeId).isPresent()) {
            if (!routeId.equals(slot.routeId)) {
                slot.routeId = routeId;
                resetAuthorizationCache(slot);
                setChanged();
            }
        }
    }

    public void toggleAutoRepeat(int teamIdx) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT) return;
        teams[teamIdx].autoRepeat = !teams[teamIdx].autoRepeat;
        setChanged();
    }

    public int fillFuelDirect(int mb) {
        if (mb <= 0) return 0;
        return fuelTank.fill(new FluidStack(ModFluids.FUEL_OIL.get(), mb), IFluidHandler.FluidAction.EXECUTE);
    }

    // 界面容器直点抽注油（tankIndex: 0=燃油可注可抽，1=原油仅抽；创造注油不消耗容器且支持 Shift+左键加满，排除航空器）。
    public FluidActionResult transferTankContainer(int tankIndex, ItemStack source, boolean inject, Player actor, boolean fillAll) {
        if (source.isEmpty() || EquipmentRules.isAircraft(source) || (tankIndex != 0 && tankIndex != 1)) {
            return FluidActionResult.FAILURE;
        }
        if (tankIndex == 1 && inject) {
            return FluidActionResult.FAILURE;
        }
        FluidTank target = tankIndex == 0 ? fuelTank : crudeTank;
        if (inject && actor != null && actor.hasInfiniteMaterials()) {
            FluidStack contained = FluidUtil.getFluidContained(source.copyWithCount(1)).orElse(FluidStack.EMPTY);
            if (contained.isEmpty() || !target.isFluidValid(contained)) return FluidActionResult.FAILURE;
            int missing = Math.max(0, target.getCapacity() - target.getFluidAmount());
            int toFill = fillAll ? missing : Math.min(missing, contained.getAmount());
            int filled = toFill > 0 ? target.fill(new FluidStack(contained.getFluid(), toFill), IFluidHandler.FluidAction.EXECUTE) : 0;
            if (filled <= 0) return FluidActionResult.FAILURE;
            if (level != null) {
                level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.7F, 1.0F);
            }
            return new FluidActionResult(source);
        }
        ItemStack single = source.copyWithCount(1);
        FluidActionResult result = inject
                ? FluidUtil.tryEmptyContainer(single, target, Integer.MAX_VALUE, actor, true)
                : FluidUtil.tryFillContainer(single, target, Integer.MAX_VALUE, actor, true);
        if (!result.isSuccess() || source.getCount() == 1) return result;
        ItemStack remaining = source.copy();
        remaining.shrink(1);
        InventoryUtil.giveOrDrop(actor, result.getResult().copy());
        return new FluidActionResult(remaining);
    }

    public boolean ownsRunningTask(UUID taskId, UUID harborId) {
        if (taskId == null || harborId == null || !harborId.equals(boundHarborId)) return false;
        for (TeamSlot team : teams) {
            if (team.state == TeamState.RUNNING && taskId.equals(team.taskId)) return true;
        }
        return false;
    }

    public int remainingTicks(int teamIdx, long overworldGameTime) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT) return 0;
        TeamSlot t = teams[teamIdx];
        if (t.state == TeamState.RUNNING) {
            return (int) Math.clamp(t.endGameTime - overworldGameTime, 0L, Integer.MAX_VALUE);
        }
        if (t.state == TeamState.PAUSED) {
            return Math.max(0, t.frozenRemainingTicks);
        }
        return 0;
    }

    public int comparatorOutput() {
        int active = 0;
        for (TeamSlot t : teams) {
            if (t.state == TeamState.PENDING_CLAIM) return 15;
            if (t.state == TeamState.RUNNING) active++;
        }
        int filledOut = 0;
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            if (!outputSlots.getStackInSlot(i).isEmpty()) filledOut++;
        }
        if (active == 0 && filledOut == 0) return 0;
        return Math.clamp(active * 2 + (filledOut + 5) / 6, 1, 14);
    }

    public void notifyInventoryChanged() {
        setChanged();
        updateComparator();
    }

    private boolean anyTeamRunning() {
        for (TeamSlot team : teams) {
            if (team.state == TeamState.RUNNING) return true;
        }
        return false;
    }

    public float wheelAngleDegrees(float partialTick) {
        return Mth.lerp(partialTick, prevWheelAngleDeg, wheelAngleDeg);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, ExpeditionDeskBlockEntity be) {
        if (!be.clientHasRunningExpedition && be.wheelSpeedDegPerTick == 0.0F) {
            be.prevWheelAngleDeg = be.wheelAngleDeg;
            return;
        }
        be.prevWheelAngleDeg = be.wheelAngleDeg;
        if (be.prevWheelAngleDeg >= 360.0F) {
            be.prevWheelAngleDeg -= 360.0F;
            be.wheelAngleDeg -= 360.0F;
        }
        float targetSpeed = be.clientHasRunningExpedition ? WHEEL_SPIN_DEG_PER_TICK : 0.0F;
        be.wheelSpeedDegPerTick = Mth.approach(be.wheelSpeedDegPerTick, targetSpeed, WHEEL_ACCEL_DEG_PER_TICK_SQ);
        be.wheelAngleDeg += be.wheelSpeedDegPerTick;
    }

    private void syncRunningStateIfChanged() {
        if (level == null || level.isClientSide || isRemoved()) return;
        boolean running = anyTeamRunning();
        if (running == syncedRunning) return;
        syncedRunning = running;
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private void updateComparator() {
        if (level != null && !level.isClientSide) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            syncRunningStateIfChanged();
        }
    }

    @Override
    public @Nullable UUID boundHarborId() { return boundHarborId; }

    @Override
    public void setBoundHarborId(@Nullable UUID harborId) {
        this.boundHarborId = harborId;
        setChanged();
    }

    public void prepareHarvest(boolean packStorage) { this.harvestDrop = packStorage; }
    public boolean harvestDrop() { return harvestDrop; }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData reg = HarborRegistrySavedData.get(sl);
            if (boundHarborId != null && !reg.hasHarbor(boundHarborId)) {
                handleHarborDeregistered(false);
            }
            if (boundHarborId == null) {
                UUID adopted = reg.resolveHarborForUnowned(worldPosition);
                if (adopted != null) {
                    boundHarborId = adopted;
                    setChanged();
                }
            }
        }
    }

    // 所属港区永久注销：立即停止并直接召回全部在途/暂停远征（解锁核心，保留 PENDING_CLAIM 待领产物），清空旧路由与绑定以便新提督府自动接入。
    public void handleHarborDeregistered(boolean notifyNeighbors) {
        boolean changed = false;
        for (int i = 0; i < TEAM_COUNT; i++) {
            TeamSlot team = teams[i];
            if (team.state == TeamState.RUNNING || team.state == TeamState.PAUSED) {
                resetTeamToIdle(team);
                changed = true;
            } else {
                // 空闲及待领队伍可带有上次发船的授权。注销只清授权，待领物资照旧。
                changed |= team.autoRepeat || team.visitedAbyssalWillCached || team.engDurationMultCached != 1.0D;
                resetAuthorizationCache(team);
            }
        }
        if (!routeTargets.isEmpty()) {
            routeTargets.clear();
            changed = true;
        }
        if (boundHarborId != null) {
            boundHarborId = null;
            changed = true;
        }
        if (changed) {
            setChanged();
            if (notifyNeighbors) {
                updateComparator();
            }
        }
    }

    private void resetTeamToIdle(TeamSlot team) {
        if (team.taskId != null && boundHarborId != null && level instanceof ServerLevel sl) {
            HarborLogisticsSavedData.get(sl).releaseActiveExpedition(boundHarborId, team.taskId);
        }
        team.taskId = null;
        team.state = TeamState.IDLE;
        resetAuthorizationCache(team);
        team.startGameTime = 0L;
        team.endGameTime = 0L;
        team.frozenRemainingTicks = 0;
    }

    public void releaseAllActiveTasksOnRemoval() {
        if (!(level instanceof ServerLevel sl) || boundHarborId == null) return;
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
        for (TeamSlot t : teams) {
            if (t.taskId != null) {
                log.releaseActiveExpedition(boundHarborId, t.taskId);
                t.taskId = null;
            }
        }
    }

    public void dropAllContents(Level lvl, BlockPos dropPos) {
        for (int i = 0; i < TOTAL_CORE_SLOTS; i++) {
            ItemStack s = coreSlots.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                coreSlots.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        for (int i = 0; i < AMMO_SLOTS; i++) {
            ItemStack s = ammoSlots.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                ammoSlots.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack s = outputSlots.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                outputSlots.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        for (TeamSlot t : teams) {
            for (ItemStack s : t.pendingItems) {
                if (!s.isEmpty()) {
                    Containers.dropItemStack(lvl, dropPos.getX(), dropPos.getY(), dropPos.getZ(), s.copy());
                }
            }
            t.pendingItems.clear();
            t.pendingCrudeMb = 0;
        }
    }

    public static @Nullable ExpeditionMemberSnapshot snapshotCore(ItemStack core) {
        if (core.isEmpty()) return null;
        ShipDefinition def = RiggingCoreRules.definition(core).orElse(null);
        if (def == null) return null;
        int weapons = 0;
        int armor = 0;
        int sonar = 0;
        int radar = 0;
        int propulsion = 0;

        var weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        for (int w = 0; w < weaponInv.getSlots(); w++) {
            ItemStack eq = weaponInv.getStackInSlot(w);
            EquipmentDefinition eqDef = EquipmentRules.definition(eq).orElse(null);
            if (eqDef != null && !EquipmentRules.broken(eq)
                    && ExpeditionMemberSnapshot.isEscortWeapon(eqDef.category())) {
                weapons++;
            }
        }
        var equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        for (int e = 0; e < equipInv.getSlots(); e++) {
            ItemStack eq = equipInv.getStackInSlot(e);
            EquipmentDefinition eqDef = EquipmentRules.definition(eq).orElse(null);
            if (eqDef == null || EquipmentRules.broken(eq)) continue;
            EquipmentCategory cat = eqDef.category();
            if (cat == EquipmentCategory.ARMOR) armor++;
            else if (cat == EquipmentCategory.SONAR) sonar++;
            else if (cat == EquipmentCategory.RADAR) radar++;
            else if (cat == EquipmentCategory.PROPULSION_SYSTEM) propulsion++;
            else if (ExpeditionMemberSnapshot.isEscortWeapon(cat)) weapons++;
        }
        Map<ResourceLocation, Integer> tactics = new LinkedHashMap<>();
        for (ResourceLocation tacticId : RiggingCoreRules.activeEquippedTactics(core)) {
            tactics.put(tacticId, 1);
        }
        return new ExpeditionMemberSnapshot(
                def.id(), def.type(), RiggingCoreRules.getProficiency(core),
                weapons, armor, sonar, radar, propulsion, tactics);
    }

    public @Nullable List<ExpeditionMemberSnapshot> buildMemberSnapshots(int teamIdx) {
        int base = teamIdx * CORES_PER_TEAM;
        List<ExpeditionMemberSnapshot> members = new ArrayList<>(CORES_PER_TEAM);
        for (int i = 0; i < CORES_PER_TEAM; i++) {
            ItemStack core = coreSlots.getStackInSlot(base + i);
            if (core.isEmpty()) continue;
            ExpeditionMemberSnapshot snap = snapshotCore(core);
            if (snap == null) return null; // 存在未初始化/损坏核心
            members.add(snap);
        }
        return members;
    }

    private List<AmmoSlotView> buildAmmoViews() {
        List<AmmoSlotView> views = new ArrayList<>(AMMO_SLOTS);
        for (int i = 0; i < AMMO_SLOTS; i++) {
            ItemStack s = ammoSlots.getStackInSlot(i);
            if (!s.isEmpty() && s.getItem() instanceof AmmunitionItem ammoItem) {
                views.add(new AmmoSlotView(i, ammoItem.type(), s.getCount()));
            }
        }
        return views;
    }

    private static boolean hasAbyssalWillAdvancement(ServerPlayer player) {
        AdvancementHolder adv = player.server.getAdvancements().get(ADV_ENTER_ABYSSAL_WILL);
        return adv != null && player.getAdvancements().getOrStartProgress(adv).isDone();
    }

    private static boolean hasVisitedAbyssalWill(ServerPlayer player) {
        return player.isCreative() || hasAbyssalWillAdvancement(player);
    }

    private static void awardFirstExpedition(ServerPlayer player) {
        AdvancementHolder adv = player.server.getAdvancements().get(ADV_FIRST_EXPEDITION);
        if (adv != null) {
            player.getAdvancements().award(adv, "dispatched");
        }
    }

    public boolean launchTeam(int teamIdx, @Nullable ResourceLocation requestedRouteId, @Nullable ServerPlayer actor) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT || !(level instanceof ServerLevel sl)) return false;
        TeamSlot team = teams[teamIdx];
        if (team.state != TeamState.IDLE) return false;

        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, boundHarborId, worldPosition);
        if (rec == null) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable("message.piranport.expedition.need_harbor"), true);
            }
            return false;
        }

        ResourceLocation routeId = requestedRouteId != null ? requestedRouteId : team.routeId;
        ExpeditionRouteDefinition route = ExpeditionCatalog.find(routeId).orElse(null);
        if (route == null) return false;

        List<ExpeditionMemberSnapshot> members = buildMemberSnapshots(teamIdx);
        if (members == null) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable("message.piranport.expedition.reject.empty_fleet"), true);
            }
            return false;
        }

        boolean visited = actor != null ? hasVisitedAbyssalWill(actor) : team.visitedAbyssalWillCached;

        RejectReason reason = ExpeditionRequirementMath.check(route, members, visited);
        if (reason != RejectReason.OK) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable(
                        "message.piranport.expedition.reject." + reason.name().toLowerCase(Locale.ROOT)), true);
            }
            return false;
        }

        // 仅清理已加载调度台上的失效 taskId，未加载区块配额严格保留（EX25）。
        HarborLogisticsEngine.pruneLoadedStaleExpeditions(sl, rec.harborId());
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
        int active = log.activeExpeditionCount(rec.harborId());
        int maxActive = rec.maxActiveExpeditions();
        if (active >= maxActive) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable(
                        "message.piranport.expedition.quota_full", active, maxActive), true);
            }
            return false;
        }

        if (fuelTank.getFluidAmount() < route.fuelCostMb()) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable(
                        "message.piranport.expedition.insufficient_fuel", route.fuelCostMb() - fuelTank.getFluidAmount()), true);
            }
            return false;
        }

        List<AmmoSlotView> views = buildAmmoViews();
        AmmoDeductionPlan ammoPlan = AmmoPointMath.planDeduction(route.ammoPointsCost(), residualAmmoPoints, views);
        if (!ammoPlan.sufficient()) {
            if (actor != null) {
                actor.displayClientMessage(Component.translatable(
                        "message.piranport.expedition.insufficient_ammo",
                        route.ammoPointsCost() - AmmoPointMath.totalAvailablePoints(residualAmmoPoints, views)), true);
            }
            return false;
        }

        double engMult = team.engDurationMultCached;
        if (actor != null) {
            double delta = EngineeringAttributeApplier.bonusesFor(actor).effectValue("expedition_duration");
            double safeDelta = Double.isFinite(delta) ? delta : 0.0D;
            engMult = Math.clamp(1.0D + safeDelta, ExpeditionSynergyMath.DURATION_MULTIPLIER_FLOOR, 1.0D);
        }
        SynergySummary synergy = ExpeditionSynergyMath.compute(route, members, engMult);

        if (route.fuelCostMb() > 0) {
            fuelTank.drain(route.fuelCostMb(), IFluidHandler.FluidAction.EXECUTE);
        }
        for (int i = 0; i < views.size(); i++) {
            int consume = ammoPlan.consumeCounts()[i];
            if (consume > 0) {
                ammoSlots.extractItem(views.get(i).slotIndex(), consume, false);
            }
        }
        residualAmmoPoints = ammoPlan.nextResidualPoints();

        long now = sl.getServer().overworld().getGameTime();
        team.state = TeamState.RUNNING;
        team.taskId = UUID.randomUUID();
        team.routeId = route.id();
        team.startGameTime = now;
        team.endGameTime = now + synergy.finalDurationTicks();
        team.frozenRemainingTicks = 0;
        team.frozenSynergy = synergy;
        log.registerActiveExpedition(rec.harborId(), team.taskId, new ActiveExpeditionSlot(worldPosition, teamIdx));

        if (actor != null) {
            boolean hasAdv = hasAbyssalWillAdvancement(actor);
            // 全部预检通过后再原子提交授权缓存：创造模式不写入持久化进度，且无进度创造发终局线时同步关闭 autoRepeat。
            team.visitedAbyssalWillCached = !actor.isCreative() && hasAdv;
            team.engDurationMultCached = engMult;
            if (actor.isCreative() && route.requireAbyssalWill()) {
                team.autoRepeat = false;
            }
            awardFirstExpedition(actor);
            actor.displayClientMessage(Component.translatable(
                    "message.piranport.expedition.launched",
                    teamIdx + 1, route.code(), Component.translatable(route.titleKey())), true);
        }
        setChanged();
        updateComparator();
        return true;
    }

    // 主动召回：立即解锁核心并释放队数配额，不退还已消耗油弹。
    public boolean recallTeam(int teamIdx, @Nullable ServerPlayer actor) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT || !(level instanceof ServerLevel sl)) return false;
        TeamSlot team = teams[teamIdx];
        if (team.state != TeamState.RUNNING && team.state != TeamState.PAUSED) return false;
        resetTeamToIdle(team);
        if (actor != null) {
            actor.displayClientMessage(Component.translatable("message.piranport.expedition.recalled", teamIdx + 1), true);
        }
        setChanged();
        updateComparator();
        return true;
    }

    // 手动领奖：即使脱港/注销仍允许将暂存产物移入输出仓（或玩家背包），绝不丢件。
    public boolean claimTeam(int teamIdx, @Nullable ServerPlayer actor) {
        if (teamIdx < 0 || teamIdx >= TEAM_COUNT) return false;
        TeamSlot team = teams[teamIdx];
        if (team.state != TeamState.PENDING_CLAIM) return false;
        boolean movedAny = drainPendingToInternal(team);
        if (actor != null && !team.pendingItems.isEmpty()) {
            List<ItemStack> remaining = new ArrayList<>();
            for (ItemStack pending : team.pendingItems) {
                ItemStack copy = pending.copy();
                if (actor.getInventory().add(copy) && copy.isEmpty()) {
                    movedAny = true;
                } else {
                    if (copy.getCount() < pending.getCount()) movedAny = true;
                    remaining.add(copy);
                }
            }
            team.pendingItems.clear();
            team.pendingItems.addAll(remaining);
        }
        if (team.pendingItems.isEmpty() && team.pendingCrudeMb <= 0) {
            team.state = TeamState.IDLE;
            if (actor != null) {
                actor.displayClientMessage(Component.translatable("message.piranport.expedition.claimed", teamIdx + 1), true);
            }
            setChanged();
            updateComparator();
            return true;
        }
        if (movedAny) {
            setChanged();
            updateComparator();
        }
        return movedAny;
    }

    private boolean drainPendingToInternal(TeamSlot team) {
        boolean changed = false;
        if (team.pendingCrudeMb > 0) {
            int filled = crudeTank.fill(new FluidStack(ModFluids.CRUDE_OIL.get(), team.pendingCrudeMb),
                    IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0) {
                team.pendingCrudeMb -= filled;
                changed = true;
            }
        }
        if (!team.pendingItems.isEmpty()) {
            List<ItemStack> leftover = new ArrayList<>();
            for (ItemStack pending : team.pendingItems) {
                ItemStack rem = ItemHandlerHelper.insertItemStacked(outputSlots, pending.copy(), false);
                if (rem.getCount() < pending.getCount()) changed = true;
                if (!rem.isEmpty()) leftover.add(rem);
            }
            team.pendingItems.clear();
            team.pendingItems.addAll(leftover);
        }
        return changed;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ExpeditionDeskBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        ServerLevel overworld = sl.getServer().overworld();
        long now = overworld.getGameTime();
        if (be.boundHarborId != null) {
            HarborRegistrySavedData reg = HarborRegistrySavedData.get(overworld);
            if (!reg.hasHarbor(be.boundHarborId)) {
                be.handleHarborDeregistered(true);
                if (sl.dimension() == Level.OVERWORLD) {
                    UUID adopted = reg.resolveHarborForUnowned(pos);
                    if (adopted != null) {
                        be.setBoundHarborId(adopted);
                    }
                }
            }
        }
        boolean completedThisTick = false;

        // 1. 逐队检查主世界 gameTime 到期（每次到期严格只结算 1 轮，不受 dayTime/睡觉影响）。
        for (int i = 0; i < TEAM_COUNT; i++) {
            TeamSlot team = be.teams[i];
            if (team.state == TeamState.RUNNING && now >= team.endGameTime) {
                be.completeTeam(overworld, i);
                completedThisTick = true;
            }
        }

        // 2. 每 20 tick（按坐标错峰防惊群）：仅当在册港区在线时执行无线推送、暂存自动回填、恢复 PAUSED 与续派 IDLE（永久注销/脱港产物仅允许手动领取）。
        if (HarborLogisticsEngine.isStaggeredLogisticsTick(now, pos)) {
            HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, be.boundHarborId, pos);
            if (rec != null) {
                be.pushOutputsToHarbor(sl, rec);

                boolean anyChanged = false;
                for (int i = 0; i < TEAM_COUNT; i++) {
                    TeamSlot team = be.teams[i];
                    if (team.state == TeamState.PENDING_CLAIM) {
                        if (be.drainPendingToInternal(team)) anyChanged = true;
                        if (team.pendingItems.isEmpty() && team.pendingCrudeMb <= 0) {
                            team.state = TeamState.IDLE;
                            anyChanged = true;
                        }
                    }
                }
                if (anyChanged) {
                    be.setChanged();
                    be.updateComparator();
                }

                HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
                for (int i = 0; i < TEAM_COUNT; i++) {
                    TeamSlot team = be.teams[i];
                    if (team.state == TeamState.PAUSED) {
                        HarborLogisticsEngine.pruneLoadedStaleExpeditions(sl, rec.harborId());
                        if (log.activeExpeditionCount(rec.harborId()) < rec.maxActiveExpeditions()) {
                            team.state = TeamState.RUNNING;
                            team.taskId = UUID.randomUUID();
                            team.startGameTime = now;
                            team.endGameTime = now + Math.max(1, team.frozenRemainingTicks);
                            team.frozenRemainingTicks = 0;
                            log.registerActiveExpedition(rec.harborId(), team.taskId, new ActiveExpeditionSlot(pos, i));
                            be.setChanged();
                            be.updateComparator();
                        }
                    } else if (!completedThisTick && team.state == TeamState.IDLE && team.autoRepeat) {
                        be.launchTeam(i, team.routeId, null);
                    }
                }
            }
        }
        be.syncRunningStateIfChanged();
    }

    private void completeTeam(ServerLevel overworld, int teamIdx) {
        TeamSlot team = teams[teamIdx];
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(overworld);
        if (team.taskId != null && boundHarborId != null) {
            log.releaseActiveExpedition(boundHarborId, team.taskId);
        }
        // 仅在港区仍在册时计入港史并允许直接入仓；已注销/拆港的在途队产物保留于待领暂存，仅由玩家手动领取。
        boolean harborRegistered = boundHarborId != null
                && HarborRegistrySavedData.findByHarborId(overworld, boundHarborId).isPresent();
        if (harborRegistered) {
            log.recordExpeditionCompleted(boundHarborId);
        }

        team.taskId = null;
        team.startGameTime = 0L;
        team.endGameTime = 0L;
        team.frozenRemainingTicks = 0;

        ExpeditionRouteDefinition route = ExpeditionCatalog.find(team.routeId).orElse(null);
        if (route != null) {
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            Map<String, Collection<ResourceLocation>> foreign = route.foreignRawOre() == null
                    ? Map.of()
                    : HarborLogisticsEngine.collectForeignRawOreTagItems(route.foreignRawOre());
            ExpeditionRollResult roll = ExpeditionRewardMath.roll(route, team.frozenSynergy, foreign, rng);

            // 远征熟练度增长（硬顶 100，≥100 原样不动）。
            int base = teamIdx * CORES_PER_TEAM;
            for (int i = 0; i < CORES_PER_TEAM; i++) {
                ItemStack core = coreSlots.getStackInSlot(base + i);
                if (isValidCoreStack(core)) {
                    int cur = RiggingCoreRules.getProficiency(core);
                    int next = ExpeditionRewardMath.applyProficiencyGain(cur, route.proficiencyGain(), roll.greatSuccess());
                    if (next != cur) {
                        RiggingCoreRules.setProficiency(core, next);
                    }
                }
            }

            if (roll.crudeOilMb() > 0) {
                if (harborRegistered) {
                    int filled = crudeTank.fill(new FluidStack(ModFluids.CRUDE_OIL.get(), roll.crudeOilMb()),
                            IFluidHandler.FluidAction.EXECUTE);
                    int leftoverCrude = roll.crudeOilMb() - filled;
                    if (leftoverCrude > 0) {
                        team.pendingCrudeMb += leftoverCrude;
                    }
                } else {
                    team.pendingCrudeMb += roll.crudeOilMb();
                }
            }

            List<ItemStack> generated = new ArrayList<>();
            for (RolledItem ri : roll.items()) {
                Item item = BuiltInRegistries.ITEM.get(ri.itemId());
                if (item == Items.AIR || ri.count() <= 0) continue;
                int left = ri.count();
                int maxStack = Math.max(1, item.getDefaultMaxStackSize());
                while (left > 0) {
                    int take = Math.min(left, maxStack);
                    if (item instanceof com.lex0v0.piranport.content.item.harbor.SalvageCrateItem) {
                        var kind = com.lex0v0.piranport.domain.expedition.SalvageCrateKind.fromRouteTags(route.tags());
                        generated.add(com.lex0v0.piranport.content.item.harbor.SalvageCrateItem.create(kind, take));
                    } else {
                        generated.add(new ItemStack(item, take));
                    }
                    left -= take;
                }
            }
            for (RolledBlueprint rb : roll.blueprints()) {
                ItemStack bp = HarborLogisticsEngine.resolveBlueprintStack(overworld, rb.poolKind(), rng);
                if (!bp.isEmpty()) generated.add(bp);
            }

            for (ItemStack reward : generated) {
                if (harborRegistered) {
                    ItemStack rem = ItemHandlerHelper.insertItemStacked(outputSlots, reward, false);
                    if (!rem.isEmpty()) {
                        team.pendingItems.add(rem);
                    }
                } else {
                    team.pendingItems.add(reward);
                }
            }
        }

        team.state = (team.pendingItems.isEmpty() && team.pendingCrudeMb <= 0)
                ? TeamState.IDLE : TeamState.PENDING_CLAIM;
        setChanged();
        updateComparator();
    }

    private void pushOutputsToHarbor(ServerLevel sl, HarborRecord rec) {
        // 原油推送：有效指定节点优先；未配置或原节点已解绑则自动推入同港原油精炼釜。
        int crudeAvail = crudeTank.getFluidAmount();
        if (crudeAvail > 0) {
            int crudeNode = routeTarget(RouteCategory.CRUDE_OIL);
            boolean hasValidCrudeNode = crudeNode > 0
                    && HarborLogisticsEngine.findNode(HarborLogisticsSavedData.get(sl), rec.harborId(), crudeNode) != null;
            if (hasValidCrudeNode) {
                int moved = HarborLogisticsEngine.pushFluidToNode(
                        sl, rec, crudeNode, new FluidStack(ModFluids.CRUDE_OIL.get(), crudeAvail));
                if (moved > 0) crudeTank.drain(moved, IFluidHandler.FluidAction.EXECUTE);
            } else {
                List<OilRefineryBlockEntity> refineries = HarborLogisticsEngine.collectLoadedBlockEntities(
                        sl, rec, OilRefineryBlockEntity.class, r -> rec.harborId().equals(r.boundHarborId()));
                for (OilRefineryBlockEntity ref : refineries) {
                    int rem = crudeTank.getFluidAmount();
                    if (rem <= 0) break;
                    int moved = ref.fillCrudeDirect(rem);
                    if (moved > 0) crudeTank.drain(moved, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }

        // 物品推送：按固定分类路由，满箱/未配则回退 DEFAULT_OVERFLOW。
        int fallbackNode = routeTarget(RouteCategory.DEFAULT_OVERFLOW);
        for (int i = 0; i < OUTPUT_SLOTS; i++) {
            ItemStack stack = outputSlots.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            RouteCategory cat = HarborLogisticsEngine.classifyItem(stack);
            int primaryNode = routeTarget(cat);
            if (primaryNode > 0) {
                int moved = HarborLogisticsEngine.pushItemToNode(sl, rec, primaryNode, stack);
                if (moved > 0) {
                    outputSlots.extractItem(i, moved, false);
                    stack = outputSlots.getStackInSlot(i);
                }
            }
            if (!stack.isEmpty() && fallbackNode > 0 && fallbackNode != primaryNode) {
                int moved = HarborLogisticsEngine.pushItemToNode(sl, rec, fallbackNode, stack);
                if (moved > 0) {
                    outputSlots.extractItem(i, moved, false);
                }
            }
        }
    }

    private CompoundTag writeStateTag(HolderLookup.Provider registries, boolean freezeRunning) {
        CompoundTag tag = new CompoundTag();
        tag.put("CoreSlots", coreSlots.serializeNBT(registries));
        tag.put("AmmoSlots", ammoSlots.serializeNBT(registries));
        tag.put("OutputSlots", outputSlots.serializeNBT(registries));
        tag.putInt("FuelMb", fuelTank.getFluidAmount());
        tag.putInt("CrudeMb", crudeTank.getFluidAmount());
        tag.putInt("ResidualAmmo", residualAmmoPoints);
        tag.putInt("FuelWatermark", fuelWatermarkMb);

        CompoundTag routesTag = new CompoundTag();
        routeTargets.forEach((cat, nodeId) -> {
            if (nodeId > 0) routesTag.putInt(cat.id(), nodeId);
        });
        tag.put("RouteTargets", routesTag);

        long now = (level instanceof ServerLevel sl) ? sl.getServer().overworld().getGameTime() : 0L;
        ListTag teamList = new ListTag();
        for (int i = 0; i < TEAM_COUNT; i++) {
            TeamSlot t = teams[i];
            CompoundTag tt = new CompoundTag();
            if (freezeRunning && t.state == TeamState.RUNNING) {
                tt.putString("State", TeamState.PAUSED.name());
                tt.putInt("FrozenRemaining", (int) Math.max(1L, t.endGameTime - now));
            } else {
                tt.putString("State", t.state.name());
                if (t.taskId != null) tt.putUUID("TaskId", t.taskId);
                tt.putLong("StartGameTime", t.startGameTime);
                tt.putLong("EndGameTime", t.endGameTime);
                tt.putInt("FrozenRemaining", t.frozenRemainingTicks);
            }
            tt.putString("RouteId", t.routeId.toString());
            // 打包搬迁时清空授权缓存并关闭 autoRepeat，终局航线续派须重新取得真实进度授权（D3）。
            tt.putBoolean("AutoRepeat", !freezeRunning && t.autoRepeat);
            tt.putBoolean("VisitedAbyssalWill", !freezeRunning && t.visitedAbyssalWillCached);
            tt.putDouble("EngDurationMult", freezeRunning ? 1.0D : t.engDurationMultCached);
            tt.putDouble("SynSonar", t.frozenSynergy.sonarBonus());
            tt.putDouble("SynRadar", t.frozenSynergy.radarBonus());
            tt.putDouble("SynProp", t.frozenSynergy.propulsionReduction());
            tt.putDouble("SynDurMult", t.frozenSynergy.finalDurationMultiplier());
            tt.putInt("SynDurTicks", t.frozenSynergy.finalDurationTicks());
            tt.putDouble("SynGreat", t.frozenSynergy.greatSuccessChance());
            tt.putInt("PendingCrude", t.pendingCrudeMb);
            ListTag pendTag = new ListTag();
            for (ItemStack ps : t.pendingItems) {
                if (!ps.isEmpty()) pendTag.add(ps.save(registries));
            }
            tt.put("PendingItems", pendTag);
            teamList.add(tt);
        }
        tag.put("Teams", teamList);
        return tag;
    }

    private void readStateTag(CompoundTag tag, HolderLookup.Provider registries) {
        suppressSlotAuthReset = true;
        try {
            if (tag.contains("CoreSlots", Tag.TAG_COMPOUND)) {
                coreSlots.deserializeNBT(registries, tag.getCompound("CoreSlots"));
                if (coreSlots.getSlots() != TOTAL_CORE_SLOTS) coreSlots.setSize(TOTAL_CORE_SLOTS);
            }
        } finally {
            suppressSlotAuthReset = false;
        }
        if (tag.contains("AmmoSlots", Tag.TAG_COMPOUND)) {
            ammoSlots.deserializeNBT(registries, tag.getCompound("AmmoSlots"));
            if (ammoSlots.getSlots() != AMMO_SLOTS) ammoSlots.setSize(AMMO_SLOTS);
        }
        if (tag.contains("OutputSlots", Tag.TAG_COMPOUND)) {
            outputSlots.deserializeNBT(registries, tag.getCompound("OutputSlots"));
            if (outputSlots.getSlots() != OUTPUT_SLOTS) outputSlots.setSize(OUTPUT_SLOTS);
        }
        int fuel = Math.clamp(tag.getInt("FuelMb"), 0, FUEL_CAPACITY);
        int crude = Math.clamp(tag.getInt("CrudeMb"), 0, CRUDE_CAPACITY);
        fuelTank.setFluid(fuel > 0 ? new FluidStack(ModFluids.FUEL_OIL.get(), fuel) : FluidStack.EMPTY);
        crudeTank.setFluid(crude > 0 ? new FluidStack(ModFluids.CRUDE_OIL.get(), crude) : FluidStack.EMPTY);
        residualAmmoPoints = Math.max(0, tag.getInt("ResidualAmmo"));
        fuelWatermarkMb = tag.contains("FuelWatermark")
                ? Math.clamp(tag.getInt("FuelWatermark"), 0, FUEL_CAPACITY)
                : DEFAULT_WATERMARK;

        routeTargets.clear();
        CompoundTag routesTag = tag.getCompound("RouteTargets");
        for (String key : routesTag.getAllKeys()) {
            RouteCategory cat = RouteCategory.byId(key);
            int nodeId = routesTag.getInt(key);
            if (cat != null && cat != RouteCategory.FUEL_OIL && nodeId > 0) {
                routeTargets.put(cat, nodeId);
            }
        }

        ListTag teamList = tag.getList("Teams", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(TEAM_COUNT, teamList.size()); i++) {
            CompoundTag tt = teamList.getCompound(i);
            TeamSlot t = teams[i];
            try {
                t.state = TeamState.valueOf(tt.getString("State"));
            } catch (IllegalArgumentException ex) {
                t.state = TeamState.IDLE;
            }
            t.taskId = tt.hasUUID("TaskId") ? tt.getUUID("TaskId") : null;
            ResourceLocation rId = ResourceLocation.tryParse(tt.getString("RouteId"));
            t.routeId = rId != null ? rId : DEFAULT_ROUTE_ID;
            t.startGameTime = tt.getLong("StartGameTime");
            t.endGameTime = tt.getLong("EndGameTime");
            t.frozenRemainingTicks = Math.max(0, tt.getInt("FrozenRemaining"));
            t.autoRepeat = tt.getBoolean("AutoRepeat");
            t.visitedAbyssalWillCached = tt.getBoolean("VisitedAbyssalWill");
            double rawMult = tt.contains("EngDurationMult") ? tt.getDouble("EngDurationMult") : 1.0D;
            t.engDurationMultCached = Double.isFinite(rawMult)
                    ? Math.clamp(rawMult, ExpeditionSynergyMath.DURATION_MULTIPLIER_FLOOR, 1.0D)
                    : 1.0D;
            t.frozenSynergy = new SynergySummary(
                    tt.getDouble("SynSonar"), tt.getDouble("SynRadar"), tt.getDouble("SynProp"),
                    tt.contains("SynDurMult") ? tt.getDouble("SynDurMult") : 1.0D,
                    Math.max(1, tt.getInt("SynDurTicks")),
                    tt.contains("SynGreat") ? tt.getDouble("SynGreat") : 0.15D);
            t.pendingCrudeMb = Math.max(0, tt.getInt("PendingCrude"));
            t.pendingItems.clear();
            ListTag pendTag = tt.getList("PendingItems", Tag.TAG_COMPOUND);
            for (int j = 0; j < pendTag.size(); j++) {
                ItemStack.parse(registries, pendTag.getCompound(j)).ifPresent(t.pendingItems::add);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (boundHarborId != null) tag.putUUID("BoundHarborId", boundHarborId);
        tag.put("DeskState", writeStateTag(registries, false));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boundHarborId = tag.hasUUID("BoundHarborId") ? tag.getUUID("BoundHarborId") : null;
        if (tag.contains("DeskState", Tag.TAG_COMPOUND)) {
            readStateTag(tag.getCompound("DeskState"), registries);
            syncedRunning = anyTeamRunning();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG_HAS_RUNNING, anyTeamRunning());
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        clientHasRunningExpedition = tag.getBoolean(TAG_HAS_RUNNING);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null || !hasNonDefaultState()) return;
        components.set(ModDataComponents.EXPEDITION_DESK_STORAGE.get(),
                CustomData.of(writeStateTag(level.registryAccess(), true)));
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        CustomData cd = input.get(ModDataComponents.EXPEDITION_DESK_STORAGE.get());
        if (cd != null && !cd.isEmpty() && level != null) {
            readStateTag(cd.copyTag(), level.registryAccess());
        }
    }

    public void restoreFromItemStack(ItemStack stack, HolderLookup.Provider registries) {
        CustomData cd = stack.get(ModDataComponents.EXPEDITION_DESK_STORAGE.get());
        if (cd != null && !cd.isEmpty()) {
            readStateTag(cd.copyTag(), registries);
            setChanged();
            syncRunningStateIfChanged();
        }
    }

    private boolean hasNonDefaultState() {
        if (fuelTank.getFluidAmount() > 0 || crudeTank.getFluidAmount() > 0
                || residualAmmoPoints > 0 || fuelWatermarkMb != DEFAULT_WATERMARK || !routeTargets.isEmpty()) {
            return true;
        }
        for (int i = 0; i < TOTAL_CORE_SLOTS; i++) if (!coreSlots.getStackInSlot(i).isEmpty()) return true;
        for (int i = 0; i < AMMO_SLOTS; i++) if (!ammoSlots.getStackInSlot(i).isEmpty()) return true;
        for (int i = 0; i < OUTPUT_SLOTS; i++) if (!outputSlots.getStackInSlot(i).isEmpty()) return true;
        for (TeamSlot t : teams) {
            if (t.state != TeamState.IDLE || t.autoRepeat || !t.pendingItems.isEmpty() || t.pendingCrudeMb > 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.piranport.expedition_desk.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return player.isSpectator() ? null : new ExpeditionDeskMenu(containerId, playerInventory, this);
    }

    private final class ExternalItemHandler implements IItemHandler {
        @Override public int getSlots() { return AMMO_SLOTS + OUTPUT_SLOTS; }
        @Override public ItemStack getStackInSlot(int slot) {
            return slot < AMMO_SLOTS ? ammoSlots.getStackInSlot(slot) : outputSlots.getStackInSlot(slot - AMMO_SLOTS);
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot < 0 || slot >= AMMO_SLOTS) return stack; // 输出槽禁止外部插入
            return ammoSlots.insertItem(slot, stack, simulate);
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot < AMMO_SLOTS || slot >= AMMO_SLOTS + OUTPUT_SLOTS) return ItemStack.EMPTY; // 弹药槽禁止外部抽出
            return outputSlots.extractItem(slot - AMMO_SLOTS, amount, simulate);
        }
        @Override public int getSlotLimit(int slot) {
            return slot < AMMO_SLOTS ? ammoSlots.getSlotLimit(slot) : outputSlots.getSlotLimit(slot - AMMO_SLOTS);
        }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot >= 0 && slot < AMMO_SLOTS && ammoSlots.isItemValid(slot, stack);
        }
    }

    private final class ExternalFluidHandler implements IFluidHandler {
        @Override public int getTanks() { return 2; }
        @Override public FluidStack getFluidInTank(int tank) { return tank == 0 ? fuelTank.getFluid() : crudeTank.getFluid(); }
        @Override public int getTankCapacity(int tank) { return tank == 0 ? FUEL_CAPACITY : CRUDE_CAPACITY; }
        @Override public boolean isFluidValid(int tank, FluidStack stack) {
            return tank == 0 ? stack.is(ModFluids.FUEL_OIL.get()) : stack.is(ModFluids.CRUDE_OIL.get());
        }
        @Override public int fill(FluidStack resource, FluidAction action) {
            if (!resource.is(ModFluids.FUEL_OIL.get())) return 0;
            return fuelTank.fill(resource, action);
        }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) {
            if (!resource.is(ModFluids.CRUDE_OIL.get())) return FluidStack.EMPTY;
            return crudeTank.drain(resource, action);
        }
        @Override public FluidStack drain(int maxDrain, FluidAction action) {
            return crudeTank.drain(maxDrain, action);
        }
    }
}
