package com.lex0v0.piranport.client.render.rigging;

import org.jetbrains.annotations.Nullable;

// GUI 模型预览上下文隔离栈：在界面绘制玩家实体期间临时注入预览态，严禁修改真实玩家姿态或联机缓存。
public final class RiggingPreviewContext {
    private static final ThreadLocal<RiggingRenderState> CURRENT = new ThreadLocal<>();

    private RiggingPreviewContext() {}

    public static void withPreview(@Nullable RiggingRenderState state, Runnable action) {
        RiggingRenderState previous = CURRENT.get();
        if (state == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(state);
        }
        try {
            action.run();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static @Nullable RiggingRenderState current() {
        return CURRENT.get();
    }

    public static boolean isGuiPreviewActive() {
        RiggingRenderState state = CURRENT.get();
        return state != null && state.guiPreview();
    }
}
