package com.lex0v0.piranport.content.menu;

// 跨军工设施共享底部「物品栏｜舰仓」桥接宿主契约：统一布局版本 ACK 回执与动作码。
public interface CargoBridgeHost {
    int ACTION_SET_CARGO_VIEW = 11;
    int ACTION_SET_CARGO_ROW = 12;
    int ACTION_ACK_LAYOUT = 14;

    ShipCargoMenuBridge cargoBridge();

    long observedCoreGeneration();

    int pollPendingLayoutAckRevision();
}
