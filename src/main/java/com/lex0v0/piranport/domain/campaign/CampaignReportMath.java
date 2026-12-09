package com.lex0v0.piranport.domain.campaign;

// M6 战报评级与耗时格式化纯领域数学：SS / S / A / B 四档评价 + mm:ss.s 用时格式化。
public final class CampaignReportMath {
    public enum Grade {
        SS, S, A, B
    }

    private CampaignReportMath() {}

    public static Grade evaluateGrade(
            CampaignObjectiveMode mode,
            boolean abyssalDimension,
            long clearTicks,
            int playerDeaths,
            int escapedTargets) {
        long safeTicks = Math.max(0L, clearTicks);
        long parTicks = abyssalDimension ? 4200L : 2400L;
        if (mode == CampaignObjectiveMode.CONVOY_INTERCEPT && escapedTargets > 0) {
            return safeTicks <= Math.round(parTicks * 1.5) && playerDeaths == 0 ? Grade.A : Grade.B;
        }
        if (playerDeaths == 0 && safeTicks <= parTicks) {
            return Grade.SS;
        }
        if (playerDeaths == 0 || safeTicks <= Math.round(parTicks * 1.35)) {
            return Grade.S;
        }
        if (safeTicks <= parTicks * 2L) {
            return Grade.A;
        }
        return Grade.B;
    }

    public static String formatDurationMmSsTenths(long ticks) {
        long safeTicks = Math.max(0L, ticks);
        long totalTenths = (safeTicks + 1L) / 2L;
        long tenths = totalTenths % 10L;
        long totalSeconds = totalTenths / 10L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format("%02d:%02d.%d", minutes, seconds, tenths);
    }
}
