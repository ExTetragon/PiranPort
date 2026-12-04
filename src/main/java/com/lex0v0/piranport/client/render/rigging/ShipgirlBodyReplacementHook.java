package com.lex0v0.piranport.client.render.rigging;

import org.jetbrains.annotations.Nullable;

// 未来舰娘本体 3D 模型替换扩展纯逻辑前置契约（实际渲染器实装前不订阅每帧 RenderPlayerEvent）。
public final class ShipgirlBodyReplacementHook {
    private ShipgirlBodyReplacementHook() {}

    // 纯逻辑前置判定：按「事件已取消礼让 -> 客户端开关 -> 变身可见 -> 角色资产就绪」顺序裁决，便于单测直接验证契约。
    public static @Nullable RiggingAssetRegistry.CharacterVisualDef resolveReadyCharacter(
            boolean alreadyCanceled,
            boolean featureEnabled,
            RiggingRenderState state,
            java.util.function.Predicate<net.minecraft.resources.ResourceLocation> geoAvailable) {
        if (alreadyCanceled || !featureEnabled || state == null || !state.visible() || state.shipId() == null) {
            return null;
        }
        RiggingAssetRegistry.CharacterVisualDef character = RiggingAssetRegistry.INSTANCE.resolveCharacter(state.shipId());
        if (character == null) {
            return null;
        }
        if (!geoAvailable.test(character.geoModel())) {
            RiggingAssetRegistry.INSTANCE.warnMissingAssetOnce(character.geoModel(), "character geo model");
            return null;
        }
        return character;
    }
}
