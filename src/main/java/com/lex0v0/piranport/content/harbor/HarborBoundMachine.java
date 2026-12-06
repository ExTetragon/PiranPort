
package com.lex0v0.piranport.content.harbor;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

// 供港区自动收编读取与写入机器的唯一归属。
public interface HarborBoundMachine {
    @Nullable UUID boundHarborId();

    void setBoundHarborId(@Nullable UUID harborId);
}
