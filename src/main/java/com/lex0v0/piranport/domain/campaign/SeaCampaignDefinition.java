package com.lex0v0.piranport.domain.campaign;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 战役科目、目标模式、奖券配置与有序波次。
public record SeaCampaignDefinition(
        ResourceLocation id,
        String titleKey,
        CampaignDimensionScope dimensionScope,
        int themeColor,
        CampaignOminousAffix ominousAffix,
        int baseTicketsMin,
        int baseTicketsMax,
        int firstClearBonusTickets,
        double ominousTicketMultiplier,
        List<CampaignWaveSpec> waves,
        CampaignObjectiveMode objectiveMode,
        CampaignObjectiveParams objectiveParams) {

    public SeaCampaignDefinition(
            ResourceLocation id,
            String titleKey,
            CampaignDimensionScope dimensionScope,
            int themeColor,
            CampaignOminousAffix ominousAffix,
            int baseTicketsMin,
            int baseTicketsMax,
            int firstClearBonusTickets,
            double ominousTicketMultiplier,
            List<CampaignWaveSpec> waves) {
        this(id, titleKey, dimensionScope, themeColor, ominousAffix,
                baseTicketsMin, baseTicketsMax, firstClearBonusTickets, ominousTicketMultiplier,
                waves, CampaignObjectiveMode.ANNIHILATION, CampaignObjectiveParams.DEFAULT);
    }

    public SeaCampaignDefinition {
        waves = List.copyOf(waves);
        objectiveMode = objectiveMode == null ? CampaignObjectiveMode.ANNIHILATION : objectiveMode;
        objectiveParams = objectiveParams == null ? CampaignObjectiveParams.DEFAULT : objectiveParams;
    }

    public boolean isOverworldNightPursueTitle(@Nullable Long dayTime, boolean abyssalDimension) {
        return abyssalDimension || (dayTime != null && SeaEnvironmentMath.isOverworldNight(false, dayTime));
    }
}
