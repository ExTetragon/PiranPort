package com.lex0v0.piranport.content.block;

import com.lex0v0.piranport.content.blockentity.AmmunitionFactoryBlockEntity;
import com.lex0v0.piranport.registry.ModBlockEntities;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// 世界交互只打开菜单；采集与其他移除分别保存或散落缓存。
public final class AmmunitionFactoryBlock extends FacingMachineBlock {
    // 双道台面前低后高。四个箱体单独占位，斜牌前唇、牌面和上沿分段贴合。
    private static final VoxelShape NORTH = Shapes.or(
            box(0.1, 0, 0.5, 3.5, 0.75, 15.5),
            box(12.5, 0, 0.5, 15.9, 0.75, 15.5),
            box(0.1, 0.75, 0.5, 15.9, 6, 15.5),
            box(0.55, 6, 1.5, 7.5, 6.85, 6),
            box(8.5, 6, 1.5, 15.45, 6.85, 6),
            box(0.55, 6, 6, 7.5, 9.45, 11.5),
            box(8.5, 6, 6, 15.45, 9.45, 11.5),
            box(2.25, 6.85, 1.5, 6.25, 9.45, 5.2),
            box(9.75, 6.85, 1.5, 13.75, 9.45, 5.2),
            box(2.25, 9.45, 6.85, 6.25, 11.6, 10.35),
            box(9.75, 9.45, 6.85, 13.75, 11.6, 10.35),
            box(0.55, 6, 11.5, 15.45, 14.3, 15.25),
            box(0.55, 11.6, 10.35, 15.45, 14.3, 11.5),
            box(0.55, 12.85, 9.4, 15.45, 15.6442668, 11.5)).optimize();

    public AmmunitionFactoryBlock(Properties properties){super(properties,NORTH);}
    @Override protected MapCodec<? extends BaseEntityBlock> codec(){return simpleCodec(AmmunitionFactoryBlock::new);}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new AmmunitionFactoryBlockEntity(p,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return l.isClientSide?null:createTickerHelper(t,ModBlockEntities.AMMUNITION_FACTORY.get(),AmmunitionFactoryBlockEntity::tick);}
    private void open(Level l,BlockPos p,Player player){if(player instanceof ServerPlayer server&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)server.openMenu(f,b->{b.writeBlockPos(p);b.writeNbt(f.remembered().save());});}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){if(!l.isClientSide)open(l,p,player);return InteractionResult.sidedSuccess(l.isClientSide);}
    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;}
    @Override public void setPlacedBy(Level l,BlockPos p,BlockState s,@org.jetbrains.annotations.Nullable net.minecraft.world.entity.LivingEntity placer,ItemStack stack){
        super.setPlacedBy(l,p,s,placer,stack);
        if(!l.isClientSide&&l instanceof net.minecraft.server.level.ServerLevel sl&&sl.dimension()==Level.OVERWORLD&&sl.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f){
            var uid=(placer instanceof ServerPlayer sp&&!(sp instanceof net.neoforged.neoforge.common.util.FakePlayer))?sp.getUUID():null;
            f.setBoundHarborId(com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.get(sl).resolveHarborForPlacement(p,uid));
        }
    }
    @Override public BlockState playerWillDestroy(Level l,BlockPos p,BlockState s,Player player){
        if(!l.isClientSide&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)f.prepareHarvest(!player.isCreative()&&s.canHarvestBlock(l,p,player));
        return super.playerWillDestroy(l,p,s,player);
    }
    @Override protected List<ItemStack> getDrops(BlockState s,LootParams.Builder params){
        var drops=super.getDrops(s,params);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof AmmunitionFactoryBlockEntity f&&!f.harvestDrop())
            for(ItemStack stack:drops)stack.remove(ModDataComponents.AMMUNITION_FACTORY_STORAGE.get());
        return drops;
    }
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,net.minecraft.world.level.block.Block neighbor,BlockPos fromPos,boolean moved){
        super.neighborChanged(s,l,p,neighbor,fromPos,moved);
        if(!l.isClientSide&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)f.onRedstoneChanged();
    }
    @Override protected void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moved){
        if(!s.is(next.getBlock())&&!l.isClientSide&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)f.discardForRemoval();
        super.onRemove(s,l,p,next,moved);
    }
}
