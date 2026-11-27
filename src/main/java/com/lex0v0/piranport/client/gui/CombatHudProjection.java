package com.lex0v0.piranport.client.gui;

import com.lex0v0.piranport.network.payload.RiggingHitFeedbackPayload;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

// 战斗 HUD 3D->屏幕投影矩阵缓存与命中准星反馈状态（纯客户端 GUI 辅助，不依赖 GeckoLib）。
public final class CombatHudProjection {
    public static final long HITMARKER_DURATION_TICKS = 6L;
    private static final float MIN_CLIP_W = 0.05F;
    private static final float SCREEN_MARGIN = 6.0F;

    public record ScreenPos(float x, float y) {}

    private static final Matrix4f MODEL_VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;
    private static boolean matrixValid;

    private static byte lastHitKind = -1;
    private static long lastHitTick = -100L;
    private static long lastHitSoundTick = -100L;

    private CombatHudProjection() {}

    public static void updateCamera(Matrix4f modelView, Matrix4f projection, Vec3 camPos) {
        if (modelView == null || projection == null || camPos == null) {
            matrixValid = false;
            return;
        }
        MODEL_VIEW.set(modelView);
        PROJECTION.set(projection);
        cameraPos = camPos;
        matrixValid = true;
    }

    // 将世界坐标投影至当前 GUI 逻辑像素坐标；位于摄像机背后或视锥外时返回 null，杜绝倒影幽灵标记。
    public static @Nullable ScreenPos project(Vec3 worldPos, int guiWidth, int guiHeight) {
        if (!matrixValid || worldPos == null || guiWidth <= 0 || guiHeight <= 0) {
            return null;
        }
        Vector4f v = new Vector4f(
                (float) (worldPos.x - cameraPos.x),
                (float) (worldPos.y - cameraPos.y),
                (float) (worldPos.z - cameraPos.z),
                1.0F);
        MODEL_VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w <= MIN_CLIP_W || !Float.isFinite(v.x) || !Float.isFinite(v.y) || !Float.isFinite(v.w)) {
            return null;
        }
        float ndcX = v.x / v.w;
        float ndcY = v.y / v.w;
        float screenX = (ndcX * 0.5F + 0.5F) * guiWidth;
        float screenY = (0.5F - ndcY * 0.5F) * guiHeight;
        if (screenX < SCREEN_MARGIN || screenX > guiWidth - SCREEN_MARGIN
                || screenY < SCREEN_MARGIN || screenY > guiHeight - SCREEN_MARGIN) {
            return null;
        }
        return new ScreenPos(screenX, screenY);
    }

    public static void recordHit(byte hitKind, long localGameTime) {
        // 同帧或相邻 2 tick 内齐射多发命中时保留更高优先级反馈（击沉 > 穿甲 > 普通）。
        long delta = localGameTime - lastHitTick;
        if (delta >= 0L && delta <= 2L && priority(hitKind) < priority(lastHitKind)) {
            lastHitTick = localGameTime;
            return;
        }
        lastHitKind = hitKind;
        lastHitTick = localGameTime;
    }

    // 齐射同刻多发命中节流 2 tick 防爆音，跨存档/切维度时钟回退自动放行，击沉音始终优先。
    public static boolean shouldPlayHitSound(byte hitKind, long localGameTime) {
        boolean kill = hitKind == RiggingHitFeedbackPayload.HIT_KILL;
        long delta = localGameTime - lastHitSoundTick;
        if (!kill && delta >= 0L && delta < 2L) {
            return false;
        }
        lastHitSoundTick = localGameTime;
        return true;
    }

    public static byte activeHitKind(long localGameTime) {
        if (lastHitKind < 0) return -1;
        long age = localGameTime - lastHitTick;
        return age >= 0L && age < HITMARKER_DURATION_TICKS ? lastHitKind : -1;
    }

    public static float hitAlpha(long localGameTime) {
        long age = localGameTime - lastHitTick;
        if (age < 0L || age >= HITMARKER_DURATION_TICKS) return 0.0F;
        if (age <= 2L) return 1.0F;
        return Math.clamp(1.0F - (float) (age - 2L) / (float) (HITMARKER_DURATION_TICKS - 2L), 0.15F, 1.0F);
    }

    private static int priority(byte hitKind) {
        if (hitKind == RiggingHitFeedbackPayload.HIT_KILL) return 3;
        if (hitKind == RiggingHitFeedbackPayload.HIT_AP_PENETRATION) return 2;
        if (hitKind == RiggingHitFeedbackPayload.HIT_NORMAL) return 1;
        return 0;
    }

    public static void clear() {
        matrixValid = false;
        cameraPos = Vec3.ZERO;
        lastHitKind = -1;
        lastHitTick = -100L;
        lastHitSoundTick = -100L;
    }
}
