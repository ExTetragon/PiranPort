package com.lex0v0.piranport.content.recipe;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinitions;
import com.lex0v0.piranport.content.item.equipment.EquipmentRules;
import com.lex0v0.piranport.registry.ModItems;
import java.util.AbstractList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.RandomAccess;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// 开发工厂目录动态门面：随 EquipmentDefinitions 数据包快照按版本号自动刷新，兼顾零重复分配与热重载即时生效。
public final class FactoryCatalog {
    private FactoryCatalog() {}

    private static final ResourceLocation QUICK_REPAIR = ResourceLocation.parse("piranport:quick_repair");
    private static final ResourceLocation DAMAGE_CONTROL = ResourceLocation.parse("piranport:damage_control");
    private static final FactoryEntry QUICK_REPAIR_ENTRY = new FactoryEntry(
            QUICK_REPAIR, EquipmentCategory.QUICK_REPAIR,
            List.of("快速修理工具组", "快速修理工具", "修理工具组", "快修", "Quick Repair Tool Set", "Quick Repair"), false);
    private static final FactoryEntry DAMAGE_CONTROL_ENTRY = new FactoryEntry(
            DAMAGE_CONTROL, EquipmentCategory.DAMAGE_CONTROL,
            List.of("损害管制工具组", "损害管制", "损害管制小组", "损管", "Damage Control Tool Set", "Damage Control"), false);

    private record Cache(long revision, List<FactoryEntry> list, Map<ResourceLocation, FactoryEntry> byId) {}

    private static volatile Cache cache = buildCache(-1L);

    private static Cache buildCache(long revision) {
        List<FactoryEntry> entries = Stream.concat(
                        EquipmentDefinitions.all().stream().map(d -> new FactoryEntry(d.id(), d.category(), d.searchNames(), true)),
                        Stream.of(QUICK_REPAIR_ENTRY, DAMAGE_CONTROL_ENTRY))
                .sorted(java.util.Comparator.comparingInt(e -> e.category().ordinal()))
                .toList();
        LinkedHashMap<ResourceLocation, FactoryEntry> map = new LinkedHashMap<>(entries.size());
        for (FactoryEntry entry : entries) {
            map.put(entry.id(), entry);
        }
        return new Cache(revision, List.copyOf(entries), Map.copyOf(map));
    }

    private static Cache current() {
        long rev = EquipmentDefinitions.revision();
        Cache snap = cache;
        if (snap.revision() != rev) {
            snap = buildCache(rev);
            cache = snap;
        }
        return snap;
    }

    public static final List<FactoryEntry> ALL = new DynamicList();

    private static final class DynamicList extends AbstractList<FactoryEntry> implements RandomAccess {
        @Override
        public FactoryEntry get(int index) {
            return current().list().get(index);
        }

        @Override
        public int size() {
            return current().list().size();
        }
    }

    public static List<FactoryEntry> all() {
        return current().list();
    }

    public static @Nullable FactoryEntry byId(@Nullable ResourceLocation id) {
        return id == null ? null : current().byId().get(id);
    }

    // 静态内置普通消耗品查询（不依赖数据包加载顺序，用于配方结构级 kind/target 校验）。
    public static @Nullable FactoryEntry staticConsumable(@Nullable ResourceLocation id) {
        if (QUICK_REPAIR.equals(id)) return QUICK_REPAIR_ENTRY;
        if (DAMAGE_CONTROL.equals(id)) return DAMAGE_CONTROL_ENTRY;
        return null;
    }

    public static Optional<FactoryEntry> definition(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        var model = EquipmentRules.definition(stack);
        if (model.isPresent()) return Optional.ofNullable(byId(model.get().id()));
        if (stack.is(ModItems.QUICK_REPAIR.get())) return Optional.ofNullable(byId(QUICK_REPAIR));
        if (stack.is(ModItems.DAMAGE_CONTROL.get())) return Optional.ofNullable(byId(DAMAGE_CONTROL));
        return Optional.empty();
    }
}
