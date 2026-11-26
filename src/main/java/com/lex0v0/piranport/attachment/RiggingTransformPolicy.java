package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.item.rigging.RiggingRegion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

// 2.1.3 正式变身访问策略：锁核心槽与变身抽油、允许四区整理（武器/设备走 4s 预热）、死后清冷却并应用生效属性快照。
public final class RiggingTransformPolicy implements RiggingAccessPolicy {
    public static final RiggingTransformPolicy INSTANCE = new RiggingTransformPolicy();

    private RiggingTransformPolicy() {}

    @Override
    public boolean canReplaceOrExtractCore(Player player, PlayerRiggingData data) {
        return !data.transformed();
    }

    @Override
    public boolean canModifyRegion(Player player, PlayerRiggingData data, RiggingRegion region) {
        return true;
    }

    @Override
    public boolean canDrainFuel(Player player, PlayerRiggingData data) {
        return !data.transformed();
    }

    @Override
    public boolean canRestoreTransformed(Player player, PlayerRiggingData data) {
        if (player.isSpectator()) return false;
        var core = data.coreCopy();
        if (RiggingCoreRules.status(core) != RiggingCoreRules.IdentityStatus.VALID) return false;
        return player.isCreative() || RiggingCoreRules.fuel(core).getFluid().getAmount() > 0;
    }

    @Override
    public long maxCooldownTicks() {
        return Math.max(0L, Config.TRANSFORM_COOLDOWN_SECONDS.get()) * 20L;
    }

    @Override
    public long onDeathCooldown(Player player, long oldEndTick, long now) {
        return 0L;
    }

    @Override
    public void syncTransientAttributes(ServerPlayer player, PlayerRiggingData data) {
        if (data != null && data.transformed()) {
            long now = PlayerRiggingRules.overworldGameTime(player);
            ShipStats stats = data.effectiveSnapshot(now).effectiveStats();
            PlayerRiggingRules.applyTransientModifiers(player, true, stats.durability(), stats.armor());
            data.setAppliedAttributeStats(stats);
        } else {
            PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0);
            if (data != null) data.setAppliedAttributeStats(null);
        }
    }
}
