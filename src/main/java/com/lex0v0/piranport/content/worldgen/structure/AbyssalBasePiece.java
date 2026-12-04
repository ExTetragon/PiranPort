package com.lex0v0.piranport.content.worldgen.structure;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFortressTurretEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.registry.ModEntityTypes;
import com.lex0v0.piranport.registry.ModStructurePieceTypes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

// 0.3.3 / 0.3.4 深海基地多片拼装模板片：
// 严格执行 9 步流水线：水下密闭干室藤壶/海晶石护罩、turret_mount_0..3 逐区块原地刷炮台、ACTIVE_FORTRESS 档位战损、connectedSides 保护、ABYSSAL_FORTRESS 时代桩基与 totalBox 排斥驻军。
public final class AbyssalBasePiece extends TemplateStructurePiece {
    public static final ResourceKey<LootTable> VAULT_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_base_vault"));
    public static final ResourceKey<LootTable> ARMORY_LOOT = ResourceKey.create(
            Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "chests/abyssal_base_armory"));

    public enum PieceRole {
        CORE_CITADEL,
        RUNWAY_B,
        HEAVY_HANGAR,
        SUB_PEN,
        HEAVY_BERTH,
        BAFFLE
    }

    private static final String TAG_ROTATION = "Rot";
    private static final String TAG_ROLE = "Role";
    private static final String TAG_WEATHER = "Weather";
    private static final String TAG_GARRISON = "GarrisonSpawned";
    private static final String TAG_GARRISON_MASK = "GarrisonMask";
    private static final String TAG_CONN_MASK = "ConnMask";
    private static final String TAG_TOTAL_BOX = "TotalBox";
    private static final String TAG_DRY_BOX = "DryBox";
    private static final String TAG_OUTER_SQUAD_ID = "OuterSquadId";
    private static final String TAG_INNER_SQUAD_ID = "InnerSquadId";

    private final PieceRole role;
    private final float weatheringStrength;
    private final Set<Direction> connectedSides;
    private final @Nullable BoundingBox dryInteriorBox;
    private @Nullable BoundingBox totalBox;
    private int garrisonSpawnedMask;
    private UUID outerSquadId;
    private UUID innerSquadId;

    public AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                            BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength) {
        this(manager, templateId, pos, rotation, role, weatheringStrength, Set.of());
    }

    public AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                            BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength,
                            Set<Direction> connectedSides) {
        this(manager, templateId, pos, rotation, role, weatheringStrength, connectedSides,
                computeDryInteriorWorldBox(role, pos, rotation));
    }

    private AbyssalBasePiece(StructureTemplateManager manager, ResourceLocation templateId,
                             BlockPos pos, Rotation rotation, PieceRole role, float weatheringStrength,
                             Set<Direction> connectedSides, @Nullable BoundingBox dryInteriorBox) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), 0, manager, templateId, templateId.toString(),
                makeSettings(rotation, weatheringStrength, dryInteriorBox), pos);
        this.role = role;
        this.weatheringStrength = Math.clamp(weatheringStrength, 0.25F, 0.45F);
        this.connectedSides = Collections.unmodifiableSet(
                connectedSides.isEmpty() ? Set.of() : java.util.EnumSet.copyOf(connectedSides));
        this.dryInteriorBox = dryInteriorBox;
        this.garrisonSpawnedMask = 0;
        this.outerSquadId = UUID.randomUUID();
        this.innerSquadId = UUID.randomUUID();
    }

    public AbyssalBasePiece(StructureTemplateManager manager, CompoundTag tag) {
        super(ModStructurePieceTypes.ABYSSAL_BASE.get(), tag, manager,
                id -> makeSettings(
                        Rotation.valueOf(tag.getString(TAG_ROTATION)),
                        tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F,
                        tag.contains(TAG_DRY_BOX) ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX)) : null));
        this.role = tag.contains(TAG_ROLE) ? PieceRole.valueOf(tag.getString(TAG_ROLE)) : PieceRole.CORE_CITADEL;
        this.weatheringStrength = tag.contains(TAG_WEATHER) ? tag.getFloat(TAG_WEATHER) : 0.33F;
        this.connectedSides = Collections.unmodifiableSet(
                MarineStructureHelper.decodeHorizontalSides(tag.getInt(TAG_CONN_MASK)));
        this.dryInteriorBox = tag.contains(TAG_DRY_BOX)
                ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_DRY_BOX))
                : null;
        this.totalBox = tag.contains(TAG_TOTAL_BOX)
                ? MarineStructureHelper.decodeBox(tag.getIntArray(TAG_TOTAL_BOX))
                : null;
        if (tag.contains(TAG_GARRISON_MASK)) {
            this.garrisonSpawnedMask = tag.getInt(TAG_GARRISON_MASK);
        } else {
            this.garrisonSpawnedMask = tag.getBoolean(TAG_GARRISON) ? ~0 : 0;
        }
        this.outerSquadId = tag.hasUUID(TAG_OUTER_SQUAD_ID) ? tag.getUUID(TAG_OUTER_SQUAD_ID) : UUID.randomUUID();
        this.innerSquadId = tag.hasUUID(TAG_INNER_SQUAD_ID) ? tag.getUUID(TAG_INNER_SQUAD_ID) : UUID.randomUUID();
    }

    public static @Nullable BoundingBox computeDryInteriorWorldBox(PieceRole role, BlockPos origin, Rotation rotation) {
        if (role != PieceRole.CORE_CITADEL) {
            return null;
        }
        BlockPos c1 = origin.offset(new BlockPos(3, 1, 9).rotate(rotation));
        BlockPos c2 = origin.offset(new BlockPos(14, 7, 24).rotate(rotation));
        return BoundingBox.fromCorners(c1, c2);
    }

    private static StructurePlaceSettings makeSettings(Rotation rotation, float weatheringStrength,
                                                     @Nullable BoundingBox dryInteriorBox) {
        return new StructurePlaceSettings()
                .setRotation(rotation)
                .setMirror(Mirror.NONE)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(AbyssalMarineWeatheringProcessor.of(weatheringStrength, dryInteriorBox));
    }

    public void setTotalBox(@Nullable BoundingBox totalBox) {
        this.totalBox = totalBox;
    }

    public Set<Direction> connectedSides() {
        return connectedSides;
    }

    public @Nullable BoundingBox dryInteriorBox() {
        return dryInteriorBox;
    }

    public PieceRole role() {
        return role;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString(TAG_ROTATION, this.placeSettings.getRotation().name());
        tag.putString(TAG_ROLE, this.role.name());
        tag.putFloat(TAG_WEATHER, this.weatheringStrength);
        tag.putInt(TAG_CONN_MASK, MarineStructureHelper.encodeHorizontalSides(this.connectedSides));
        if (this.dryInteriorBox != null) {
            tag.putIntArray(TAG_DRY_BOX, MarineStructureHelper.encodeBox(this.dryInteriorBox));
        }
        if (this.totalBox != null) {
            tag.putIntArray(TAG_TOTAL_BOX, MarineStructureHelper.encodeBox(this.totalBox));
        }
        tag.putInt(TAG_GARRISON_MASK, this.garrisonSpawnedMask);
        tag.putBoolean(TAG_GARRISON, this.garrisonSpawnedMask != 0);
        tag.putUUID(TAG_OUTER_SQUAD_ID, this.outerSquadId);
        tag.putUUID(TAG_INNER_SQUAD_ID, this.innerSquadId);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // 4 座固定炮台由结构标记 turret_mount_0..3 在落完对应区块炮座后原地逐区块刷出，避免跨区块悬空/被活埋。
        if (name.startsWith("turret_mount_")) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            try {
                int idx = Integer.parseInt(name.substring("turret_mount_".length()));
                if (idx >= 0 && idx < plannedTurretCount(level.getDifficulty())) {
                    spawnTurretAt(level, pos, random);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int seaLevel = generator.getSeaLevel();
        BoundingBox structBox = this.boundingBox;
        BoundingBox exclusionBox = this.totalBox != null ? this.totalBox : structBox;
        long worldSeed = level.getSeed();

        // 1 & 2. 落模板 + 干室 protected 风化 + turret_mount_0..3 标记刷炮台
        super.postProcess(level, structureManager, generator, random, chunkBox, chunkPos, pivot);

        // 3. 重型深海混凝土/船壳斜撑沉箱支柱向下延展至海底
        MarineStructureHelper.extendSupportPillarsToSeabed(level, chunkBox, structBox, structBox.minY(),
                MarineStructureHelper.MAX_PILLAR_EXTEND, MarineStructureHelper.pieceRandom(worldSeed, structBox, 0xD1L),
                MarineStructureHelper.PillarEra.ABYSSAL_FORTRESS);

        // 4. 破冰
        MarineStructureHelper.clearOverheadIce(level, chunkBox, structBox, seaLevel);

        // 5. 现役重装要塞级极克制战损（使用 ACTIVE_FORTRESS 档位：不塌洞库肋梁顶、跳过连接边与功能保护块）
        if (role != PieceRole.CORE_CITADEL) {
            MarineStructureHelper.applyTieredStructuralDecay(level, chunkBox, structBox, seaLevel,
                    worldSeed, MarineStructureHelper.DecayProfile.ACTIVE_FORTRESS, connectedSides);
        }

        // 6. 群系变体（深渊海域沿结构线加密发光脉络，冰冻海域补雪与外圈浮冰）
        MarineStructureHelper.applyBiomeAdaptation(level, chunkBox, structBox, seaLevel, worldSeed,
                MarineStructureHelper.BiomeThemeKind.ABYSSAL_BASE, connectedSides);

        // 7. 战利品箱与燃料桶注油绑定
        ResourceKey<LootTable> chestLoot = (role == PieceRole.CORE_CITADEL) ? VAULT_LOOT : ARMORY_LOOT;
        MarineStructureHelper.bindStructureContainers(
                level, chunkBox, structBox, random, worldSeed, chestLoot, 6000, 2001, null);

        // 9. 核心片跨覆盖区块按槽位掩码刷出双编队驻军（外圈单横先锋 + 内圈轮型主力核心，共享持久化双 SquadId）。
        if (role == PieceRole.CORE_CITADEL) {
            this.garrisonSpawnedMask = spawnRemainingGarrison(
                    level, exclusionBox, seaLevel, random, chunkPos, this.garrisonSpawnedMask,
                    this.outerSquadId, this.innerSquadId, null);
        }
    }

    public static int plannedTurretCount(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> 0;
            case EASY -> 2;
            case NORMAL -> 3;
            case HARD -> 4;
        };
    }

    public static @Nullable AbyssalFortressTurretEntity spawnTurretAt(ServerLevelAccessor level, BlockPos mountPos, RandomSource random) {
        AbyssalFortressTurretEntity turret = ModEntityTypes.ABYSSAL_FORTRESS_TURRET.get().create(level.getLevel());
        if (turret == null) return null;
        turret.moveTo(mountPos.getX() + 0.5, mountPos.getY(), mountPos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
        if (!level.noCollision(turret)) {
            return null;
        }
        var localDiff = level.getCurrentDifficultyAt(mountPos);
        turret.finalizeSpawn(level, localDiff, MobSpawnType.STRUCTURE, null);
        AbyssalShipSpawner.applyGarrisonModel(turret, AbyssalShipSpawner.GarrisonSite.BASE,
                level.getDifficulty(), localDiff, random, false);
        turret.setPersistenceRequired();
        return level.addFreshEntity(turret) ? turret : null;
    }

    public static List<EntityType<? extends Mob>> planFleetGarrison(Difficulty difficulty, RandomSource random) {
        if (difficulty == Difficulty.PEACEFUL) return List.of();
        List<EntityType<? extends Mob>> combined = new ArrayList<>();
        combined.addAll(AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.BASE_VANGUARD_ABREAST_ID, difficulty));
        combined.addAll(AbyssalShipSpawner.planTemplateEntityTypes(AbyssalFleetCatalog.BASE_CORE_DIAMOND_ID, difficulty));
        return combined;
    }

    public static List<Mob> spawnGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                          RandomSource random, @Nullable ChunkPos writeCenterChunk) {
        List<Mob> spawned = new ArrayList<>();
        spawnRemainingGarrison(level, exclusionBox, seaLevel, random, writeCenterChunk, 0,
                UUID.randomUUID(), UUID.randomUUID(), spawned);
        return spawned;
    }

    private static int spawnRemainingGarrison(ServerLevelAccessor level, BoundingBox exclusionBox, int seaLevel,
                                              RandomSource spotRng,
                                              @Nullable ChunkPos writeCenterChunk, int spawnedMask,
                                              UUID outerSquadId, UUID innerSquadId,
                                              @Nullable List<Mob> outSpawned) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return spawnedMask;
        AbyssalFleetTemplate outerTpl = AbyssalFleetCatalog.requireOrBuiltin(AbyssalFleetCatalog.BASE_VANGUARD_ABREAST_ID);
        AbyssalFleetTemplate innerTpl = AbyssalFleetCatalog.requireOrBuiltin(AbyssalFleetCatalog.BASE_CORE_DIAMOND_ID);
        List<AbyssalFleetMemberSpec> outerMembers = outerTpl.membersForDifficulty(level.getDifficulty().getId());
        List<AbyssalFleetMemberSpec> innerMembers = innerTpl.membersForDifficulty(level.getDifficulty().getId());
        int outerCount = Math.min(16, outerMembers.size());
        int innerCount = Math.min(15, innerMembers.size());
        int total = outerCount + innerCount;
        if (total == 0) return spawnedMask;
        int outerAllMask = outerCount == 0 ? 0 : ((1 << outerCount) - 1);
        int innerAllMask = innerCount == 0 ? 0 : (((1 << innerCount) - 1) << 16);
        int allMask = outerAllMask | innerAllMask;
        if ((spawnedMask & allMask) == allMask) return spawnedMask;

        BlockPos anchor = new BlockPos(exclusionBox.getCenter().getX(), seaLevel, exclusionBox.getCenter().getZ());
        List<BlockPos> occupied = new ArrayList<>();
        int outerFlagIdx = AbyssalShipSpawner.selectFlagshipIndex(outerMembers);
        int innerFlagIdx = AbyssalShipSpawner.selectFlagshipIndex(innerMembers);
        int updatedMask = spawnedMask;

        for (int idx = 0; idx < total; idx++) {
            boolean isOuter = idx < outerCount;
            int localIdx = isOuter ? idx : (idx - outerCount);
            // 外圈编队固定占低 16 位 [0..15]，内圈编队固定占高 15 位 [16..30]，跨难度续刷绝不移位冲突。
            int bit = isOuter ? (1 << localIdx) : (1 << (16 + localIdx));
            if ((updatedMask & bit) != 0) continue;
            AbyssalFleetTemplate tpl = isOuter ? outerTpl : innerTpl;
            AbyssalFleetMemberSpec member = isOuter ? outerMembers.get(localIdx) : innerMembers.get(localIdx);
            boolean isFlagship = isOuter ? (localIdx == outerFlagIdx) : (localIdx == innerFlagIdx);
            UUID targetSquadId = isOuter ? outerSquadId : innerSquadId;
            boolean isSub = member.hullClass() == AbyssalHullClass.SUBMARINE;
            double angle = (Math.PI * 2.0 * idx) / total + spotRng.nextDouble() * 0.45;
            BlockPos spot = findDeepWaterSpot(level, exclusionBox, anchor, seaLevel, angle, isSub, spotRng, writeCenterChunk, occupied);
            if (spot == null) continue;
            double spawnY = isSub ? (seaLevel - 3.5) : (seaLevel - 0.02);
            Vec3 spawnPos = new Vec3(spot.getX() + 0.5, spawnY, spot.getZ() + 0.5);
            AbstractAbyssalShipEntity ship = AbyssalShipSpawner.spawnTemplateMemberAt(
                    level, tpl, member, localIdx, isFlagship, targetSquadId, null,
                    spawnPos, anchor, MobSpawnType.STRUCTURE, spotRng, true);
            if (ship != null) {
                updatedMask |= bit;
                occupied.add(spot);
                if (outSpawned != null) {
                    outSpawned.add(ship);
                }
            }
        }
        return updatedMask;
    }

    private static @Nullable BlockPos findDeepWaterSpot(ServerLevelAccessor level, BoundingBox exclusionBox, BlockPos anchor,
                                                        int seaLevel, double baseAngle, boolean submerged,
                                                        RandomSource random, @Nullable ChunkPos writeCenterChunk,
                                                        List<BlockPos> occupied) {
        int[] radii = {20, 22, 24, 26, 28, 30, 34, 38};
        for (int r : radii) {
            for (int attempt = 0; attempt < 12; attempt++) {
                double ang = attempt < 4
                        ? baseAngle + (attempt == 0 ? 0.0 : (random.nextDouble() - 0.5) * 0.70)
                        : baseAngle + ((attempt - 3) * (Math.PI * 2.0 / 8.0)) + (random.nextDouble() - 0.5) * 0.25;
                int wx = anchor.getX() + (int) Math.round(Math.cos(ang) * r);
                int wz = anchor.getZ() + (int) Math.round(Math.sin(ang) * r);
                if (writeCenterChunk != null) {
                    if (Math.abs((wx >> 4) - writeCenterChunk.x) > 1 || Math.abs((wz >> 4) - writeCenterChunk.z) > 1) {
                        continue;
                    }
                }
                if (wx >= exclusionBox.minX() - 2 && wx <= exclusionBox.maxX() + 2
                        && wz >= exclusionBox.minZ() - 2 && wz <= exclusionBox.maxZ() + 2) {
                    continue;
                }
                if (isTooCloseToOccupied(wx, wz, occupied)) continue;
                if (!MarineStructureHelper.isGarrisonWaterClear(level, wx, wz, seaLevel, submerged)) continue;
                int checkY = submerged ? seaLevel - 4 : seaLevel - 1;
                return new BlockPos(wx, checkY, wz);
            }
        }
        return null;
    }

    private static boolean isTooCloseToOccupied(int wx, int wz, List<BlockPos> occupied) {
        for (BlockPos p : occupied) {
            int dx = p.getX() - wx;
            int dz = p.getZ() - wz;
            if (dx * dx + dz * dz < 9) {
                return true;
            }
        }
        return false;
    }
}
