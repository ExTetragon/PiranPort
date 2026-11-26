package com.lex0v0.piranport.client;

import net.neoforged.neoforge.common.ModConfigSpec;

// 独立客户端显示配置（piranport-client.toml），仅在客户端加载，不影响专用服务器与战斗逻辑。
public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue RENDER_SELF_RIGGING;
    public static final ModConfigSpec.BooleanValue RENDER_OTHER_PLAYERS_RIGGING;
    public static final ModConfigSpec.BooleanValue HIDE_CAPE_WHILE_TRANSFORMED;
    public static final ModConfigSpec.BooleanValue AUTO_ROTATE_SHIPYARD_PREVIEW;

    static {
        BUILDER.comment("客户端舰装渲染与界面预览显示配置", "Client-side rigging rendering and GUI preview settings.")
                .translation("piranport.configuration.display")
                .push("display");
        RENDER_SELF_RIGGING = BUILDER
                .comment("是否在第三人称世界中渲染本人的背挂舰装模型（不影响 GUI 预览与战斗逻辑）",
                        "Render your own back-mounted rigging model in third-person view (does not affect GUI previews or combat).")
                .translation("piranport.configuration.renderSelfRigging")
                .define("renderSelfRigging", true);
        RENDER_OTHER_PLAYERS_RIGGING = BUILDER
                .comment("是否渲染视野内其他玩家的背挂舰装模型",
                        "Render other players' back-mounted rigging models in view.")
                .translation("piranport.configuration.renderOtherPlayersRigging")
                .define("renderOtherPlayersRigging", true);
        HIDE_CAPE_WHILE_TRANSFORMED = BUILDER
                .comment("玩家处于舰娘变身状态时是否隐藏原版披风，避免与背挂舰装穿模",
                        "Hide vanilla capes while transformed to prevent clipping with back-mounted rigging.")
                .translation("piranport.configuration.hideCapeWhileTransformed")
                .define("hideCapeWhileTransformed", false);
        AUTO_ROTATE_SHIPYARD_PREVIEW = BUILDER
                .comment("船坞界面预览选中舰船时是否自动匀速旋转展示；关闭后改为随鼠标转向",
                        "Automatically rotate the selected ship preview in the Shipyard screen; when disabled, follows the mouse cursor.")
                .translation("piranport.configuration.autoRotateShipyardPreview")
                .define("autoRotateShipyardPreview", true);
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {}
}
