package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.rigging.PlayerRiggingData;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

// 注册玩家级舰装数据、港务权益账本及村民菜系变种挂载。
public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, PiranPort.MODID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<PlayerRiggingData>> PLAYER_RIGGING =
            ATTACHMENT_TYPES.register("player_rigging", () -> AttachmentType.builder(PlayerRiggingData::empty)
                    .serialize(PlayerRiggingData.CODEC)
                    // 生死与末地克隆完全由 PlayerRiggingEvents#onPlayerClone 接管，禁止 NeoForge 默认 CODEC 克隆覆写瞬态冷却与抢修带。
                    .copyHandler((attachment, holder, provider) -> null)
                    .build());

    // 玩家港务权益账本：死亡完整保留，跨港/拆台/重招绝不重置。
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<PlayerNpcLedgerData>> PLAYER_NPC_LEDGER =
            ATTACHMENT_TYPES.register("player_npc_ledger", () -> AttachmentType.builder(PlayerNpcLedgerData::empty)
                    .serialize(PlayerNpcLedgerData.CODEC)
                    .copyOnDeath()
                    .build());

    // 原版村民多菜系变种 ID（港区炊事员锁定 5 大菜系之一）。
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> VILLAGER_VARIANT =
            ATTACHMENT_TYPES.register("villager_variant", () -> AttachmentType.builder(() -> "")
                    .serialize(Codec.STRING)
                    .build());

    private ModAttachments() {}

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }
}
