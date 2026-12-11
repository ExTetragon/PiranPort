package com.lex0v0.piranport.content.menu;

// 跨军工与港区设施共享底部「物品栏｜舰舱」桥接宿主契约。
public interface CargoBridgeHost {
    int ACTION_SET_CARGO_VIEW = 11;
    int ACTION_SET_CARGO_ROW = 12;
    int BUTTON_SET_CARGO_VIEW_INVENTORY = 100;
    int BUTTON_SET_CARGO_VIEW_CARGO = 101;
    int BUTTON_SET_CARGO_ROW_BASE = 110;

    ShipCargoMenuBridge cargoBridge();

    long observedCoreGeneration();
}
