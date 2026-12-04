package com.lex0v0.piranport.content.item;

import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingItemHandler;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.content.menu.StarterShipPackMenu;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.StarterPackDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.registry.ModFluids;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

// 进服初始舰礼包物品：右键打开四选一海军蓝界面，确认后发放预装油/炮/雷/弹/快修的入门核心。
public final class StarterShipPackItem extends Item {
    public StarterShipPackItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            sp.openMenu(
                    new SimpleMenuProvider(
                            (cid, inv, p) -> new StarterShipPackMenu(cid, inv, hand),
                            Component.translatable("gui.piranport.starter_pack.title")),
                    buf -> buf.writeEnum(hand));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.piranport.starter_ship_pack.hint").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.piranport.starter_ship_pack.contents").withStyle(ChatFormatting.GRAY));
    }

    // 服务端校验并兑现初始舰礼包；任何非法/未实装选项原子拒收，绝不吞道具。
    public static boolean claimOption(ServerPlayer player, InteractionHand hand, String optionId) {
        if (player == null || hand == null || optionId == null || optionId.isBlank()) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof StarterShipPackItem)) {
            return false;
        }
        StarterPackDefinition pack = NpcCatalog.defaultStarterPack().orElse(null);
        if (pack == null) {
            return false;
        }
        StarterPackDefinition.Option chosen = null;
        for (var opt : pack.options()) {
            if (opt.optionId().equals(optionId)) {
                chosen = opt;
                break;
            }
        }
        if (chosen == null || !chosen.enabled()) {
            return false;
        }
        if (ShipDefinitions.byId(chosen.shipId()) == null) {
            return false;
        }

        List<ItemStack> overflow = new ArrayList<>();
        ItemStack core = buildStarterCore(chosen, overflow);
        if (core.isEmpty()) {
            return false;
        }

        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        giveOrDrop(player, core);
        for (ItemStack extra : overflow) {
            giveOrDrop(player, extra);
        }
        player.displayClientMessage(
                Component.translatable("message.piranport.starter_pack.claimed",
                        Component.translatable(chosen.displayNameKey())),
                true);
        return true;
    }

    // 按数据包配置组装预装燃油、武器、弹药与设备的初始舰装核心；若核心槽位溢出则记录至 overflow。
    public static ItemStack buildStarterCore(StarterPackDefinition.Option option, List<ItemStack> overflow) {
        if (option == null || ShipDefinitions.byId(option.shipId()) == null) {
            return ItemStack.EMPTY;
        }
        ItemStack core = RiggingCoreRules.create(option.shipId());

        // 1. 预装核心燃料库比例燃油（默认 50%）
        int fuelCap = RiggingCoreRules.fuelCapacity(core);
        int fuelAmount = Math.round(fuelCap * option.fuelRatio());
        if (fuelAmount > 0) {
            RiggingCoreRules.fuel(core).fill(
                    new FluidStack(ModFluids.FUEL_OIL.get(), fuelAmount),
                    IFluidHandler.FluidAction.EXECUTE);
        }

        // 2. 预装武器栏
        RiggingItemHandler weaponInv = RiggingCoreRules.inventory(core, RiggingRegion.WEAPONS);
        for (var weapon : option.weapons()) {
            if (EquipmentDefinitions.find(weapon.equipmentModelId()).isEmpty()) {
                continue;
            }
            ItemStack eq = EquipmentRules.create(weapon.equipmentModelId());
            ItemStack rem = insertIntoHandler(weaponInv, eq);
            if (!rem.isEmpty() && overflow != null) {
                overflow.add(rem);
            }
        }

        // 3. 预装设备栏（如快修等消耗品或设备）
        RiggingItemHandler equipInv = RiggingCoreRules.inventory(core, RiggingRegion.EQUIPMENT);
        for (var entry : option.equipmentItems()) {
            ItemStack item = createItemOrEquipment(entry.itemId(), entry.count());
            if (item.isEmpty()) continue;
            ItemStack rem = insertIntoHandler(equipInv, item);
            if (!rem.isEmpty() && overflow != null) {
                overflow.add(rem);
            }
        }

        // 4. 预装弹药库
        RiggingItemHandler ammoInv = RiggingCoreRules.inventory(core, RiggingRegion.AMMUNITION);
        for (var entry : option.ammoItems()) {
            ItemStack item = createItemOrEquipment(entry.itemId(), entry.count());
            if (item.isEmpty()) continue;
            ItemStack rem = insertIntoHandler(ammoInv, item);
            if (!rem.isEmpty() && overflow != null) {
                overflow.add(rem);
            }
        }

        return core;
    }

    private static ItemStack createItemOrEquipment(net.minecraft.resources.ResourceLocation id, int count) {
        if (EquipmentDefinitions.find(id).isPresent()) {
            return EquipmentRules.create(id);
        }
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(item, Math.max(1, count));
    }

    private static ItemStack insertIntoHandler(RiggingItemHandler handler, ItemStack stack) {
        ItemStack remaining = stack.copy();
        for (int i = 0; i < handler.getSlots() && !remaining.isEmpty(); i++) {
            remaining = handler.insertItem(i, remaining, false);
        }
        return remaining;
    }

    public static void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) return;
        ItemStack copy = stack.copy();
        if (!player.getInventory().add(copy) && !copy.isEmpty()) {
            player.drop(copy, false);
        }
    }
}
