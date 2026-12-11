package com.lex0v0.piranport.content.blockentity;

import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionBrowseState;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionJob;
import com.lex0v0.piranport.content.blockentity.manufacturing.AmmunitionMaterials;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu;
import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import com.lex0v0.piranport.registry.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

// 一台机器持有一份有限计划（默认 MANUAL 零回归），可选 AUTO_CONTINUOUS / AUTO_REDSTONE 连续续产与港区无线推送。
public final class AmmunitionFactoryBlockEntity extends BlockEntity implements com.lex0v0.piranport.content.harbor.HarborBoundMachine, MenuProvider {
    public enum AutoMode { MANUAL, AUTO_CONTINUOUS, AUTO_REDSTONE }
    public static final int WIRELESS_LOCAL = 0, WIRELESS_AUTO_DESK = -1;
    public static final int MATERIAL_SLOTS=8, OUTPUT_START=8, TOTAL_SLOTS=16;
    private AmmunitionJob job;
    private AmmunitionBrowseState remembered=new AmmunitionBrowseState();
    private AutoMode autoMode = AutoMode.MANUAL;
    private @Nullable ResourceLocation autoTarget;
    private int wirelessTarget = WIRELESS_LOCAL;
    private @Nullable UUID boundHarborId;
    private long revision;
    private long lastPausedRetryRevision = Long.MIN_VALUE;
    private long lastAutoRetryRevision = Long.MIN_VALUE;
    private long lastOutputWaitRevision = Long.MIN_VALUE;
    private boolean harvestDrop, removalSettled, invalidJob;
    private String loggedState;
    private final ItemStackHandler inventory=new ItemStackHandler(TOTAL_SLOTS){
        @Override protected void onContentsChanged(int slot){changed();}
        @Override public boolean isItemValid(int slot,ItemStack stack){return accepts(slot,stack);}
    };
    private final IItemHandlerModifiable menuInventory=new MenuInventory();
    private final IItemHandler sides=new FaceInventory(true), bottom=new FaceInventory(false);

    public AmmunitionFactoryBlockEntity(BlockPos pos,BlockState state){super(ModBlockEntities.AMMUNITION_FACTORY.get(),pos,state);}
    private boolean usable(){return level!=null&&!level.isClientSide&&!isRemoved()&&level.getBlockEntity(worldPosition)==this;}
    private void changed(){revision++;setChanged();}
    private void progressTick(int elapsed){revision++;if(elapsed%20==0)setChanged();}
    public long revision(){return revision;}
    public @Nullable AmmunitionJob job(){return job;}
    public ItemStack stack(int slot){return inventory.getStackInSlot(slot).copy();}
    public IItemHandlerModifiable menuInventory(){return menuInventory;}
    public @Nullable IItemHandler items(@Nullable Direction side){return side==Direction.UP?null:side==Direction.DOWN?bottom:sides;}
    public AmmunitionBrowseState remembered(){return remembered.copy();}
    public void remember(AmmunitionBrowseState state){if(usable()){remembered=state.copy();changed();}}
    public AutoMode autoMode(){return autoMode;}
    public void setAutoMode(AutoMode mode){
        setAutoMode(mode, autoTarget != null ? autoTarget : remembered.selected.id());
    }
    public void setAutoMode(AutoMode mode, @Nullable ResourceLocation lockedTarget){
        AutoMode next = mode == null ? AutoMode.MANUAL : mode;
        ResourceLocation nextTarget = next == AutoMode.MANUAL ? null
                : (lockedTarget != null ? lockedTarget : remembered.selected.id());
        if(autoMode != next || !java.util.Objects.equals(autoTarget, nextTarget)){
            autoMode = next; autoTarget = nextTarget; lastAutoRetryRevision = Long.MIN_VALUE; changed();
        }
    }
    public @Nullable ResourceLocation autoTarget(){return autoTarget;}
    public int wirelessTarget(){return wirelessTarget;}
    public void setWirelessTarget(int target){
        int next = target < WIRELESS_AUTO_DESK ? WIRELESS_LOCAL : target;
        if(wirelessTarget != next){wirelessTarget = next; changed();}
    }
    @Override public @Nullable UUID boundHarborId(){return boundHarborId;}
    @Override public void setBoundHarborId(@Nullable UUID harborId){this.boundHarborId = harborId; setChanged();}
    public List<ItemStack> materials(){return java.util.stream.IntStream.range(0,MATERIAL_SLOTS).mapToObj(this::stack).toList();}
    public boolean accepts(int slot,ItemStack stack){return slot>=0&&slot<MATERIAL_SLOTS&&AmmunitionMaterials.accepts(stack);}
    public ItemStack insert(int slot,ItemStack stack,boolean simulate){return usable()&&accepts(slot,stack)?inventory.insertItem(slot,stack,simulate):stack;}
    public ItemStack extract(int slot,int count,boolean simulate){return usable()&&slot>=0&&slot<TOTAL_SLOTS?inventory.extractItem(slot,Math.max(0,count),simulate):ItemStack.EMPTY;}
    public boolean hasProducts(){for(int i=OUTPUT_START;i<TOTAL_SLOTS;i++)if(!inventory.getStackInSlot(i).isEmpty())return true;return false;}
    public @Nullable AmmunitionFactoryRecipe recipe(ResourceLocation target){
        if(level==null||target==null)return null;
        var recipes=level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.AMMUNITION_FACTORY.get()).stream().filter(h->h.value().target().equals(target)).toList();
        return recipes.size()==1?recipes.getFirst().value():null;
    }
    public int maximum(AmmunitionFactoryRecipe recipe){return AmmunitionMaterials.maximum(materials(),recipe);}

    // 在副本中检查全部堆叠与组件，失败时一枚产物也不写入。
    private @Nullable List<ItemStack> outputPlan(ItemStack result){
        if(result.isEmpty())return null;
        List<ItemStack> output=new ArrayList<>();for(int i=OUTPUT_START;i<TOTAL_SLOTS;i++)output.add(stack(i));
        int remaining=result.getCount();
        for(int pass=0;pass<2;pass++)for(int i=0;i<output.size()&&remaining>0;i++){
            ItemStack present=output.get(i);if(pass==0&&present.isEmpty()||pass==1&&!present.isEmpty())continue;
            if(!present.isEmpty()&&!ItemStack.isSameItemSameComponents(result,present))continue;
            int room=Math.max(0,Math.min(64,result.getMaxStackSize())-present.getCount());int moved=Math.min(room,remaining);
            if(moved>0){output.set(i,result.copyWithCount(present.getCount()+moved));remaining-=moved;}
        }
        return remaining==0?output:null;
    }
    public boolean canFit(AmmunitionFactoryRecipe recipe){return recipe!=null&&outputPlan(recipe.result())!=null;}
    public enum StartResult {STARTED,BUSY,NO_RECIPE,INVALID_QUANTITY,MISSING_RESOURCES,OUTPUT_FULL}
    public StartResult start(ResourceLocation target,int requested){
        return start(target, requested, null);
    }
    public StartResult start(ResourceLocation target,int requested,@Nullable Player actor){
        if(!usable())return StartResult.NO_RECIPE;
        if(job!=null)return StartResult.BUSY;
        var recipe=recipe(target);if(recipe==null||!recipe.valid())return StartResult.NO_RECIPE;
        if(requested<=0)return StartResult.INVALID_QUANTITY;
        int count=AmmunitionMaterials.normalize(requested,recipe.count(),maximum(recipe));
        if(count==0)return StartResult.MISSING_RESOURCES;
        if(!canFit(recipe))return StartResult.OUTPUT_FULL;
        double ticksDelta = actor instanceof net.minecraft.server.level.ServerPlayer sp
                ? com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier.bonusesFor(sp, null)
                        .effectValue("production_ticks")
                : 0.0;
        int batchTicks = EngineeringTechMath.applyProductionSpeedupDelta(recipe.ticks(), ticksDelta);
        job=new AmmunitionJob(recipe,count/recipe.count(),batchTicks);
        if(!beginBatch()){job=null;return StartResult.MISSING_RESOURCES;}
        ModLog.machine(ModLog.Event.JOB_START,this,"job",job.id,"target",target,"pieces",count,"runs",job.totalRuns,"batchTicks",batchTicks);
        changed();return StartResult.STARTED;
    }
    private boolean beginBatch(){
        if(job==null||job.inFlight||job.stopping||job.completedRuns>=job.totalRuns||!canFit(job.recipe))return false;
        if(autoMode==AutoMode.AUTO_REDSTONE&&level!=null&&!level.hasNeighborSignal(worldPosition))return false;
        var plan=AmmunitionMaterials.plan(materials(),job.recipe);if(plan==null)return false;
        job.inFlight=true;job.elapsed=0;
        for(int i=0;i<MATERIAL_SLOTS;i++)inventory.setStackInSlot(i,plan.remaining().get(i));
        for(ItemStack change:plan.change())returnChange(change);
        changed();return true;
    }
    private void returnChange(ItemStack source){
        ItemStack remaining=source.copy();
        for(int pass=0;pass<2;pass++)for(int i=0;i<MATERIAL_SLOTS&&!remaining.isEmpty();i++){
            boolean empty=inventory.getStackInSlot(i).isEmpty();if(pass==0&&empty||pass==1&&!empty)continue;
            remaining=inventory.insertItem(i,remaining,false);
        }
        for(Direction side:Direction.Plane.HORIZONTAL){
            if(remaining.isEmpty())break;
            BlockPos other=worldPosition.relative(side);
            if(level instanceof net.minecraft.server.level.ServerLevel sl){
                if(!com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.isContainerFullyLoaded(sl,other))continue;
            }else if(!level.hasChunkAt(other))continue;
            var handler=level.getCapability(Capabilities.ItemHandler.BLOCK,other,side.getOpposite());
            if(handler==null||handler==sides||handler==bottom)continue;
            for(int i=0;i<handler.getSlots()&&!remaining.isEmpty();i++)remaining=handler.insertItem(i,remaining,false);
        }
        if(!remaining.isEmpty())Block.popResource(level,worldPosition,remaining);
    }
    public boolean interrupt(UUID expected){
        if(!usable()||job==null||!job.id.equals(expected))return false;
        ModLog.machine(ModLog.Event.ACTION,this,"action","interrupt","job",expected);
        autoMode=AutoMode.MANUAL;
        if(job.inFlight)job.stopping=true;else job=null;
        changed();return true;
    }
    public void onRedstoneChanged(){lastPausedRetryRevision=Long.MIN_VALUE;lastAutoRetryRevision=Long.MIN_VALUE;revision++;}
    public String status(){
        if(job==null)return "idle";
        if(job.inFlight)return job.finishedBatch()&&!canFit(job.recipe)?"pending":job.stopping?"stopping":"running";
        if(autoMode==AutoMode.AUTO_REDSTONE&&level!=null&&!level.hasNeighborSignal(worldPosition))return "redstone";
        return AmmunitionMaterials.plan(materials(),job.recipe)==null?"materials":"output";
    }
    public static void tick(Level level,BlockPos pos,BlockState state,AmmunitionFactoryBlockEntity factory){
        if(!factory.usable())return;
        if(factory.wirelessTarget!=WIRELESS_LOCAL&&level instanceof net.minecraft.server.level.ServerLevel sl&&com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.isStaggeredLogisticsTick(sl.getGameTime(),pos)&&factory.hasProducts()){
            factory.pushProductsToHarbor(sl);
        }
        if(factory.job==null){
            if(factory.autoMode==AutoMode.MANUAL)return;
            if(factory.autoMode==AutoMode.AUTO_REDSTONE&&!level.hasNeighborSignal(pos))return;
            if(factory.lastAutoRetryRevision==factory.revision)return;
            ResourceLocation targetId=factory.autoTarget!=null?factory.autoTarget:factory.remembered.selected.id();
            var rec=factory.recipe(targetId);
            if(rec==null||factory.start(rec.target(),rec.count())!=StartResult.STARTED){
                factory.lastAutoRetryRevision=factory.revision;
            }
            return;
        }
        var job=factory.job;
        if(!job.inFlight){
            if(factory.lastPausedRetryRevision==factory.revision)return;
            if(factory.beginBatch()){
                factory.lastPausedRetryRevision=Long.MIN_VALUE;
                factory.loggedState="running";
                ModLog.machine(ModLog.Event.JOB_STATE,factory,"job",job.id,"state","running");
                return;
            }
            factory.lastPausedRetryRevision=factory.revision;
            String status=factory.status();
            if(!status.equals(factory.loggedState))ModLog.machine(ModLog.Event.JOB_STATE,factory,"job",job.id,"state",status);
            factory.loggedState=status;
            return;
        }
        factory.lastPausedRetryRevision=Long.MIN_VALUE;
        if(job.elapsed<job.batchTicks){
            job.elapsed++;
            factory.progressTick(job.elapsed);
            if(!job.finishedBatch()){
                String status=job.stopping?"stopping":"running";
                if(!status.equals(factory.loggedState))ModLog.machine(ModLog.Event.JOB_STATE,factory,"job",job.id,"state",status);
                factory.loggedState=status;
                return;
            }
            factory.lastOutputWaitRevision=Long.MIN_VALUE;
        }
        if(factory.lastOutputWaitRevision==factory.revision)return;
        var output=factory.outputPlan(job.recipe.result());
        if(output==null){
            factory.lastOutputWaitRevision=factory.revision;
            if(!"pending".equals(factory.loggedState))ModLog.machine(ModLog.Event.JOB_STATE,factory,"job",job.id,"state","pending");
            factory.loggedState="pending";
            return;
        }
        factory.lastOutputWaitRevision=Long.MIN_VALUE;
        String activeStatus=job.stopping?"stopping":"running";
        if(!activeStatus.equals(factory.loggedState))ModLog.machine(ModLog.Event.JOB_STATE,factory,"job",job.id,"state",activeStatus);
        factory.loggedState=activeStatus;
        for(int i=0;i<output.size();i++)factory.inventory.setStackInSlot(OUTPUT_START+i,output.get(i));
        job.completedRuns++;job.inFlight=false;job.elapsed=0;factory.changed();
        ModLog.aggregate(ModLog.Event.AMMUNITION_BATCH,job.recipe.count(),true);
        if(job.stopping||job.completedRuns==job.totalRuns){
            ModLog.machine(ModLog.Event.JOB_FINISH,factory,"job",job.id,"target",job.recipe.target(),"pieces",job.completedPieces(),"interrupted",job.stopping);
            factory.job=null;factory.loggedState=null;factory.changed();
            level.playSound(null,pos,ModSounds.SHIPYARD_COMPLETE.get(),SoundSource.BLOCKS,1,1);
        }else factory.beginBatch();
    }

    private void pushProductsToHarbor(net.minecraft.server.level.ServerLevel sl){
        var rec=com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.activeCoveringHarbor(sl,boundHarborId,worldPosition);
        if(rec==null)return;
        if(wirelessTarget==WIRELESS_AUTO_DESK){
            var desks=com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.collectLoadedBlockEntities(
                    sl,rec,ExpeditionDeskBlockEntity.class,d->rec.harborId().equals(d.boundHarborId()));
            for(int i=OUTPUT_START;i<TOTAL_SLOTS;i++){
                ItemStack s=inventory.getStackInSlot(i);
                if(s.isEmpty())continue;
                for(ExpeditionDeskBlockEntity desk:desks){
                    if(s.isEmpty())break;
                    ItemStack rem=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(desk.ammoSlots(),s.copy(),false);
                    int moved=s.getCount()-rem.getCount();
                    if(moved>0){inventory.extractItem(i,moved,false);s=inventory.getStackInSlot(i);}
                }
            }
        }else if(wirelessTarget>0){
            for(int i=OUTPUT_START;i<TOTAL_SLOTS;i++){
                ItemStack s=inventory.getStackInSlot(i);
                if(s.isEmpty())continue;
                int moved=com.lex0v0.piranport.content.harbor.HarborLogisticsEngine.pushItemToNode(sl,rec,wirelessTarget,s);
                if(moved>0)inventory.extractItem(i,moved,false);
            }
        }
    }

    // 正确工具仅让随后的正常战利品携带缓存，其他移除直接散落且只结算一次。
    public void prepareHarvest(boolean matching){
        if(!usable())return;
        harvestDrop=matching;job=null;changed();
        if(!matching)discardForRemoval();
    }
    public boolean harvestDrop(){return harvestDrop;}
    public void discardForRemoval(){
        if(removalSettled||level==null||level.isClientSide)return;
        removalSettled=true;job=null;
        if(!harvestDrop)for(int i=0;i<TOTAL_SLOTS;i++){
            ItemStack stack=inventory.getStackInSlot(i).copy();inventory.setStackInSlot(i,ItemStack.EMPTY);
            if(!stack.isEmpty())Block.popResource(level,worldPosition,stack);
        }
        changed();
    }
    @Override public Component getDisplayName(){return Component.translatable("block.piranport.ammunition_factory");}
    @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player){return player.isSpectator()?null:new AmmunitionFactoryMenu(id,inv,this);}
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){return saveWithoutMetadata(registries);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider registries){
        super.saveAdditional(t,registries);t.put("Inventory",inventory.serializeNBT(registries));t.put("Browse",remembered.save());if(job!=null)t.put("Job",job.save());
        if(autoMode!=AutoMode.MANUAL)t.putString("AutoMode",autoMode.name());
        if(autoTarget!=null)t.putString("AutoTarget",autoTarget.toString());
        if(wirelessTarget!=WIRELESS_LOCAL)t.putInt("WirelessTarget",wirelessTarget);
        if(boundHarborId!=null)t.putUUID("BoundHarborId",boundHarborId);
    }
    private void loadInventory(CompoundTag t,HolderLookup.Provider registries){
        if(t.getInt("Size")==TOTAL_SLOTS)inventory.deserializeNBT(registries,t);
        else ModLog.invalidRestore(this,"Inventory");
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider registries){
        super.loadAdditional(t,registries);loadInventory(t.getCompound("Inventory"),registries);remembered=AmmunitionBrowseState.load(t.getCompound("Browse"));
        job=t.contains("Job")?AmmunitionJob.load(t.getCompound("Job")):null;invalidJob=t.contains("Job")&&job==null;loggedState=null;
        try{autoMode=t.contains("AutoMode")?AutoMode.valueOf(t.getString("AutoMode")):AutoMode.MANUAL;}catch(IllegalArgumentException e){autoMode=AutoMode.MANUAL;}
        autoTarget=t.contains("AutoTarget")?ResourceLocation.tryParse(t.getString("AutoTarget")):null;
        wirelessTarget=Math.max(WIRELESS_AUTO_DESK,t.getInt("WirelessTarget"));
        boundHarborId=t.hasUUID("BoundHarborId")?t.getUUID("BoundHarborId"):null;
        lastAutoRetryRevision=Long.MIN_VALUE;revision++;
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof net.minecraft.server.level.ServerLevel sl&&sl.dimension()==Level.OVERWORLD){
            var reg=com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.get(sl);
            if(boundHarborId==null||reg.isDeregistered(boundHarborId)){
                UUID adopted=reg.resolveHarborForUnowned(worldPosition);
                if(!java.util.Objects.equals(boundHarborId,adopted)){boundHarborId=adopted;setChanged();}
            }
        }
        if(invalidJob)ModLog.invalidRestore(this,"Job");else if(job!=null)ModLog.machine(ModLog.Event.JOB_RESTORE,this,"job",job.id,"completed",job.completedRuns);invalidJob=false;
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder components){
        super.collectImplicitComponents(components);
        if(level!=null){CompoundTag t=new CompoundTag();t.put("Inventory",inventory.serializeNBT(level.registryAccess()));components.set(ModDataComponents.AMMUNITION_FACTORY_STORAGE.get(),CustomData.of(t));}
    }
    @Override protected void applyImplicitComponents(DataComponentInput input){
        super.applyImplicitComponents(input);CustomData t=input.get(ModDataComponents.AMMUNITION_FACTORY_STORAGE.get());
        if(t!=null&&level!=null){loadInventory(t.copyTag().getCompound("Inventory"),level.registryAccess());job=null;remembered=new AmmunitionBrowseState();}
    }
    private final class FaceInventory implements IItemHandler {
        private final boolean input;
        FaceInventory(boolean input){this.input=input;}
        private int physical(int slot){if(slot<0||slot>=getSlots())throw new IndexOutOfBoundsException(slot);return slot<MATERIAL_SLOTS?slot+OUTPUT_START:slot-OUTPUT_START;}
        @Override public int getSlots(){return TOTAL_SLOTS;}
        @Override public ItemStack getStackInSlot(int slot){return usable()?stack(physical(slot)):ItemStack.EMPTY;}
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return input?insert(physical(slot),stack,simulate):stack;}
        @Override public ItemStack extractItem(int slot,int amount,boolean simulate){int index=physical(slot);return index<OUTPUT_START&&hasProducts()?ItemStack.EMPTY:extract(index,amount,simulate);}
        @Override public int getSlotLimit(int slot){physical(slot);return 64;}
        @Override public boolean isItemValid(int slot,ItemStack stack){return usable()&&input&&accepts(physical(slot),stack);}
    }
    private final class MenuInventory implements IItemHandlerModifiable {
        @Override public int getSlots(){return TOTAL_SLOTS;}
        @Override public ItemStack getStackInSlot(int slot){return inventory.getStackInSlot(slot);}
        @Override public int getSlotLimit(int slot){return 64;}
        @Override public boolean isItemValid(int slot,ItemStack stack){return accepts(slot,stack);}
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return level!=null&&level.isClientSide&&accepts(slot,stack)?inventory.insertItem(slot,stack,simulate):insert(slot,stack,simulate);}
        @Override public ItemStack extractItem(int slot,int amount,boolean simulate){return level!=null&&level.isClientSide?inventory.extractItem(slot,Math.max(0,amount),simulate):extract(slot,amount,simulate);}
        @Override public void setStackInSlot(int slot,ItemStack stack){
            if(level!=null&&level.isClientSide){inventory.setStackInSlot(slot,stack);return;}
            if(!usable())return;
            ItemStack old=inventory.getStackInSlot(slot);
            boolean shrinking=stack.isEmpty()||ItemStack.isSameItemSameComponents(old,stack)&&stack.getCount()<=old.getCount();
            if(shrinking||accepts(slot,stack))inventory.setStackInSlot(slot,stack.copy());
        }
    }
}
