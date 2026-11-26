package com.lex0v0.piranport.client;

import net.neoforged.neoforge.common.ModConfigSpec;

// 独立客户端显示配置（piranport-client.toml），仅在客户端加载，不影响专用服务器与战斗逻辑。
public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue RENDER_SELF_RIGGING;
    public static final ModConfigSpec.BooleanValue RENDER_OTHER_PLAYERS_RIGGING;
    public static final ModConfigSpec.BooleanValue RENDER_FIRST_PERSON_RIGGING;
    public static final ModConfigSpec.BooleanValue HIDE_CAPE_WHILE_TRANSFORMED;
    public static final ModConfigSpec.BooleanValue AUTO_ROTATE_SHIPYARD_PREVIEW;
    public static final ModConfigSpec.BooleanValue ENABLE_SHIPGIRL_BODY_MODEL;
    public static final ModConfigSpec.BooleanValue HIDE_ARMOR_ON_SHIPGIRL_BODY;

    static {
        BUILDER.comment("客户端舰装渲染与界面预览显示配置", "Client-side rigging rendering and GUI preview settings.")
                .translation("piranport.configuration.display")
                .push("display");
        RENDER_SELF_RIGGING = BUILDER
                .comment("是否在世界中渲染本人的背挂舰装模型（不影响 GUI 预览与战斗逻辑）",
                        "Render your own rigging model in world view (does not affect GUI previews or combat).")
                .translation("piranport.configuration.renderSelfRigging")
                .define("renderSelfRigging", true);
        RENDER_OTHER_PLAYERS_RIGGING = BUILDER
                .comment("是否渲染视野内其他玩家的背挂舰装模型",
                        "Render other players' back-mounted rigging models in view.")
                .translation("piranport.configuration.renderOtherPlayersRigging")
                .define("renderOtherPlayersRigging", true);
        RENDER_FIRST_PERSON_RIGGING = BUILDER
                .comment("第一人称视角是否渲染舰装侧翼与武器局部（受本人渲染总开关约束，可随时关闭）",
                        "Render side rigging arms and weapons in first-person view (requires renderSelfRigging).")
                .translation("piranport.configuration.renderFirstPersonRigging")
                .define("renderFirstPersonRigging", true);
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
        ENABLE_SHIPGIRL_BODY_MODEL = BUILDER
                .comment("当存在对应舰娘本体 3D 模型时，变身态是否替换为舰娘模型（关闭或无模型时保持原版玩家加背挂舰装）",
                        "Replace the player body with a 3D shipgirl model while transformed when available.")
                .translation("piranport.configuration.enableShipgirlBodyModel")
                .define("enableShipgirlBodyModel", true);
        HIDE_ARMOR_ON_SHIPGIRL_BODY = BUILDER
                .comment("启用舰娘本体 3D 模型时是否默认隐藏原版盔甲，避免原版方甲与舰娘造型穿模",
                        "Hide vanilla armor layers while displaying a 3D shipgirl body model to prevent clipping.")
                .translation("piranport.configuration.hideArmorOnShipgirlBody")
                .define("hideArmorOnShipgirlBody", true);
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {}
}
