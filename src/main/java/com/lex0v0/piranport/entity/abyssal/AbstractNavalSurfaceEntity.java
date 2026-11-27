package com.lex0v0.piranport.entity.abyssal;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 水面标靶与深海舰共用底座（纯 PathfinderMob，零 GeckoLib 依赖）：负责水面阻尼浮航、前探避障与炮塔朝向同步。
public abstract class AbstractNavalSurfaceEntity extends PathfinderMob {
    private static final double DEFAULT_DRAFT_DEPTH = 0.12;
    private static final double BUOYANCY_DAMPING = 0.25;
    private static final double MAX_VERTICAL_SPEED = 0.18;
    private static final double WATER_DRAG = 0.86;
    private static final double SURFACE_SAMPLE_OFFSET = 0.7;

    private static final EntityDataAccessor<Float> DATA_TURRET_YAW =
            SynchedEntityData.defineId(AbstractNavalSurfaceEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(AbstractNavalSurfaceEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SURFACE_FLOATING =
            SynchedEntityData.defineId(AbstractNavalSurfaceEntity.class, EntityDataSerializers.BOOLEAN);

    private double desiredDriveX;
    private double desiredDriveZ;
    private boolean hasDriveCommand;

    protected AbstractNavalSurfaceEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_TURRET_YAW, 0.0F);
        builder.define(DATA_CHARGING, false);
        builder.define(DATA_SURFACE_FLOATING, false);
    }

    public float turretYawDeg() { return entityData.get(DATA_TURRET_YAW); }
    protected void setTurretYawDeg(float yawDeg) { entityData.set(DATA_TURRET_YAW, Mth.wrapDegrees(yawDeg)); }
    public boolean isChargingSalvo() { return entityData.get(DATA_CHARGING); }
    protected void setChargingSalvo(boolean charging) { entityData.set(DATA_CHARGING, charging); }
    public boolean isSurfaceFloating() { return entityData.get(DATA_SURFACE_FLOATING); }
    protected void setSurfaceFloating(boolean floating) { entityData.set(DATA_SURFACE_FLOATING, floating); }

    protected void setSurfaceDrive(double vx, double vz) {
        this.desiredDriveX = vx;
        this.desiredDriveZ = vz;
        this.hasDriveCommand = true;
    }

    protected void clearSurfaceDrive() {
        this.desiredDriveX = 0.0;
        this.desiredDriveZ = 0.0;
        this.hasDriveCommand = false;
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        // 放弃原版水下/陆地寻路，避免船体主动下潜或在开阔水面卡死。
        return new NoOpSurfaceNavigation(this, level);
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) {
        return false;
    }

    @Override
    public int getAirSupply() {
        return getMaxAirSupply();
    }

    protected double draftDepth() {
        return DEFAULT_DRAFT_DEPTH;
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (!isEffectiveAi() && !isControlledByLocalInstance()) {
            super.travel(travelVector);
            return;
        }

        double surfaceY = sampleVesselWaterSurfaceY();
        if (!Double.isNaN(surfaceY)) {
            setSurfaceFloating(true);
            Vec3 vel = getDeltaMovement();
            double vx = hasDriveCommand ? Mth.lerp(0.35, vel.x, desiredDriveX) : vel.x * WATER_DRAG;
            double vz = hasDriveCommand ? Mth.lerp(0.35, vel.z, desiredDriveZ) : vel.z * WATER_DRAG;
            double targetY = surfaceY - draftDepth();
            double vy = Mth.clamp((targetY - getY()) * BUOYANCY_DAMPING, -MAX_VERTICAL_SPEED, MAX_VERTICAL_SPEED);
            if (Math.abs(targetY - getY()) < 0.025 && Math.abs(vy) < 0.02) {
                vy = 0.0;
            }
            double horizontal = Math.hypot(vx, vz);
            if (horizontal > 0.0 && (!hasLoadedFootprint(getBoundingBox().expandTowards(vx, 0.0, vz))
                    || (!hasDriveCommand && !hasClearSurfaceAhead(vx, vz, horizontal)))) {
                vx = 0.0;
                vz = 0.0;
            }
            setDeltaMovement(vx, vy, vz);
            move(MoverType.SELF, getDeltaMovement());
            if (vx * vx + vz * vz > 1.0E-4) {
                float targetYaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
                float nextYaw = Mth.approachDegrees(getYRot(), targetYaw, 10.0F);
                setYRot(nextYaw);
                yBodyRot = nextYaw;
                setYHeadRot(nextYaw);
            }
            calculateEntityAnimation(false);
            clearSurfaceDrive();
            return;
        }

        setSurfaceFloating(false);
        clearSurfaceDrive();
        // 陆地/干地兜底：轻微阻尼落地静止，避免窒息或鬼畜弹跳。
        Vec3 vel = getDeltaMovement();
        double vy = onGround() ? Math.min(0.0, vel.y) : Math.max(-0.6, vel.y - 0.08);
        Vec3 next = new Vec3(vel.x * 0.6, vy, vel.z * 0.6);
        if (!hasLoadedFootprint(getBoundingBox().expandTowards(next.x, 0.0, next.z))) {
            next = new Vec3(0.0, vy, 0.0);
        }
        setDeltaMovement(next);
        move(MoverType.SELF, next);
        calculateEntityAnimation(false);
    }

    // 沿船体前后采样水面高度，先检 isLoaded 严禁触发区块同步强载。
    protected double sampleVesselWaterSurfaceY() {
        float rad = getYRot() * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(rad) * SURFACE_SAMPLE_OFFSET;
        double fz = Mth.cos(rad) * SURFACE_SAMPLE_OFFSET;
        double center = sampleWaterSurfaceAt(getX(), getY(), getZ());
        double bow = sampleWaterSurfaceAt(getX() + fx, getY(), getZ() + fz);
        double stern = sampleWaterSurfaceAt(getX() - fx, getY(), getZ() - fz);

        double sum = 0.0;
        int count = 0;
        if (!Double.isNaN(center)) { sum += center; count++; }
        if (!Double.isNaN(bow)) { sum += bow; count++; }
        if (!Double.isNaN(stern)) { sum += stern; count++; }
        return count > 0 ? sum / count : Double.NaN;
    }

    protected double sampleWaterSurfaceAt(double x, double baseY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY);
        BlockPos probe = new BlockPos(bx, startY, bz);
        if (!level().isLoaded(probe)) return Double.NaN;

        // 从上方 2 格向下搜索首个水格，兼容船体轻微沉入水下后的重载上浮恢复。
        for (int dy = 2; dy >= -1; dy--) {
            BlockPos check = new BlockPos(bx, startY + dy, bz);
            FluidState fluid = level().getFluidState(check);
            if (fluid.is(FluidTags.WATER)) {
                BlockPos above = check.above();
                if (!level().getFluidState(above).is(FluidTags.WATER)) {
                    return check.getY() + fluid.getHeight(level(), check);
                }
            }
        }
        return Double.NaN;
    }

    // 探测前方水面是否可安全航行：要求区块已加载、无实心/冰面阻挡且存在有效水深。
    protected boolean hasClearSurfaceAhead(double dirX, double dirZ, double distance) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return false;
        double nx = dirX / len;
        double nz = dirZ / len;
        int steps = Math.max(1, Mth.ceil(distance / 0.9));
        for (int i = 1; i <= steps; i++) {
            double step = distance * i / steps;
            AABB hull = getBoundingBox().move(nx * step, 0.0, nz * step);
            if (!hasLoadedFootprint(hull) || level().getBlockCollisions(this, hull).iterator().hasNext()) return false;
            for (int x = Mth.floor(hull.minX); x <= Mth.floor(Math.nextDown(hull.maxX)); x++) {
                for (int z = Mth.floor(hull.minZ); z <= Mth.floor(Math.nextDown(hull.maxZ)); z++) {
                    double surface = sampleWaterSurfaceAt(x + 0.5, getY(), z + 0.5);
                    if (Double.isNaN(surface)) return false;
                    BlockPos topWater = new BlockPos(x, Mth.ceil(surface) - 1, z);
                    // 一个源水格算一格深；薄层流动水必须另有下层水支撑。
                    if (!level().getFluidState(topWater).isSource()
                            && !level().getFluidState(topWater.below()).is(FluidTags.WATER)) return false;
                }
            }
        }
        return true;
    }

    private boolean hasLoadedFootprint(AABB hull) {
        return level().hasChunksAt(Mth.floor(hull.minX), Mth.floor(hull.minZ),
                Mth.floor(Math.nextDown(hull.maxX)), Mth.floor(Math.nextDown(hull.maxZ)));
    }

    protected final boolean isLoadedSegment(Vec3 from, Vec3 to) {
        return net.minecraft.world.level.BlockGetter.traverseBlocks(from, to, level(),
                (level, pos) -> level.isLoaded(pos) ? null : Boolean.FALSE, level -> Boolean.TRUE);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("TurretYaw", turretYawDeg());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("TurretYaw")) {
            setTurretYawDeg(tag.getFloat("TurretYaw"));
        }
    }

    private static final class NoOpSurfaceNavigation extends PathNavigation {
        NoOpSurfaceNavigation(PathfinderMob mob, Level level) {
            super(mob, level);
        }

        @Override
        protected PathFinder createPathFinder(int maxVisitedNodes) {
            return null;
        }

        @Override
        protected Vec3 getTempMobPos() {
            return mob.position();
        }

        @Override
        protected boolean canUpdatePath() {
            return false;
        }

        @Override
        public void tick() {}
    }
}
