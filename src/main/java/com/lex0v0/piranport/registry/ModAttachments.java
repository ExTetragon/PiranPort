package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.attachment.PlayerRiggingData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

// 注册玩家级舰装数据挂载；生死分流统一由 PlayerEvent.Clone 接管，不启用 copyOnDeath。
public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, PiranPort.MODID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<PlayerRiggingData>> PLAYER_RIGGING =
            ATTACHMENT_TYPES.register("player_rigging", () -> AttachmentType.builder(PlayerRiggingData::empty)
                    .serialize(PlayerRiggingData.CODEC)
                    // 生死与末地克隆完全由 PlayerRiggingEvents#onPlayerClone 接管，禁止 NeoForge 默认 CODEC 克隆覆写瞬态冷却与抢修带。
                    .copyHandler((attachment, holder, provider) -> null)
                    .build());

    private ModAttachments() {}

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }
}
