package com.lex0v0.piranport.content.entity.abyssal;

import com.lex0v0.piranport.content.entity.combat.NavalAircraftEntity;
import java.util.UUID;

// 深海航母系宿主契约：供深海轻母与正规航母统一挂接 NavalAircraftEntity 放飞与返航/击落回调。
public interface AbyssalCarrierHost {
    void onMissionAircraftEnded(UUID aircraftUuid, NavalAircraftEntity.TerminationCause cause);
}
