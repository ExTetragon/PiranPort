package com.lex0v0.piranport.attachment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.item.ItemStack;

// 玩家舰装数据容器：持久化核心、变身态、主世界冷却截止刻及变身血量快照，射控态与核心世代保持瞬态且不泄漏可变核心引用。
public final class PlayerRiggingData {
    public static final float NO_SAVED_HEALTH = -1.0F;
    private static final AtomicLong CORE_GENERATION_SEQ = new AtomicLong(0L);

    public static final Codec<PlayerRiggingData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("core", ItemStack.EMPTY).forGetter(data -> data.core.copy()),
            Codec.BOOL.optionalFieldOf("transformed", false).forGetter(PlayerRiggingData::transformed),
            Codec.LONG.optionalFieldOf("cooldown_end_tick", 0L).forGetter(PlayerRiggingData::cooldownEndTick),
            Codec.FLOAT.optionalFieldOf("saved_health", NO_SAVED_HEALTH).forGetter(PlayerRiggingData::savedHealth)
    ).apply(instance, PlayerRiggingData::new));

    private ItemStack core;
    private boolean transformed;
    private long cooldownEndTick;
    private float savedHealth;
    private boolean fireControlActive;
    private long coreGeneration;

    private PlayerRiggingData(ItemStack core, boolean transformed, long cooldownEndTick, float savedHealth) {
        this.core = core == null || core.isEmpty() ? ItemStack.EMPTY : core.copy();
        this.transformed = transformed;
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
        this.savedHealth = transformed && Float.isFinite(savedHealth) && savedHealth > 0.0F ? savedHealth : NO_SAVED_HEALTH;
        this.fireControlActive = false;
        this.coreGeneration = this.core.isEmpty() ? 0L : CORE_GENERATION_SEQ.incrementAndGet();
    }

    public static PlayerRiggingData empty() {
        return new PlayerRiggingData(ItemStack.EMPTY, false, 0L, NO_SAVED_HEALTH);
    }

    public boolean hasCore() { return !core.isEmpty(); }
    public ItemStack coreCopy() { return core.isEmpty() ? ItemStack.EMPTY : core.copy(); }
    public boolean transformed() { return transformed; }
    public long cooldownEndTick() { return cooldownEndTick; }
    public float savedHealth() { return savedHealth; }
    public boolean fireControlActive() { return fireControlActive; }
    public long coreGeneration() { return coreGeneration; }
    public boolean isDefaultEmpty() {
        return core.isEmpty() && !transformed && cooldownEndTick == 0L && savedHealth <= 0.0F && !fireControlActive;
    }

    // 仅允许同包服务端规则入口访问权威核心实例与状态写回。
    ItemStack internalCore() { return core; }

    void setCore(ItemStack stack) {
        this.core = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack;
        this.coreGeneration = CORE_GENERATION_SEQ.incrementAndGet();
    }

    void setTransformed(boolean transformed) {
        this.transformed = transformed;
        if (!transformed) {
            this.fireControlActive = false;
            this.savedHealth = NO_SAVED_HEALTH;
        }
    }

    void setCooldownEndTick(long cooldownEndTick) {
        this.cooldownEndTick = Math.max(0L, cooldownEndTick);
    }

    void setSavedHealth(float health) {
        this.savedHealth = this.transformed && Float.isFinite(health) && health > 0.0F ? health : NO_SAVED_HEALTH;
    }

    void setFireControlActive(boolean active) {
        this.fireControlActive = this.transformed && active;
    }
}
