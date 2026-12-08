package com.lex0v0.piranport.client.gui.hud;

import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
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
    public static final double EDGE_MARGIN_LEFT = 18.0;
    public static final double EDGE_MARGIN_RIGHT = 18.0;
    public static final double EDGE_MARGIN_TOP = 32.0;
    public static final double EDGE_MARGIN_BOTTOM = 36.0;

    public record ScreenPos(float x, float y) {}

    public record ProjectedMarker(
            boolean inFront,
            boolean inScreen,
            float screenX,
            float screenY,
            float edgeX,
            float edgeY,
            float edgeAngleRad) {}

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

    // 全方位投影：同时支持屏内坐标、屏外方位与摄像机背后目标（背后目标用相机空间 X/-Y 直接指路，绝不出现反向倒影）。
    public static @Nullable ProjectedMarker projectAny(Vec3 worldPos, int guiWidth, int guiHeight) {
        if (!matrixValid || worldPos == null || guiWidth <= 0 || guiHeight <= 0) {
            return null;
        }
        Vector4f cam = new Vector4f(
                (float) (worldPos.x - cameraPos.x),
                (float) (worldPos.y - cameraPos.y),
                (float) (worldPos.z - cameraPos.z),
                1.0F);
        MODEL_VIEW.transform(cam);
        if (!Float.isFinite(cam.x) || !Float.isFinite(cam.y) || !Float.isFinite(cam.z)) {
            return null;
        }
        boolean inFront = cam.z < -MIN_CLIP_W;
        float screenX = guiWidth * 0.5F;
        float screenY = guiHeight * 0.5F;
        boolean inScreen = false;
        double dirX = cam.x;
        double dirY = -cam.y;

        if (inFront) {
            Vector4f clip = new Vector4f(cam);
            PROJECTION.transform(clip);
            if (clip.w > MIN_CLIP_W && Float.isFinite(clip.x) && Float.isFinite(clip.y) && Float.isFinite(clip.w)) {
                float ndcX = clip.x / clip.w;
                float ndcY = clip.y / clip.w;
                screenX = (ndcX * 0.5F + 0.5F) * guiWidth;
                screenY = (0.5F - ndcY * 0.5F) * guiHeight;
                // 视口可见性与贴边箭头安全框分离：屏幕边缘（如 y=20px）的已跟踪实体仍属屏内可见，不应提前切回边缘箭头。
                inScreen = screenX >= SCREEN_MARGIN && screenX <= guiWidth - SCREEN_MARGIN
                        && screenY >= SCREEN_MARGIN && screenY <= guiHeight - SCREEN_MARGIN;
                dirX = screenX - guiWidth * 0.5;
                dirY = screenY - guiHeight * 0.5;
            }
        } else if (dirX * dirX + dirY * dirY < 1.0E-4) {
            // 正背后目标默认落在底边中央，提示玩家转身。
            dirX = 0.0;
            dirY = 1.0;
        }

        var edge = ZoomBallisticsMath.clampToScreenEdge(
                dirX, dirY, guiWidth, guiHeight,
                EDGE_MARGIN_LEFT, EDGE_MARGIN_RIGHT, EDGE_MARGIN_TOP, EDGE_MARGIN_BOTTOM);
        return new ProjectedMarker(
                inFront, inScreen, screenX, screenY,
                (float) edge.x(), (float) edge.y(), (float) edge.angleRad());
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
        if (hitKind == RiggingHitFeedbackPayload.HIT_NORMAL || hitKind == RiggingHitFeedbackPayload.HIT_OVERPENETRATION) return 1;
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
