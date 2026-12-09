package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.domain.abyssal.AbyssalFormationGeometry;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalSquadState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 单支深海活跃编队运行态：维护五阵型槽位缓存、护卫卡位、共享态势板、波次错峰与 ACTIVE->SHAKEN->BROKEN 破阵状态机。
public final class AbyssalFleetSquad {
    public static final int REFRESH_INTERVAL_TICKS = 8;
    public static final int SHAKEN_DURATION_TICKS = 50;
    public static final int CONTACT_TTL_TICKS = 100;
    public static final int SPOTTER_LOST_CLAMP_TICKS = 20;
    public static final int PRESSURE_WINDOW_TICKS = 35;
    private static final int MAX_SHARED_CONTACTS = 8;

    public record SharedContact(
            UUID targetUuid,
            Vec3 lastKnownPos,
            boolean submerged,
            @Nullable UUID spotterUuid,
            long expireTick
    ) {}

    private final UUID squadId;
    private AbyssalFormationType formation;
    private boolean allowFlagshipHandover;
    private boolean handoverUsed;
    private AbyssalFriendlyFireSpec friendlyFireOverride;
    private AbyssalSquadState state = AbyssalSquadState.ACTIVE;
    private long shakenUntilTick;
    private long pressureWindowUntilTick;
    private long lastPressureWaveTick = Long.MIN_VALUE;
    private long lastRefreshTick = Long.MIN_VALUE;

    private @Nullable UUID activeFlagshipUuid;
    private final Set<UUID> memberUuids = new LinkedHashSet<>();
    private final Map<UUID, SharedContact> contacts = new LinkedHashMap<>();

    private Vec3 anchorPos = Vec3.ZERO;
    private double forwardX = 0.0;
    private double forwardZ = 1.0;
    private final Map<UUID, Vec3> computedSlots = new HashMap<>();
    private final Set<UUID> interceptingEscorts = new HashSet<>();
    private long cachedSurfaceMembersTick = Long.MIN_VALUE;
    private final List<AbstractAbyssalShipEntity> cachedSurfaceMembers = new ArrayList<>();

    public AbyssalFleetSquad(
            UUID squadId,
            AbyssalFormationType formation,
            boolean allowFlagshipHandover,
            AbyssalFriendlyFireSpec friendlyFireOverride) {
        this.squadId = squadId;
        this.formation = formation == null ? AbyssalFormationType.DOUBLE_LINE : formation;
        this.allowFlagshipHandover = allowFlagshipHandover;
        this.friendlyFireOverride = friendlyFireOverride == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFireOverride;
    }

    public UUID squadId() {
        return squadId;
    }

    public AbyssalFormationType formation() {
        return formation;
    }

    public void setFormation(AbyssalFormationType formation) {
        if (formation != null) {
            this.formation = formation;
            this.lastRefreshTick = Long.MIN_VALUE;
        }
    }

    public boolean allowFlagshipHandover() {
        return allowFlagshipHandover;
    }

    public boolean handoverUsed() {
        return handoverUsed;
    }

    public AbyssalFriendlyFireSpec friendlyFireOverride() {
        return friendlyFireOverride;
    }

    public AbyssalSquadState state() {
        return state;
    }

    public @Nullable UUID activeFlagshipUuid() {
        return activeFlagshipUuid;
    }

    public int memberCount() {
        return memberUuids.size();
    }

    public Set<UUID> memberUuidsView() {
        return Set.copyOf(memberUuids);
    }

    public Vec3 anchorPos() {
        return anchorPos;
    }

    public double forwardX() {
        return forwardX;
    }

    public double forwardZ() {
        return forwardZ;
    }

    public long pressureWindowUntilTick() {
        return pressureWindowUntilTick;
    }

    public long lastPressureWaveTick() {
        return lastPressureWaveTick;
    }

    public int activeContactCount() {
        return contacts.size();
    }

    public double sharedContactRangeMultiplier() {
        return handoverUsed ? 1.12 : 1.25;
    }

    public boolean isInterceptingEscort(UUID entityUuid) {
        return state == AbyssalSquadState.ACTIVE && interceptingEscorts.contains(entityUuid);
    }

    public @Nullable Vec3 targetSlotFor(UUID entityUuid) {
        if (state != AbyssalSquadState.ACTIVE) return null;
        return computedSlots.get(entityUuid);
    }

    public void registerMember(AbstractAbyssalShipEntity ship) {
        if (state == AbyssalSquadState.BROKEN) return;
        UUID uuid = ship.getUUID();
        boolean added = memberUuids.add(uuid);
        if (!handoverUsed && ship.squadAllowHandover()) {
            this.allowFlagshipHandover = true;
        }
        if (ship.squadFriendlyFireOverride().mode().isConcrete() && !this.friendlyFireOverride.mode().isConcrete()) {
            this.friendlyFireOverride = ship.squadFriendlyFireOverride();
        }
        // 单旗舰唯一化：若指定 FLAGSHIP 晚于代理护卫加载，自动接管并卸除旧代理旗舰标记；其余成员禁止并存双星标。
        if (activeFlagshipUuid == null) {
            if (ship.isFlagship() || ship.formationRole() == AbyssalFormationRole.FLAGSHIP) {
                activeFlagshipUuid = uuid;
                if (!ship.isFlagship()) ship.setFlagship(true);
            }
        } else if (!uuid.equals(activeFlagshipUuid)) {
            if (ship.formationRole() == AbyssalFormationRole.FLAGSHIP && ship.level() instanceof ServerLevel sl) {
                Entity currentEnt = sl.getEntity(activeFlagshipUuid);
                boolean currentIsDesignated = currentEnt instanceof AbstractAbyssalShipEntity cur
                        && cur.formationRole() == AbyssalFormationRole.FLAGSHIP;
                if (!currentIsDesignated) {
                    if (currentEnt instanceof AbstractAbyssalShipEntity oldProxy) {
                        oldProxy.setFlagship(false);
                    }
                    activeFlagshipUuid = uuid;
                    if (!ship.isFlagship()) ship.setFlagship(true);
                } else if (ship.isFlagship()) {
                    ship.setFlagship(false);
                }
            } else if (ship.isFlagship()) {
                ship.setFlagship(false);
            }
        }
        if (added) {
            lastRefreshTick = Long.MIN_VALUE;
            cachedSurfaceMembersTick = Long.MIN_VALUE;
            cachedSurfaceMembers.clear();
        }
    }

    // 区块卸载等非战斗离场：仅从活跃集合摘除，不清空实体 NBT 也不触发斩首破阵。
    public void detachMemberOnUnload(UUID uuid) {
        memberUuids.remove(uuid);
        computedSlots.remove(uuid);
        interceptingEscorts.remove(uuid);
        cachedSurfaceMembersTick = Long.MIN_VALUE;
        cachedSurfaceMembers.clear();
    }

    // 战斗阵亡：触发侦察情报快速衰减；若阵亡者为当前旗舰则立即触发斩首破阵状态机。
    public void onMemberKilled(ServerLevel sl, AbstractAbyssalShipEntity deadShip) {
        UUID uuid = deadShip.getUUID();
        memberUuids.remove(uuid);
        computedSlots.remove(uuid);
        interceptingEscorts.remove(uuid);
        cachedSurfaceMembersTick = Long.MIN_VALUE;
        cachedSurfaceMembers.clear();
        long now = sl.getGameTime();
        clampContactsByLostSpotter(uuid, now);

        boolean wasFlagship = uuid.equals(activeFlagshipUuid)
                || (activeFlagshipUuid == null && (deadShip.isFlagship() || deadShip.formationRole() == AbyssalFormationRole.FLAGSHIP));
        if (wasFlagship && state == AbyssalSquadState.ACTIVE) {
            triggerFlagshipSunk(sl, deadShip.position());
        }
    }

    private void triggerFlagshipSunk(ServerLevel sl, Vec3 sunkPos) {
        long now = sl.getGameTime();
        state = AbyssalSquadState.SHAKEN;
        shakenUntilTick = now + SHAKEN_DURATION_TICKS;
        activeFlagshipUuid = null;
        contacts.clear();
        computedSlots.clear();
        interceptingEscorts.clear();
        pressureWindowUntilTick = 0L;

        // 世界内视听传达（Show, Don't Tell）：低沉破阵声效 + 金光/烟雾消散粒子，绝不弹聊天/ActionBar 字幕。
        sl.playSound(null, sunkPos.x, sunkPos.y, sunkPos.z,
                com.lex0v0.piranport.registry.ModSounds.CAMPAIGN_ALERT.get(), SoundSource.HOSTILE, 1.20F, 0.85F);
        sl.playSound(null, sunkPos.x, sunkPos.y, sunkPos.z,
                SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.55F, 0.52F);
        sl.sendParticles(ParticleTypes.END_ROD, sunkPos.x, sunkPos.y + 1.5, sunkPos.z, 18, 0.9, 0.7, 0.9, 0.08);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, sunkPos.x, sunkPos.y + 1.2, sunkPos.z, 14, 1.1, 0.5, 1.1, 0.04);

        for (AbstractAbyssalShipEntity member : collectLoadedAliveMembers(sl)) {
            member.onSquadShaken();
        }
    }

    // 每 tick 推进破阵状态机并在满 8 tick 时低频刷新编队槽位与态势板；返回 true 表示编队已进入 BROKEN 应从活跃表移除。
    public boolean tick(ServerLevel sl, long gameTime) {
        if (state == AbyssalSquadState.BROKEN) {
            return true;
        }
        if (state == AbyssalSquadState.SHAKEN) {
            if (gameTime % 6 == 0) {
                for (AbstractAbyssalShipEntity member : collectLoadedAliveMembers(sl)) {
                    sl.sendParticles(ParticleTypes.SMOKE,
                            member.getX(), member.getY() + member.getBbHeight() + 0.25, member.getZ(),
                            2, 0.28, 0.12, 0.28, 0.01);
                }
            }
            if (gameTime >= shakenUntilTick) {
                resolvePostShaken(sl, gameTime);
            }
            return state == AbyssalSquadState.BROKEN;
        }
        refreshIfNeeded(sl, gameTime);
        return false;
    }

    private void resolvePostShaken(ServerLevel sl, long gameTime) {
        List<AbstractAbyssalShipEntity> survivors = collectLoadedAliveMembers(sl);
        if (allowFlagshipHandover && !handoverUsed && !survivors.isEmpty()) {
            AbstractAbyssalShipEntity successor = pickHandoverSuccessor(survivors);
            if (successor != null) {
                handoverUsed = true;
                allowFlagshipHandover = false;
                activeFlagshipUuid = successor.getUUID();
                for (AbstractAbyssalShipEntity s : survivors) {
                    s.setSquadAllowHandover(false);
                    s.setFlagship(s == successor);
                }
                state = AbyssalSquadState.ACTIVE;
                lastRefreshTick = Long.MIN_VALUE;
                sl.playSound(null, successor.getX(), successor.getY(), successor.getZ(),
                        com.lex0v0.piranport.registry.ModSounds.CAMPAIGN_WAVE_START.get(), SoundSource.HOSTILE, 0.95F, 0.95F);
                sl.sendParticles(ParticleTypes.WAX_ON,
                        successor.getX(), successor.getY() + successor.getBbHeight() + 0.3, successor.getZ(),
                        12, 0.55, 0.35, 0.55, 0.05);
                refreshIfNeeded(sl, gameTime);
                return;
            }
        }
        // 彻底瓦解：清空所有当前加载残余成员的编队归属，防止后续重新结阵。
        state = AbyssalSquadState.BROKEN;
        activeFlagshipUuid = null;
        contacts.clear();
        computedSlots.clear();
        interceptingEscorts.clear();
        for (AbstractAbyssalShipEntity member : survivors) {
            member.clearSquadMembership();
        }
        memberUuids.clear();
    }

    private static @Nullable AbstractAbyssalShipEntity pickHandoverSuccessor(List<AbstractAbyssalShipEntity> survivors) {
        AbstractAbyssalShipEntity best = null;
        for (AbstractAbyssalShipEntity cand : survivors) {
            if (best == null) {
                best = cand;
                continue;
            }
            int candSupportPenalty = cand.formationRole() == AbyssalFormationRole.SUPPORT ? 0 : 1;
            int bestSupportPenalty = best.formationRole() == AbyssalFormationRole.SUPPORT ? 0 : 1;
            if (candSupportPenalty != bestSupportPenalty) {
                if (candSupportPenalty > bestSupportPenalty) best = cand;
                continue;
            }
            int candTier = cand.activeSpec().tier().ordinal();
            int bestTier = best.activeSpec().tier().ordinal();
            if (candTier != bestTier) {
                if (candTier > bestTier) best = cand;
                continue;
            }
            if (cand.getMaxHealth() > best.getMaxHealth()) {
                best = cand;
            }
        }
        return best;
    }

    public void refreshIfNeeded(ServerLevel sl, long gameTime) {
        if (state != AbyssalSquadState.ACTIVE) return;
        if (lastRefreshTick != Long.MIN_VALUE && gameTime - lastRefreshTick < REFRESH_INTERVAL_TICKS && !computedSlots.isEmpty()) {
            return;
        }
        lastRefreshTick = gameTime;

        List<AbstractAbyssalShipEntity> loaded = collectLoadedAliveMembers(sl);
        if (loaded.isEmpty()) {
            computedSlots.clear();
            interceptingEscorts.clear();
            return;
        }

        // 确保存在有效旗舰（如补给站简单难度缺轻巡旗舰时，自动由首艘非补给护卫代理领航）。
        AbstractAbyssalShipEntity flagship = resolveActiveFlagship(sl, loaded);
        if (flagship != null) {
            anchorPos = flagship.position();
        } else {
            double sx = 0.0, sy = 0.0, sz = 0.0;
            for (AbstractAbyssalShipEntity ship : loaded) {
                sx += ship.getX();
                sy += ship.getY();
                sz += ship.getZ();
            }
            anchorPos = new Vec3(sx / loaded.size(), sy / loaded.size(), sz / loaded.size());
        }

        pruneContacts(sl, gameTime);
        updateReferenceHeading(flagship);
        recomputeFormationSlots(loaded);
        applyScreenInterception(sl, loaded);
    }

    private @Nullable AbstractAbyssalShipEntity resolveActiveFlagship(
            ServerLevel sl, List<AbstractAbyssalShipEntity> loaded) {
        if (activeFlagshipUuid != null) {
            Entity ent = sl.getEntity(activeFlagshipUuid);
            if (ent instanceof AbstractAbyssalShipEntity ship && ship.isAlive() && !ship.isRemoved()) {
                return ship;
            }
            // 若在册旗舰仍在 memberUuids 中则说明其位于未加载区块，暂以质心替代不误判阵亡。
            if (memberUuids.contains(activeFlagshipUuid)) {
                return null;
            }
            activeFlagshipUuid = null;
        }
        AbstractAbyssalShipEntity elected = null;
        for (AbstractAbyssalShipEntity ship : loaded) {
            if (ship.isFlagship() || ship.formationRole() == AbyssalFormationRole.FLAGSHIP) {
                elected = ship;
                break;
            }
        }
        if (elected == null) {
            elected = pickHandoverSuccessor(loaded);
        }
        if (elected != null) {
            activeFlagshipUuid = elected.getUUID();
            for (AbstractAbyssalShipEntity ship : loaded) {
                boolean shouldBeFlag = ship == elected;
                if (ship.isFlagship() != shouldBeFlag) {
                    ship.setFlagship(shouldBeFlag);
                }
            }
        }
        return elected;
    }

    private void updateReferenceHeading(@Nullable AbstractAbyssalShipEntity flagship) {
        SharedContact primary = nearestContactTo(anchorPos);
        if (primary != null) {
            double dx = primary.lastKnownPos().x - anchorPos.x;
            double dz = primary.lastKnownPos().z - anchorPos.z;
            double len = Math.hypot(dx, dz);
            if (len > 0.5) {
                forwardX = dx / len;
                forwardZ = dz / len;
                return;
            }
        }
        if (flagship != null) {
            Vec3 vel = flagship.getDeltaMovement();
            double speed = Math.hypot(vel.x, vel.z);
            if (speed > 0.025) {
                forwardX = vel.x / speed;
                forwardZ = vel.z / speed;
                return;
            }
            double rad = Math.toRadians(flagship.getYRot());
            double fx = -Math.sin(rad);
            double fz = Math.cos(rad);
            double len = Math.hypot(fx, fz);
            if (len > 1.0E-4) {
                forwardX = fx / len;
                forwardZ = fz / len;
            }
        }
    }

    private void recomputeFormationSlots(List<AbstractAbyssalShipEntity> loaded) {
        computedSlots.clear();
        Map<AbyssalFormationRole, List<AbstractAbyssalShipEntity>> byRole = new EnumMap<>(AbyssalFormationRole.class);
        for (AbstractAbyssalShipEntity ship : loaded) {
            if (ship.getUUID().equals(activeFlagshipUuid)) {
                computedSlots.put(ship.getUUID(), anchorPos);
                continue;
            }
            AbyssalFormationRole role = ship.formationRole();
            if (role == AbyssalFormationRole.FLAGSHIP) {
                role = AbyssalFormationRole.MAIN_LINE;
            }
            byRole.computeIfAbsent(role, k -> new ArrayList<>()).add(ship);
        }

        Comparator<AbstractAbyssalShipEntity> order = Comparator
                .comparingInt(AbstractAbyssalShipEntity::formationSlot)
                .thenComparing(Entity::getUUID);
        for (var entry : byRole.entrySet()) {
            AbyssalFormationRole role = entry.getKey();
            List<AbstractAbyssalShipEntity> group = entry.getValue();
            group.sort(order);
            int count = group.size();
            for (int i = 0; i < count; i++) {
                AbstractAbyssalShipEntity ship = group.get(i);
                AbyssalFormationGeometry.LocalSlot local =
                        AbyssalFormationGeometry.computeLocalSlot(formation, role, i, count);
                AbyssalFormationGeometry.Offset2D worldOff =
                        AbyssalFormationGeometry.toWorldOffset(local, forwardX, forwardZ);
                computedSlots.put(ship.getUUID(), new Vec3(anchorPos.x + worldOff.x(), anchorPos.y, anchorPos.z + worldOff.z()));
            }
        }
    }

    private void applyScreenInterception(ServerLevel sl, List<AbstractAbyssalShipEntity> loaded) {
        interceptingEscorts.clear();
        AbyssalFormationGeometry.FormationBehaviorProfile profile = AbyssalFormationGeometry.behaviorProfile(formation);
        if (profile.maxInterceptingEscorts() <= 0 || profile.screenInterceptTriggerRange() <= 0.0 || contacts.isEmpty()) {
            return;
        }
        double triggerSq = profile.screenInterceptTriggerRange() * profile.screenInterceptTriggerRange();
        AbstractAbyssalShipEntity threatenedCore = null;
        Vec3 closestThreatPos = null;
        double bestThreatDistSq = triggerSq;

        for (AbstractAbyssalShipEntity ship : loaded) {
            boolean isCore = ship.getUUID().equals(activeFlagshipUuid) || ship.formationRole().isCoreProtected();
            if (!isCore) continue;
            for (SharedContact c : contacts.values()) {
                double dx = c.lastKnownPos().x - ship.getX();
                double dz = c.lastKnownPos().z - ship.getZ();
                double d2 = dx * dx + dz * dz;
                if (d2 < bestThreatDistSq) {
                    bestThreatDistSq = d2;
                    threatenedCore = ship;
                    closestThreatPos = c.lastKnownPos();
                }
            }
        }
        if (threatenedCore == null || closestThreatPos == null) return;

        List<AbstractAbyssalShipEntity> escorts = new ArrayList<>();
        for (AbstractAbyssalShipEntity ship : loaded) {
            if (ship.getUUID().equals(activeFlagshipUuid)) continue;
            if (ship instanceof AbyssalSubmarineEntity || ship instanceof AbyssalFortressTurretEntity) continue;
            if (ship.formationRole().isEscort()) {
                escorts.add(ship);
            }
        }
        if (escorts.isEmpty()) return;

        Vec3 threat = closestThreatPos;
        escorts.sort(Comparator.comparingDouble(s -> {
            double dx = s.getX() - threat.x;
            double dz = s.getZ() - threat.z;
            return dx * dx + dz * dz;
        }));
        int count = Math.min(profile.maxInterceptingEscorts(), escorts.size());
        for (int i = 0; i < count; i++) {
            AbstractAbyssalShipEntity escort = escorts.get(i);
            AbyssalFormationGeometry.Offset2D intercept = AbyssalFormationGeometry.computeScreenInterceptTarget(
                    threatenedCore.getX(), threatenedCore.getZ(),
                    threat.x, threat.z,
                    profile.screenInterceptStandOff(), i, count);
            computedSlots.put(escort.getUUID(), new Vec3(intercept.x(), threatenedCore.getY(), intercept.z()));
            interceptingEscorts.add(escort.getUUID());
        }
    }

    public void reportContact(@Nullable UUID spotterUuid, LivingEntity target, boolean submerged, long gameTime) {
        if (state != AbyssalSquadState.ACTIVE || target == null || !target.isAlive()) return;
        UUID targetId = target.getUUID();
        if (!contacts.containsKey(targetId) && contacts.size() >= MAX_SHARED_CONTACTS) {
            Iterator<UUID> it = contacts.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        contacts.put(targetId, new SharedContact(targetId, target.position(), submerged, spotterUuid, gameTime + CONTACT_TTL_TICKS));
    }

    public void reportPressureWave(long gameTime) {
        if (state != AbyssalSquadState.ACTIVE) return;
        lastPressureWaveTick = gameTime;
        pressureWindowUntilTick = Math.max(pressureWindowUntilTick, gameTime + PRESSURE_WINDOW_TICKS);
    }

    public void clampContactsByLostSpotter(UUID spotterUuid, long gameTime) {
        if (spotterUuid == null || contacts.isEmpty()) return;
        long clamped = gameTime + SPOTTER_LOST_CLAMP_TICKS;
        for (var entry : contacts.entrySet()) {
            SharedContact c = entry.getValue();
            if (spotterUuid.equals(c.spotterUuid()) && c.expireTick() > clamped) {
                entry.setValue(new SharedContact(c.targetUuid(), c.lastKnownPos(), c.submerged(), null, clamped));
            }
        }
    }

    private void pruneContacts(ServerLevel sl, long gameTime) {
        if (contacts.isEmpty()) return;
        Iterator<Map.Entry<UUID, SharedContact>> it = contacts.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            SharedContact c = entry.getValue();
            if (c.expireTick() <= gameTime) {
                it.remove();
                continue;
            }
            if (c.spotterUuid() != null) {
                Entity spotter = sl.getEntity(c.spotterUuid());
                if (spotter == null || !spotter.isAlive() || spotter.isRemoved()) {
                    long clamped = Math.min(c.expireTick(), gameTime + SPOTTER_LOST_CLAMP_TICKS);
                    entry.setValue(new SharedContact(c.targetUuid(), c.lastKnownPos(), c.submerged(), null, clamped));
                }
            }
        }
    }

    public @Nullable SharedContact nearestContactTo(Vec3 pos) {
        SharedContact best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SharedContact c : contacts.values()) {
            double dx = c.lastKnownPos().x - pos.x;
            double dz = c.lastKnownPos().z - pos.z;
            double d2 = dx * dx + dz * dz;
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                best = c;
            }
        }
        return best;
    }

    public @Nullable SharedContact findNearestContact(long gameTime, Vec3 origin, double maxDist, boolean submergedOnly) {
        if (state != AbyssalSquadState.ACTIVE || contacts.isEmpty()) return null;
        double maxDistSq = maxDist * maxDist;
        SharedContact best = null;
        double bestDistSq = maxDistSq;
        for (SharedContact c : contacts.values()) {
            if (c.expireTick() <= gameTime) continue;
            if (submergedOnly && !c.submerged()) continue;
            double dx = c.lastKnownPos().x - origin.x;
            double dz = c.lastKnownPos().z - origin.z;
            double d2 = dx * dx + dz * dz;
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = c;
            }
        }
        return best;
    }

    // 同编队水面舰防堆叠分离向量：仅遍历同队已加载成员（3-12 艘），潜艇不参与水面排斥。
    public AbyssalFormationGeometry.Offset2D computeSeparationVector(ServerLevel sl, AbstractAbyssalShipEntity self) {
        if (self instanceof AbyssalSubmarineEntity || self instanceof AbyssalFortressTurretEntity) {
            return AbyssalFormationGeometry.Offset2D.ZERO;
        }
        double radius = AbyssalFormationGeometry.SEPARATION_RADIUS;
        double radiusSq = radius * radius;
        double sx = 0.0;
        double sz = 0.0;
        List<AbstractAbyssalShipEntity> surfaceMembers = resolveSurfaceMembersForTick(sl);
        for (int i = 0; i < surfaceMembers.size(); i++) {
            AbstractAbyssalShipEntity other = surfaceMembers.get(i);
            if (other == self || !other.isAlive() || other.isRemoved()) continue;
            double dx = self.getX() - other.getX();
            double dz = self.getZ() - other.getZ();
            double d2 = dx * dx + dz * dz;
            if (d2 >= radiusSq) continue;
            if (d2 < 1.0E-4) {
                // 完全重合时按实体 ID 确定性推开，防除零与对称死锁。
                double angle = ((self.getId() * 73) & 255) * (Math.PI * 2.0 / 256.0);
                sx += Math.cos(angle);
                sz += Math.sin(angle);
            } else {
                double dist = Math.sqrt(d2);
                double strength = (radius - dist) / radius;
                sx += (dx / dist) * strength;
                sz += (dz / dist) * strength;
            }
        }
        return new AbyssalFormationGeometry.Offset2D(sx, sz);
    }

    // 同 tick 缓存已解析的水面编队成员，避免 k 艘舰互相计算分离向量时触发 O(k²) sl.getEntity(uuid)。
    private List<AbstractAbyssalShipEntity> resolveSurfaceMembersForTick(ServerLevel sl) {
        long now = sl.getGameTime();
        if (cachedSurfaceMembersTick == now) {
            return cachedSurfaceMembers;
        }
        cachedSurfaceMembers.clear();
        for (UUID id : memberUuids) {
            Entity ent = sl.getEntity(id);
            if (ent instanceof AbstractAbyssalShipEntity ship
                    && ship.isAlive()
                    && !ship.isRemoved()
                    && !(ship instanceof AbyssalSubmarineEntity)
                    && !(ship instanceof AbyssalFortressTurretEntity)) {
                cachedSurfaceMembers.add(ship);
            }
        }
        cachedSurfaceMembersTick = now;
        return cachedSurfaceMembers;
    }

    public List<AbstractAbyssalShipEntity> collectLoadedAliveMembers(ServerLevel sl) {
        List<AbstractAbyssalShipEntity> result = new ArrayList<>(memberUuids.size());
        Iterator<UUID> it = memberUuids.iterator();
        while (it.hasNext()) {
            Entity ent = sl.getEntity(it.next());
            if (ent instanceof AbstractAbyssalShipEntity ship) {
                if (!ship.isAlive() || ship.isRemoved()) {
                    it.remove();
                } else {
                    result.add(ship);
                }
            }
        }
        return result;
    }

    public boolean hasNoTrackedMembers() {
        return memberUuids.isEmpty();
    }

    public boolean isEmptyLoaded(ServerLevel sl) {
        return collectLoadedAliveMembers(sl).isEmpty() && memberUuids.isEmpty();
    }
}
