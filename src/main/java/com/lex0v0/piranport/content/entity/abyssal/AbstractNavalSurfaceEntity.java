package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.combat.UnderwaterStealthPolicy;
import com.lex0v0.piranport.registry.ModMobEffects;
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

// 水面标靶与深海舰共用底座（纯 PathfinderMob，零 GeckoLib 依赖）：负责水面阻尼浮航、潜航定深、前探避障、炮塔朝向同步与默认反潜声呐能力契约。
public abstract class AbstractNavalSurfaceEntity extends PathfinderMob implements UnderwaterStealthPolicy.SonarDetectionCapability {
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

    // 默认深海水面舰不具备反潜声呐；未来反潜驱逐/轻巡覆写返回 true 即可无视潜艇水下隐匿。
    @Override
    public boolean canDetectSubmergedStealth() {
        return false;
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

    protected boolean isSubmergedNavigation() {
        return false;
    }

    protected double submergedTargetDepth() {
        return 4.0;
    }

    // 水面浮航态（非潜航、眼部未没水、浅吃水）豁免脚下原版海水自动熄灭，使 HE 炮弹等海战着火机制真实生效。
    public boolean shouldExemptWaterExtinguish() {
        return isAlive()
                && !isSubmergedNavigation()
                && !isEyeInFluid(FluidTags.WATER)
                && getFluidHeight(FluidTags.WATER) <= 1.25;
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (!isEffectiveAi() && !isControlledByLocalInstance()) {
            super.travel(travelVector);
            return;
        }

        double speedScale = hasEffect(ModMobEffects.FLOODING) ? UnderwaterStealthPolicy.FLOODING_SPEED_MULTIPLIER : 1.0;
        if (isSubmergedNavigation()) {
            travelSubmerged(speedScale);
            return;
        }

        double surfaceY = sampleVesselWaterSurfaceY();
        if (Double.isNaN(surfaceY) && level().isLoaded(blockPosition()) && level().getFluidState(blockPosition()).is(FluidTags.WATER)) {
            // 从水下潜航档切回水面档时实体位于水下 4 格，沿连续水柱向上回溯开阔水面平滑上浮，避免误判为干燥陆地而重力沉底。
            surfaceY = sampleSubmergedWaterSurfaceY(getX(), getY(), getZ());
        }
        if (!Double.isNaN(surfaceY)) {
            setSurfaceFloating(true);
            Vec3 vel = getDeltaMovement();
            double vx = hasDriveCommand ? Mth.lerp(0.35, vel.x, desiredDriveX * speedScale) : vel.x * WATER_DRAG;
            double vz = hasDriveCommand ? Mth.lerp(0.35, vel.z, desiredDriveZ * speedScale) : vel.z * WATER_DRAG;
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
        // 水下顶棚/超深水兜底：实体仍在水中但上方未找到开阔水面时给予温和正浮力上浮，绝不按陆地重力沉底。
        if (level().isLoaded(blockPosition()) && level().getFluidState(blockPosition()).is(FluidTags.WATER)) {
            Vec3 vel = getDeltaMovement();
            Vec3 next = new Vec3(vel.x * WATER_DRAG, Math.min(MAX_VERTICAL_SPEED, Math.max(vel.y * 0.5, 0.12)), vel.z * WATER_DRAG);
            if (!hasLoadedFootprint(getBoundingBox().expandTowards(next.x, 0.0, next.z))) {
                next = new Vec3(0.0, next.y, 0.0);
            }
            setDeltaMovement(next);
            move(MoverType.SELF, next);
            calculateEntityAnimation(false);
            return;
        }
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

    // 水下潜航档持久化定深目标 Y（仅潜航预设有效，区块卸载重载后保留并在安全水域复核）。
    protected double savedSubmergedTargetY = Double.NaN;

    public double savedSubmergedTargetY() { return savedSubmergedTargetY; }
    protected void setSavedSubmergedTargetY(double y) { this.savedSubmergedTargetY = y; }

    // 水下潜航档物理：完全绕开贴水回正逻辑，沿实体所在连续水柱定深悬停或巡航，浅水显式保底绝不压进水底碰撞面；重载或边界采样暂缺时保留最后安全目标深度。
    private void travelSubmerged(double speedScale) {
        double surfaceY = sampleSubmergedWaterSurfaceY(getX(), getY(), getZ());
        double targetY;
        if (Double.isNaN(surfaceY)) {
            BlockPos bp = blockPosition();
            boolean inWaterColumn = level().isLoaded(bp) && level().getFluidState(bp).is(FluidTags.WATER);
            if (!inWaterColumn || !Double.isFinite(savedSubmergedTargetY)) {
                setSurfaceFloating(false);
                clearSurfaceDrive();
                Vec3 vel = getDeltaMovement();
                double vy = onGround() ? Math.min(0.0, vel.y) : Math.max(-0.6, vel.y - 0.08);
                Vec3 next = new Vec3(vel.x * 0.6, vy, vel.z * 0.6);
                if (!hasLoadedFootprint(getBoundingBox().expandTowards(next.x, 0.0, next.z))) {
                    next = new Vec3(0.0, vy, 0.0);
                }
                setDeltaMovement(next);
                move(MoverType.SELF, next);
                calculateEntityAnimation(false);
                return;
            }
            // 重载或区块边界水面暂不可采但本体仍在水中：沿用持久化的 savedSubmergedTargetY 稳住深度，待水柱恢复再更新。
            setSurfaceFloating(true);
            targetY = savedSubmergedTargetY;
        } else {
            setSurfaceFloating(true);
            double desiredY = surfaceY - submergedTargetDepth();
            double floorTop = sampleSeafloorTopY(getX(), surfaceY, getZ());
            double maxUnderSurface = surfaceY - Math.max(1.0, getBbHeight() * 0.75);
            if (Double.isFinite(floorTop)) {
                double minAboveFloor = floorTop + 1.0;
                if (minAboveFloor <= maxUnderSurface) {
                    targetY = Mth.clamp(desiredY, minAboveFloor, maxUnderSurface);
                } else {
                    // 极浅水域（水面与水底间距不足以同时满足离底 1 格与水下定深）：安全悬停在水底碰撞面之上，绝不向下挤压水底。
                    targetY = Math.max(floorTop + 0.05, Math.min(surfaceY - 0.35, floorTop + 0.25));
                }
            } else {
                targetY = desiredY;
            }
            this.savedSubmergedTargetY = targetY;
        }
        Vec3 vel = getDeltaMovement();
        double vx = hasDriveCommand ? Mth.lerp(0.35, vel.x, desiredDriveX * speedScale) : vel.x * WATER_DRAG;
        double vz = hasDriveCommand ? Mth.lerp(0.35, vel.z, desiredDriveZ * speedScale) : vel.z * WATER_DRAG;
        double vy = Mth.clamp((targetY - getY()) * BUOYANCY_DAMPING, -MAX_VERTICAL_SPEED, MAX_VERTICAL_SPEED);
        if (Math.abs(targetY - getY()) < 0.03 && Math.abs(vy) < 0.02) {
            vy = 0.0;
        }
        double horizontal = Math.hypot(vx, vz);
        if (horizontal > 0.0 && targetY > getY() + 0.15) {
            // 驶向更浅海底坡面时先减速上浮，减少擦坡卡墙。
            vx *= 0.4;
            vz *= 0.4;
            horizontal = Math.hypot(vx, vz);
        }
        if (horizontal > 0.0 && (!hasLoadedFootprint(getBoundingBox().expandTowards(vx, 0.0, vz))
                || (!hasDriveCommand && !hasClearSubmergedAhead(vx, vz, horizontal)))) {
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
    }

    // 潜航档连续水柱向上采样：仅在连续水柱直达开阔非水顶面时返回确认的 surfaceY；遇水下实心顶板或超过 14 格未见开阔水面返回 NaN，交由 travelSubmerged 沿用已保存目标深度。
    private static final int[] SUBMERGED_PROBE_OFFSETS = {0, 1, -1};

    protected double sampleSubmergedWaterSurfaceY(double x, double baseY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, startY, bz);
        if (!isChunkReady(bx >> 4, bz >> 4)) return Double.NaN;

        int waterY = Integer.MIN_VALUE;
        for (int offset : SUBMERGED_PROBE_OFFSETS) {
            cursor.set(bx, startY + offset, bz);
            if (level().getFluidState(cursor).is(FluidTags.WATER)) {
                waterY = startY + offset;
                break;
            }
        }
        if (waterY == Integer.MIN_VALUE) return Double.NaN;

        int topWaterY = waterY;
        for (int step = 1; step <= 14; step++) {
            cursor.set(bx, waterY + step, bz);
            if (level().getBlockState(cursor).blocksMotion()) {
                return Double.NaN;
            }
            if (!level().getFluidState(cursor).is(FluidTags.WATER)) {
                cursor.set(bx, topWaterY, bz);
                FluidState topFluid = level().getFluidState(cursor);
                return topWaterY + topFluid.getHeight(level(), cursor);
            }
            topWaterY = waterY + step;
        }
        return Double.NaN;
    }

    private double sampleSeafloorTopY(double x, double surfaceY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(surfaceY - 0.05);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, startY, bz);
        if (!isChunkReady(bx >> 4, bz >> 4)) return Double.NaN;
        for (int dy = 0; dy <= 16; dy++) {
            cursor.set(bx, startY - dy, bz);
            if (level().getBlockState(cursor).blocksMotion() || !level().getFluidState(cursor).is(FluidTags.WATER)) {
                return (startY - dy) + 1.0;
            }
        }
        return Double.NaN;
    }

    // 探测潜航前方水下通道是否通畅（目标及中点位置已就绪、无 1 格薄墙实心碰撞且处于水体中）。
    protected boolean hasClearSubmergedAhead(double dirX, double dirZ, double distance) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return false;
        double nx = dirX / len;
        double nz = dirZ / len;
        if (distance > 1.2) {
            AABB midHull = getBoundingBox().move(nx * (distance * 0.5), 0.0, nz * (distance * 0.5));
            if (!hasLoadedFootprint(midHull) || level().getBlockCollisions(this, midHull).iterator().hasNext()) return false;
        }
        AABB hull = getBoundingBox().move(nx * distance, 0.0, nz * distance);
        if (!hasLoadedFootprint(hull) || level().getBlockCollisions(this, hull).iterator().hasNext()) return false;
        BlockPos center = BlockPos.containing((hull.minX + hull.maxX) * 0.5, (hull.minY + hull.maxY) * 0.5, (hull.minZ + hull.maxZ) * 0.5);
        return level().getFluidState(center).is(FluidTags.WATER);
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
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, startY, bz);
        if (!isChunkReady(bx >> 4, bz >> 4)) return Double.NaN;

        // 从上方 2 格向下搜索首个水格，兼容船体轻微沉入水下后的重载上浮恢复。
        for (int dy = 2; dy >= -1; dy--) {
            int checkY = startY + dy;
            cursor.set(bx, checkY, bz);
            FluidState fluid = level().getFluidState(cursor);
            if (fluid.is(FluidTags.WATER)) {
                cursor.set(bx, checkY + 1, bz);
                if (!level().getFluidState(cursor).is(FluidTags.WATER)) {
                    cursor.set(bx, checkY, bz);
                    return checkY + fluid.getHeight(level(), cursor);
                }
            }
        }
        return Double.NaN;
    }

    // 探测前方水面是否可安全航行：要求终点与中点区块均以 getChunkNow 就绪、无 1 格薄墙/冰面阻挡且前方中心存在有效水深。
    protected boolean hasClearSurfaceAhead(double dirX, double dirZ, double distance) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return false;
        double nx = dirX / len;
        double nz = dirZ / len;
        if (distance > 1.2) {
            AABB midHull = getBoundingBox().move(nx * (distance * 0.5), 0.0, nz * (distance * 0.5));
            if (!hasLoadedFootprint(midHull) || level().getBlockCollisions(this, midHull).iterator().hasNext()) return false;
        }
        AABB hull = getBoundingBox().move(nx * distance, 0.0, nz * distance);
        if (!hasLoadedFootprint(hull) || level().getBlockCollisions(this, hull).iterator().hasNext()) return false;
        double cx = (hull.minX + hull.maxX) * 0.5;
        double cz = (hull.minZ + hull.maxZ) * 0.5;
        double surface = sampleWaterSurfaceAt(cx, getY(), cz);
        if (Double.isNaN(surface)) return false;
        BlockPos waterPos = new BlockPos(Mth.floor(cx), Mth.ceil(surface) - 1, Mth.floor(cz));
        if (!level().getFluidState(waterPos).isSource()) {
            return level().getFluidState(waterPos.below()).is(FluidTags.WATER);
        }
        return true;
    }

    private boolean isChunkReady(int chunkX, int chunkZ) {
        if (level() instanceof net.minecraft.server.level.ServerLevel sl) {
            return sl.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
        }
        return level().hasChunk(chunkX, chunkZ);
    }

    private boolean hasLoadedFootprint(AABB hull) {
        int minCx = Mth.floor(hull.minX) >> 4;
        int maxCx = Mth.floor(Math.nextDown(hull.maxX)) >> 4;
        int minCz = Mth.floor(hull.minZ) >> 4;
        int maxCz = Mth.floor(Math.nextDown(hull.maxZ)) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!isChunkReady(cx, cz)) return false;
            }
        }
        return true;
    }

    protected final boolean isLoadedSegment(Vec3 from, Vec3 to) {
        return com.lex0v0.piranport.content.entity.combat.NavalCombatDamage.isSegmentLoaded(level(), from, to);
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
