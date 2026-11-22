package com.lex0v0.piranport.block;

import com.lex0v0.piranport.blockentity.AmmunitionFactoryBlockEntity;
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
    // 与45个发行元素对应，输送台和压装头之间保持开放。
    private static final VoxelShape NORTH=Shapes.or(
                box(0, 0, 0, 16, 1, 16),
                box(0.5, 1, 0.75, 15.5, 5.75, 15.25),
                box(0.25, 5.75, 0.5, 15.75, 6.5, 15.25),
                box(0.75, 6.5, 3, 15.25, 6.875, 8.25),
                box(0.5, 6.5, 2.5, 15.5, 7.5, 3),
                box(0.5, 6.5, 8.25, 15.5, 7.5, 8.75),
                box(0.5, 6.5, 3, 1, 7.25, 8.25),
                box(15, 6.5, 3, 15.5, 7.25, 8.25),
                box(2.75, 6.5, 10.25, 8.5, 7.25, 15),
                box(3.25, 7.25, 10.75, 8, 12.5, 14.75),
                box(3, 12.5, 4.75, 8.25, 14.5, 14.75),
                box(3, 14.5, 4.75, 8.25, 15.25, 14.75),
                box(3.5, 12.75, 4.625, 7.75, 14.25, 4.75),
                box(4.875, 10.25, 5.875, 6.375, 12.5, 7.375),
                box(4.625, 9.75, 5.625, 6.625, 10.25, 7.625),
                box(4, 9, 14.75, 7.25, 12.25, 15.25),
                box(4.25, 6.875, 4.875, 7, 7.125, 8.125),
                box(0.75, 6.5, 9.25, 2.75, 9.25, 12.25),
                box(0.875, 7.125, 9.125, 2.625, 8.875, 9.25),
                box(1.5, 9.25, 10.5, 2, 10, 11),
                box(11.25, 6.5, 11, 13.25, 9.25, 13),
                box(10.75, 9.25, 10.5, 13.75, 10.25, 13.5),
                box(10, 10.25, 9.75, 14.5, 11.75, 14.25),
                box(9.75, 11.75, 9.5, 14.75, 12.25, 14.5),
                box(10.25, 12.25, 10, 14.25, 12.375, 14),
                box(10.75, 12.375, 10.5, 12.25, 12.75, 11.75),
                box(12.375, 12.375, 12, 13.875, 12.75, 13.25),
                box(1.375, 6.875, 5.875, 2.875, 7.125, 7.375),
                box(1.5, 7.125, 6, 2.75, 8.875, 7.25),
                box(1.5, 8.875, 6, 2.75, 9, 7.25),
                box(4.875, 7.125, 5.875, 6.375, 7.375, 7.375),
                box(5, 7.375, 6, 6.25, 9.125, 7.25),
                box(5, 9.125, 6, 6.25, 9.25, 7.25),
                box(8.75, 6.875, 5.875, 10.25, 7.125, 7.375),
                box(8.875, 7.125, 6, 10.125, 8.5, 7.25),
                box(8.875, 8.5, 6, 10.125, 9.75, 7.25),
                box(8.85, 9.25, 5.975, 10.15, 9.5, 7.275),
                box(9.05, 9.75, 6.175, 9.95, 10.25, 7.075),
                box(9.275, 10.25, 6.4, 9.725, 10.625, 6.85),
                box(12, 6.875, 5.875, 13.5, 7.125, 7.375),
                box(12.125, 7.125, 6, 13.375, 8.5, 7.25),
                box(12.125, 8.5, 6, 13.375, 9.75, 7.25),
                box(12.1, 9.25, 5.975, 13.4, 9.5, 7.275),
                box(12.3, 9.75, 6.175, 13.2, 10.25, 7.075),
                box(12.525, 10.25, 6.4, 12.975, 10.625, 6.85)).optimize();

    public AmmunitionFactoryBlock(Properties properties){super(properties,NORTH);}
    @Override protected MapCodec<? extends BaseEntityBlock> codec(){return simpleCodec(AmmunitionFactoryBlock::new);}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new AmmunitionFactoryBlockEntity(p,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return l.isClientSide?null:createTickerHelper(t,ModBlockEntities.AMMUNITION_FACTORY.get(),AmmunitionFactoryBlockEntity::tick);}
    private void open(Level l,BlockPos p,Player player){if(player instanceof ServerPlayer server&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)server.openMenu(f,b->{b.writeBlockPos(p);b.writeNbt(f.remembered().save());});}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){if(!l.isClientSide)open(l,p,player);return InteractionResult.sidedSuccess(l.isClientSide);}
    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;}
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
    @Override protected void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moved){
        if(!s.is(next.getBlock())&&!l.isClientSide&&l.getBlockEntity(p) instanceof AmmunitionFactoryBlockEntity f)f.discardForRemoval();
        super.onRemove(s,l,p,next,moved);
    }
}
