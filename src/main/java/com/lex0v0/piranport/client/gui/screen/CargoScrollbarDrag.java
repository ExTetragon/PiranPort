package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.menu.ShipCargoMenuBridge;

// 舰仓右侧 5px 滚动条轻量拖拽状态。
final class CargoScrollbarDrag {
    static final int TRACK_HEIGHT = 72;

    private boolean dragging;
    private int grabOffsetY;
    private int pendingRow = -1;

    static int thumbHeight(int capacity) {
        int totalRows = (Math.max(0, capacity) + ShipCargoMenuBridge.COLS - 1) / ShipCargoMenuBridge.COLS;
        return Math.max(12, TRACK_HEIGHT * ShipCargoMenuBridge.VIEWPORT_ROWS
                / Math.max(ShipCargoMenuBridge.VIEWPORT_ROWS, totalRows));
    }

    static int thumbTop(int capacity, int rowOffset, int maxRowOffset) {
        if (maxRowOffset <= 0) return 0;
        int travel = Math.max(0, TRACK_HEIGHT - thumbHeight(capacity));
        return travel * Math.clamp(rowOffset, 0, maxRowOffset) / maxRowOffset;
    }

    static int rowFromThumbTop(double desiredThumbTop, int capacity, int maxRowOffset) {
        if (maxRowOffset <= 0) return 0;
        int travel = Math.max(1, TRACK_HEIGHT - thumbHeight(capacity));
        double ratio = Math.clamp(desiredThumbTop / travel, 0.0, 1.0);
        return Math.clamp((int) Math.round(ratio * maxRowOffset), 0, maxRowOffset);
    }

    boolean isDragging() { return dragging; }

    int visualRow(int serverRow, int maxRowOffset) {
        int raw = dragging && pendingRow >= 0 ? pendingRow : serverRow;
        return maxRowOffset <= 0 ? 0 : Math.clamp(raw, 0, maxRowOffset);
    }

    int beginPress(double localOffsetY, int serverRow, int capacity, int maxRowOffset) {
        if (maxRowOffset <= 0) return -1;
        int thumbH = thumbHeight(capacity);
        int clampedServer = Math.clamp(serverRow, 0, maxRowOffset);
        int currentTop = thumbTop(capacity, clampedServer, maxRowOffset);
        dragging = true;
        if (localOffsetY >= currentTop && localOffsetY <= currentTop + thumbH) {
            grabOffsetY = (int) Math.round(localOffsetY - currentTop);
            pendingRow = clampedServer;
            return -1;
        }
        grabOffsetY = thumbH / 2;
        pendingRow = rowFromThumbTop(localOffsetY - grabOffsetY, capacity, maxRowOffset);
        return pendingRow != clampedServer ? pendingRow : -1;
    }

    int dragTo(double localOffsetY, int capacity, int maxRowOffset) {
        if (!dragging || maxRowOffset <= 0) { cancel(); return -1; }
        int target = rowFromThumbTop(localOffsetY - grabOffsetY, capacity, maxRowOffset);
        if (target != pendingRow) {
            pendingRow = target;
            return target;
        }
        return -1;
    }

    int finish(double localOffsetY, int capacity, int maxRowOffset) {
        int finalTarget = dragging ? dragTo(localOffsetY, capacity, maxRowOffset) : -1;
        cancel();
        return finalTarget;
    }

    void cancel() {
        dragging = false;
        grabOffsetY = 0;
        pendingRow = -1;
    }
}
