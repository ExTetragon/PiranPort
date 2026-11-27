package com.lex0v0.piranport.client.gui.screens;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// 舰仓右侧 5px 滚动条交互回归：验证按住滑块本体不跳行、回包延迟前快速拖回不丢包，以及切页/换核即时取消。
final class CargoScrollbarDragTest {
    private static final int LARGE_SHIP_CARGO = 45;
    private static final int MAX_OFFSET = 1;

    @Test
    void pressingLowerHalfOfThumbDoesNotJumpRow() {
        CargoScrollbarDrag drag = new CargoScrollbarDrag();
        assertEquals(57, CargoScrollbarDrag.thumbHeight(LARGE_SHIP_CARGO));
        assertEquals(0, CargoScrollbarDrag.thumbTop(LARGE_SHIP_CARGO, 0, MAX_OFFSET));

        // 距轨道顶端 40px 仍位于首行 57px 滑块内，按下绝不跳到第二行。
        int onPress = drag.beginPress(40.0, 0, LARGE_SHIP_CARGO, MAX_OFFSET, 100L);
        assertEquals(-1, onPress);
        assertTrue(drag.isDragging());
        assertEquals(0, drag.visualRow(0, MAX_OFFSET));

        // 拖下超过半个滑块行程（>= 8px）后切到第二行。
        assertEquals(1, drag.dragTo(49.0, LARGE_SHIP_CARGO, MAX_OFFSET));
        assertEquals(1, drag.visualRow(0, MAX_OFFSET));
    }

    @Test
    void pressingUncoveredTrackJumpsToTargetRow() {
        CargoScrollbarDrag drag = new CargoScrollbarDrag();
        int onPress = drag.beginPress(66.0, 0, LARGE_SHIP_CARGO, MAX_OFFSET, 100L);
        assertEquals(1, onPress);
        assertEquals(1, drag.visualRow(0, MAX_OFFSET));
    }

    @Test
    void fastDragBackBeforeServerAckStillSendsReturnPacket() {
        CargoScrollbarDrag drag = new CargoScrollbarDrag();
        assertEquals(-1, drag.beginPress(10.0, 0, LARGE_SHIP_CARGO, MAX_OFFSET, 100L));

        // 模拟高延迟：服务端行号始终滞留在 0，先拖到第 1 行，再迅速拖回第 0 行，必须完整发出 [1, 0]。
        assertEquals(1, drag.dragTo(26.0, LARGE_SHIP_CARGO, MAX_OFFSET));
        assertEquals(0, drag.dragTo(10.0, LARGE_SHIP_CARGO, MAX_OFFSET));
        assertEquals(-1, drag.finish(10.0, LARGE_SHIP_CARGO, MAX_OFFSET));
        assertFalse(drag.isDragging());
    }

    @Test
    void cancelOnCoreSwapClearsDragState() {
        CargoScrollbarDrag drag = new CargoScrollbarDrag();
        drag.beginPress(12.0, 0, LARGE_SHIP_CARGO, MAX_OFFSET, 42L);
        assertEquals(42L, drag.capturedCoreGeneration());
        assertFalse(drag.cancelIfContextInvalid(true, MAX_OFFSET, 42L));
        assertTrue(drag.isDragging());
        assertTrue(drag.cancelIfContextInvalid(true, MAX_OFFSET, 43L));
        assertFalse(drag.isDragging());
        assertFalse(drag.cancelIfContextInvalid(false, 0, 43L));
    }

    @Test
    void secondaryButtonPressedDuringScrollbarDragIsBlockedThroughRelease() {
        CargoScrollbarDrag drag = new CargoScrollbarDrag();
        assertEquals(-1, drag.beginPress(20.0, 0, LARGE_SHIP_CARGO, MAX_OFFSET, 100L));
        // 左键持有滑块期间按下右键 -> 被拦截并记入待吞松手位，即使左键先松开，随后右键松开仍被消费。
        assertTrue(drag.blockButtonWhileDragging(1));
        assertTrue(drag.isButtonBlocked(1));
        assertEquals(-1, drag.finish(20.0, LARGE_SHIP_CARGO, MAX_OFFSET));
        assertFalse(drag.isDragging());
        assertTrue(drag.consumeBlockedButtonRelease(1));
        assertFalse(drag.consumeBlockedButtonRelease(1));
    }
}
