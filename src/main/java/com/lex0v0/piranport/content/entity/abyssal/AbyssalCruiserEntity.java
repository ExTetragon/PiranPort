package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

// 原型深海重巡（标准主动敌对海战实体，实现 Enemy）：重甲慢速水面迂回，带 12 tick 发射前兆后发射双发红光永不破块敌弹。
public final class AbyssalCruiserEntity extends AbstractAbyssalGunshipEntity {
    public AbyssalCruiserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level, AbyssalShipSpecCatalog.ABYSSAL_CRUISER_ID, AbyssalShipSpec.ABYSSAL_CRUISER, 25);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createGunshipAttributes(AbyssalShipSpec.ABYSSAL_CRUISER, 0.85);
    }

    // 自然生成门禁：受 Config.ENABLE_ABYSSAL_NATURAL_SPAWN 控制（默认 false），开启后仅在深海开阔深水生成。
    public static boolean checkNaturalSpawnRules(EntityType<AbyssalCruiserEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        return checkAbyssalSurfaceNaturalSpawn(type, level, spawnType, pos);
    }

    public static boolean isOpenDeepWater(ServerLevelAccessor level, BlockPos pos) {
        return AbstractAbyssalShipEntity.isOpenDeepWater(level, pos);
    }

    @Override
    protected int initialFireCooldown() {
        return 30;
    }

    @Override
    protected double leadFactor() {
        return 0.45;
    }

    @Override
    protected float dispersionDeg() {
        return 1.6F;
    }

    @Override
    protected float turretTurnStep() {
        return 14.0F;
    }

    @Override
    protected float headTurnStep() {
        return 18.0F;
    }

    @Override
    protected float pitchTurnStep() {
        return 12.0F;
    }

    @Override
    protected int strafeFlipDuration() {
        return 30;
    }

    @Override
    protected String fireLogAction() {
        return "cruiser_fire";
    }

    @Override
    protected void driveIdleHomeBehavior(AbyssalShipSpec spec) {
        if (homeAnchor == null) {
            clearSurfaceDrive();
            return;
        }
        double dx = homeAnchor.getX() + 0.5 - getX();
        double dz = homeAnchor.getZ() + 0.5 - getZ();
        double dist = Math.hypot(dx, dz);
        if (dist > 44.0) {
            setSurfaceDrive((dx / dist) * spec.cruiseSpeed() * 0.65, (dz / dist) * spec.cruiseSpeed() * 0.65);
        } else {
            clearSurfaceDrive();
        }
    }

    public Vec3 computeMuzzlePosition() {
        float rad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(getX() - Mth.sin(rad) * 0.65, getY() + 1.38, getZ() + Mth.cos(rad) * 0.65);
    }

    // 深海人形左右对称背挂舰装炮口：按身体朝向左右展开 ±0.68 格，按炮塔朝向前伸 0.62 格。
    @Override
    public Vec3 computeMuzzlePosition(boolean rightSide) {
        float bodyRad = yBodyRot * Mth.DEG_TO_RAD;
        float sideSign = rightSide ? 1.0F : -1.0F;
        double sideX = -Mth.cos(bodyRad) * 0.68 * sideSign;
        double sideZ = -Mth.sin(bodyRad) * 0.68 * sideSign;
        float turretRad = turretYawDeg() * Mth.DEG_TO_RAD;
        return new Vec3(
                getX() + sideX - Mth.sin(turretRad) * 0.62,
                getY() + 1.38,
                getZ() + sideZ + Mth.cos(turretRad) * 0.62);
    }
}
