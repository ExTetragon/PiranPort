package com.lex0v0.piranport.content.campaign;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.worldgen.dimension.AbyssalDimensions;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.campaign.SeaEnvironmentMath;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// M5 极简昼夜与雨天联动运行时适配：封装夜间无雷达锁距 -15%、夜间鱼雷气泡减半与雨/雷暴 FLAMMABLE -30%。
public final class SeaEnvironmentModifier {
    private SeaEnvironmentModifier() {}

    public static double playerSurfaceDetectionMultiplier(@Nullable ServerPlayer player) {
        if (player == null || player.level() == null) {
            return 1.0;
        }
        boolean hasRadar = false;
        if (PlayerRiggingRules.hasData(player)) {
            PlayerRiggingData data = player.getData(ModAttachments.PLAYER_RIGGING);
            if (data.transformed() && data.hasCore()) {
                long now = PlayerRiggingRules.overworldGameTime(player);
                hasRadar = data.effectiveSnapshot(now).activeRadarCount() > 0;
            }
        }
        Level level = player.level();
        return SeaEnvironmentMath.surfaceDetectionMultiplier(
                Config.isNavalWeatherModifiersEnabled(),
                AbyssalDimensions.isAbyssalWill(level),
                level.getDayTime(),
                hasRadar);
    }

    public static double abyssalSurfaceDetectionMultiplier(@Nullable Level level, @Nullable AbyssalShipSpec spec) {
        if (level == null || spec == null) {
            return 1.0;
        }
        return SeaEnvironmentMath.surfaceDetectionMultiplier(
                Config.isNavalWeatherModifiersEnabled(),
                AbyssalDimensions.isAbyssalWill(level),
                level.getDayTime(),
                spec.weapons().hasSonar());
    }

    public static boolean shouldHalveTorpedoBubbles(@Nullable Level level) {
        if (level == null) {
            return false;
        }
        return SeaEnvironmentMath.shouldHalveTorpedoBubbles(
                Config.isNavalWeatherModifiersEnabled(),
                AbyssalDimensions.isAbyssalWill(level),
                level.getDayTime());
    }

    public static int adjustFlammableDuration(@Nullable Level level, int baseTicks) {
        if (level == null) {
            return Math.max(1, baseTicks);
        }
        return SeaEnvironmentMath.adjustFlammableDurationTicks(
                baseTicks,
                Config.isNavalWeatherModifiersEnabled(),
                AbyssalDimensions.isAbyssalWill(level),
                level.isRaining() || level.isThundering());
    }
}
