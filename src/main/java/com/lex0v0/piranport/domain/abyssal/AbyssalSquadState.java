package com.lex0v0.piranport.domain.abyssal;

// 编队指挥与破阵状态机：正常协同 -> 旗舰阵亡指挥失调（2.5s）-> 彻底散阵。
public enum AbyssalSquadState {
    ACTIVE,
    SHAKEN,
    BROKEN
}
