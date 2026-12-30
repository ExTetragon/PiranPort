package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.combat.LockStatus;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.DetectionAlertState;
import com.lex0v0.piranport.domain.combat.SensorContactVisibilityPolicy.SensorMedium;
import com.lex0v0.piranport.domain.equipment.EquipmentSurvivalMath;
import com.lex0v0.piranport.domain.npc.FactionDisposition;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 服务端向本人下发的感知呈现快照：包含 BVR 超视距锁定边界兜底坐标、≤12 敌对威胁接触 + ≤12 辅助 IFF 接触、深海阶位/旗舰标识与自身被探测告警。
public record RiggingSensorSnapshotPayload(
        long serverOverworldTick,
        int activeRadarCount,
        int activeSonarCount,
        DetectionAlertState selfAlertState,
        @Nullable BvrLockSnapshot bvrLock,
        List<PassiveContact> contacts,
        float maxUnderwaterLockRange) implements CustomPacketPayload {

    public RiggingSensorSnapshotPayload(
            long serverOverworldTick, int activeRadarCount, int activeSonarCount,
            DetectionAlertState selfAlertState, @Nullable BvrLockSnapshot bvrLock,
            List<PassiveContact> contacts) {
        this(serverOverworldTick, activeRadarCount, activeSonarCount, selfAlertState, bvrLock, contacts,
                (float) EquipmentSurvivalMath.sensorProfile(0, Math.max(0, activeSonarCount)).maxUnderwaterLockRange());
    }

    public static final int MAX_HOSTILE_CONTACTS = 12;
    public static final int MAX_AUX_IFF_CONTACTS = 12;
    public static final int MAX_CONTACTS = MAX_HOSTILE_CONTACTS + MAX_AUX_IFF_CONTACTS;
    public static final byte NO_ABYSSAL_TIER = -1;
    private static final int MAX_DISPLAY_KEY_LEN = DataCatalogSyncPayload.MAX_STRING_LENGTH;

    public static final RiggingSensorSnapshotPayload EMPTY = new RiggingSensorSnapshotPayload(
            0L, 0, 0, DetectionAlertState.NONE, null, List.of());

    public static final Type<RiggingSensorSnapshotPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "rigging_sensor_snapshot"));

    public record BvrLockSnapshot(
            int entityId,
            double x,
            double y,
            double z,
            int distanceMeters,
            LockStatus status,
            byte abyssalTier,
            boolean flagship,
            String displayNameKey) {
        public BvrLockSnapshot(int entityId, double x, double y, double z, int distanceMeters, LockStatus status) {
            this(entityId, x, y, z, distanceMeters, status, NO_ABYSSAL_TIER, false, "");
        }

        public BvrLockSnapshot {
            displayNameKey = displayNameKey == null ? "" : displayNameKey;
        }
    }

    public record PassiveContact(
            int entityId,
            SensorMedium medium,
            double x,
            double y,
            double z,
            int distanceMeters,
            FactionDisposition disposition,
            byte abyssalTier,
            boolean flagship) {
        public PassiveContact(int entityId, SensorMedium medium, double x, double y, double z, int distanceMeters) {
            this(entityId, medium, x, y, z, distanceMeters, FactionDisposition.HOSTILE, NO_ABYSSAL_TIER, false);
        }

        public PassiveContact(int entityId, SensorMedium medium, double x, double y, double z,
                              int distanceMeters, FactionDisposition disposition) {
            this(entityId, medium, x, y, z, distanceMeters, disposition, NO_ABYSSAL_TIER, false);
        }

        public PassiveContact {
            disposition = disposition == null ? FactionDisposition.HOSTILE : disposition;
        }
    }

    public RiggingSensorSnapshotPayload {
        serverOverworldTick = Math.max(0L, serverOverworldTick);
        activeRadarCount = Math.max(0, activeRadarCount);
        activeSonarCount = Math.max(0, activeSonarCount);
        selfAlertState = selfAlertState == null ? DetectionAlertState.NONE : selfAlertState;
        contacts = contacts == null ? List.of()
                : List.copyOf(contacts.size() > MAX_CONTACTS ? contacts.subList(0, MAX_CONTACTS) : contacts);
        maxUnderwaterLockRange = Float.isFinite(maxUnderwaterLockRange) && maxUnderwaterLockRange > 0.0F
                ? Math.min(256.0F, maxUnderwaterLockRange) : 0.0F;
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RiggingSensorSnapshotPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RiggingSensorSnapshotPayload decode(RegistryFriendlyByteBuf buf) {
            long tick = Math.max(0L, buf.readVarLong());
            int radars = Math.max(0, buf.readVarInt());
            int sonars = Math.max(0, buf.readVarInt());
            DetectionAlertState alert = DetectionAlertState.fromOrdinal(buf.readByte());
            BvrLockSnapshot bvr = null;
            if (buf.readBoolean()) {
                int id = buf.readVarInt();
                double x = buf.readDouble();
                double y = buf.readDouble();
                double z = buf.readDouble();
                int dist = Math.max(0, buf.readVarInt());
                LockStatus st = LockStatus.fromOrdinal(buf.readByte());
                byte tier = buf.readByte();
                boolean flagship = buf.readBoolean();
                String nameKey = buf.readUtf(MAX_DISPLAY_KEY_LEN);
                if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                    bvr = new BvrLockSnapshot(id, x, y, z, dist, st, tier, flagship, nameKey);
                }
            }
            int count = RecordStreamCodec.readBoundedCount(buf, MAX_CONTACTS);
            List<PassiveContact> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int id = buf.readVarInt();
                SensorMedium medium = SensorMedium.fromOrdinal(buf.readByte());
                FactionDisposition disp = FactionDisposition.fromOrdinal(buf.readByte());
                double x = buf.readDouble();
                double y = buf.readDouble();
                double z = buf.readDouble();
                int dist = Math.max(0, buf.readVarInt());
                byte tier = buf.readByte();
                boolean flagship = buf.readBoolean();
                if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                    list.add(new PassiveContact(id, medium, x, y, z, dist, disp, tier, flagship));
                }
            }
            float maxUwRange = buf.readFloat();
            return new RiggingSensorSnapshotPayload(tick, radars, sonars, alert, bvr, list, maxUwRange);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RiggingSensorSnapshotPayload payload) {
            buf.writeVarLong(payload.serverOverworldTick);
            buf.writeVarInt(payload.activeRadarCount);
            buf.writeVarInt(payload.activeSonarCount);
            buf.writeByte(payload.selfAlertState.ordinal());
            boolean hasBvr = payload.bvrLock != null;
            buf.writeBoolean(hasBvr);
            if (hasBvr) {
                var b = payload.bvrLock;
                buf.writeVarInt(b.entityId());
                buf.writeDouble(b.x());
                buf.writeDouble(b.y());
                buf.writeDouble(b.z());
                buf.writeVarInt(Math.max(0, b.distanceMeters()));
                buf.writeByte(b.status().ordinal());
                buf.writeByte(b.abyssalTier());
                buf.writeBoolean(b.flagship());
                buf.writeUtf(b.displayNameKey() == null ? "" : b.displayNameKey(), MAX_DISPLAY_KEY_LEN);
            }
            int count = payload.contacts.size();
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                var c = payload.contacts.get(i);
                buf.writeVarInt(c.entityId());
                buf.writeByte(c.medium().ordinal());
                buf.writeByte(c.disposition().ordinal());
                buf.writeDouble(c.x());
                buf.writeDouble(c.y());
                buf.writeDouble(c.z());
                buf.writeVarInt(Math.max(0, c.distanceMeters()));
                buf.writeByte(c.abyssalTier());
                buf.writeBoolean(c.flagship());
            }
            buf.writeFloat(payload.maxUnderwaterLockRange);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
