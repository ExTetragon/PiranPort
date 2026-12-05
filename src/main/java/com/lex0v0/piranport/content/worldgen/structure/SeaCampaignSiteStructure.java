package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.content.blockentity.CampaignCommandBuoyBlockEntity;
import com.lex0v0.piranport.domain.campaign.CampaignDimensionScope;
import com.lex0v0.piranport.domain.campaign.SeaCampaignCatalog;
import com.lex0v0.piranport.domain.campaign.SeaCampaignDefinition;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

// 双维度共用的海上指挥浮标塔结构（5x5 漂浮锚箱，四周完全留空开阔水域）。
public final class SeaCampaignSiteStructure extends Structure {
    public static final MapCodec<SeaCampaignSiteStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            settingsCodec(instance),
            Codec.STRING.fieldOf("dimension_scope").forGetter(s -> s.dimensionScope.name())
    ).apply(instance, (settings, scopeRaw) -> new SeaCampaignSiteStructure(settings, CampaignDimensionScope.parse(scopeRaw))));

    private final CampaignDimensionScope dimensionScope;

    public SeaCampaignSiteStructure(StructureSettings settings, CampaignDimensionScope dimensionScope) {
        super(settings);
        this.dimensionScope = dimensionScope;
    }

    public CampaignDimensionScope dimensionScope() {
        return dimensionScope;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int cx = context.chunkPos().getMiddleBlockX();
        int cz = context.chunkPos().getMiddleBlockZ();
        int seaLevel = context.chunkGenerator().getSeaLevel();

        // 中心 15x15 必须为开阔深水（水深 >= 5 格），确保浮标自然半潜漂浮无贴岸穿帮。
        if (!MarineStructureHelper.checkOpenSurfaceWater(context, cx - 7, cz - 7, 15, 15, 5)) {
            return Optional.empty();
        }
        // 四正方位距中心 28 格处至少 3 方位为开阔水域，保障战舰波次有充裕展开空间。
        int openDirections = 0;
        int[][] probes = {{28, 0}, {-28, 0}, {0, 28}, {0, -28}};
        for (int[] probe : probes) {
            if (MarineStructureHelper.checkOpenSurfaceWater(context, cx + probe[0] - 4, cz + probe[1] - 4, 9, 9, 3)) {
                openDirections++;
            }
        }
        if (openDirections < 3) {
            return Optional.empty();
        }

        long pickSeed = context.seed() ^ ChunkPos.asLong(context.chunkPos().x, context.chunkPos().z) ^ 0x4C11DB7L;
        ResourceLocation campaignId = SeaCampaignCatalog.pickDeterministic(dimensionScope, pickSeed)
                .map(SeaCampaignDefinition::id)
                .orElse(CampaignCommandBuoyBlockEntity.DEFAULT_OVERWORLD_CAMPAIGN);

        BlockPos origin = new BlockPos(cx, seaLevel - 3, cz);
        return Optional.of(new GenerationStub(origin, builder ->
                builder.addPiece(new SeaCampaignSitePiece(origin, campaignId))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.SEA_CAMPAIGN_SITE.get();
    }
}
