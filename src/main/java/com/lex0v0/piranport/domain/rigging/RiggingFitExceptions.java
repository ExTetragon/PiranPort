package com.lex0v0.piranport.domain.rigging;

import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.equipment.EquipmentDefinition;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import com.lex0v0.piranport.domain.ship.ShipType;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯领域舰种/单舰配装特许例外目录：支持数据包为单舰或舰种声明特定装备/类别的 ALLOW 或 FORBID，零 MC 实体与客户端依赖。
public final class RiggingFitExceptions {
    public enum Scope {
        SHIP,
        SHIP_TYPE
    }

    public enum TargetKind {
        EQUIPMENT,
        CATEGORY
    }

    public record Rule(
            Scope scope,
            @Nullable ResourceLocation shipId,
            @Nullable ShipType shipType,
            TargetKind targetKind,
            @Nullable ResourceLocation equipmentId,
            @Nullable EquipmentCategory category,
            RiggingFitEvaluator.ModelException action) {

        public Rule {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(targetKind, "targetKind");
            Objects.requireNonNull(action, "action");
            if (action == RiggingFitEvaluator.ModelException.NONE) {
                throw new IllegalArgumentException("Fit exception action must be ALLOW or FORBID");
            }
            if (scope == Scope.SHIP && shipId == null) {
                throw new IllegalArgumentException("SHIP scope requires shipId");
            }
            if (scope == Scope.SHIP_TYPE && shipType == null) {
                throw new IllegalArgumentException("SHIP_TYPE scope requires shipType");
            }
            if (targetKind == TargetKind.EQUIPMENT && equipmentId == null) {
                throw new IllegalArgumentException("EQUIPMENT target requires equipmentId");
            }
            if (targetKind == TargetKind.CATEGORY && category == null) {
                throw new IllegalArgumentException("CATEGORY target requires category");
            }
        }

        public static Rule forShipEquipment(ResourceLocation shipId, ResourceLocation equipmentId,
                                            RiggingFitEvaluator.ModelException action) {
            return new Rule(Scope.SHIP, shipId, null, TargetKind.EQUIPMENT, equipmentId, null, action);
        }

        public static Rule forShipCategory(ResourceLocation shipId, EquipmentCategory category,
                                           RiggingFitEvaluator.ModelException action) {
            return new Rule(Scope.SHIP, shipId, null, TargetKind.CATEGORY, null, category, action);
        }

        public static Rule forTypeEquipment(ShipType shipType, ResourceLocation equipmentId,
                                            RiggingFitEvaluator.ModelException action) {
            return new Rule(Scope.SHIP_TYPE, null, shipType, TargetKind.EQUIPMENT, equipmentId, null, action);
        }

        public static Rule forTypeCategory(ShipType shipType, EquipmentCategory category,
                                           RiggingFitEvaluator.ModelException action) {
            return new Rule(Scope.SHIP_TYPE, null, shipType, TargetKind.CATEGORY, null, category, action);
        }

        // 优先级：单舰+装备(4) > 单舰+类别(3) > 舰种+装备(2) > 舰种+类别(1)；不匹配返回 0。
        int matchSpecificity(@Nullable ResourceLocation actualShipId, @Nullable ShipType actualShipType,
                             @Nullable ResourceLocation actualEquipmentId, @Nullable EquipmentCategory actualCategory) {
            boolean subjectMatch = switch (scope) {
                case SHIP -> actualShipId != null && actualShipId.equals(shipId);
                case SHIP_TYPE -> actualShipType != null && actualShipType == shipType;
            };
            if (!subjectMatch) return 0;
            boolean targetMatch = switch (targetKind) {
                case EQUIPMENT -> actualEquipmentId != null && actualEquipmentId.equals(equipmentId);
                case CATEGORY -> actualCategory != null && actualCategory == category;
            };
            if (!targetMatch) return 0;
            if (scope == Scope.SHIP) {
                return targetKind == TargetKind.EQUIPMENT ? 4 : 3;
            }
            return targetKind == TargetKind.EQUIPMENT ? 2 : 1;
        }
    }

    private static volatile List<Rule> activeRules = List.of();

    private static final RiggingFitEvaluator.ModelExceptionPolicy ACTIVE_POLICY = new RiggingFitEvaluator.ModelExceptionPolicy() {
        @Override
        public RiggingFitEvaluator.ModelException check(ShipType shipType, ResourceLocation equipmentId) {
            return evaluate(null, shipType, equipmentId, null);
        }

        @Override
        public RiggingFitEvaluator.ModelException check(ShipDefinition ship, EquipmentDefinition equipment) {
            if (ship == null || equipment == null) return RiggingFitEvaluator.ModelException.NONE;
            return evaluate(ship.id(), ship.type(), equipment.id(), equipment.category());
        }
    };

    private RiggingFitExceptions() {}

    public static RiggingFitEvaluator.ModelExceptionPolicy activePolicy() {
        return ACTIVE_POLICY;
    }

    public static List<Rule> activeRules() {
        return activeRules;
    }

    public static void replaceAll(@Nullable Collection<Rule> rules) {
        activeRules = rules == null || rules.isEmpty() ? List.of() : List.copyOf(rules);
    }

    public static void resetToBuiltins() {
        activeRules = List.of();
    }

    public static RiggingFitEvaluator.ModelException evaluate(
            @Nullable ResourceLocation shipId,
            @Nullable ShipType shipType,
            @Nullable ResourceLocation equipmentId,
            @Nullable EquipmentCategory category) {
        List<Rule> rules = activeRules;
        if (rules.isEmpty()) return RiggingFitEvaluator.ModelException.NONE;
        int bestSpec = 0;
        RiggingFitEvaluator.ModelException bestAction = RiggingFitEvaluator.ModelException.NONE;
        for (Rule rule : rules) {
            int spec = rule.matchSpecificity(shipId, shipType, equipmentId, category);
            if (spec > bestSpec) {
                bestSpec = spec;
                bestAction = rule.action();
            } else if (spec > 0 && spec == bestSpec && rule.action() == RiggingFitEvaluator.ModelException.FORBID) {
                // 同精度冲突时 FORBID 优先，避免意外越权配装。
                bestAction = RiggingFitEvaluator.ModelException.FORBID;
            }
        }
        return bestAction;
    }
}
