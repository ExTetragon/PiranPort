package com.lex0v0.piranport.domain.campaign;

// 战役时序常量及奖励、整波落点判定。
public final class CampaignRewardMath {
    public static final int VISUAL_ARENA_RADIUS = 72;
    public static final int LEASH_DISENGAGE_RADIUS = 128;
    public static final int ENEMY_RETURN_RADIUS = 96;
    public static final long INACTIVITY_EXPIRY_TICKS = 48_000L;
    public static final int RETREAT_DEBOUNCE_TICKS = 300;
    public static final long REWARD_TTL_TICKS = 48_000L;
    public static final int DEFAULT_COOLDOWN_SECONDS = 600;
    public static final double WAVE_MIN_PLACEMENT_RATIO = 0.75;
    public static final int SUBSEQUENT_WAVE_MAX_RETRIES = 3;
    public static final int SUBSEQUENT_WAVE_RETRY_INTERVAL_TICKS = 40;
    public static final double FIRST_CLEAR_RELAY_FALLBACK_CHANCE = 0.15;

    private CampaignRewardMath() {}

    public static double pursuitArchiveChance(boolean abyssalDimension) {
        return abyssalDimension ? 0.35 : 0.20;
    }

    public static int pursuitTickets(int baseTickets) {
        return Math.max(1, (int) Math.ceil(baseTickets * 0.40));
    }

    public static int computeTickets(SeaCampaignDefinition def, boolean ominous, boolean firstClearAtSite,
                                     double rollUnit) {
        double roll = Double.isNaN(rollUnit) ? 0.0 : Math.clamp(rollUnit, 0.0, 1.0);
        int tickets = (int) Math.round(def.baseTicketsMin() + (def.baseTicketsMax() - def.baseTicketsMin()) * roll);
        if (ominous) {
            tickets = (int) Math.round(tickets * def.ominousTicketMultiplier());
        }
        return tickets + (firstClearAtSite ? def.firstClearBonusTickets() : 0);
    }

    public static boolean meetsWavePlacementThreshold(int plannedCount, int placedCount, boolean flagshipPlaced) {
        return plannedCount > 0 && flagshipPlaced
                && placedCount >= (int) Math.ceil(plannedCount * WAVE_MIN_PLACEMENT_RATIO);
    }
}
