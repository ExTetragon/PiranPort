package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

// 0.3.1 深海补给站结构：3 套海面轻型后勤据点模板（水上浮台泊位 / 搁浅补给驳船 / 燃油转运站），均支持 4 向旋转。
public final class AbyssalSupplyStationStructure extends Structure {
    public static final MapCodec<AbyssalSupplyStationStructure> CODEC = simpleCodec(AbyssalSupplyStationStructure::new);

    public record Variant(ResourceLocation templateId, int weight, boolean fuelDepot) {}

    public static final List<Variant> VARIANTS = List.of(
            new Variant(id("abyssal_supply_station/floating_berth"), 40, false),
            new Variant(id("abyssal_supply_station/sunken_barge"), 35, false),
            new Variant(id("abyssal_supply_station/fuel_depot"), 25, true)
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
        return VARIANTS.getFirst();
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
        Vec3i size = templateOpt.get().getSize(rotation);
        int baseX = context.chunkPos().getMiddleBlockX() - size.getX() / 2;
        int baseZ = context.chunkPos().getMiddleBlockZ() - size.getZ() / 2;
        int seaLevel = context.chunkGenerator().getSeaLevel();

        if (!MarineStructureHelper.checkOpenSurfaceWater(context, baseX, baseZ, size.getX(), size.getZ(), 3)) {
            return Optional.empty();
        }
        // 水面模板 y=0 位于 seaLevel - 1（水面顶层），保证靠泊登岸踏板与海面无缝齐平。
        BlockPos origin = new BlockPos(baseX, seaLevel - 1, baseZ);
        return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(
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
