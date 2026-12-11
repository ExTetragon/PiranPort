package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.block.OilRefineryBlock;
import com.lex0v0.piranport.content.harbor.HarborBoundMachine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsEngine;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.HarborRecord;
import com.lex0v0.piranport.content.menu.OilRefineryMenu;
import com.lex0v0.piranport.domain.expedition.OilRefineryMath;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

// 原油精炼釜：无煤炭槽纯原油自热 10:9（100 mB -> 90 mB / 10 tick），双 16,000 mB 储罐，港区按优先级无线供油，野外可独立运行但不计港史。
public final class OilRefineryBlockEntity extends BlockEntity implements HarborBoundMachine, MenuProvider {
    private final FluidTank crudeTank = new FluidTank(OilRefineryMath.CRUDE_TANK_CAPACITY,
            s -> s.is(ModFluids.CRUDE_OIL.get())) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };
    private final FluidTank fuelTank = new FluidTank(OilRefineryMath.FUEL_TANK_CAPACITY,
            s -> s.is(ModFluids.FUEL_OIL.get())) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null && !level.isClientSide) {
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    };
    private final IFluidHandler fluidHandler = new DualTankHandler();

    private @Nullable UUID boundHarborId;
    private int progress;
    private int overflowNodeId; // 0 = 自动优先回流（不推外部容器）
    private boolean harvestDrop;

    public OilRefineryBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.OIL_REFINERY.get(), pos, state);
    }

    public IFluidHandler fluid(@Nullable Direction side) {
        return fluidHandler;
    }

    public int crudeAmount() { return crudeTank.getFluidAmount(); }
    public int fuelAmount() { return fuelTank.getFluidAmount(); }
    public int progress() { return progress; }
    public int overflowNodeId() { return overflowNodeId; }

    public void setOverflowNodeId(int nodeId) {
        int clamped = Math.max(0, nodeId);
        if (this.overflowNodeId != clamped) {
            this.overflowNodeId = clamped;
            setChanged();
        }
    }

    public int fillCrudeDirect(int mb) {
        if (mb <= 0) return 0;
        return crudeTank.fill(new FluidStack(ModFluids.CRUDE_OIL.get(), mb), IFluidHandler.FluidAction.EXECUTE);
    }

    public int comparatorOutput() {
        return OilRefineryMath.comparatorOutput(fuelTank.getFluidAmount());
    }

    @Override
    public @Nullable UUID boundHarborId() {
        return boundHarborId;
    }

    @Override
    public void setBoundHarborId(@Nullable UUID harborId) {
        this.boundHarborId = harborId;
        setChanged();
    }

    public boolean isHarborOnline() {
        return level instanceof ServerLevel sl
                && HarborLogisticsEngine.activeCoveringHarbor(sl, boundHarborId, worldPosition) != null;
    }

    public void prepareHarvest(boolean dropWithStorage) {
        this.harvestDrop = dropWithStorage;
    }

    public boolean harvestDrop() {
        return harvestDrop;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            HarborRegistrySavedData reg = HarborRegistrySavedData.get(sl);
            if (boundHarborId == null || reg.isDeregistered(boundHarborId)) {
                UUID adopted = reg.resolveHarborForUnowned(worldPosition);
                if (!java.util.Objects.equals(boundHarborId, adopted)) {
                    boundHarborId = adopted;
                    setChanged();
                }
            }
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, OilRefineryBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        boolean canWork = OilRefineryMath.canProcessCycle(be.crudeTank.getFluidAmount(), be.fuelTank.getFluidAmount());
        if (canWork) {
            be.progress++;
            if (be.progress >= OilRefineryMath.TICKS_PER_CYCLE) {
                be.progress = 0;
                be.crudeTank.drain(OilRefineryMath.CRUDE_PER_CYCLE_MB, IFluidHandler.FluidAction.EXECUTE);
                be.fuelTank.fill(new FluidStack(ModFluids.FUEL_OIL.get(), OilRefineryMath.FUEL_PER_CYCLE_MB),
                        IFluidHandler.FluidAction.EXECUTE);
                be.emptyPushBackoff = 0;
                be.emptyPushSkipCycles = 0;
                HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, be.boundHarborId, pos);
                if (rec != null) {
                    HarborLogisticsSavedData.get(sl).recordFuelRefined(rec.harborId(), OilRefineryMath.FUEL_PER_CYCLE_MB);
                }
            }
        } else if (be.progress != 0) {
            be.progress = 0;
        }

        if (state.hasProperty(OilRefineryBlock.LIT) && state.getValue(OilRefineryBlock.LIT) != canWork) {
            sl.setBlock(pos, state.setValue(OilRefineryBlock.LIT, canWork), Block.UPDATE_CLIENTS);
        }

        if (HarborLogisticsEngine.isStaggeredLogisticsTick(sl.getGameTime(), pos)
                && be.fuelTank.getFluidAmount() > 0) {
            if (be.emptyPushSkipCycles > 0) {
                be.emptyPushSkipCycles--;
            } else {
                int before = be.fuelTank.getFluidAmount();
                be.pushFuelToHarbor(sl);
                if (be.fuelTank.getFluidAmount() < before) {
                    be.emptyPushBackoff = 0;
                    be.emptyPushSkipCycles = 0;
                } else {
                    be.emptyPushBackoff = Math.min(3, be.emptyPushBackoff + 1); // 最多退避至 80t（跳过 3 个 20t 周期）
                    be.emptyPushSkipCycles = be.emptyPushBackoff;
                }
            }
        }
    }

    private transient int emptyPushBackoff;
    private transient int emptyPushSkipCycles;

    // 每 20 tick（满仓时退避至 80t）单遍收集下游并按优先级推送燃油：① 远征调度台低于水位 → ② 港务分选精炼台 → ③ 燃料桶/船坞/开发工厂 → ④ 绑定外部流体容器。
    private void pushFuelToHarbor(ServerLevel sl) {
        HarborRecord rec = HarborLogisticsEngine.activeCoveringHarbor(sl, boundHarborId, worldPosition);
        if (rec == null) return;

        HarborLogisticsEngine.FuelSinks sinks = HarborLogisticsEngine.collectFuelSinks(sl, rec);

        // ① 远征调度台补足至回流优先水位
        for (ExpeditionDeskBlockEntity desk : sinks.desks()) {
            int avail = fuelTank.getFluidAmount();
            if (avail <= 0) return;
            int deficit = desk.fuelWatermarkMb() - desk.fuelAmount();
            if (deficit > 0) {
                int toSend = Math.min(avail, deficit);
                int accepted = desk.fillFuelDirect(toSend);
                if (accepted > 0) {
                    fuelTank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }

        // ② 港务分选精炼台供热储罐
        for (PortRefineryBlockEntity pr : sinks.portRefineries()) {
            int avail = fuelTank.getFluidAmount();
            if (avail <= 0) return;
            int accepted = pr.fillFuelDirect(avail);
            if (accepted > 0) {
                fuelTank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
            }
        }

        // ③ 同港已加载燃料桶 / 船坞 / 开发工厂
        for (BlockEntity target : sinks.storageMachines()) {
            int avail = fuelTank.getFluidAmount();
            if (avail <= 0) return;
            IFluidHandler cap = sl.getCapability(Capabilities.FluidHandler.BLOCK, target.getBlockPos(), null);
            if (cap != null) {
                int accepted = Math.clamp(cap.fill(new FluidStack(ModFluids.FUEL_OIL.get(), avail), IFluidHandler.FluidAction.EXECUTE), 0, avail);
                if (accepted > 0) {
                    fuelTank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }

        // ④ 指定外部流体容器
        int avail = fuelTank.getFluidAmount();
        if (avail > 0 && overflowNodeId > 0) {
            int accepted = HarborLogisticsEngine.pushFluidToNode(
                    sl, rec, overflowNodeId, new FluidStack(ModFluids.FUEL_OIL.get(), avail));
            if (accepted > 0) {
                fuelTank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (boundHarborId != null) tag.putUUID("BoundHarborId", boundHarborId);
        tag.putInt("CrudeMb", crudeTank.getFluidAmount());
        tag.putInt("FuelMb", fuelTank.getFluidAmount());
        tag.putInt("Progress", progress);
        tag.putInt("OverflowNodeId", overflowNodeId);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boundHarborId = tag.hasUUID("BoundHarborId") ? tag.getUUID("BoundHarborId") : null;
        int crude = Math.clamp(tag.getInt("CrudeMb"), 0, OilRefineryMath.CRUDE_TANK_CAPACITY);
        int fuel = Math.clamp(tag.getInt("FuelMb"), 0, OilRefineryMath.FUEL_TANK_CAPACITY);
        crudeTank.setFluid(crude > 0 ? new FluidStack(ModFluids.CRUDE_OIL.get(), crude) : FluidStack.EMPTY);
        fuelTank.setFluid(fuel > 0 ? new FluidStack(ModFluids.FUEL_OIL.get(), fuel) : FluidStack.EMPTY);
        progress = Math.clamp(tag.getInt("Progress"), 0, OilRefineryMath.TICKS_PER_CYCLE);
        overflowNodeId = Math.max(0, tag.getInt("OverflowNodeId"));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (crudeTank.getFluidAmount() > 0 || fuelTank.getFluidAmount() > 0 || overflowNodeId > 0) {
            CompoundTag data = new CompoundTag();
            data.putInt("CrudeMb", crudeTank.getFluidAmount());
            data.putInt("FuelMb", fuelTank.getFluidAmount());
            data.putInt("OverflowNodeId", overflowNodeId);
            components.set(ModDataComponents.OIL_REFINERY_STORAGE.get(), CustomData.of(data));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        CustomData cd = input.get(ModDataComponents.OIL_REFINERY_STORAGE.get());
        if (cd != null && !cd.isEmpty()) {
            CompoundTag data = cd.copyTag();
            int crude = Math.clamp(data.getInt("CrudeMb"), 0, OilRefineryMath.CRUDE_TANK_CAPACITY);
            int fuel = Math.clamp(data.getInt("FuelMb"), 0, OilRefineryMath.FUEL_TANK_CAPACITY);
            crudeTank.setFluid(crude > 0 ? new FluidStack(ModFluids.CRUDE_OIL.get(), crude) : FluidStack.EMPTY);
            fuelTank.setFluid(fuel > 0 ? new FluidStack(ModFluids.FUEL_OIL.get(), fuel) : FluidStack.EMPTY);
            overflowNodeId = Math.max(0, data.getInt("OverflowNodeId"));
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.piranport.oil_refinery.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return player.isSpectator() ? null : new OilRefineryMenu(containerId, playerInventory, this);
    }

    // 外部流体接口：仅允许灌入原油、仅允许抽出燃油，杜绝混液或反向抽空原油。
    private final class DualTankHandler implements IFluidHandler {
        @Override public int getTanks() { return 2; }
        @Override public FluidStack getFluidInTank(int tank) { return tank == 0 ? crudeTank.getFluid() : fuelTank.getFluid(); }
        @Override public int getTankCapacity(int tank) { return tank == 0 ? OilRefineryMath.CRUDE_TANK_CAPACITY : OilRefineryMath.FUEL_TANK_CAPACITY; }
        @Override public boolean isFluidValid(int tank, FluidStack stack) {
            return tank == 0 ? stack.is(ModFluids.CRUDE_OIL.get()) : stack.is(ModFluids.FUEL_OIL.get());
        }
        @Override public int fill(FluidStack resource, FluidAction action) {
            if (!resource.is(ModFluids.CRUDE_OIL.get())) return 0;
            return crudeTank.fill(resource, action);
        }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) {
            if (!resource.is(ModFluids.FUEL_OIL.get())) return FluidStack.EMPTY;
            return fuelTank.drain(resource, action);
        }
        @Override public FluidStack drain(int maxDrain, FluidAction action) {
            return fuelTank.drain(maxDrain, action);
        }
    }
}
