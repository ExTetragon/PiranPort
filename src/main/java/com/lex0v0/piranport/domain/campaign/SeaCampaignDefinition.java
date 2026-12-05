package com.lex0v0.piranport.domain.campaign;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

// 战役科目、奖券配置与有序波次。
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
        List<CampaignWaveSpec> waves) {

    public SeaCampaignDefinition {
        waves = List.copyOf(waves);
    }
}
