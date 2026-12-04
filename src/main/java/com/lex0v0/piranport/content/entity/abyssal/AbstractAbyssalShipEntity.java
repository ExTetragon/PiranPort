package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.content.entity.combat.NavalCombatDamage;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.rigging.RiggingTransformRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 深海舰船与要塞炮台共用抽象基类：统一数据化规格绑定、属性热同步、据点锚点 NBT、自然生成水深校验与高性能玩家索敌。
public abstract class AbstractAbyssalShipEntity extends AbstractNavalSurfaceEntity implements Enemy {
    protected static final int RE_STEALTH_DROP_GRACE_TICKS = 80;
    private static final int MIN_NATURAL_WATER_DEPTH = 6;

    private final ResourceLocation defaultSpecId;
    private final AbyssalShipSpec fallbackSpec;
    protected ResourceLocation specId;
    private long syncedCatalogRevision = -1L;
    protected @Nullable BlockPos homeAnchor;

    protected AbstractAbyssalShipEntity(EntityType<? extends PathfinderMob> type, Level level,
                                        ResourceLocation defaultSpecId, AbyssalShipSpec fallbackSpec, int xpReward) {
        super(type, level);
        this.defaultSpecId = defaultSpecId;
        this.specId = defaultSpecId;
        this.fallbackSpec = fallbackSpec;
        this.xpReward = xpReward;
        syncAttributesFromSpec(true);
    }

    public ResourceLocation specId() {
        return specId;
    }

    public AbyssalShipSpec activeSpec() {
        return AbyssalShipSpecCatalog.orDefault(specId, fallbackSpec);
    }

    public void applySpec(@Nullable ResourceLocation nextSpecId, boolean healToFull) {
        this.specId = nextSpecId == null ? defaultSpecId : nextSpecId;
        syncAttributesFromSpec(healToFull);
    }

    public void setHomeAnchor(@Nullable BlockPos anchor) {
        this.homeAnchor = anchor == null ? null : anchor.immutable();
    }

    public @Nullable BlockPos homeAnchor() {
        return homeAnchor;
    }

    protected boolean syncMoveSpeedFromSpec() {
        return true;
    }

    protected final void syncSpecIfCatalogChanged() {
        if (syncedCatalogRevision != AbyssalShipSpecCatalog.revision()) {
            syncAttributesFromSpec(false);
        }
    }

    protected void syncAttributesFromSpec(boolean healToFull) {
        this.syncedCatalogRevision = AbyssalShipSpecCatalog.revision();
        AbyssalShipSpec spec = activeSpec();
        setAttrBase(Attributes.MAX_HEALTH, spec.maxHealth());
        setAttrBase(Attributes.ARMOR, spec.armor());
        setAttrBase(Attributes.ARMOR_TOUGHNESS, spec.armorToughness());
        setAttrBase(Attributes.FOLLOW_RANGE, spec.sightRange());
        if (syncMoveSpeedFromSpec()) {
            setAttrBase(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
        }
        if (healToFull) {
            setHealth(getMaxHealth());
        } else if (getHealth() > getMaxHealth()) {
            setHealth(getMaxHealth());
        }
    }

    protected final void setAttrBase(Holder<Attribute> attr, double value) {
        AttributeInstance inst = getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(value);
        }
    }

    protected static AttributeSupplier.Builder createShipAttributes(AbyssalShipSpec spec, double knockbackRes) {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.ARMOR_TOUGHNESS, spec.armorToughness())
                .add(Attributes.KNOCKBACK_RESISTANCE, knockbackRes)
                .add(Attributes.FOLLOW_RANGE, spec.sightRange())
                .add(Attributes.MOVEMENT_SPEED, spec.cruiseSpeed());
    }

    public static boolean checkAbyssalSurfaceNaturalSpawn(ServerLevelAccessor level, MobSpawnType spawnType, BlockPos pos) {
        return checkAbyssalSurfaceNaturalSpawn(null, level, spawnType, pos);
    }

    public static boolean checkAbyssalSurfaceNaturalSpawn(
            @org.jetbrains.annotations.Nullable EntityType<?> entityType,
            ServerLevelAccessor level, MobSpawnType spawnType, BlockPos pos) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION) {
            if (AbyssalSpawnGuard.isForbiddenNearSafeStructure(level, pos)) return false;
            // 战斗遗迹结构包围盒内走独立重刷开关（支持玩家自建刷怪塔），但严格排除补给舰防刷胖次。
            if (AbyssalSpawnGuard.isInsideCombatStructure(level, pos)) {
                if (!Config.ENABLE_STRUCTURE_ABYSSAL_RESPAWN.get()) return false;
                if (entityType == com.lex0v0.piranport.registry.ModEntityTypes.ABYSSAL_SUPPLY_SHIP.get()) {
                    return false;
                }
                return isStructureRespawnWater(level, pos);
            }
            if (!Config.ENABLE_ABYSSAL_NATURAL_SPAWN.get()) return false;
            return isOpenDeepWater(level, pos);
        }
        return true;
    }

    // 遗迹结构重刷水域校验：只需 2 格水深与上方 2 格无碰撞净空，不要求天空暴露，原生兼容玩家自建水体刷怪塔。
    private static boolean isStructureRespawnWater(ServerLevelAccessor level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-1, -2, -1), pos.offset(1, 2, 1))) return false;
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return false;
        if (!level.getFluidState(pos.below()).is(FluidTags.WATER)) return false;
        return level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(pos.above(2)).getCollisionShape(level, pos.above(2)).isEmpty();
    }

    public static boolean isOpenDeepWater(ServerLevelAccessor level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-2, -5, -2), pos.offset(2, 1, 2)) || !level.canSeeSky(pos.above())) {
            return false;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < MIN_NATURAL_WATER_DEPTH; dy++) {
            cursor.set(pos.getX(), pos.getY() - dy, pos.getZ());
            if (!level.getFluidState(cursor).is(FluidTags.WATER)) return false;
        }
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                cursor.set(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                above.set(pos.getX() + dx, pos.getY() + 1, pos.getZ() + dz);
                if (!level.getFluidState(cursor).is(FluidTags.WATER)
                        || !level.getFluidState(above).isEmpty()
                        || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    // 统一走 ServerLevel.players() 进行 O(players) 索敌：先用距离平方与潜艇隐匿距短路，最后才测区块加载与视线。
    protected @Nullable Player findNearestPlayerTarget(
            ServerLevel sl, double sightRange, boolean requireLos, boolean requireClearBlockLine,
            @Nullable Vec3 customOrigin, boolean requireWater, boolean hasSonar) {
        Player nearest = null;
        double bestDistSqr = sightRange * sightRange;
        Vec3 origin = customOrigin != null ? customOrigin : getEyePosition();
        for (ServerPlayer cand : sl.players()) {
            if (!cand.isAlive() || cand.isCreative() || cand.isSpectator()) continue;
            double d2 = distanceToSqr(cand);
            if (d2 >= bestDistSqr) continue;
            if (RiggingTransformRules.isSubmarineStealthed(cand)) {
                double stealthMax = UnderwaterStealthPolicy.effectiveDetectionRange(sightRange, true, hasSonar);
                if (d2 > stealthMax * stealthMax) continue;
            }
            if (requireWater) {
                boolean inOrOnWater = cand.isInWater()
                        || NavalCombatDamage.isWaterAt(sl, cand.position().add(0.0, -0.45, 0.0));
                if (!inOrOnWater) continue;
            }
            if (requireClearBlockLine) {
                if (!NavalCombatDamage.hasClearBlockLine(sl, this, origin, cand.getEyePosition())) continue;
            } else if (requireLos) {
                if (!isLoadedSegment(origin, cand.getEyePosition()) || !hasLineOfSight(cand)) continue;
            } else if (requireWater) {
                if (!isLoadedSegment(origin, cand.getEyePosition())) continue;
            }
            bestDistSqr = d2;
            nearest = cand;
        }
        return nearest;
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                  MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        syncAttributesFromSpec(true);
        return data;
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.getFluidState(blockPosition()).is(FluidTags.WATER)
                ? level.noCollision(this) && level.isUnobstructed(this) : super.checkSpawnObstruction(level);
    }

    @Override
    protected double draftDepth() {
        return 0.02;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SpecId", specId.toString());
        if (homeAnchor != null) {
            tag.putInt("HomeX", homeAnchor.getX());
            tag.putInt("HomeY", homeAnchor.getY());
            tag.putInt("HomeZ", homeAnchor.getZ());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SpecId")) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("SpecId"));
            if (parsed != null) specId = parsed;
        }
        syncAttributesFromSpec(false);
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            homeAnchor = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        } else {
            homeAnchor = null;
        }
    }
}
