package com.lex0v0.piranport.content.advancement;

import com.lex0v0.piranport.PiranPort;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// 仅保存 ID。数据包重载后从当前服务端查询进度，缺失或改名的条件不会影响业务结算。
public final class ModAdvancements {
    public static final ResourceLocation ACE_CORE = id("combat/ace_core");
    public static final ResourceLocation AIR_DEFENSE_ACE = id("combat/air_defense_ace");
    public static final ResourceLocation AIR_SORTIE = id("combat/air_sortie");
    public static final ResourceLocation DAMAGE_CONTROL_SAVE = id("combat/damage_control_save");
    public static final ResourceLocation FIRST_TRANSFORM = id("combat/first_transform");
    public static final ResourceLocation MISSILE_STRIKE = id("combat/missile_strike");
    public static final ResourceLocation TORPEDO_FLOOD = id("combat/torpedo_flood");
    public static final ResourceLocation ABYSSAL_SEA_CAMPAIGN = id("exploration/abyssal_sea_campaign");
    public static final ResourceLocation ALL_CAMPAIGN_MODES = id("exploration/all_campaign_modes");
    public static final ResourceLocation BIND_HOMING_BUOY = id("exploration/bind_homing_buoy");
    public static final ResourceLocation DECISIVE_COUNTER_BREAK = id("exploration/decisive_counter_break");
    public static final ResourceLocation DECISIVE_UNWEAKENED_CLEAR = id("exploration/decisive_unweakened_clear");
    public static final ResourceLocation DEFEAT_ALL_DAMES = id("exploration/defeat_all_dames");
    public static final ResourceLocation DESTROY_SUB_ISLAND = id("exploration/destroy_sub_island");
    public static final ResourceLocation FIRST_DECISIVE_VICTORY = id("exploration/first_decisive_victory");
    public static final ResourceLocation FIRST_EXPEDITION = id("exploration/first_expedition");
    public static final ResourceLocation FIRST_SEA_CAMPAIGN = id("exploration/first_sea_campaign");
    public static final ResourceLocation OMINOUS_SEA_CAMPAIGN = id("exploration/ominous_sea_campaign");
    public static final ResourceLocation ACADEMY_GRADUATE = id("harbor/academy_graduate");
    public static final ResourceLocation ACADEMY_MASTER = id("harbor/academy_master");
    public static final ResourceLocation ADMIRALTY_TERMINAL = id("harbor/admiralty_terminal");
    public static final ResourceLocation ENGINEERING_ALL_MAX = id("harbor/engineering_all_max");
    public static final ResourceLocation ENGINEERING_FIRST = id("harbor/engineering_first");
    public static final ResourceLocation LAND_NAVIGATION = id("harbor/land_navigation");
    public static final ResourceLocation RIFT_EXPEDITION = id("harbor/rift_expedition");
    public static final ResourceLocation CAPITAL_SHIP_BUILT = id("industry/capital_ship_built");
    public static final ResourceLocation FIRST_SHIP_BUILT = id("industry/first_ship_built");

    private ModAdvancements() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public static void award(ServerPlayer player, ResourceLocation id, String criterion) {
        var holder = player.server.getAdvancements().get(id);
        if (holder != null && holder.value().criteria().containsKey(criterion)) {
            player.getAdvancements().award(holder, criterion);
        }
    }

    // 单条件进度沿用旧存档中的条件名，避免误将累计挑战一次点满。
    public static void grant(ServerPlayer player, ResourceLocation id) {
        var holder = player.server.getAdvancements().get(id);
        if (holder != null && holder.value().criteria().size() == 1) {
            player.getAdvancements().award(holder, holder.value().criteria().keySet().iterator().next());
        }
    }
}
