package com.lex0v0.piranport.rigging;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.ship.ShipStats;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.content.item.rigging.RiggingRegion;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.registry.ModMobEffects;
import com.lex0v0.piranport.rigging.npc.EngineeringAttributeApplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

// 2.1.3 正式变身访问策略：锁核心槽与变身抽油、允许四区整理（武器/设备走 4s 预热）、死后清冷却并应用生效属性快照。
public final class RiggingTransformPolicy implements RiggingAccessPolicy {
    public static final RiggingTransformPolicy INSTANCE = new RiggingTransformPolicy();

    private RiggingTransformPolicy() {}

    @Override
    public boolean canReplaceOrExtractCore(Player player, PlayerRiggingData data) {
        return !data.transformed() && !data.hasAnyActiveSortie();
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
        var core = data.internalCore();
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
            RiggingStatsSnapshot snapshot = data.effectiveSnapshot(now);
            ShipStats stats = snapshot.effectiveStats();
            double toughness = snapshot.armorToughnessBonus();
            RiggingFitEvaluator.OverweightLevel overweight = CoreTacticRuntime.effectiveOverweight(
                    player, snapshot.fitReport().overweightLevel());
            ShipSize activeSize = data.hasCore()
                    ? RiggingCoreRules.definition(data.internalCore()).map(ShipDefinition::size).orElse(null)
                    : null;
            double kbResist = com.lex0v0.piranport.domain.combat.NavalSalvoAndArmorMath.knockbackResistanceFor(activeSize);
            PlayerRiggingRules.applyTransientModifiers(player, true, stats.durability(), stats.armor(), toughness, kbResist);
            double engTransformedHealth = activeSize != null
                    ? EngineeringAttributeApplier.bonusesFor(player, activeSize).effectValue("transformed_health")
                    : 0.0;
            EngineeringAttributeApplier.applyTransformedHealth(player, engTransformedHealth);
            syncOverweightEffect(player, overweight);
            data.setAppliedAttributeStats(stats);
            data.setAppliedToughnessBonus(toughness);
            data.setAppliedOverweightLevel(overweight);
        } else {
            PlayerRiggingRules.applyTransientModifiers(player, false, 0.0, 0.0, 0.0, 0.0);
            syncOverweightEffect(player, RiggingFitEvaluator.OverweightLevel.NONE);
            if (data != null) {
                data.setAppliedAttributeStats(null);
                data.setAppliedToughnessBonus(Double.NaN);
                data.setAppliedOverweightLevel(null);
            }
        }
    }

    public static void syncOverweightEffect(ServerPlayer player, RiggingFitEvaluator.OverweightLevel level) {
        if (player == null) return;
        if (level == null || !level.isOverweight()) {
            if (player.hasEffect(ModMobEffects.OVERWEIGHT)) {
                player.removeEffect(ModMobEffects.OVERWEIGHT);
            }
            return;
        }
        int targetAmp = Math.max(0, level.tier() - 1);
        MobEffectInstance current = player.getEffect(ModMobEffects.OVERWEIGHT);
        if (current != null && current.getAmplifier() == targetAmp && current.isInfiniteDuration()) {
            return;
        }
        player.removeEffect(ModMobEffects.OVERWEIGHT);
        player.addEffect(new MobEffectInstance(ModMobEffects.OVERWEIGHT,
                MobEffectInstance.INFINITE_DURATION, targetAmp, false, false, true));
    }
}
