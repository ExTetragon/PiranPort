package com.lex0v0.piranport.domain.campaign;

import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

// 两种难度各自的舰队名单，首项为旗舰。
public record CampaignWaveSpec(
        int waveIndex,
        AbyssalFormationType formation,
        boolean allowFlagshipHandover,
        List<ResourceLocation> normalSpecs,
        List<ResourceLocation> ominousSpecs,
        int spawnRadiusMin,
        int spawnRadiusMax) {

    public CampaignWaveSpec {
        normalSpecs = List.copyOf(normalSpecs);
        ominousSpecs = List.copyOf(ominousSpecs);
        if (normalSpecs.isEmpty() || ominousSpecs.isEmpty()) {
            throw new IllegalArgumentException("Campaign wave requires a flagship in each roster");
        }
    }
}
