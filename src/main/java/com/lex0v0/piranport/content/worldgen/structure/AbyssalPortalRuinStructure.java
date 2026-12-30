package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.registry.ModStructureTypes;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

// 0.3.0 主世界传送门遗迹结构：75% 水面半沉残骸（3 套高低干舷模板）+ 25% 海底沉没残骸（1 套模板），均支持 4 向旋转。
public final class AbyssalPortalRuinStructure extends Structure {
    public static final MapCodec<AbyssalPortalRuinStructure> CODEC = simpleCodec(AbyssalPortalRuinStructure::new);

    public record Variant(ResourceLocation templateId, int weight, boolean submerged, int minIntactFrames) {}

    public static final List<Variant> VARIANTS = List.of(
            new Variant(id("abyssal_portal_ruin/surface_pillar"), 30, false, 3),
            new Variant(id("abyssal_portal_ruin/surface_pier"), 30, false, 4),
            new Variant(id("abyssal_portal_ruin/surface_arch"), 15, false, 6),
            new Variant(id("abyssal_portal_ruin/submerged_ruin"), 25, true, 4)
    );
    private static final int TOTAL_WEIGHT = VARIANTS.stream().mapToInt(Variant::weight).sum();

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public AbyssalPortalRuinStructure(StructureSettings settings) {
        super(settings);
    }

    public static Variant pickVariant(RandomSource random) {
        int roll = random.nextInt(TOTAL_WEIGHT);
        int acc = 0;
        for (Variant v : VARIANTS) {
            acc += v.weight();
            if (roll < acc) return v;
        }
        throw new AssertionError("Unreachable AbyssalPortalRuinStructure variant selection");
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        Variant variant = pickVariant(random);
        Rotation rotation = Rotation.getRandom(random);
        Mirror mirror = random.nextBoolean() ? Mirror.NONE : Mirror.LEFT_RIGHT;

        Optional<StructureTemplate> templateOpt = context.structureTemplateManager().get(variant.templateId());
        if (templateOpt.isEmpty()) {
            return Optional.empty();
        }
        StructurePlaceSettings previewSettings = new StructurePlaceSettings().setRotation(rotation).setMirror(mirror);
        BoundingBox relBox = templateOpt.get().getBoundingBox(previewSettings, BlockPos.ZERO);
        int baseX = context.chunkPos().getMiddleBlockX() - relBox.getXSpan() / 2;
        int baseZ = context.chunkPos().getMiddleBlockZ() - relBox.getZSpan() / 2;
        int seaLevel = context.chunkGenerator().getSeaLevel();

        int placeY;
        if (variant.submerged()) {
            // submerged_ruin.nbt 实块最高局部 y=10，要求海床 <= seaLevel - 12，确保残门顶部完整沉没于水下 >= 2 格。
            OptionalInt seabed = MarineStructureHelper.findSubmergedSeabedY(
                    context, baseX, baseZ, relBox.getXSpan(), relBox.getZSpan(), 12, 3);
            if (seabed.isEmpty()) {
                return Optional.empty();
            }
            placeY = seabed.getAsInt();
        } else {
            if (!MarineStructureHelper.checkOpenSurfaceWater(
                    context, baseX, baseZ, relBox.getXSpan(), relBox.getZSpan(), 3)) {
                return Optional.empty();
            }
            // 水面模板 y=0 位于 seaLevel - 1（水面顶层），使齐水登岸踏板与海面无缝齐平。
            placeY = seaLevel - 1;
        }

        BlockPos origin = new BlockPos(baseX - relBox.minX(), placeY, baseZ - relBox.minZ());
        BlockPos stubPos = new BlockPos(context.chunkPos().getMiddleBlockX(), placeY, context.chunkPos().getMiddleBlockZ());
        return Optional.of(new GenerationStub(stubPos, builder -> builder.addPiece(
                new AbyssalPortalRuinPiece(
                        context.structureTemplateManager(),
                        variant.templateId(),
                        origin,
                        rotation,
                        mirror,
                        variant.submerged(),
                        variant.minIntactFrames()))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructureTypes.ABYSSAL_PORTAL_RUIN.get();
    }
}
