package com.lex0v0.piranport.domain.expedition;

import java.util.List;

// 装备协同、航行耗时和大成功概率。
public final class ExpeditionSynergyMath {
    public static final double SONAR_PER_ITEM = 0.04;
    public static final double SONAR_CAP = 0.12;
    public static final double RADAR_PER_ITEM = 0.03;
    public static final double RADAR_CAP = 0.09;
    public static final double PROPULSION_PER_ITEM = 0.04;
    public static final double PROPULSION_CAP = 0.12;
    public static final double DURATION_MULTIPLIER_FLOOR = 0.40;
    public static final double GREAT_SUCCESS_MIN = 0.05;
    public static final double GREAT_SUCCESS_MAX = 0.60;

    private ExpeditionSynergyMath() {}

    public record SynergySummary(double sonarBonus, double radarBonus, double propulsionReduction,
                                 double finalDurationMultiplier, int finalDurationTicks, double greatSuccessChance) {}

    public static SynergySummary compute(ExpeditionRouteDefinition route, List<ExpeditionMemberSnapshot> members,
                                         double engineeringDurationMultiplier) {
        int sonar = 0;
        int radar = 0;
        int propulsion = 0;
        int proficiency = 0;
        int bonusShips = 0;
        int tacticLevels = 0;
        for (ExpeditionMemberSnapshot member : members) {
            sonar += member.sonarCount();
            radar += member.radarCount();
            propulsion += member.propulsionCount();
            proficiency += Math.clamp(member.proficiency(), 0, 200);
            if (route.bonusShipTypes().contains(member.shipType())) bonusShips++;
            for (var tactic : member.equippedTacticLevels().entrySet()) {
                if (route.bonusTactics().contains(tactic.getKey())) tacticLevels += tactic.getValue();
            }
        }
        double sonarBonus = route.hasOceanOrDeepTag() ? Math.min(SONAR_CAP, SONAR_PER_ITEM * sonar) : 0.0;
        double radarBonus = Math.min(RADAR_CAP, RADAR_PER_ITEM * radar);
        double propulsionReduction = Math.min(PROPULSION_CAP, PROPULSION_PER_ITEM * propulsion);
        double safeEngMult = Double.isFinite(engineeringDurationMultiplier) && engineeringDurationMultiplier > 0.0
                ? engineeringDurationMultiplier : 1.0;
        double durationMultiplier = Math.max(
                DURATION_MULTIPLIER_FLOOR, safeEngMult * (1.0 - propulsionReduction));
        int durationTicks = Math.max(20, (int) Math.round(route.durationSeconds() * 20.0 * durationMultiplier));
        int memberCount = Math.max(1, members.size());
        double averageProficiency = (double) proficiency / memberCount;
        double averageTacticBonus = (double) tacticLevels / memberCount;
        double greatSuccessChance = Math.clamp(0.15 + 0.25 * (averageProficiency / 200.0)
                + Math.min(0.15, 0.05 * bonusShips) + 0.02 * averageTacticBonus + sonarBonus,
                GREAT_SUCCESS_MIN, GREAT_SUCCESS_MAX);
        return new SynergySummary(sonarBonus, radarBonus, propulsionReduction,
                durationMultiplier, durationTicks, greatSuccessChance);
    }
}
