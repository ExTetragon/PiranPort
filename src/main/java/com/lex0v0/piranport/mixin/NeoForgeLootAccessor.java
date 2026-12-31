package com.lex0v0.piranport.mixin;

import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.LootModifierManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// 与 CommonHooks 使用同一批已应用 replace、条件和加载顺序的全局战利品修改器。
@Mixin(value = NeoForgeEventHandler.class, remap = false)
public interface NeoForgeLootAccessor {
    @Invoker("getLootModifierManager")
    static LootModifierManager piranport$lootModifiers() {
        throw new AssertionError();
    }
}
