package com.lex0v0.piranport.domain.abyssal;

import com.lex0v0.piranport.domain.combat.AircraftBallisticsMath;
import com.lex0v0.piranport.domain.combat.AircraftRole;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 深海航母/轻母单机种任务机规格：支持护航战斗机、轰炸机、鱼雷机（空投敌雷）与前出侦察机。
public record AbyssalAirWingProfile(
        AircraftRole role,
        float battleHp,
        float speed,
        int payloadCount,
        float damage,
        float splashRadius,
        int patrolTicks,
        @Nullable ResourceLocation visualEquipmentId,
        AbyssalFriendlyFireSpec friendlyFire,
        AbyssalTerrainDestructionMode terrainDestruction) {

    public AbyssalAirWingProfile {
        role = role == null ? AircraftRole.BOMBER : role;
        if (!Float.isFinite(battleHp) || battleHp <= 0.0F
                || !Float.isFinite(speed) || speed <= 0.1F
                || payloadCount < 0
                || !Float.isFinite(damage) || damage < 0.0F
                || !Float.isFinite(splashRadius) || splashRadius < 0.0F
                || patrolTicks <= 0) {
            throw new IllegalArgumentException("Invalid AbyssalAirWingProfile parameters for role " + role);
        }
        friendlyFire = friendlyFire == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFire;
        terrainDestruction = terrainDestruction == null ? AbyssalTerrainDestructionMode.INHERIT : terrainDestruction;
    }

    public static AbyssalAirWingProfile defaultFor(AircraftRole role) {
        return switch (role) {
            case FIGHTER -> new AbyssalAirWingProfile(
                    AircraftRole.FIGHTER,
                    AircraftBallisticsMath.ABYSSAL_ESCORT_HP,
                    AircraftBallisticsMath.ABYSSAL_ESCORT_SPEED,
                    6, 8.0F, 0.0F,
                    AircraftBallisticsMath.ABYSSAL_ESCORT_PATROL_TICKS,
                    null, AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.NEVER);
            case BOMBER -> new AbyssalAirWingProfile(
                    AircraftRole.BOMBER,
                    AircraftBallisticsMath.ABYSSAL_STRIKE_HP,
                    AircraftBallisticsMath.ABYSSAL_STRIKE_SPEED,
                    AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_COUNT,
                    AircraftBallisticsMath.ABYSSAL_STRIKE_BOMB_DAMAGE,
                    AircraftBallisticsMath.ABYSSAL_STRIKE_SPLASH_RADIUS,
                    400,
                    null, AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT);
            case TORPEDO_BOMBER -> new AbyssalAirWingProfile(
                    AircraftRole.TORPEDO_BOMBER,
                    16.0F, 1.05F,
                    1, 14.0F, 0.0F,
                    420,
                    null, AbyssalFriendlyFireSpec.INHERIT, AbyssalTerrainDestructionMode.INHERIT);
            case RECONNAISSANCE -> new AbyssalAirWingProfile(
                    AircraftRole.RECONNAISSANCE,
                    14.0F, 1.35F,
                    0, 0.0F, 0.0F,
                    320,
                    null, AbyssalFriendlyFireSpec.NEVER, AbyssalTerrainDestructionMode.NEVER);
        };
    }
}
