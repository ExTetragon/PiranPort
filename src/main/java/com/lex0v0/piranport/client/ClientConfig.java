package com.lex0v0.piranport.client;

import com.lex0v0.piranport.client.gui.hud.HudAnchor;
import com.lex0v0.piranport.client.gui.hud.HudModuleId;
import java.util.EnumMap;
import java.util.Map;
import net.neoforged.neoforge.common.ModConfigSpec;

// 独立客户端显示配置（piranport-client.toml），仅在客户端加载，不影响专用服务器与战斗逻辑。
public final class ClientConfig {
    public record HudModuleConfig(
            ModConfigSpec.EnumValue<HudAnchor> anchor,
            ModConfigSpec.IntValue offsetX,
            ModConfigSpec.IntValue offsetY,
            ModConfigSpec.DoubleValue scale) {}

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<RiggingDisplayMode> RENDER_SELF_RIGGING;
    public static final ModConfigSpec.BooleanValue RENDER_OTHER_PLAYERS_RIGGING;
    public static final ModConfigSpec.EnumValue<RiggingDisplayMode> RENDER_FIRST_PERSON_RIGGING;
    public static final ModConfigSpec.BooleanValue HIDE_CAPE_WHILE_TRANSFORMED;
    public static final ModConfigSpec.BooleanValue AUTO_ROTATE_SHIPYARD_PREVIEW;
    public static final ModConfigSpec.BooleanValue ENABLE_SHIPGIRL_BODY_MODEL;
    public static final ModConfigSpec.BooleanValue HIDE_ARMOR_ON_SHIPGIRL_BODY;
    public static final ModConfigSpec.BooleanValue ENABLE_CONNECTED_TEXTURES;

    public static final ModConfigSpec.DoubleValue HUD_SCALE;
    public static final ModConfigSpec.BooleanValue HUD_SNAP_TO_GRID;
    public static final ModConfigSpec.BooleanValue HUD_AUTO_AVOID_BOSS_BAR;
    public static final ModConfigSpec.BooleanValue HUD_SHOW_CROSSHAIR_ARCS;
    public static final ModConfigSpec.BooleanValue HUD_SHOW_ZOOM_RANGEFINDER_SCALE;
    public static final ModConfigSpec.BooleanValue HUD_USE_BARE_ICONS;
    private static final Map<HudModuleId, HudModuleConfig> HUD_MODULES = new EnumMap<>(HudModuleId.class);
    public static final ModConfigSpec.DoubleValue FIRST_PERSON_RIGGING_OFFSET_X;
    public static final ModConfigSpec.DoubleValue FIRST_PERSON_RIGGING_OFFSET_Y;
    public static final ModConfigSpec.DoubleValue FIRST_PERSON_RIGGING_OFFSET_Z;
    public static final ModConfigSpec.DoubleValue FIRST_PERSON_RIGGING_SCALE;

    public static final ModConfigSpec.BooleanValue SHOW_SONAR_UNDERWATER_CONTACTS;
    public static final ModConfigSpec.BooleanValue SONAR_CONTACTS_REQUIRE_FIRE_CONTROL;
    public static final ModConfigSpec.BooleanValue SHOW_RADAR_SURFACE_CONTACTS;
    public static final ModConfigSpec.BooleanValue RADAR_CONTACTS_REQUIRE_FIRE_CONTROL;
    public static final ModConfigSpec.BooleanValue ENABLE_SONAR_UNDERWATER_FOG_RELAX;
    public static final ModConfigSpec.BooleanValue SHOW_MAWS_HUD_ALERT;
    public static final ModConfigSpec.BooleanValue SHOW_MK10_THREAT_HIGHLIGHT;
    public static final ModConfigSpec.BooleanValue SHOW_AIRCRAFT_STATUS_HUD;
    public static final ModConfigSpec.BooleanValue SHOW_TARGET_BEACON_VISUALS;
    public static final ModConfigSpec.BooleanValue SHOW_NEUTRAL_CONTACTS;
    public static final ModConfigSpec.BooleanValue SHOW_FRIENDLY_CONTACTS;
    public static final ModConfigSpec.BooleanValue SHOW_PASSIVE_WILDLIFE_CONTACTS;

    static {
        BUILDER.comment("客户端舰装渲染与界面预览显示配置", "Client-side rigging rendering and GUI preview settings.")
                .translation("piranport.configuration.display")
                .push("display");
        RENDER_SELF_RIGGING = BUILDER
                .comment("第三人称世界中本人背挂舰装模型的显示模式（OFF=关闭，COMBAT_ONLY=仅作战态，ALWAYS=始终；不影响舰娘本体与 GUI 预览）",
                        "Third-person display mode for your own back-mounted rigging (OFF, COMBAT_ONLY, ALWAYS; does not affect shipgirl body or GUI previews).")
                .translation("piranport.configuration.renderSelfRigging")
                .defineEnum("renderSelfRigging", RiggingDisplayMode.ALWAYS);
        RENDER_OTHER_PLAYERS_RIGGING = BUILDER
                .comment("是否渲染视野内其他玩家的背挂舰装模型",
                        "Render other players' back-mounted rigging models in view.")
                .translation("piranport.configuration.renderOtherPlayersRigging")
                .define("renderOtherPlayersRigging", true);
        RENDER_FIRST_PERSON_RIGGING = BUILDER
                .comment("第一人称视角舰装侧翼与武器局部的显示模式（OFF=关闭，COMBAT_ONLY=仅作战态，ALWAYS=始终；与第三人称独立生效）",
                        "First-person display mode for side rigging arms and weapons (OFF, COMBAT_ONLY, ALWAYS; independent of third-person setting).")
                .translation("piranport.configuration.renderFirstPersonRigging")
                .defineEnum("renderFirstPersonRigging", RiggingDisplayMode.ALWAYS);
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
                .comment("变身态是否切换为当前舰装核心对应的舰娘 Slim 皮肤（支持资源包热替换与未来 3D 本体模型；关闭或无皮肤时回退原外观）",
                        "Switch transformed players to their equipped core's Slim shipgirl skin (supports resource-pack hot reload and future 3D body models).")
                .translation("piranport.configuration.enableShipgirlBodyModel")
                .define("enableShipgirlBodyModel", true);
        HIDE_ARMOR_ON_SHIPGIRL_BODY = BUILDER
                .comment("处于舰娘皮肤或本体外观时是否默认隐藏原版盔甲，避免原版方甲遮挡舰娘造型",
                        "Hide vanilla armor layers while displaying a shipgirl skin or body model to prevent clipping.")
                .translation("piranport.configuration.hideArmorOnShipgirlBody")
                .define("hideArmorOnShipgirlBody", true);
        ENABLE_CONNECTED_TEXTURES = BUILDER
                .comment("是否启用建筑方块原生连接材质（CTM，纯客户端渲染，零外部前置；关闭后即时回退单块独立贴图）",
                        "Enable built-in client-side Connected Textures (CTM) for architectural blocks without external mods.")
                .translation("piranport.configuration.enableConnectedTextures")
                .define("enableConnectedTextures", true);

        BUILDER.comment("战斗 HUD 模块布局与视域样式配置（准星与世界投影框标固定贴合视域，可在 HUD 布局界面实时拖拽）",
                        "Client-side combat HUD layout and indicator preferences (crosshair/world markers remain view-locked).")
                .translation("piranport.configuration.hud")
                .push("hud");
        HUD_SCALE = BUILDER
                .comment("战斗 HUD 全局缩放总倍率（与各模块独立缩放相乘）",
                        "Global scale multiplier applied to all draggable combat HUD modules.")
                .translation("piranport.configuration.hudScale")
                .defineInRange("hudScale", 1.0, 0.5, 2.0);
        HUD_SNAP_TO_GRID = BUILDER
                .comment("HUD 布局编辑器是否启用 4px 网格、边距与屏幕中线磁吸",
                        "Snap HUD modules to the 4px grid, margins, and center guides in the layout editor.")
                .translation("piranport.configuration.hudSnapToGrid")
                .define("snapToGrid", true);
        HUD_AUTO_AVOID_BOSS_BAR = BUILDER
                .comment("顶部锚定的锁定目标条与紧急告警区是否自动下移避让活跃 Boss 血条",
                        "Automatically shift top-anchored lock bar and alert banner below active Boss health bars.")
                .translation("piranport.configuration.hudAutoAvoidBossBar")
                .define("autoAvoidBossBar", true);
        HUD_SHOW_CROSSHAIR_ARCS = BUILDER
                .comment("作战态是否在准星左右两侧绘制极细装填进度与锁定收敛微弧",
                        "Show slim reload and lock-convergence micro-arcs flanking the crosshair in combat mode.")
                .translation("piranport.configuration.hudShowCrosshairArcs")
                .define("showCrosshairArcs", true);
        HUD_SHOW_ZOOM_RANGEFINDER_SCALE = BUILDER
                .comment("作战态右键瞄准放大时是否显示轻量水平光学分划刻尺",
                        "Show the translucent horizontal optical mil-scale while zooming in combat mode.")
                .translation("piranport.configuration.hudShowZoomRangefinderScale")
                .define("showZoomRangefinderScale", true);
        HUD_USE_BARE_ICONS = BUILDER
                .comment("战斗 HUD 武装槽与战术轮盘中的装备/弹药是否显示无稀有度底板的通透裸图",
                        "Render bare equipment and ammo icons without rarity slot plates in the combat HUD and tactical wheel.")
                .translation("piranport.configuration.hudUseBareIcons")
                .define("useBareHudIcons", true);
        for (HudModuleId id : HudModuleId.values()) {
            String key = id.configKey();
            BUILDER.translation(id.translationKey()).push(key);
            var anchor = BUILDER
                    .translation("piranport.configuration.hudModule.anchor")
                    .defineEnum("anchor", id.defaultAnchor());
            var offsetX = BUILDER
                    .translation("piranport.configuration.hudModule.offsetX")
                    .defineInRange("offsetX", id.defaultOffsetX(), -HudAnchor.MAX_OFFSET, HudAnchor.MAX_OFFSET);
            var offsetY = BUILDER
                    .translation("piranport.configuration.hudModule.offsetY")
                    .defineInRange("offsetY", id.defaultOffsetY(), -HudAnchor.MAX_OFFSET, HudAnchor.MAX_OFFSET);
            var scale = BUILDER
                    .translation("piranport.configuration.hudModule.scale")
                    .defineInRange("scale", id.defaultScale(), HudModuleId.MIN_SCALE, HudModuleId.MAX_SCALE);
            HUD_MODULES.put(id, new HudModuleConfig(anchor, offsetX, offsetY, scale));
            BUILDER.pop();
        }
        BUILDER.pop();

        BUILDER.comment("第一人称舰装侧翼显示位置与缩放微调（叠加在 visuals.json 基准之上）",
                        "First-person rigging wing position and scale offsets applied on top of visuals.json.")
                .translation("piranport.configuration.first_person")
                .push("first_person");
        FIRST_PERSON_RIGGING_OFFSET_X = BUILDER
                .comment("第一人称舰装 X 轴微调（方块单位）", "First-person rigging X offset (blocks).")
                .translation("piranport.configuration.firstPersonRiggingOffsetX")
                .defineInRange("firstPersonRiggingOffsetX", 0.0, -0.8, 0.8);
        FIRST_PERSON_RIGGING_OFFSET_Y = BUILDER
                .comment("第一人称舰装 Y 轴微调（方块单位）", "First-person rigging Y offset (blocks).")
                .translation("piranport.configuration.firstPersonRiggingOffsetY")
                .defineInRange("firstPersonRiggingOffsetY", 0.0, -0.8, 0.8);
        FIRST_PERSON_RIGGING_OFFSET_Z = BUILDER
                .comment("第一人称舰装 Z 轴微调（方块单位）", "First-person rigging Z offset (blocks).")
                .translation("piranport.configuration.firstPersonRiggingOffsetZ")
                .defineInRange("firstPersonRiggingOffsetZ", 0.0, -0.8, 0.8);
        FIRST_PERSON_RIGGING_SCALE = BUILDER
                .comment("第一人称舰装额外缩放倍率", "First-person rigging scale multiplier.")
                .translation("piranport.configuration.firstPersonRiggingScale")
                .defineInRange("firstPersonRiggingScale", 1.0, 0.4, 1.6);
        BUILDER.pop();
        BUILDER.pop();

        BUILDER.comment("客户端传感器感知呈现与水下声呐显示配置（仅影响客户端渲染，不影响服务端探测与装备损耗）",
                        "Client-side sensor perception HUD and underwater sonar display settings (rendering only).")
                .translation("piranport.configuration.perception")
                .push("perception");
        SHOW_SONAR_UNDERWATER_CONTACTS = BUILDER
                .comment("装备有效声呐时，是否在 HUD 上绘制水下敌对目标的四角探测框标",
                        "Render underwater contact corner brackets on the HUD when an operational sonar is equipped.")
                .translation("piranport.configuration.showSonarUnderwaterContacts")
                .define("showSonarUnderwaterContacts", true);
        SONAR_CONTACTS_REQUIRE_FIRE_CONTROL = BUILDER
                .comment("是否限制声呐水下框标仅在作战态显示（默认关闭，即变身态即可显示水下框标）",
                        "Restrict sonar underwater contact brackets to combat mode only (default false: shown while transformed).")
                .translation("piranport.configuration.sonarContactsRequireFireControl")
                .define("sonarContactsRequireFireControl", false);
        SHOW_RADAR_SURFACE_CONTACTS = BUILDER
                .comment("装备有效雷达时，是否在 HUD 上绘制水上敌对目标的四角探测框标",
                        "Render surface contact corner brackets on the HUD when an operational radar is equipped.")
                .translation("piranport.configuration.showRadarSurfaceContacts")
                .define("showRadarSurfaceContacts", true);
        RADAR_CONTACTS_REQUIRE_FIRE_CONTROL = BUILDER
                .comment("是否限制雷达水上框标仅在作战态显示（默认开启，避免日常航行满屏框标）",
                        "Restrict radar surface contact brackets to combat mode only (default true).")
                .translation("piranport.configuration.radarContactsRequireFireControl")
                .define("radarContactsRequireFireControl", true);
        ENABLE_SONAR_UNDERWATER_FOG_RELAX = BUILDER
                .comment("装备有效先进型声呐且在水下时，是否在无光影环境下放宽水下雾距作为视觉增强",
                        "Relax underwater fog distance when an operational sonar is equipped (visual enhancement without shaders).")
                .translation("piranport.configuration.enableSonarUnderwaterFogRelax")
                .define("enableSonarUnderwaterFogRelax", true);
        SHOW_MAWS_HUD_ALERT = BUILDER
                .comment("是否在 HUD 绘制来袭导弹逼近告警条（仅影响客户端提示，不影响服务端计算）",
                        "Render the Missile Approach Warning (MAWS) alert banner on HUD (client rendering only).")
                .translation("piranport.configuration.showMawsHudAlert")
                .define("showMawsHudAlert", true);
        SHOW_MK10_THREAT_HIGHLIGHT = BUILDER
                .comment("选中 MK-10 导弹槽时，是否在 HUD 标出可主动拦截的高威胁空中目标框标",
                        "Highlight the highest-priority valid aerial threat when MK-10 launcher slot is selected.")
                .translation("piranport.configuration.showMk10ThreatHighlight")
                .define("showMk10ThreatHighlight", true);
        SHOW_AIRCRAFT_STATUS_HUD = BUILDER
                .comment("是否在 HUD 显示舰载机在空模式、状态与余油指示（仅影响客户端呈现）",
                        "Render deployed aircraft mode, status, and fuel indicators on HUD (client rendering only).")
                .translation("piranport.configuration.showAircraftStatusHud")
                .define("showAircraftStatusHud", true);
        SHOW_TARGET_BEACON_VISUALS = BUILDER
                .comment("是否显示演习靶场信标的垂直光柱及演习靶体的发光轮廓高亮（仅影响客户端视觉，不影响服务端判伤）",
                        "Render the vertical beam on Exercise Target Beacons and glowing outlines on target dummies (client visual only).")
                .translation("piranport.configuration.showTargetBeaconVisuals")
                .define("showTargetBeaconVisuals", true);
        SHOW_NEUTRAL_CONTACTS = BUILDER
                .comment("是否在传感器 HUD 上以琥珀色 IFF 标识显示中立生物及第三方非 Enemy 未知生物（零磨损、不占敌对席位）",
                        "Render amber IFF markers on HUD for neutral mobs and non-Enemy third-party creatures (zero sensor wear).")
                .translation("piranport.configuration.showNeutralContacts")
                .define("showNeutralContacts", true);
        SHOW_FRIENDLY_CONTACTS = BUILDER
                .comment("是否在传感器 HUD 上以青绿色 IFF 标识显示友方 NPC、村民、宠物与队友（零磨损、不占敌对席位）",
                        "Render cyan-green IFF markers on HUD for friendly NPCs, villagers, pets, and allies (zero sensor wear).")
                .translation("piranport.configuration.showFriendlyContacts")
                .define("showFriendlyContacts", true);
        SHOW_PASSIVE_WILDLIFE_CONTACTS = BUILDER
                .comment("是否在传感器 HUD 上以淡灰色 IFF 小标显示野生动物与鱼群；默认关闭，整合包寻兽时可一键开启（零磨损）",
                        "Render muted-gray IFF markers on HUD for passive wildlife and fish (disabled by default, zero sensor wear).")
                .translation("piranport.configuration.showPassiveWildlifeContacts")
                .define("showPassiveWildlifeContacts", false);
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    public static HudModuleConfig hudModule(HudModuleId id) {
        return HUD_MODULES.get(id);
    }

    private ClientConfig() {}
}
