package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.block.HomingBuoyBlock;
import com.lex0v0.piranport.content.entity.combat.AbyssalFriendlyFirePolicy;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensionPatrolSpawner;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireDecision;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.world.AbyssalDimensionConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

// 0.4.0 深海意志世界与归航浮标 Game 总线事件：
// 1) 注册迷雾峡湾 FULL 0.5x 深海友伤环境覆写（停服安全复位防串档）；
// 2) 真实死亡经归航浮标复活时扣除 1 格充能（末地凯旋不扣）；
// 3) 驱动深海意志世界独立自然巡逻刷新。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalDimensionEvents {
    // 迷雾峡湾混沌浓雾环境钩子：无更高级武器/型号/编队覆写时，将深海友伤升格为 FULL 0.5x。
    public static final AbyssalFriendlyFirePolicy.EnvironmentProvider SHROUDED_FJORD_FF_PROVIDER =
            (level, shooter, target, directHit, fallbackMultiplier) -> {
                if (level == null || target == null) return null;
                if (!AbyssalDimensions.isAbyssalWill(level)) return null;
                if (!level.getBiome(target.blockPosition()).is(AbyssalDimensions.SHROUDED_FJORD)) return null;
                return AbyssalFriendlyFireDecision.evaluateConcrete(
                        AbyssalFriendlyFireMode.FULL, directHit, AbyssalDimensionConstants.SHROUDED_FJORD_FF_MULTIPLIER);
            };

    private AbyssalDimensionEvents() {}

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        AbyssalFriendlyFirePolicy.registerEnvironmentProvider(SHROUDED_FJORD_FF_PROVIDER);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        AbyssalFriendlyFirePolicy.unregisterEnvironmentProvider(SHROUDED_FJORD_FF_PROVIDER);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            AbyssalDimensionPatrolSpawner.serverTickLevel(sl);
        }
    }

    // 真实死亡经归航浮标复活时消耗 1 格充能；末地凯旋（isFromEndFight）与回退出生点不扣充能。
    @SubscribeEvent
    public static void onPlayerRespawnPosition(PlayerRespawnPositionEvent event) {
        if (event.isFromEndFight()) return;
        if (event.getOriginalDimensionTransition().missingRespawnBlock()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isRespawnForced()) return;

        BlockPos respawnPos = player.getRespawnPosition();
        if (respawnPos == null) return;
        ServerLevel respawnLevel = player.server.getLevel(player.getRespawnDimension());
        if (respawnLevel == null || !respawnLevel.isLoaded(respawnPos)) return;
        if (!AbyssalDimensions.isSupportedHomingBuoyDimension(respawnLevel.dimension())) return;

        BlockState state = respawnLevel.getBlockState(respawnPos);
        if (state.getBlock() instanceof HomingBuoyBlock && state.getValue(HomingBuoyBlock.CHARGES) > 0) {
            HomingBuoyBlock.consumeCharge(respawnLevel, respawnPos, state);
        }
    }
}
