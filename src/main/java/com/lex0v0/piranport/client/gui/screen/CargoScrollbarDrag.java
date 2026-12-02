package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.menu.ShipCargoMenuBridge;

// 舰仓右侧 5px 滚动条纯逻辑状态机：保留按住滑块时的抓取偏移避免跳行，并严格按最近请求行去重防回包延迟吞掉回拖。
final class CargoScrollbarDrag {
    static final int TRACK_HEIGHT = 72;

    private boolean dragging;
    private int grabOffsetY;
    private int pendingRow = -1;
    private long capturedCoreGeneration = Long.MIN_VALUE;
    private int blockedButtonMask;

    static int thumbHeight(int capacity) {
        int totalRows = (Math.max(0, capacity) + ShipCargoMenuBridge.COLS - 1) / ShipCargoMenuBridge.COLS;
        return Math.max(12, TRACK_HEIGHT * ShipCargoMenuBridge.VIEWPORT_ROWS
                / Math.max(ShipCargoMenuBridge.VIEWPORT_ROWS, totalRows));
    }

    static int thumbTop(int capacity, int rowOffset, int maxRowOffset) {
        if (maxRowOffset <= 0) return 0;
        int thumbH = thumbHeight(capacity);
        int travel = Math.max(0, TRACK_HEIGHT - thumbH);
        int clampedRow = Math.clamp(rowOffset, 0, maxRowOffset);
        return travel * clampedRow / maxRowOffset;
    }

    static int rowFromThumbTop(double desiredThumbTop, int capacity, int maxRowOffset) {
        if (maxRowOffset <= 0) return 0;
        int travel = Math.max(1, TRACK_HEIGHT - thumbHeight(capacity));
        double ratio = Math.clamp(desiredThumbTop / travel, 0.0, 1.0);
        return Math.clamp((int) Math.round(ratio * maxRowOffset), 0, maxRowOffset);
    }

    boolean isDragging() {
        return dragging;
    }

    long capturedCoreGeneration() {
        return capturedCoreGeneration;
    }

    int visualRow(int serverRow, int maxRowOffset) {
        int raw = dragging && pendingRow >= 0 ? pendingRow : serverRow;
        return maxRowOffset <= 0 ? 0 : Math.clamp(raw, 0, maxRowOffset);
    }

    // 返回需发送的新目标行，-1 表示无需发包（例如在滑块内部直接按下保持当前行）。
    int beginPress(double localOffsetY, int serverRow, int capacity, int maxRowOffset, long coreGeneration) {
        if (maxRowOffset <= 0) return -1;
        int thumbH = thumbHeight(capacity);
        int clampedServer = Math.clamp(serverRow, 0, maxRowOffset);
        int currentTop = thumbTop(capacity, clampedServer, maxRowOffset);
        this.dragging = true;
        this.capturedCoreGeneration = coreGeneration;
        if (localOffsetY >= currentTop && localOffsetY <= currentTop + thumbH) {
            this.grabOffsetY = (int) Math.round(localOffsetY - currentTop);
            this.pendingRow = clampedServer;
            return -1;
        }
        this.grabOffsetY = thumbH / 2;
        int target = rowFromThumbTop(localOffsetY - this.grabOffsetY, capacity, maxRowOffset);
        this.pendingRow = target;
        return target != clampedServer ? target : -1;
    }

    // 拖动过程严格按 pendingRow 去重，绝不受滞后的 serverRow 抑制，确保回包前快速拖回必发终态行。
    int dragTo(double localOffsetY, int capacity, int maxRowOffset) {
        if (!dragging || maxRowOffset <= 0) {
            cancel();
            return -1;
        }
        int target = rowFromThumbTop(localOffsetY - this.grabOffsetY, capacity, maxRowOffset);
        if (target != this.pendingRow) {
            this.pendingRow = target;
            return target;
        }
        return -1;
    }

    int finish(double localOffsetY, int capacity, int maxRowOffset) {
        int finalTarget = dragging ? dragTo(localOffsetY, capacity, maxRowOffset) : -1;
        cancel();
        return finalTarget;
    }

    // 滑块持有左键期间，记录并拦截其他鼠标按键按下，防止右键等启动原版槽位拖拽并在左键松开后误落 PICKUP。
    boolean blockButtonWhileDragging(int button) {
        if (!dragging) return false;
        if (button >= 0 && button < 31) {
            blockedButtonMask |= (1 << button);
        }
        return true;
    }

    boolean consumeBlockedButtonRelease(int button) {
        if (button >= 0 && button < 31) {
            int bit = 1 << button;
            if ((blockedButtonMask & bit) != 0) {
                blockedButtonMask &= ~bit;
                return true;
            }
        }
        return false;
    }

    boolean isButtonBlocked(int button) {
        return button >= 0 && button < 31 && (blockedButtonMask & (1 << button)) != 0;
    }

    boolean cancelIfContextInvalid(boolean cargoViewActive, int maxRowOffset, long currentCoreGeneration) {
        if (!dragging) return false;
        if (!cargoViewActive || maxRowOffset <= 0 || currentCoreGeneration != capturedCoreGeneration) {
            return cancel();
        }
        return false;
    }

    boolean cancel() {
        boolean was = dragging;
        dragging = false;
        grabOffsetY = 0;
        pendingRow = -1;
        capturedCoreGeneration = Long.MIN_VALUE;
        return was;
    }
}
