package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

// 变身期区域写保护、恢复校验与冷却边界策略钩子，供后续 2.1.3 变身模块注入具体规则。
public interface RiggingAccessPolicy {
    RiggingAccessPolicy DEFAULT = new RiggingAccessPolicy() {};

    default boolean canReplaceOrExtractCore(Player player, PlayerRiggingData data) {
        return !data.transformed();
    }

    default boolean canModifyRegion(Player player, PlayerRiggingData data, RiggingRegion region) {
        return true;
    }

    default boolean canDrainFuel(Player player, PlayerRiggingData data) {
        return true;
    }

    default boolean canRestoreTransformed(Player player, PlayerRiggingData data) {
        return !player.isSpectator() && RiggingCoreRules.status(data.coreCopy()) == RiggingCoreRules.IdentityStatus.VALID;
    }

    // 返回大于 0 的上限时，读档会对冷却截止刻做 [now, now + maxCooldownTicks] 双端钳位。
    default long maxCooldownTicks() {
        return 0L;
    }

    default long onDeathCooldown(Player player, long oldEndTick, long now) {
        return oldEndTick > now ? oldEndTick : 0L;
    }

    // 幂等同步瞬态属性修饰符；默认清除，待 2.1.3 接入具体血量与护甲加成。
    default void syncTransientAttributes(ServerPlayer player, PlayerRiggingData data) {
        PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0);
    }
}
