package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingEquipment;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import net.minecraft.world.item.ItemStack;

// 变身态生效属性缓存：排除仍处于热换装预热期的装备，并记录最早预热到期刻以按需刷新。
public record RiggingStatsSnapshot(ShipStats effectiveStats, long nextWarmupExpiryTick) {
    public static final RiggingStatsSnapshot EMPTY = new RiggingStatsSnapshot(ShipStats.ZERO, 0L);

    public boolean needsRefreshAt(long now) {
        return nextWarmupExpiryTick > 0L && now >= nextWarmupExpiryTick;
    }

    public static RiggingStatsSnapshot compute(ItemStack core, PlayerRiggingData data, long now) {
        var shipOpt = RiggingCoreRules.definition(core);
        if (shipOpt.isEmpty()) return EMPTY;
        var ship = shipOpt.get();
        ShipStats stats = ship.baseStats();
        long earliestExpiry = 0L;
        for (RiggingRegion region : new RiggingRegion[]{RiggingRegion.WEAPONS, RiggingRegion.EQUIPMENT}) {
            var items = RiggingCoreRules.inventory(core, region);
            int cap = region.capacity(ship.size());
            for (int slot = 0; slot < cap; slot++) {
                long endTick = data != null ? data.warmupEndTick(region, slot) : 0L;
                if (endTick > now) {
                    earliestExpiry = earliestExpiry == 0L ? endTick : Math.min(earliestExpiry, endTick);
                    continue;
                }
                ItemStack stack = items.getStackInSlot(slot);
                if (!stack.isEmpty() && stack.getItem() instanceof RiggingEquipment equipment) {
                    stats = stats.add(equipment.riggingStats(stack));
                }
            }
        }
        return new RiggingStatsSnapshot(stats, earliestExpiry);
    }
}
