package com.lex0v0.piranport.client.render.npc;

import com.lex0v0.piranport.content.entity.npc.PortCanteenChefEntity;
import com.lex0v0.piranport.content.entity.npc.PortSecretaryEntity;
import com.lex0v0.piranport.registry.ModEntityTypes;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 客户端轻量缓存预览实体池：本地、跨建筑跳转与提督终端远程模式下无缝渲染 3D 舰娘/NPC 预览，绝不扫描世界实体列表。
public final class ClientNpcPreviewCache {
    private static @Nullable ClientLevel cachedLevel;
    private static @Nullable PortSecretaryEntity secretary;
    private static @Nullable PortCanteenChefEntity chef;
    private static final Map<ResourceLocation, PortSecretaryEntity> SHIP_PREVIEWS = new HashMap<>();

    private ClientNpcPreviewCache() {}

    public static void clear() {
        cachedLevel = null;
        secretary = null;
        chef = null;
        SHIP_PREVIEWS.clear();
    }

    private static @Nullable ClientLevel ensureLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != cachedLevel) {
            clear();
            cachedLevel = level;
        }
        return level;
    }

    public static @Nullable PortSecretaryEntity secretary(@Nullable ResourceLocation shipId) {
        if (shipId == null) return null;
        ClientLevel level = ensureLevel();
        if (level == null) return null;
        if (secretary == null) {
            secretary = ModEntityTypes.PORT_SECRETARY.get().create(level);
        }
        if (secretary != null) {
            secretary.setShipId(shipId);
        }
        return secretary;
    }

    public static @Nullable PortSecretaryEntity shipPreview(@Nullable ResourceLocation shipId) {
        if (shipId == null) return null;
        ClientLevel level = ensureLevel();
        if (level == null) return null;
        return SHIP_PREVIEWS.computeIfAbsent(shipId, id -> {
            PortSecretaryEntity preview = ModEntityTypes.PORT_SECRETARY.get().create(level);
            if (preview != null) {
                preview.setShipId(id);
            }
            return preview;
        });
    }

    public static @Nullable PortCanteenChefEntity chef(String cuisineId) {
        ClientLevel level = ensureLevel();
        if (level == null) return null;
        if (chef == null) {
            chef = ModEntityTypes.PORT_CANTEEN_CHEF.get().create(level);
        }
        if (chef != null && cuisineId != null && !cuisineId.isBlank()) {
            chef.setCuisineId(cuisineId);
        }
        return chef;
    }
}
