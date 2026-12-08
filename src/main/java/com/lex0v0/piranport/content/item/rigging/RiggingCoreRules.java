package com.lex0v0.piranport.content.item.rigging;

import com.lex0v0.piranport.util.ModLog;
import com.lex0v0.piranport.content.item.DynamicFluidItemHandler;
import com.lex0v0.piranport.content.item.RiggingCoreItem;
import com.lex0v0.piranport.registry.ModDataComponents;
import com.lex0v0.piranport.registry.ModFluids;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.rigging.CoreTacticMath;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinitions;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

// 集中创建、校验和查询核心，读取不会初始化或清除存档。
public final class RiggingCoreRules {
    public enum IdentityStatus { VALID, MISSING, UNKNOWN_SHIP, UNKNOWN_TYPE, MISMATCH }
    private RiggingCoreRules() {}
    public static boolean isCore(ItemStack stack) { return !stack.isEmpty() && stack.getItem() instanceof RiggingCoreItem; }
    public static IdentityStatus status(ItemStack stack) {
        var identity = isCore(stack) ? stack.get(ModDataComponents.RIGGING_IDENTITY) : null;
        if (identity == null) return IdentityStatus.MISSING;
        var ship = ShipDefinitions.byId(identity.shipId());
        if (ship == null) return IdentityStatus.UNKNOWN_SHIP;
        var type = ShipType.byId(identity.typeId());
        if (type == null) return IdentityStatus.UNKNOWN_TYPE;
        return ship.type() == type ? IdentityStatus.VALID : IdentityStatus.MISMATCH;
    }
    public static Optional<ShipDefinition> definition(ItemStack stack) {
        var identity = isCore(stack) ? stack.get(ModDataComponents.RIGGING_IDENTITY) : null;
        if (identity == null) return Optional.empty();
        var ship = ShipDefinitions.byId(identity.shipId());
        if (ship == null) return Optional.empty();
        var type = ShipType.byId(identity.typeId());
        return type != null && ship.type() == type ? Optional.of(ship) : Optional.empty();
    }
    public static ItemStack create(ResourceLocation shipId) {
        var ship = ShipDefinitions.byId(shipId);
        if (ship == null) throw new IllegalArgumentException("Unknown ship: " + shipId);
        var stack = new ItemStack(ModItems.RIGGING_CORE.get());
        stack.set(ModDataComponents.RIGGING_IDENTITY, new RiggingIdentity(ship.id(), ship.type().id()));
        stack.set(ModDataComponents.RIGGING_PROFICIENCY, RiggingProficiency.ZERO);
        return stack;
    }
    public static int capacity(ItemStack stack, RiggingRegion region) {
        return definition(stack).map(ship -> region.capacity(ship.size())).orElse(0);
    }
    public static int fuelCapacity(ItemStack stack) { return definition(stack).map(ship -> ship.size().fuel()).orElse(0); }
    public static int getProficiency(ItemStack stack) {
        return isCore(stack) ? stack.getOrDefault(ModDataComponents.RIGGING_PROFICIENCY, RiggingProficiency.ZERO).value() : 0;
    }
    public static void setProficiency(ItemStack stack, int value) {
        if (!isCore(stack)) throw new IllegalArgumentException("Not a rigging core");
        var proficiency = new RiggingProficiency(value);
        int before = getProficiency(stack);
        if (before != value) {
            stack.set(ModDataComponents.RIGGING_PROFICIENCY, proficiency);
            ModLog.debug(ModLog.Event.PROFICIENCY, "core", stack.get(ModDataComponents.RIGGING_IDENTITY), "from", before, "to", value);
        }
    }
    public static int addProficiency(ItemStack stack, int amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative proficiency gain");
        int current = getProficiency(stack);
        int next = (int)Math.min(RiggingProficiency.MAX, (long)current + amount);
        setProficiency(stack, next);
        return next - current;
    }

    public static RiggingTacticsData tactics(ItemStack stack) {
        return isCore(stack) ? stack.getOrDefault(ModDataComponents.RIGGING_TACTICS, RiggingTacticsData.EMPTY) : RiggingTacticsData.EMPTY;
    }

    public static void setTactics(ItemStack stack, RiggingTacticsData data) {
        if (!isCore(stack)) throw new IllegalArgumentException("Not a rigging core");
        if (data == null || data.isEmpty()) {
            stack.remove(ModDataComponents.RIGGING_TACTICS);
        } else {
            stack.set(ModDataComponents.RIGGING_TACTICS, data);
        }
    }

    public static RiggingRuntimeState runtimeState(ItemStack stack) {
        return isCore(stack)
                ? stack.getOrDefault(ModDataComponents.RIGGING_RUNTIME_STATE, RiggingRuntimeState.DEFAULT)
                : RiggingRuntimeState.DEFAULT;
    }

    public static void setRuntimeState(ItemStack stack, @Nullable RiggingRuntimeState state) {
        if (!isCore(stack)) return;
        if (state == null || state.isDefault()) {
            stack.remove(ModDataComponents.RIGGING_RUNTIME_STATE);
        } else {
            stack.set(ModDataComponents.RIGGING_RUNTIME_STATE, state);
        }
    }

    // 返回当前实际生效的战术 ID 列表：遵守熟练度槽位上限，并在热重载移除目录条目时安全休眠而不删档。
    public static List<ResourceLocation> activeEquippedTactics(ItemStack stack) {
        if (!isCore(stack) || status(stack) != IdentityStatus.VALID) return List.of();
        return CoreTacticMath.effectiveActiveTactics(
                tactics(stack).equippedTactics(),
                getProficiency(stack),
                NpcCatalog::isCoreTacticActiveInCatalog);
    }

    public static boolean hasActiveTactic(ItemStack stack, ResourceLocation tacticId) {
        return tacticId != null && activeEquippedTactics(stack).contains(tacticId);
    }

    public record ProgressionResult(
            int proficiencyGained,
            int newProficiency,
            @Nullable ResourceLocation graduatedTacticId,
            boolean autoEquipped,
            boolean changed) {
        public static final ProgressionResult NONE = new ProgressionResult(0, 0, null, false, false);
    }

    // 统一推进熟练度（含千分比余数与 100–199 档 0.65× 长线系数）及进行中的战术研修进度条（满 1000 自动结业并尝试自动装配）。
    public static ProgressionResult advanceProficiencyAndTraining(
            ItemStack stack, int baseProfMilli, int trainingGain, boolean applyHighTierScaling) {
        if (!isCore(stack) || status(stack) != IdentityStatus.VALID) {
            return ProgressionResult.NONE;
        }
        int curProf = getProficiency(stack);
        RiggingTacticsData curData = tactics(stack);
        var adv = CoreTacticMath.advanceProficiency(curProf, curData.proficiencyRemainder(), baseProfMilli, applyHighTierScaling);
        boolean profChanged = adv.newProficiency() != curProf;
        if (profChanged) {
            setProficiency(stack, adv.newProficiency());
        }

        RiggingTacticsData nextData = curData.withProficiencyRemainder(adv.newRemainder());
        ResourceLocation graduated = null;
        boolean autoEquipped = false;
        if (trainingGain > 0 && curData.activeTraining().isPresent()) {
            var active = curData.activeTraining().get();
            if (NpcCatalog.isCoreTacticActiveInCatalog(active.tacticId())) {
                int nextProg = Math.min(CoreTacticMath.TRAINING_MAX, active.progress() + trainingGain);
                if (nextProg >= CoreTacticMath.TRAINING_MAX) {
                    int slotLimit = CoreTacticMath.slotLimitForProficiency(adv.newProficiency());
                    int beforeEquipCount = nextData.equippedTactics().size();
                    nextData = nextData.withGraduate(active.tacticId(), slotLimit);
                    graduated = active.tacticId();
                    autoEquipped = nextData.equippedTactics().size() > beforeEquipCount;
                } else {
                    nextData = nextData.withActiveTraining(new RiggingTacticsData.ActiveTraining(active.tacticId(), nextProg));
                }
            }
        }

        boolean dataChanged = !nextData.equals(curData);
        if (dataChanged) {
            setTactics(stack, nextData);
        }
        return new ProgressionResult(adv.gainedWholePoints(), adv.newProficiency(), graduated, autoEquipped, profChanged || dataChanged);
    }
    public static RiggingItemHandler inventory(ItemStack stack, RiggingRegion region) { return new RiggingItemHandler(stack, region); }
    public static RiggingInventory inventory(ItemStack stack) { return new RiggingInventory(stack); }
    private static final BiPredicate<ItemStack, FluidStack> CORE_FILLABLE =
            (s, f) -> status(s) == IdentityStatus.VALID && f.is(ModFluids.FUEL_OIL.get());

    public static DynamicFluidItemHandler fuel(ItemStack stack) {
        return new DynamicFluidItemHandler(stack, ModLog.Event.CORE_FILL, ModLog.Event.CORE_DRAIN,
                RiggingCoreRules::fuelCapacity, RiggingCoreRules::isCore, CORE_FILLABLE);
    }
}
