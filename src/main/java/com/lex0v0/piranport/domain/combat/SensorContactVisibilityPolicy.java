package com.lex0v0.piranport.domain.combat;

import java.util.UUID;

// 服务端被动探测共享策略与状态枚举（纯领域无 MC 实体依赖）：0.2.9 默认仅本人可见，为 0.3.x 联合作战保留接口。
@FunctionalInterface
public interface SensorContactVisibilityPolicy {
    SensorContactVisibilityPolicy SELF_ONLY = (viewerId, detectorId, targetEntityId) ->
            viewerId != null && viewerId.equals(detectorId);

    boolean canObserveContact(UUID viewerId, UUID detectorId, int targetEntityId);

    enum SensorMedium {
        RADAR_SURFACE,
        SONAR_UNDERWATER;

        public static SensorMedium fromOrdinal(int ordinal) {
            SensorMedium[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : RADAR_SURFACE;
        }
    }

    enum ObservationSource {
        SELF,
        RECON_RELAY;

        public static ObservationSource fromOrdinal(int ordinal) {
            ObservationSource[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : SELF;
        }
    }

    enum DetectionAlertState {
        NONE,
        DETECTED,
        LOCKED;

        public static DetectionAlertState fromOrdinal(int ordinal) {
            DetectionAlertState[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NONE;
        }
    }
}
