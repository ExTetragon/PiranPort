package com.lex0v0.piranport.mixin.client;

import java.util.Map;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.multiplayer.ClientAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 客户端只读进度访问器：供《港区指南》左侧导航与章节抬头读取玩家实时进度，不劫持 ClientAdvancements.Listener。
@Mixin(ClientAdvancements.class)
public interface ClientAdvancementsAccessor {
    @Accessor("progress")
    Map<AdvancementHolder, AdvancementProgress> piranport$progress();
}
