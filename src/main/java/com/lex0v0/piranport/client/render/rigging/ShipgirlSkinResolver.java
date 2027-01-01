package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.rigging.PlayerRiggingSummary;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.PngInfo;
import org.jetbrains.annotations.Nullable;

// 客户端舰娘皮肤解析与玩家换肤总控：统一服务变身玩家（第三人称/第一人称手臂/联机他人）与舰装/船坞/初始舰/学院预览，支持 F3+T 资源包热替换。
public final class ShipgirlSkinResolver {
    private static final Map<ResourceLocation, Optional<ResourceLocation>> RESOLVED_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Optional<ResourceLocation>> PORTRAIT_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Optional<ResourceLocation>> NPC_AVATAR_CACHE = new ConcurrentHashMap<>();
    private static final Map<SkinCacheKey, PlayerSkin> SKIN_CACHE = new ConcurrentHashMap<>();

    public record ListIconChoice(ResourceLocation texture, boolean corePortrait) {}

    private record SkinCacheKey(
            ResourceLocation texture,
            @Nullable String textureUrl,
            @Nullable ResourceLocation capeTexture,
            @Nullable ResourceLocation elytraTexture,
            boolean secure) {}

    private ShipgirlSkinResolver() {}

    public static void clearCache() {
        RESOLVED_CACHE.clear();
        PORTRAIT_CACHE.clear();
        NPC_AVATAR_CACHE.clear();
        SKIN_CACHE.clear();
    }

    public static ResourceLocation defaultShipSkinLocation(ResourceLocation shipId) {
        return ResourceLocation.fromNamespaceAndPath(
                shipId.getNamespace(), "textures/entity/npc/ships/" + shipId.getPath() + ".png");
    }

    public static ResourceLocation defaultCorePortraitLocation(ResourceLocation shipId) {
        return ResourceLocation.fromNamespaceAndPath(
                shipId.getNamespace(), "textures/item/rigging_core/" + shipId.getPath() + ".png");
    }

    public static ResourceLocation defaultNpcAvatarLocation(ResourceLocation id) {
        return ResourceLocation.fromNamespaceAndPath(
                id.getNamespace(), "textures/gui/npc_avatar/" + id.getPath() + ".png");
    }

    // 内置 3D 角色复用了旧皮肤路径。visuals.json 显式引用同一路径时也只能供模型使用。
    public static @Nullable ResourceLocation resolveCandidateTexture(
            @Nullable ResourceLocation shipId,
            @Nullable ResourceLocation characterTextureOverride,
            Predicate<ResourceLocation> exists) {
        if (shipId == null || exists == null) return null;
        ResourceLocation defaultLoc = defaultShipSkinLocation(shipId);
        if (characterTextureOverride != null && !characterTextureOverride.equals(defaultLoc)
                && exists.test(characterTextureOverride)) {
            return characterTextureOverride;
        }
        return !NpcCatalog.hasCuteShipModel(shipId) && exists.test(defaultLoc) ? defaultLoc : null;
    }

    // 资源包也可改用不同路径的模型图集。仅在缓存未命中时检查 PNG 头。
    private static boolean isSlimSkin(ResourceManager resources, ResourceLocation texture) {
        try (var input = resources.open(texture)) {
            var png = PngInfo.fromStream(input);
            return png.width() == 64 && png.height() == 64;
        } catch (IOException ignored) {
            return false;
        }
    }

    // 解析并缓存某舰娘 ID 对应的 64×64 Slim 皮肤资源路径；不存在时返回 null 以回退玩家自身皮肤。
    public static @Nullable ResourceLocation resolveShipSkin(@Nullable ResourceLocation shipId) {
        if (shipId == null) return null;
        Optional<ResourceLocation> cached = RESOLVED_CACHE.get(shipId);
        if (cached != null) {
            return cached.orElse(null);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return null;
        }
        var resourceManager = mc.getResourceManager();
        RiggingAssetRegistry.CharacterVisualDef charDef = RiggingAssetRegistry.INSTANCE.resolveCharacter(shipId);
        ResourceLocation resolved = resolveCandidateTexture(
                shipId,
                charDef != null ? charDef.texture() : null,
                loc -> isSlimSkin(resourceManager, loc));
        RESOLVED_CACHE.put(shipId, Optional.ofNullable(resolved));
        return resolved;
    }

    // 决定当前渲染上下文中某玩家是否应展示舰娘皮肤：GUI 预览栈绝对优先，其次走变身态联机外观快照。
    public static @Nullable ResourceLocation activeShipIdForPlayer(@Nullable AbstractClientPlayer player) {
        RiggingRenderState preview = RiggingPreviewContext.current();
        if (preview != null) {
            return (preview.visible() && preview.shipId() != null) ? preview.shipId() : null;
        }
        if (player == null || !ClientConfig.ENABLE_SHIPGIRL_BODY_MODEL.get()) {
            return null;
        }
        PlayerRiggingSummary.AppearanceSnapshot appearance = ClientRiggingCache.appearance(player.getId());
        if (appearance != null && appearance.transformed() && appearance.shipId().isPresent()) {
            return appearance.shipId().get();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player == player) {
            PlayerRiggingSummary.SelfSummary self = ClientRiggingCache.self();
            if (self.transformed() && self.shipId().isPresent()) {
                return self.shipId().get();
            }
        }
        return null;
    }

    public static @Nullable PlayerSkin overridePlayerSkin(@Nullable AbstractClientPlayer player, @Nullable PlayerSkin original) {
        if (original == null || player == null) return original;
        ResourceLocation shipId = activeShipIdForPlayer(player);
        if (shipId == null) return original;
        ResourceLocation skinTex = resolveShipSkin(shipId);
        if (skinTex == null) return original;
        SkinCacheKey key = new SkinCacheKey(
                skinTex, original.textureUrl(), original.capeTexture(), original.elytraTexture(), original.secure());
        return SKIN_CACHE.computeIfAbsent(key, k -> new PlayerSkin(
                k.texture(), k.textureUrl(), k.capeTexture(), k.elytraTexture(), PlayerSkin.Model.SLIM, k.secure()));
    }

    // GUI 舰娘预览框始终隐藏原版方甲避免挡住舰娘外观；世界变身态遵循客户端配置 hideArmorOnShipgirlBody。
    public static boolean shouldHideArmor(@Nullable AbstractClientPlayer player) {
        if (player == null) return false;
        RiggingRenderState preview = RiggingPreviewContext.current();
        if (preview != null) {
            return preview.visible() && resolveShipSkin(preview.shipId()) != null;
        }
        if (!ClientConfig.HIDE_ARMOR_ON_SHIPGIRL_BODY.get()) {
            return false;
        }
        return resolveShipSkin(activeShipIdForPlayer(player)) != null;
    }

    // 统一从 64×64 标准皮肤裁切绘制面部与发饰帽层头像（支持亮暗着色与透明度混合）。
    public static void drawShipFace(GuiGraphics g, ResourceLocation skinTex, int x, int y, int size, float brightness) {
        if (skinTex == null || size <= 0) return;
        RenderSystem.enableBlend();
        boolean dimmed = brightness < 0.99F;
        if (dimmed) {
            RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
        }
        try {
            g.blit(skinTex, x, y, size, size, 8.0F, 8.0F, 8, 8, 64, 64);
            g.blit(skinTex, x, y, size, size, 40.0F, 8.0F, 8, 8, 64, 64);
        } finally {
            if (dimmed) {
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            RenderSystem.disableBlend();
        }
    }

    // 纯逻辑列表小头像解析：优先复用 64×64 舰装核心精绘立绘头像，缺失时回退 64×64 Slim 皮肤面部裁切。
    public static @Nullable ListIconChoice resolveListIconCandidate(
            @Nullable ResourceLocation shipId,
            @Nullable ResourceLocation characterTextureOverride,
            Predicate<ResourceLocation> exists) {
        if (shipId == null || exists == null) return null;
        ResourceLocation portrait = defaultCorePortraitLocation(shipId);
        if (exists.test(portrait)) {
            return new ListIconChoice(portrait, true);
        }
        ResourceLocation skin = resolveCandidateTexture(shipId, characterTextureOverride, exists);
        return skin != null ? new ListIconChoice(skin, false) : null;
    }

    public static @Nullable ResourceLocation resolveCorePortrait(@Nullable ResourceLocation shipId) {
        if (shipId == null) return null;
        Optional<ResourceLocation> cached = PORTRAIT_CACHE.get(shipId);
        if (cached != null) {
            return cached.orElse(null);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return null;
        }
        ResourceLocation portrait = defaultCorePortraitLocation(shipId);
        ResourceLocation resolved = mc.getResourceManager().getResource(portrait).isPresent() ? portrait : null;
        PORTRAIT_CACHE.put(shipId, Optional.ofNullable(resolved));
        return resolved;
    }

    public static boolean hasShipListIcon(@Nullable ResourceLocation shipId) {
        if (shipId == null) return false;
        return resolveCorePortrait(shipId) != null || resolveShipSkin(shipId) != null;
    }

    public static @Nullable ResourceLocation resolveNpcAvatarCandidate(
            @Nullable ResourceLocation id,
            Predicate<ResourceLocation> exists) {
        if (id == null) return null;
        ResourceLocation avatar = defaultNpcAvatarLocation(id);
        return exists.test(avatar) ? avatar : null;
    }

    public static @Nullable ResourceLocation resolveNpcAvatar(@Nullable ResourceLocation id) {
        if (id == null) return null;
        Optional<ResourceLocation> cached = NPC_AVATAR_CACHE.get(id);
        if (cached != null) {
            return cached.orElse(null);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return null;
        }
        var resources = mc.getResourceManager();
        ResourceLocation resolved = resolveNpcAvatarCandidate(id, loc -> resources.getResource(loc).isPresent());
        NPC_AVATAR_CACHE.put(id, Optional.ofNullable(resolved));
        return resolved;
    }

    // 港区 NPC / 餐厅主厨高清 128×128 三视图头像绘制入口：优先直绘 textures/gui/npc_avatar/<id>.png，自定义数据包主厨缺失时回退 64×64 核心立绘/Slim 皮肤。
    public static boolean drawNpcAvatarOrListIcon(
            GuiGraphics g, @Nullable ResourceLocation id, int x, int y, int size, float brightness) {
        if (id == null || size <= 0) return false;
        ResourceLocation avatar = resolveNpcAvatar(id);
        if (avatar != null) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            boolean dimmed = brightness < 0.99F;
            if (dimmed) {
                RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
            }
            try {
                g.blit(avatar, x, y, size, size, 0.0F, 0.0F, 128, 128, 128, 128);
            } finally {
                if (dimmed) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                RenderSystem.disableBlend();
            }
            return true;
        }
        return drawShipListIcon(g, id, x, y, size, brightness);
    }

    // 列表小头像统一入口：优先直接复用包内 64×64 精绘核心立绘头像，避免低色占位 Slim 皮肤面部露出；无核心立绘时回退 Slim 面部裁切。
    public static boolean drawShipListIcon(GuiGraphics g, @Nullable ResourceLocation shipId, int x, int y, int size, float brightness) {
        if (shipId == null || size <= 0) return false;
        ResourceLocation portrait = resolveCorePortrait(shipId);
        if (portrait != null) {
            RenderSystem.enableBlend();
            boolean dimmed = brightness < 0.99F;
            if (dimmed) {
                RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
            }
            try {
                g.blit(portrait, x, y, size, size, 0.0F, 0.0F, 64, 64, 64, 64);
            } finally {
                if (dimmed) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                RenderSystem.disableBlend();
            }
            return true;
        }
        ResourceLocation skin = resolveShipSkin(shipId);
        if (skin != null) {
            drawShipFace(g, skin, x, y, size, brightness);
            return true;
        }
        return false;
    }
}
