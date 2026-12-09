package com.lex0v0.piranport.domain.campaign;

// 战役模式专属可调参数：仅在对应模式内生效（绝不篡改遗迹常驻敌舰全局面板）。
public record CampaignObjectiveParams(
        double targetHpMultiplier,
        int escapeTicks,
        int reinforceIntervalTicks,
        int maxAliveCap) {

    public static final CampaignObjectiveParams DEFAULT = new CampaignObjectiveParams(1.0, 2400, 900, 6);

    public CampaignObjectiveParams {
        targetHpMultiplier = !Double.isFinite(targetHpMultiplier) || targetHpMultiplier <= 0.0
                ? 1.0
                : Math.clamp(targetHpMultiplier, 0.25, 10.0);
        escapeTicks = Math.clamp(escapeTicks <= 0 ? 2400 : escapeTicks, 200, 12000);
        reinforceIntervalTicks = Math.clamp(reinforceIntervalTicks <= 0 ? 900 : reinforceIntervalTicks, 100, 6000);
        maxAliveCap = Math.clamp(maxAliveCap <= 0 ? 6 : maxAliveCap, 1, 16);
    }

    public double effectiveConvoyTargetHpMultiplier(boolean ominous) {
        return ominous ? targetHpMultiplier * 1.25 : targetHpMultiplier;
    }
}
