package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

// 0.3.1 深海补给站结构：3 套海面轻型后勤据点模板（水上浮台泊位 / 搁浅补给驳船 / 燃油转运站），均支持 4 向旋转。
public final class AbyssalSupplyStationStructure extends AbyssalCombatStructure {
    public static final MapCodec<AbyssalSupplyStationStructure> CODEC = simpleCodec(AbyssalSupplyStationStructure::new);

    public record Variant(ResourceLocation templateId, int weight, boolean fuelDepot, boolean sunkenBarge) {}

    public static final List<Variant> VARIANTS = List.of(
            new Variant(id("abyssal_supply_station/floating_berth"), 40, false, false),
            new Variant(id("abyssal_supply_station/sunken_barge"), 35, false, true),
            new Variant(id("abyssal_supply_station/fuel_depot"), 25, true, false)
    );
    private static final int TOTAL_WEIGHT = VARIANTS.stream().mapToInt(Variant::weight).sum();

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public AbyssalSupplyStationStructure(StructureSettings settings) {
        super(settings);
    }

    public static Variant pickVariant(RandomSource random) {
        int roll = random.nextInt(TOTAL_WEIGHT);
        int acc = 0;
        for (Variant v : VARIANTS) {
            acc += v.weight();
            if (roll < acc) return v;
        }
        throw new AssertionError("Unreachable AbyssalSupplyStationStructure variant selection");
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        Variant variant = pickVariant(random);
        Rotation rotation = Rotation.getRandom(random);

        Optional<StructureTemplate> templateOpt = context.structureTemplateManager().get(variant.templateId());
        if (templateOpt.isEmpty()) {
            return Optional.empty();
        }
        StructurePlaceSettings previewSettings = new StructurePlaceSettings().setRotation(rotation);
        BoundingBox relBox = templateOpt.get().getBoundingBox(previewSettings, BlockPos.ZERO);
        int midX = context.chunkPos().getMiddleBlockX();
        int midZ = context.chunkPos().getMiddleBlockZ();
        int baseX = midX - relBox.getXSpan() / 2;
        int baseZ = midZ - relBox.getZSpan() / 2;
        int seaLevel = context.chunkGenerator().getSeaLevel();

        if (!MarineStructureHelper.checkOpenSurfaceWater(context, baseX, baseZ, relBox.getXSpan(), relBox.getZSpan(), 3)) {
            return Optional.empty();
        }
        // 搁浅驳船下沉 2 格至 seaLevel - 3，使局部 y=1 考古沙砾稳居水线下方（seaLevel - 2）且船体水上高度保持不变；其余两套 y=0 位于 seaLevel - 1。
        int placeY = variant.sunkenBarge() ? (seaLevel - 3) : (seaLevel - 1);
        BlockPos origin = new BlockPos(baseX - relBox.minX(), placeY, baseZ - relBox.minZ());
        BlockPos stubPos = new BlockPos(midX, placeY, midZ);
        return Optional.of(new GenerationStub(stubPos, builder -> builder.addPiece(
                new AbyssalSupplyStationPiece(
                        context.structureTemplateManager(),
                        variant.templateId(),
                        origin,
                        rotation,
                        variant.fuelDepot()))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_SUPPLY_STATION.get();
    }
}
