package com.lex0v0.piranport.rigging.npc;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.item.rigging.RiggingCoreRules;
import com.lex0v0.piranport.domain.npc.EngineeringTechMath;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipSize;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.PlayerRiggingRules;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

// 工程局科技属性应用器：独立管理 11 项常驻通用/后勤属性与 1 项变身态血量加成，严守只改上限不回血与 5 边界幂等重放。
public final class EngineeringAttributeApplier {
    public static final ResourceLocation GENERAL_MAX_HEALTH_ID = modId("eng_general_max_health");
    public static final ResourceLocation GENERAL_MOVEMENT_SPEED_ID = modId("eng_general_movement_speed");
    public static final ResourceLocation GENERAL_BURNING_TIME_ID = modId("eng_general_burning_time");
    public static final ResourceLocation GENERAL_EXPLOSION_KB_ID = modId("eng_general_explosion_kb");
    public static final ResourceLocation GENERAL_ARMOR_TOUGHNESS_ID = modId("eng_general_armor_toughness");
    public static final ResourceLocation GENERAL_KNOCKBACK_RESISTANCE_ID = modId("eng_general_knockback_resistance");
    public static final ResourceLocation GENERAL_OXYGEN_BONUS_ID = modId("eng_general_oxygen_bonus");
    public static final ResourceLocation GENERAL_WATER_MOVEMENT_ID = modId("eng_general_water_movement");
    public static final ResourceLocation GENERAL_SAFE_FALL_ID = modId("eng_general_safe_fall");
    public static final ResourceLocation LOGISTICS_BLOCK_BREAK_ID = modId("eng_logistics_block_break_speed");
    public static final ResourceLocation LOGISTICS_SUBMERGED_MINING_ID = modId("eng_logistics_submerged_mining");
    public static final ResourceLocation TRANSFORMED_HEALTH_ID = modId("eng_transformed_health");

    private static volatile @Nullable PlayerNpcLedgerData.Snapshot lastClientSnap;
    private static volatile long lastClientCatalogRev = Long.MIN_VALUE;
    private static volatile EngineeringTechMath.EngineeringBonuses @Nullable [] lastClientBonuses;

    private EngineeringAttributeApplier() {}

    private static ResourceLocation modId(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    // 统一读取玩家当前生效的工程局科技增益（按账本版本 / 客户端快照引用 / 目录版本记忆化，热路径零分配）。
    public static EngineeringTechMath.EngineeringBonuses bonusesFor(@Nullable Player player, @Nullable ShipSize activeTransformedSize) {
        if (player == null) {
            return EngineeringTechMath.EngineeringBonuses.EMPTY;
        }
        long catalogRev = NpcCatalog.revision();
        if (player.level().isClientSide) {
            PlayerNpcLedgerData.Snapshot snap = NpcNetworking.clientSnapshot();
            if (snap.engineeringLevels().isEmpty()) {
                return EngineeringTechMath.EngineeringBonuses.EMPTY;
            }
            int idx = activeTransformedSize == null ? 0 : activeTransformedSize.ordinal() + 1;
            var cache = lastClientBonuses;
            if (cache == null || lastClientSnap != snap || lastClientCatalogRev != catalogRev) {
                cache = new EngineeringTechMath.EngineeringBonuses[ShipSize.values().length + 1];
                lastClientSnap = snap;
                lastClientCatalogRev = catalogRev;
                lastClientBonuses = cache;
            }
            var hit = cache[idx];
            if (hit == null) {
                hit = EngineeringTechMath.evaluate(snap.engineeringLevels(), activeTransformedSize, NpcCatalog.effectiveEngineeringNodes());
                cache[idx] = hit;
            }
            return hit;
        }
        return player.getData(ModAttachments.PLAYER_NPC_LEDGER.get())
                .cachedEngineeringBonuses(activeTransformedSize, catalogRev, NpcCatalog.effectiveEngineeringNodes());
    }

    public static EngineeringTechMath.EngineeringBonuses bonusesFor(@Nullable Player player) {
        return bonusesFor(player, activeTransformedShipSize(player));
    }

    public static @Nullable ShipSize activeTransformedShipSize(@Nullable Player player) {
        if (player instanceof ServerPlayer sp) {
            return PlayerRiggingRules.activeTransformedShipSize(sp);
        }
        return null;
    }

    // 幂等重放全部 11 项常驻属性与变身态船型额外血量上限；绝不主动回血、绝不修改整备回复预算。
    public static void reapply(ServerPlayer player) {
        if (player == null || player.isRemoved()) return;
        ShipSize activeSize = activeTransformedShipSize(player);
        EngineeringTechMath.EngineeringBonuses bonuses = bonusesFor(player, activeSize);

        // 常驻生命上限使用永久修饰符（每次五边界仍幂等先清后挂），确保原版读档加载 Health 时上限已就位，未变身重登不丢血。
        setPermanent(player.getAttribute(Attributes.MAX_HEALTH), GENERAL_MAX_HEALTH_ID,
                bonuses.effectValue("max_health"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.MOVEMENT_SPEED), GENERAL_MOVEMENT_SPEED_ID,
                bonuses.effectValue("movement_speed"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setTransient(player.getAttribute(Attributes.BURNING_TIME), GENERAL_BURNING_TIME_ID,
                bonuses.effectValue("burning_time"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setTransient(player.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE), GENERAL_EXPLOSION_KB_ID,
                bonuses.effectValue("explosion_knockback_resistance"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.ARMOR_TOUGHNESS), GENERAL_ARMOR_TOUGHNESS_ID,
                bonuses.effectValue("armor_toughness"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), GENERAL_KNOCKBACK_RESISTANCE_ID,
                bonuses.effectValue("knockback_resistance"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.OXYGEN_BONUS), GENERAL_OXYGEN_BONUS_ID,
                bonuses.effectValue("oxygen_bonus"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY), GENERAL_WATER_MOVEMENT_ID,
                bonuses.effectValue("water_movement_efficiency"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.SAFE_FALL_DISTANCE), GENERAL_SAFE_FALL_ID,
                bonuses.effectValue("safe_fall_distance"), AttributeModifier.Operation.ADD_VALUE);
        setTransient(player.getAttribute(Attributes.BLOCK_BREAK_SPEED), LOGISTICS_BLOCK_BREAK_ID,
                bonuses.effectValue("block_break_speed"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setTransient(player.getAttribute(Attributes.SUBMERGED_MINING_SPEED), LOGISTICS_SUBMERGED_MINING_ID,
                bonuses.effectValue("submerged_mining_speed"), AttributeModifier.Operation.ADD_VALUE);

        applyTransformedHealth(player, activeSize != null ? bonuses.effectValue("transformed_health") : 0.0);

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    public static void applyTransformedHealth(ServerPlayer player, double bonus) {
        if (player == null) return;
        // 变身额外血量同常驻血量走永久修饰符（退出/死亡显式移除），确保原版读档加载 Health 时上限已就位。
        setPermanent(player.getAttribute(Attributes.MAX_HEALTH), TRANSFORMED_HEALTH_ID,
                bonus, AttributeModifier.Operation.ADD_VALUE);
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    public static void clearTransformedHealth(ServerPlayer player) {
        applyTransformedHealth(player, 0.0);
    }

    private static void setPermanent(@Nullable AttributeInstance instance, ResourceLocation id,
                                     double amount, AttributeModifier.Operation op) {
        if (instance == null) return;
        instance.removeModifier(id);
        if (Double.isFinite(amount) && Math.abs(amount) > 1.0E-6) {
            instance.addPermanentModifier(new AttributeModifier(id, amount, op));
        }
    }

    private static void setTransient(@Nullable AttributeInstance instance, ResourceLocation id,
                                     double amount, AttributeModifier.Operation op) {
        if (instance == null) return;
        instance.removeModifier(id);
        if (Double.isFinite(amount) && Math.abs(amount) > 1.0E-6) {
            instance.addTransientModifier(new AttributeModifier(id, amount, op));
        }
    }
}
