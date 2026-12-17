package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.rigging.CruiseGear;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

// 客户端实体动画状态总管：独立于渲染回调每 tick 更新炮塔指向与后坐力，并在离场/卸载时自动清理防泄漏。
public final class RiggingAnimationManager {
    private static final Map<Integer, RiggingAnimationState> STATES = new ConcurrentHashMap<>();
    private static final RiggingAnimationState IDLE_PREVIEW_STATE = new RiggingAnimationState();

    private RiggingAnimationManager() {}

    public static void tickLevel(ClientLevel level) {
        if (level == null) return;
        for (Player player : level.players()) {
            var state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
            if (!state.visible()) {
                STATES.remove(player.getId());
                continue;
            }
            RiggingAnimationState anim = STATES.computeIfAbsent(player.getId(), ignored -> new RiggingAnimationState());
            float relYaw = Mth.wrapDegrees(player.getYHeadRot() - player.yBodyRot);
            float pitch = player.getXRot();
            boolean moving = player.walkAnimation.speed() > 0.08F || state.cruiseGear() != CruiseGear.IDLE;
            boolean running = player.isSprinting() || state.cruiseGear() == CruiseGear.SPRINT;
            anim.tick(state, relYaw, pitch, moving, running);
        }
    }

    public static RiggingAnimationState getOrEmpty(int entityId) {
        return STATES.getOrDefault(entityId, IDLE_PREVIEW_STATE);
    }

    // 模块 5 预留开火后坐力瞬时触发入口（服务端确认开火广播包到达客户端后调用）。
    public static void triggerRecoil(int entityId, int weaponSlot) {
        RiggingAnimationState anim = STATES.get(entityId);
        if (anim != null) {
            anim.triggerRecoil(weaponSlot);
        }
    }

    // 舰载机离舰放飞时触发对应甲板槽位的弹射滑跑相位过渡（零额外网络包）。
    public static void triggerDeckTakeoff(int entityId, int weaponSlot) {
        RiggingAnimationState anim = STATES.get(entityId);
        if (anim != null) {
            anim.triggerDeckTakeoff(weaponSlot);
        }
    }

    // 舰载机返航接地时触发对应甲板槽位的阻拦着舰相位过渡（零额外网络包）。
    public static void triggerDeckLanding(int entityId, int weaponSlot) {
        RiggingAnimationState anim = STATES.get(entityId);
        if (anim != null) {
            anim.triggerDeckLanding(weaponSlot);
        }
    }

    public static void remove(int entityId) {
        STATES.remove(entityId);
    }

    public static void clear() {
        STATES.clear();
    }
}
