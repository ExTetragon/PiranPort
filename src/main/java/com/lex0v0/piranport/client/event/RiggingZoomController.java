package com.lex0v0.piranport.client.event;

import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.domain.combat.ZoomBallisticsMath;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;

// 射控态按住右键固定档位 FOV 平滑放大控制器：每帧 RenderFrameEvent.Pre 推进一次并由 FOV 与转向共享同一倍率，物理松手锁在退射控收包瞬间即时置位。
public final class RiggingZoomController {
    private static double zoomProgress;
    private static double activeMultiplier = 1.0;
    private static double smoothedTargetMultiplier = 1.5;
    private static boolean requireReleaseLatch;
    private static boolean wasFireControlActive;
    private static long lastFrameNanos = -1L;

    static {
        // 注册同步回调：客户端收到退射控摘要瞬间立即置位物理松手锁，早于同 tick 原版按键与 UseItem 触发。
        ClientRiggingCache.setFireControlExitHandler(() -> onFireControlExited(Minecraft.getInstance()));
    }

    private RiggingZoomController() {}

    public static void ensureRegistered() {
        // 触发静态初始化注册退射控边沿回调。
    }

    public static double currentMultiplier() {
        return activeMultiplier;
    }

    public static boolean isZooming() {
        return activeMultiplier > 1.005;
    }

    public static double activeTargetMultiplier() {
        return smoothedTargetMultiplier;
    }

    public static boolean isReleaseLatched() {
        return requireReleaseLatch;
    }

    // 读取绑定使用键的物理按下状态，避免打开界面时原版 KeyMapping.releaseAll() 将未松手的物理按键误判为已松手。
    public static boolean isUseKeyPhysicallyDown(Minecraft mc) {
        if (mc == null || mc.options == null || mc.getWindow() == null) return false;
        KeyMapping mapping = mc.options.keyUse;
        if (mapping.isUnbound()) return false;
        InputConstants.Key key = mapping.getKey();
        long window = mc.getWindow().getWindow();
        if (window == 0L) return mapping.isDown();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        return mapping.isDown();
    }

    public static boolean canZoom(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) return false;
        if (!mc.player.isAlive() || mc.player.isSpectator()) return false;
        if (mc.screen != null || !mc.isWindowActive()) return false;
        if (mc.options.getCameraType() != CameraType.FIRST_PERSON) return false;
        return ClientRiggingCache.self().fireControlActive();
    }

    public static void onFireControlExited(Minecraft mc) {
        boolean down = isUseKeyPhysicallyDown(mc) || (mc != null && mc.options != null && mc.options.keyUse.isDown());
        wasFireControlActive = false;
        resetImmediate(down);
    }

    // 同一松手锁同时保护再次放大与退射控/开屏后的原版 UseItem：先核查退射控边沿，只要物理键未松开就持续拦住原版右键。
    public static boolean shouldBlockVanillaUseItem(Minecraft mc) {
        boolean fcNow = ClientRiggingCache.self().fireControlActive();
        boolean physicallyDown = isUseKeyPhysicallyDown(mc);
        if (wasFireControlActive && !fcNow && physicallyDown) {
            resetImmediate(true);
        }
        wasFireControlActive = fcNow;
        if (!physicallyDown) {
            requireReleaseLatch = false;
            return false;
        }
        return requireReleaseLatch;
    }

    // 水域择一统计对应有效传感器件数（水上仅雷达、水下仅声呐，绝不混加）。
    public static double targetMultiplier(Minecraft mc) {
        if (mc == null || mc.player == null) return ZoomBallisticsMath.zoomMultiplier(0);
        var sensor = ClientRiggingCache.sensorSnapshot();
        boolean eyeUnderwater = mc.player.isEyeInFluid(FluidTags.WATER);
        int count = eyeUnderwater ? sensor.activeSonarCount() : sensor.activeRadarCount();
        return ZoomBallisticsMath.zoomMultiplier(count);
    }

    public static void resetImmediate(boolean latchUntilPhysicalRelease) {
        zoomProgress = 0.0;
        activeMultiplier = 1.0;
        lastFrameNanos = -1L;
        if (latchUntilPhysicalRelease) {
            requireReleaseLatch = true;
        }
    }

    public static void clearAll() {
        zoomProgress = 0.0;
        activeMultiplier = 1.0;
        smoothedTargetMultiplier = 1.5;
        requireReleaseLatch = false;
        wasFireControlActive = false;
        lastFrameNanos = -1L;
    }

    public static void onClientDimensionOrWorldReset(Minecraft mc) {
        boolean down = isUseKeyPhysicallyDown(mc);
        zoomProgress = 0.0;
        activeMultiplier = 1.0;
        smoothedTargetMultiplier = 1.5;
        wasFireControlActive = false;
        lastFrameNanos = -1L;
        requireReleaseLatch = down;
    }

    public static void tickSafety(Minecraft mc) {
        syncEdgeAndResetIfBlocked(mc);
    }

    // 每渲染帧调用一次（RenderFrameEvent.Pre）：统一推进 dt 与倍率，FOV 与鼠标转向本帧只读取同一份 activeMultiplier。
    public static void onRenderFramePre(Minecraft mc) {
        if (!syncEdgeAndResetIfBlocked(mc)) {
            return;
        }
        long nowNanos = System.nanoTime();
        double dt = lastFrameNanos < 0L ? 0.0 : Math.clamp((nowNanos - lastFrameNanos) * 1.0E-9, 0.0, 0.5);
        lastFrameNanos = nowNanos;

        boolean physicallyDown = isUseKeyPhysicallyDown(mc);
        boolean logicalDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
        boolean holding = physicallyDown && logicalDown && !requireReleaseLatch;
        if (holding) {
            double desired = targetMultiplier(mc);
            if (zoomProgress <= 1.0E-4) {
                smoothedTargetMultiplier = desired;
            } else {
                smoothedTargetMultiplier = ZoomBallisticsMath.glideTargetMultiplier(smoothedTargetMultiplier, desired, dt);
            }
        }
        zoomProgress = ZoomBallisticsMath.advanceZoomProgress(zoomProgress, holding, dt);
        activeMultiplier = ZoomBallisticsMath.interpolatedMultiplier(zoomProgress, smoothedTargetMultiplier);
    }

    private static boolean syncEdgeAndResetIfBlocked(Minecraft mc) {
        boolean fcNow = ClientRiggingCache.self().fireControlActive();
        boolean physicallyDown = isUseKeyPhysicallyDown(mc);
        boolean logicalDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
        boolean anyDown = physicallyDown || logicalDown;

        if (wasFireControlActive && !fcNow && anyDown) {
            resetImmediate(true);
        }
        wasFireControlActive = fcNow;

        if (!physicallyDown) {
            requireReleaseLatch = false;
        }

        if (!canZoom(mc)) {
            if (zoomProgress > 0.0 || activeMultiplier > 1.0001 || (fcNow && anyDown)) {
                resetImmediate(anyDown);
            }
            return false;
        }
        return true;
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return;
        double mult = activeMultiplier;
        if (mult > 1.001) {
            event.setFOV(ZoomBallisticsMath.zoomedFovDeg(event.getFOV(), mult));
        }
    }

    public static void onCalculatePlayerTurn(CalculatePlayerTurnEvent event) {
        double mult = activeMultiplier;
        if (mult > 1.001) {
            event.setMouseSensitivity(ZoomBallisticsMath.scaledSensitivity(event.getMouseSensitivity(), mult));
        }
    }
}
