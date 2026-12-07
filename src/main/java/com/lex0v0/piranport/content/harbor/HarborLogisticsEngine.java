package com.lex0v0.piranport.content.harbor;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.block.AdmiraltyBlock;
import com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity;
import com.lex0v0.piranport.content.blockentity.OilRefineryBlockEntity;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.BoundContainerNode;
import com.lex0v0.piranport.content.harbor.HarborLogisticsSavedData.NodeKind;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData.HarborRecord;
import com.lex0v0.piranport.content.item.BlueprintItem;
import com.lex0v0.piranport.content.item.blueprint.BlueprintRules;
import com.lex0v0.piranport.content.item.blueprint.BlueprintType;
import com.lex0v0.piranport.content.item.harbor.AdmiraltyLink;
import com.lex0v0.piranport.content.recipe.ShipyardRecipe;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.expedition.ExpeditionRewardMath;
import com.lex0v0.piranport.domain.expedition.ExpeditionRouteDefinition.ForeignRawOreSpec;
import com.lex0v0.piranport.domain.expedition.RouteCategory;
import com.lex0v0.piranport.domain.npc.HarborInfrastructureMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.network.ExpeditionNetworking;
import com.lex0v0.piranport.network.payload.HarborOverlaySyncPayload;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModRecipeTypes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

// 港区单向推送式无线物流引擎：全程零区块强加载（仅访问已加载区块）、大箱子坐标规范化、严格按实际增量扣减防复制。
public final class HarborLogisticsEngine {
    public static final double MAX_BIND_DISTANCE_SQ = 64.0D; // 8 格
    private static final TagKey<Item> TAG_RAW_MATERIALS = itemTag("c", "raw_materials");
    private static final TagKey<Item> TAG_INGOTS = itemTag("c", "ingots");
    private static final TagKey<Item> TAG_NUGGETS = itemTag("c", "nuggets");
    private static final TagKey<Item> TAG_STORAGE_BLOCKS = itemTag("c", "storage_blocks");

    private static final Comparator<BlockPos> POS_ORDER = Comparator
            .comparingInt((BlockPos p) -> p.getX())
            .thenComparingInt(BlockPos::getY)
            .thenComparingInt(BlockPos::getZ);

    private static final List<EquipmentCategory> DEVICE_CATEGORIES = List.of(
            EquipmentCategory.ARMOR, EquipmentCategory.PROPULSION_SYSTEM,
            EquipmentCategory.RADAR, EquipmentCategory.SONAR,
            EquipmentCategory.QUICK_REPAIR, EquipmentCategory.DAMAGE_CONTROL,
            EquipmentCategory.SECONDARY_GUN);

    private static final List<EquipmentCategory> AIRCRAFT_CATEGORIES = List.of(
            EquipmentCategory.FIGHTER, EquipmentCategory.BOMBER,
            EquipmentCategory.TORPEDO_BOMBER, EquipmentCategory.RECONNAISSANCE_AIRCRAFT);

    private HarborLogisticsEngine() {}

    private static TagKey<Item> itemTag(String ns, String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    public static @Nullable BlockPos connectedChestHalf(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state)).immutable();
        }
        return null;
    }

    public static BlockPos canonicalizePos(Level level, BlockPos pos) {
        BlockPos other = connectedChestHalf(level, pos);
        if (other != null) {
            return POS_ORDER.compare(pos, other) <= 0 ? pos.immutable() : other;
        }
        return pos == null ? null : pos.immutable();
    }

    // 确认单格及跨区块双箱两半均已加载，防止 DoubleBlockCombiner 强载邻块。
    public static boolean isContainerFullyLoaded(ServerLevel overworld, BlockPos pos) {
        LevelChunk chunk = overworld.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        BlockState state = chunk.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            return overworld.getChunkSource().getChunkNow(other.getX() >> 4, other.getZ() >> 4) != null;
        }
        return true;
    }

    public static boolean isWithinHarbor(HarborRecord rec, BlockPos pos) {
        if (rec == null || pos == null) return false;
        BlockPos a = rec.admiraltyPos();
        return HarborInfrastructureMath.isWithinBounds(
                a.getX(), a.getY(), a.getZ(), pos.getX(), pos.getY(), pos.getZ(), rec.activeRadius());
    }

    public static @Nullable HarborRecord activeCoveringHarbor(ServerLevel level, @Nullable UUID harborId, BlockPos machinePos) {
        if (level == null || harborId == null || level.dimension() != Level.OVERWORLD) return null;
        HarborRecord rec = HarborRegistrySavedData.findByHarborId(level, harborId).orElse(null);
        if (rec == null || !isWithinHarbor(rec, machinePos)) return null;
        return rec;
    }

    public static RouteCategory classifyItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return RouteCategory.DEFAULT_OVERFLOW;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key != null && key.getPath().contains("salvage_crate")) {
            return RouteCategory.SALVAGE_CRATES;
        }
        if (stack.getItem() instanceof BlueprintItem
                || stack.is(ModItems.QUICK_REPAIR.get())
                || stack.is(ModItems.DAMAGE_CONTROL.get())) {
            return RouteCategory.BLUEPRINTS_AND_SUPPLIES;
        }
        if (stack.is(ModItems.SALTPETER.get())
                || stack.is(ModItems.SALTPETER_BLOCK_ITEM.get())
                || stack.is(Items.COAL)
                || stack.is(Items.CHARCOAL)
                || stack.is(Items.GUNPOWDER)) {
            return RouteCategory.AMMO_MATERIALS;
        }
        if (stack.is(ModItems.BAUXITE.get())
                || stack.is(ModItems.BAUXITE_ORE_ITEM.get())
                || stack.is(ModItems.BAUXITE_BLOCK_ITEM.get())
                || stack.is(Items.ANCIENT_DEBRIS)
                || stack.is(Items.RAW_IRON)
                || stack.is(Items.RAW_COPPER)
                || stack.is(Items.RAW_GOLD)
                || stack.is(TAG_RAW_MATERIALS)) {
            return RouteCategory.RAW_ORES;
        }
        if (stack.is(ModItems.STEEL_INGOT.get())
                || stack.is(ModItems.ALUMINUM_INGOT.get())
                || stack.is(ModItems.STEEL_NUGGET.get())
                || stack.is(ModItems.ALUMINUM_NUGGET.get())
                || stack.is(ModItems.COPPER_NUGGET.get())
                || stack.is(ModItems.STEEL_BLOCK_ITEM.get())
                || stack.is(ModItems.ALUMINUM_BLOCK_ITEM.get())
                || stack.is(TAG_INGOTS)
                || stack.is(TAG_NUGGETS)
                || stack.is(TAG_STORAGE_BLOCKS)) {
            return RouteCategory.METAL_INGOTS;
        }
        return RouteCategory.OCEAN_AND_MISC;
    }

    public static @Nullable BoundContainerNode findNode(HarborLogisticsSavedData data, UUID harborId, int nodeId) {
        if (data == null || nodeId <= 0) return null;
        return data.findNode(harborId, nodeId);
    }

    // 按方块坐标将 20t 物流推送均匀错峰，消除全港机器在同一 tick 同步惊群（任意连续 20t 内必触发恰好 1 次）。
    public static boolean isStaggeredLogisticsTick(long gameTime, BlockPos pos) {
        long offset = (pos.hashCode() & 0x7FFF_FFFFL) % 20L;
        return Math.floorMod(gameTime + offset, 20L) == 0L;
    }

    public record FuelSinks(
            List<com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity> desks,
            List<com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity> portRefineries,
            List<BlockEntity> storageMachines) {}

    // 单遍扫齐同港已加载三类燃油下游（零区块强载，替代 OilRefinery 原 3 次独立区块扫描）。
    public static FuelSinks collectFuelSinks(ServerLevel overworld, HarborRecord rec) {
        if (overworld == null || rec == null || overworld.dimension() != Level.OVERWORLD) {
            return new FuelSinks(List.of(), List.of(), List.of());
        }
        BlockPos center = rec.admiraltyPos();
        int r = rec.activeRadius();
        int minCx = (center.getX() - r) >> 4;
        int maxCx = (center.getX() + r) >> 4;
        int minCz = (center.getZ() - r) >> 4;
        int maxCz = (center.getZ() + r) >> 4;
        UUID hid = rec.harborId();
        List<com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity> desks = null;
        List<com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity> ports = null;
        List<BlockEntity> storages = null;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof com.lex0v0.piranport.content.blockentity.ExpeditionDeskBlockEntity d) {
                        if (hid.equals(d.boundHarborId()) && isWithinHarbor(rec, d.getBlockPos())) {
                            if (desks == null) desks = new ArrayList<>(4);
                            desks.add(d);
                        }
                    } else if (be instanceof com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity p) {
                        if (hid.equals(p.boundHarborId()) && isWithinHarbor(rec, p.getBlockPos())) {
                            if (ports == null) ports = new ArrayList<>(4);
                            ports.add(p);
                        }
                    } else if (be instanceof com.lex0v0.piranport.content.blockentity.FuelBarrelBlockEntity
                            || be instanceof com.lex0v0.piranport.content.blockentity.ShipyardBlockEntity
                            || be instanceof com.lex0v0.piranport.content.blockentity.DevelopmentFactoryBlockEntity) {
                        if (isWithinHarbor(rec, be.getBlockPos())) {
                            if (storages == null) storages = new ArrayList<>(8);
                            storages.add(be);
                        }
                    }
                }
            }
        }
        if (desks != null && desks.size() > 1) desks.sort((a, b) -> POS_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
        if (ports != null && ports.size() > 1) ports.sort((a, b) -> POS_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
        if (storages != null && storages.size() > 1) storages.sort((a, b) -> POS_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
        return new FuelSinks(
                desks == null ? List.of() : desks,
                ports == null ? List.of() : ports,
                storages == null ? List.of() : storages);
    }

    // 返回精确推入数量；目标未加载或超距直接跳过（绝不加载区块，也不删节点）；已加载且失去能力时标 offline=true。
    public static int pushItemToNode(ServerLevel overworld, HarborRecord rec, int nodeId, ItemStack stack) {
        if (stack == null || stack.isEmpty() || nodeId <= 0 || overworld.dimension() != Level.OVERWORLD) return 0;
        HarborLogisticsSavedData data = HarborLogisticsSavedData.get(overworld);
        BoundContainerNode node = findNode(data, rec.harborId(), nodeId);
        if (node == null || node.kind() == NodeKind.FLUID) return 0;
        if (!isWithinHarbor(rec, node.pos())) return 0;
        if (!isContainerFullyLoaded(overworld, node.pos())) return 0;

        IItemHandler cap = overworld.getCapability(Capabilities.ItemHandler.BLOCK, node.pos(), node.accessFace());
        if (cap == null) {
            if (!node.offline()) {
                data.addOrUpdateNode(rec.harborId(), node.pos(), node.label(), node.kind(), node.accessFace(), true);
            }
            return 0;
        }
        if (node.offline()) {
            data.addOrUpdateNode(rec.harborId(), node.pos(), node.label(), node.kind(), node.accessFace(), false);
        }
        ItemStack remainder = ItemHandlerHelper.insertItemStacked(cap, stack.copy(), false);
        return Math.max(0, stack.getCount() - remainder.getCount());
    }

    public static int pushFluidToNode(ServerLevel overworld, HarborRecord rec, int nodeId, FluidStack stack) {
        if (stack == null || stack.isEmpty() || nodeId <= 0 || overworld.dimension() != Level.OVERWORLD) return 0;
        HarborLogisticsSavedData data = HarborLogisticsSavedData.get(overworld);
        BoundContainerNode node = findNode(data, rec.harborId(), nodeId);
        if (node == null || node.kind() == NodeKind.ITEM) return 0;
        if (!isWithinHarbor(rec, node.pos())) return 0;
        if (!isContainerFullyLoaded(overworld, node.pos())) return 0;

        IFluidHandler cap = overworld.getCapability(Capabilities.FluidHandler.BLOCK, node.pos(), node.accessFace());
        if (cap == null) {
            if (!node.offline()) {
                data.addOrUpdateNode(rec.harborId(), node.pos(), node.label(), node.kind(), node.accessFace(), true);
            }
            return 0;
        }
        if (node.offline()) {
            data.addOrUpdateNode(rec.harborId(), node.pos(), node.label(), node.kind(), node.accessFace(), false);
        }
        // 夹紧第三方 IFluidHandler#fill 返回值至 [0, stack.getAmount()]，防异常模组容器超额抽干源罐（P1-11）。
        return Math.clamp(cap.fill(stack.copy(), IFluidHandler.FluidAction.EXECUTE), 0, stack.getAmount());
    }

    public static <T extends BlockEntity> List<T> collectLoadedBlockEntities(
            ServerLevel overworld, HarborRecord rec, Class<T> type, Predicate<T> filter) {
        if (overworld == null || rec == null || overworld.dimension() != Level.OVERWORLD) return List.of();
        BlockPos center = rec.admiraltyPos();
        int r = rec.activeRadius();
        int minCx = (center.getX() - r) >> 4;
        int maxCx = (center.getX() + r) >> 4;
        int minCz = (center.getZ() - r) >> 4;
        int maxCz = (center.getZ() + r) >> 4;
        List<T> found = new ArrayList<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = overworld.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (type.isInstance(be)) {
                        T cast = type.cast(be);
                        if (isWithinHarbor(rec, be.getBlockPos()) && filter.test(cast)) {
                            found.add(cast);
                        }
                    }
                }
            }
        }
        found.sort((a, b) -> POS_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
        return found;
    }

    public static final int OPERATOR_PERMISSION_LEVEL = 2;

    // D1 分级授权纯判定：有主港允许港主本人或 OP >= 2 豁免；无主港仅 OP >= 2；actorId == null 一律拒绝。
    public static boolean isOwnerOrOperator(
            @org.jetbrains.annotations.Nullable UUID ownerUuid,
            @org.jetbrains.annotations.Nullable UUID actorId,
            int permissionLevel) {
        if (actorId == null) return false;
        return permissionLevel >= OPERATOR_PERMISSION_LEVEL
                || (ownerUuid != null && ownerUuid.equals(actorId));
    }

    // D1 分级授权：强限港主的结构/标识管理（改名、调半径），OP >= 2 豁免；无主公共港仅 OP 可改。
    public static boolean canManageHarborStructure(HarborRecord rec, net.minecraft.world.entity.player.Player player) {
        if (rec == null || player == null) return false;
        return isOwnerOrOperator(rec.ownerUuid(), player.getUUID(),
                player.hasPermissions(OPERATOR_PERMISSION_LEVEL) ? OPERATOR_PERMISSION_LEVEL : 0);
    }

    // D1 分级授权：提督终端绑定（有主港仅限港主/OP；/setblock 生成的无主公共港允许绑定）。
    public static boolean canBindTerminal(HarborRecord rec, net.minecraft.world.entity.player.Player player) {
        if (rec == null || player == null) return false;
        return rec.ownerUuid() == null || canManageHarborStructure(rec, player);
    }

    // D1 分级授权：永久注销港口（有主港限港主/OP；无主公共港禁止普通玩家注销，OP 豁免）。
    public static boolean canDeregisterHarbor(HarborRecord rec, net.minecraft.world.entity.player.Player player) {
        return canManageHarborStructure(rec, player);
    }

    // D1 分级授权：港区协作写操作（秘书舰、升级、远征调度、物流绑定/解绑），跟随 RESTRICT_LOGISTICS_TO_OWNER 开关，OP 豁免。
    public static boolean canOperateHarbor(HarborRecord rec, net.minecraft.world.entity.player.Player player) {
        if (rec == null || player == null) return false;
        return !Config.RESTRICT_LOGISTICS_TO_OWNER.get()
                || rec.ownerUuid() == null
                || rec.ownerUuid().equals(player.getUUID())
                || player.hasPermissions(2);
    }

    // 提督终端潜行右键外部容器：≤8 格切换绑定/解绑（规范化大箱子坐标、允许跨重叠港共享中转箱、校验权限与容量上限）。
    public static InteractionResult handleTerminalUseOn(UseOnContext context) {
        Level level = context.getLevel();
        var player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        BlockPos clickedPos = context.getClickedPos();
        if (level.getBlockState(clickedPos).getBlock() instanceof AdmiraltyBlock) return InteractionResult.PASS;
        ItemStack stack = context.getItemInHand();
        AdmiraltyLink link = stack.get(ModDataComponents.ADMIRALTY_LINK.get());
        if (link == null) return InteractionResult.PASS;
        if (level.dimension() != Level.OVERWORLD) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.piranport.admiralty_terminal.overworld_only"), true);
            }
            return InteractionResult.FAIL;
        }
        if (level.isClientSide || !(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (sp.position().distanceToSqr(Vec3.atCenterOf(clickedPos)) > MAX_BIND_DISTANCE_SQ) {
            sp.displayClientMessage(Component.translatable("message.piranport.logistics.container_too_far"), true);
            return InteractionResult.FAIL;
        }
        HarborRecord rec = HarborRegistrySavedData.findByHarborId(sl, link.harborId()).orElse(null);
        if (rec == null) {
            sp.displayClientMessage(Component.translatable("message.piranport.logistics.harbor_offline"), true);
            return InteractionResult.FAIL;
        }
        if (!canOperateHarbor(rec, sp)) {
            sp.displayClientMessage(Component.translatable("message.piranport.logistics.container_owner_only"), true);
            return InteractionResult.FAIL;
        }

        if (!isContainerFullyLoaded(sl, clickedPos)) {
            return InteractionResult.PASS;
        }
        BlockPos otherHalf = connectedChestHalf(sl, clickedPos);
        BlockPos canonical = (otherHalf != null && POS_ORDER.compare(otherHalf, clickedPos) < 0)
                ? otherHalf : clickedPos.immutable();
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(sl);
        int removedId = -1;
        for (BoundContainerNode existing : log.nodes(rec.harborId())) {
            if (existing.pos().equals(canonical) || existing.pos().equals(clickedPos)
                    || (otherHalf != null && existing.pos().equals(otherHalf))) {
                log.removeNode(rec.harborId(), existing.nodeId());
                if (removedId < 0) removedId = existing.nodeId();
            }
        }
        if (removedId > 0) {
            sl.playSound(null, canonical, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 0.85F);
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.logistics.container_unbound", removedId), true);
            ExpeditionNetworking.sendOverlayTo(sp, buildOverlayPayload(sl, rec));
            return InteractionResult.CONSUME;
        }

        if (!isWithinHarbor(rec, canonical)) {
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.logistics.container_out_of_range", rec.activeRadius()), true);
            return InteractionResult.FAIL;
        }

        Direction face = context.getClickedFace();
        boolean hasItem = sl.getCapability(Capabilities.ItemHandler.BLOCK, canonical, face) != null;
        boolean hasFluid = sl.getCapability(Capabilities.FluidHandler.BLOCK, canonical, face) != null;
        if (!hasItem && !hasFluid) {
            face = null;
            hasItem = sl.getCapability(Capabilities.ItemHandler.BLOCK, canonical, null) != null;
            hasFluid = sl.getCapability(Capabilities.FluidHandler.BLOCK, canonical, null) != null;
        }
        if (!hasItem && !hasFluid) {
            return InteractionResult.PASS;
        }

        int currentCount = log.nodes(rec.harborId()).size();
        int maxCount = rec.maxBoundContainers();
        if (currentCount >= maxCount) {
            sp.displayClientMessage(Component.translatable(
                    "message.piranport.logistics.container_limit", currentCount, maxCount), true);
            return InteractionResult.FAIL;
        }

        NodeKind kind = hasItem && hasFluid ? NodeKind.BOTH : (hasItem ? NodeKind.ITEM : NodeKind.FLUID);
        String label = sl.getBlockState(canonical).getBlock().getName().getString();
        BoundContainerNode added = log.addOrUpdateNode(rec.harborId(), canonical, label, kind, face, false);
        String faceText = face == null ? "any" : face.getSerializedName();
        sl.playSound(null, canonical, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.5F);
        sp.displayClientMessage(Component.translatable(
                "message.piranport.logistics.container_bound", added.nodeId(), added.label(), faceText), true);
        ExpeditionNetworking.sendOverlayTo(sp, buildOverlayPayload(sl, rec));
        return InteractionResult.CONSUME;
    }

    // 清理已加载调度台上的孤儿 taskId（绝不加载未加载区块，确保 EX25 未加载旧港配额不泄露）。
    public static void pruneLoadedStaleExpeditions(ServerLevel overworld, UUID harborId) {
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(overworld);
        Map<UUID, HarborLogisticsSavedData.ActiveExpeditionSlot> active = log.activeExpeditions(harborId);
        if (active.isEmpty()) return;
        for (var entry : active.entrySet()) {
            UUID taskId = entry.getKey();
            var slot = entry.getValue();
            BlockPos deskPos = slot.deskPos();
            LevelChunk chunk = overworld.getChunkSource().getChunkNow(deskPos.getX() >> 4, deskPos.getZ() >> 4);
            if (chunk == null) continue; // 未加载区块：严格保留配额
            BlockEntity be = chunk.getBlockEntity(deskPos);
            if (!(be instanceof ExpeditionDeskBlockEntity desk) || !desk.ownsRunningTask(taskId, harborId)) {
                log.releaseActiveExpedition(harborId, taskId);
            }
        }
    }

    public static List<ShipType> validShipBlueprintTypes(ServerLevel level) {
        Set<ShipType> types = new LinkedHashSet<>();
        for (RecipeHolder<ShipyardRecipe> holder : level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.SHIPYARD.get())) {
            ShipDefinition def = ShipDefinitions.byId(holder.value().ship());
            if (def != null) types.add(def.type());
        }
        return ExpeditionRewardMath.validShipBlueprintTypes(types);
    }

    public static ItemStack resolveBlueprintStack(ServerLevel level, String poolKind, RandomGenerator rng) {
        return switch (poolKind) {
            case "blueprint_small_ship" -> {
                List<ShipType> small = validShipBlueprintTypes(level).stream()
                        .filter(t -> t.size() == ShipSize.SMALL).toList();
                yield pickShipBlueprint(small, rng);
            }
            case "blueprint_any_ship" -> pickShipBlueprint(validShipBlueprintTypes(level), rng);
            case "blueprint_device" -> pickEquipmentBlueprint(DEVICE_CATEGORIES, rng);
            case "blueprint_equipment" -> pickEquipmentBlueprint(List.of(EquipmentCategory.values()), rng);
            case "blueprint_mixed_50_50" -> rng.nextBoolean()
                    ? pickShipBlueprint(validShipBlueprintTypes(level), rng)
                    : pickEquipmentBlueprint(List.of(EquipmentCategory.values()), rng);
            case "blueprint_aircraft_or_equip" -> rng.nextBoolean()
                    ? pickEquipmentBlueprint(AIRCRAFT_CATEGORIES, rng)
                    : pickEquipmentBlueprint(List.of(EquipmentCategory.values()), rng);
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack pickShipBlueprint(List<ShipType> pool, RandomGenerator rng) {
        if (pool.isEmpty()) return ItemStack.EMPTY;
        ShipType picked = pool.get(rng.nextInt(pool.size()));
        BlueprintType bp = BlueprintType.byId(picked.id());
        return bp == null ? ItemStack.EMPTY : BlueprintRules.create(bp);
    }

    private static ItemStack pickEquipmentBlueprint(List<EquipmentCategory> pool, RandomGenerator rng) {
        if (pool.isEmpty()) return ItemStack.EMPTY;
        EquipmentCategory picked = pool.get(rng.nextInt(pool.size()));
        BlueprintType bp = BlueprintType.forCategory(picked);
        return bp == null ? ItemStack.EMPTY : BlueprintRules.create(bp);
    }

    public static Map<String, Collection<ResourceLocation>> collectForeignRawOreTagItems(ForeignRawOreSpec spec) {
        Map<String, Collection<ResourceLocation>> out = new LinkedHashMap<>();
        for (String mat : spec.materialNames()) {
            TagKey<Item> tag = itemTag("c", "raw_materials/" + mat);
            var opt = BuiltInRegistries.ITEM.getTag(tag);
            if (opt.isEmpty()) {
                out.put(mat, List.of());
                continue;
            }
            List<ResourceLocation> ids = new ArrayList<>();
            for (Holder<Item> holder : opt.get()) {
                ids.add(BuiltInRegistries.ITEM.getKey(holder.value()));
            }
            out.put(mat, ids);
        }
        return out;
    }

    public static HarborOverlaySyncPayload buildOverlayPayload(ServerLevel overworld, HarborRecord rec) {
        HarborLogisticsSavedData log = HarborLogisticsSavedData.get(overworld);
        List<BoundContainerNode> nodes = log.nodes(rec.harborId());
        List<HarborOverlaySyncPayload.NodeEntry> nodeEntries = new ArrayList<>(nodes.size());
        Map<Integer, BlockPos> nodePosMap = new LinkedHashMap<>();
        for (BoundContainerNode n : nodes) {
            byte status = !isWithinHarbor(rec, n.pos()) ? HarborOverlaySyncPayload.STATUS_OOR
                    : (n.offline() ? HarborOverlaySyncPayload.STATUS_OFFLINE : HarborOverlaySyncPayload.STATUS_OK);
            nodeEntries.add(new HarborOverlaySyncPayload.NodeEntry(n.nodeId(), n.pos(), status));
            nodePosMap.put(n.nodeId(), n.pos());
        }

        List<HarborOverlaySyncPayload.FlowEdge> edges = new ArrayList<>();
        List<OilRefineryBlockEntity> refineries = collectLoadedBlockEntities(
                overworld, rec, OilRefineryBlockEntity.class, r -> rec.harborId().equals(r.boundHarborId()));
        List<ExpeditionDeskBlockEntity> desks = collectLoadedBlockEntities(
                overworld, rec, ExpeditionDeskBlockEntity.class, d -> rec.harborId().equals(d.boundHarborId()));
        List<com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity> portRefineries = collectLoadedBlockEntities(
                overworld, rec, com.lex0v0.piranport.content.blockentity.PortRefineryBlockEntity.class,
                p -> rec.harborId().equals(p.boundHarborId()));

        for (OilRefineryBlockEntity ref : refineries) {
            for (ExpeditionDeskBlockEntity desk : desks) {
                edges.add(new HarborOverlaySyncPayload.FlowEdge(ref.getBlockPos(), desk.getBlockPos(), HarborOverlaySyncPayload.COLOR_FUEL));
            }
            for (var pr : portRefineries) {
                edges.add(new HarborOverlaySyncPayload.FlowEdge(ref.getBlockPos(), pr.getBlockPos(), HarborOverlaySyncPayload.COLOR_FUEL));
            }
            BlockPos overflowPos = nodePosMap.get(ref.overflowNodeId());
            if (overflowPos != null) {
                edges.add(new HarborOverlaySyncPayload.FlowEdge(ref.getBlockPos(), overflowPos, HarborOverlaySyncPayload.COLOR_FUEL));
            }
        }
        for (var pr : portRefineries) {
            Set<BlockPos> seen = new LinkedHashSet<>();
            for (RouteCategory cat : RouteCategory.itemCategories()) {
                BlockPos target = nodePosMap.get(pr.routeTarget(cat));
                if (target != null && seen.add(target)) {
                    edges.add(new HarborOverlaySyncPayload.FlowEdge(pr.getBlockPos(), target, HarborOverlaySyncPayload.COLOR_ITEM));
                }
            }
            for (var ov : pr.overrides()) {
                if (ov.isActive()) {
                    BlockPos target = nodePosMap.get(ov.nodeId());
                    if (target != null) {
                        edges.add(new HarborOverlaySyncPayload.FlowEdge(pr.getBlockPos(), target, HarborOverlaySyncPayload.COLOR_OVERRIDE));
                    }
                }
            }
        }
        for (ExpeditionDeskBlockEntity desk : desks) {
            int crudeNode = desk.routeTarget(RouteCategory.CRUDE_OIL);
            if (crudeNode > 0 && nodePosMap.containsKey(crudeNode)) {
                edges.add(new HarborOverlaySyncPayload.FlowEdge(desk.getBlockPos(), nodePosMap.get(crudeNode), HarborOverlaySyncPayload.COLOR_CRUDE));
            } else if (!refineries.isEmpty()) {
                edges.add(new HarborOverlaySyncPayload.FlowEdge(desk.getBlockPos(), refineries.getFirst().getBlockPos(), HarborOverlaySyncPayload.COLOR_CRUDE));
            }
            Set<BlockPos> seenItemTargets = new LinkedHashSet<>();
            for (RouteCategory cat : RouteCategory.itemCategories()) {
                BlockPos target = nodePosMap.get(desk.routeTarget(cat));
                if (target != null && seenItemTargets.add(target)) {
                    edges.add(new HarborOverlaySyncPayload.FlowEdge(desk.getBlockPos(), target, HarborOverlaySyncPayload.COLOR_ITEM));
                }
            }
        }
        return new HarborOverlaySyncPayload(rec.harborId(), rec.admiraltyPos(), rec.activeRadius(), nodeEntries, edges);
    }
}
