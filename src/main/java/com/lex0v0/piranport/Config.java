package com.lex0v0.piranport;

import com.lex0v0.piranport.domain.abyssal.AbyssalPatrolState.Mode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.campaign.CampaignRewardMath;
import com.lex0v0.piranport.domain.world.StructureDensityMath;
import net.neoforged.neoforge.common.ModConfigSpec;

// 集中定义可在模组配置界面按分组调整的公共选项。
public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING;
    public static final ModConfigSpec.IntValue FUEL_BARREL_CAPACITY;
    public static final ModConfigSpec.BooleanValue FUEL_BARREL_AXIAL_CONNECTION;
    public static final ModConfigSpec.IntValue MAX_ADMIRALTIES_PER_PLAYER;
    public static final ModConfigSpec.BooleanValue RESTRICT_LOGISTICS_TO_OWNER;
    public static final ModConfigSpec.BooleanValue ENABLE_ADMIRALTY_CHUNK_LOADING;
    public static final ModConfigSpec.IntValue MAX_CHUNK_LOADED_HARBORS_PER_PLAYER;
    public static final ModConfigSpec.BooleanValue ALLOW_CORE_RIGHT_CLICK_OPEN;
    public static final ModConfigSpec.IntValue TRANSFORM_COOLDOWN_SECONDS;
    public static final ModConfigSpec.IntValue MIN_TRANSFORM_FUEL_MB;
    public static final ModConfigSpec.IntValue HOT_SWAP_WARMUP_SECONDS;
    public static final ModConfigSpec.IntValue AIRCRAFT_REFUEL_RESERVE_SECONDS;
    public static final ModConfigSpec.IntValue SUBMARINE_MAX_DIVE_SECONDS;
    public static final ModConfigSpec.IntValue LARGE_IDLE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue LARGE_CRUISE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue LARGE_SPRINT_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue MEDIUM_IDLE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue MEDIUM_CRUISE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue MEDIUM_SPRINT_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue SMALL_IDLE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue SMALL_CRUISE_FUEL_PER_SECOND;
    public static final ModConfigSpec.IntValue SMALL_SPRINT_FUEL_PER_SECOND;
    public static final ModConfigSpec.BooleanValue RETAIN_BROKEN_EQUIPMENT;
    public static final ModConfigSpec.BooleanValue ALLOW_AUTO_QUICK_REPAIR_FROM_INVENTORY_AND_CARGO;
    public static final ModConfigSpec.BooleanValue ALLOW_MANUAL_QUICK_REPAIR;
    public static final ModConfigSpec.IntValue QUICK_REPAIR_COOLDOWN_TICKS;
    public static final ModConfigSpec.BooleanValue ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY;
    public static final ModConfigSpec.BooleanValue ALLOW_DAMAGE_CONTROL_WHEN_UNTRANSFORMED;
    public static final ModConfigSpec.BooleanValue ALLOW_QUICK_REPAIR_IMMEDIATE_FLOODING_CLEAR;
    public static final ModConfigSpec.BooleanValue SHELL_TERRAIN_DESTRUCTION;
    public static final ModConfigSpec.DoubleValue PVP_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.IntValue FLOODING_DURATION_SECONDS;
    public static final ModConfigSpec.BooleanValue ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION;
    public static final ModConfigSpec.BooleanValue ENABLE_MAWS_WARNING;
    public static final ModConfigSpec.IntValue MK10_AUTO_GUARD_COOLDOWN_TICKS;
    public static final ModConfigSpec.DoubleValue PLAYER_NAVAL_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue NON_NAVAL_TARGET_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue ABYSSAL_HEALTH_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ENABLE_ABYSSAL_EPF_PIERCE;
    public static final ModConfigSpec.BooleanValue ENABLE_NAVAL_WEATHER_MODIFIERS;
    public static final ModConfigSpec.BooleanValue ENABLE_HOSTILE_HE_IGNITION;
    public static final ModConfigSpec.BooleanValue ENABLE_ABYSSAL_NATURAL_SPAWN;
    public static final ModConfigSpec.EnumValue<Mode> STRUCTURE_RESPAWN_MODE;
    public static final ModConfigSpec.DoubleValue ABYSSAL_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.EnumValue<AbyssalFriendlyFireMode> ABYSSAL_FRIENDLY_FIRE_MODE;
    public static final ModConfigSpec.DoubleValue ABYSSAL_FRIENDLY_FIRE_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ENABLE_ABYSSAL_DIMENSION_NATURAL_SPAWN;
    public static final ModConfigSpec.DoubleValue ABYSSAL_DIMENSION_PATROL_SQUAD_CHANCE;
    public static final ModConfigSpec.IntValue ABYSSAL_DIMENSION_MAX_NEARBY_HOSTILES;
    public static final ModConfigSpec.IntValue CAMPAIGN_SITE_COOLDOWN_SECONDS;
    public static final ModConfigSpec.DoubleValue PORTAL_RUIN_DENSITY;
    public static final ModConfigSpec.DoubleValue SUPPLY_STATION_DENSITY;
    public static final ModConfigSpec.DoubleValue OUTPOST_DENSITY;
    public static final ModConfigSpec.DoubleValue ABYSSAL_BASE_DENSITY;
    public static final ModConfigSpec.DoubleValue OVERWORLD_CAMPAIGN_SITE_DENSITY;
    public static final ModConfigSpec.DoubleValue ABYSSAL_WILL_CAMPAIGN_SITE_DENSITY;
    public static final ModConfigSpec.DoubleValue DECISIVE_MAIN_ISLAND_DENSITY;
    public static final ModConfigSpec.BooleanValue GIVE_STARTER_SHIP_PACK;
    public static final ModConfigSpec.BooleanValue GIVE_HARBOR_MANUAL_ON_JOIN;
    public static final ModConfigSpec.IntValue NPC_DAILY_CYCLE_DAYS;
    public static final ModConfigSpec.IntValue NPC_WEEKLY_CYCLE_DAYS;
    public static final ModConfigSpec.IntValue NPC_RESPAWN_COOLDOWN_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_CORE_LOOT_DROPS;

    static {
        // 通用与调试分组。
        BUILDER.comment("通用与调试配置", "General and debugging settings.")
                .translation("piranport.configuration.general")
                .push("general");
        DEBUG_LOGGING = BUILDER
                .comment("是否输出本模组的额外调试日志；记录实际状态变化，高频操作每5秒汇总，不影响其他模组日志级别",
                        "Enable additional PiranPort debug logs for actual state changes, with frequent operations summarized every 5 seconds. Other mods' logging levels are unchanged.")
                .translation("piranport.configuration.debugLogging")
                .define("debugLogging", false);
        BUILDER.pop();

        // 后勤与军工分组。
        BUILDER.comment("后勤与军工设施配置", "Logistics and manufacturing facility settings.")
                .translation("piranport.configuration.logistics")
                .push("logistics");
        FUEL_BARREL_CAPACITY = BUILDER
                .comment("单个燃料桶的容量（mB）；降容保留已有超额流体，双桶容量为此值的两倍",
                        "Capacity of one fuel barrel in mB. Lowering the capacity preserves any existing excess fluid; a connected pair has twice this capacity.")
                .translation("piranport.configuration.fuelBarrelCapacity")
                .defineInRange("fuelBarrelCapacity", 16_000, 1, Integer.MAX_VALUE / 2);
        FUEL_BARREL_AXIAL_CONNECTION = BUILDER
                .comment("是否允许新放置的燃料桶轴向连接；放置时记录，已有桶不受开关变化影响",
                        "Allow newly placed fuel barrels to connect along their axis. This setting is recorded on placement; changing it does not affect existing barrels.")
                .translation("piranport.configuration.fuelBarrelAxialConnection")
                .define("fuelBarrelAxialConnection", true);
        MAX_ADMIRALTIES_PER_PLAYER = BUILDER
                .comment("每名玩家在主世界同时允许持有的在册提督府数量上限（0 为不限，默认 1，创造模式豁免）",
                        "Maximum registered Overworld Admiralties owned per player (0 = unlimited, default 1, creative exempt).")
                .translation("piranport.configuration.maxAdmiraltiesPerPlayer")
                .defineInRange("maxAdmiraltiesPerPlayer", 1, 0, 16);
        RESTRICT_LOGISTICS_TO_OWNER = BUILDER
                .comment("开启后仅提督府所有者本人可绑定/解绑外部容器；默认关闭（持同港终端且 8 格内即可操作，适合好友联机）",
                        "If enabled, only the Admiralty owner may bind/unbind external containers; default false (any player within 8 blocks holding a linked terminal may edit).")
                .translation("piranport.configuration.restrictLogisticsToOwner")
                .define("restrictLogisticsToOwner", false);
        ENABLE_ADMIRALTY_CHUNK_LOADING = BUILDER
                .comment("是否允许港主在提督府或提督终端中开启港区受控区块常载（仅港主在线时生效，仅覆盖提督府半径内区块）；默认开启",
                        "Allow harbor owners to toggle controlled chunk loading for their Admiralty radius while online. Enabled by default.")
                .translation("piranport.configuration.enableAdmiraltyChunkLoading")
                .define("enableAdmiraltyChunkLoading", true);
        MAX_CHUNK_LOADED_HARBORS_PER_PLAYER = BUILDER
                .comment("每名港主同时允许激活受控区块常载的提督府数量上限（默认 1，范围 1–4）",
                        "Maximum number of chunk-loaded Admiralties active simultaneously per harbor owner (default 1, range 1-4).")
                .translation("piranport.configuration.maxChunkLoadedHarborsPerPlayer")
                .defineInRange("maxChunkLoadedHarborsPerPlayer", 1, 1, 4);
        BUILDER.pop();

        // 舰装与变身分组。
        BUILDER.comment("舰装界面、变身冷却、热换装与舰载机自动补油配置", "Rigging screen, transformation, hot-swap warmup, and aircraft refueling settings.")
                .translation("piranport.configuration.rigging")
                .push("rigging");
        ALLOW_CORE_RIGHT_CLICK_OPEN = BUILDER
                .comment("是否允许非潜行状态下手持舰装核心右键空气打开当前玩家的舰装界面；默认关闭，避免误触",
                        "Allow opening the player's rigging screen by right-clicking air while holding a rigging core without sneaking. Disabled by default.")
                .translation("piranport.configuration.allowCoreRightClickOpen")
                .define("allowCoreRightClickOpen", false);
        TRANSFORM_COOLDOWN_SECONDS = BUILDER
                .comment("舰娘变身与解除变身的双向冷却时长（秒）；0 表示关闭冷却",
                        "Cooldown duration in seconds applied when entering or exiting shipgirl form; 0 disables cooldown.")
                .translation("piranport.configuration.transformCooldownSeconds")
                .defineInRange("transformCooldownSeconds", 10, 0, 3600);
        MIN_TRANSFORM_FUEL_MB = BUILDER
                .comment("生存或冒险模式进入舰娘状态所需的最小核心燃油量（mB）",
                        "Minimum core fuel in mB required to enter shipgirl form in Survival or Adventure mode.")
                .translation("piranport.configuration.minTransformFuelMb")
                .defineInRange("minTransformFuelMb", 100, 0, 64_000);
        HOT_SWAP_WARMUP_SECONDS = BUILDER
                .comment("变身期间更换武器或设备后，新件生效前的预热时长（秒）",
                        "Warmup delay in seconds before a newly swapped weapon or equipment takes effect while transformed.")
                .translation("piranport.configuration.hotSwapWarmupSeconds")
                .defineInRange("hotSwapWarmupSeconds", 4, 0, 60);
        AIRCRAFT_REFUEL_RESERVE_SECONDS = BUILDER
                .comment("变身态自动为舰载机补油时，为核心预留的巡航续航保底时长（秒）；核心油量低于该保底线时暂停给飞机补油",
                        "Seconds of cruise fuel reserved in the core during automatic aircraft refueling; refueling pauses when core fuel drops to or below this reserve.")
                .translation("piranport.configuration.aircraftRefuelReserveSeconds")
                .defineInRange("aircraftRefuelReserveSeconds", 60, 0, 3600);
        SUBMARINE_MAX_DIVE_SECONDS = BUILDER
                .comment("潜艇变身态的最大独立潜航时长（秒）；眼部露出水面按 4 倍速率回充",
                        "Maximum independent dive duration in seconds for transformed submarines; recharges at 4x rate while eyes are above water.")
                .translation("piranport.configuration.submarineMaxDiveSeconds")
                .defineInRange("submarineMaxDiveSeconds", 120, 30, 600);

        // 舰娘三船型×三档位耗油子分组。
        BUILDER.comment("大/中/小型船在待机、水面巡航、水面冲刺三档下的每秒耗油率（mB/秒）",
                        "Fuel consumption rates per second (mB/s) for large, medium, and small ships across idle, water cruise, and water sprint.")
                .translation("piranport.configuration.fuel_rates")
                .push("fuel_rates");
        LARGE_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("大型船舰娘状态待机耗油率（mB/秒）", "Idle fuel consumption rate for large ships while transformed (mB/s).")
                .translation("piranport.configuration.largeIdleFuelPerSecond")
                .defineInRange("largeIdleFuelPerSecond", 8, 0, 1000);
        LARGE_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("大型船舰娘状态水面巡航耗油率（mB/秒）", "Water cruise fuel consumption rate for large ships while transformed (mB/s).")
                .translation("piranport.configuration.largeCruiseFuelPerSecond")
                .defineInRange("largeCruiseFuelPerSecond", 16, 0, 1000);
        LARGE_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("大型船舰娘状态水面冲刺耗油率（mB/秒）", "Water sprint fuel consumption rate for large ships while transformed (mB/s).")
                .translation("piranport.configuration.largeSprintFuelPerSecond")
                .defineInRange("largeSprintFuelPerSecond", 24, 0, 1000);
        MEDIUM_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("中型船舰娘状态待机耗油率（mB/秒）", "Idle fuel consumption rate for medium ships while transformed (mB/s).")
                .translation("piranport.configuration.mediumIdleFuelPerSecond")
                .defineInRange("mediumIdleFuelPerSecond", 6, 0, 1000);
        MEDIUM_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("中型船舰娘状态水面巡航耗油率（mB/秒）", "Water cruise fuel consumption rate for medium ships while transformed (mB/s).")
                .translation("piranport.configuration.mediumCruiseFuelPerSecond")
                .defineInRange("mediumCruiseFuelPerSecond", 12, 0, 1000);
        MEDIUM_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("中型船舰娘状态水面冲刺耗油率（mB/秒）", "Water sprint fuel consumption rate for medium ships while transformed (mB/s).")
                .translation("piranport.configuration.mediumSprintFuelPerSecond")
                .defineInRange("mediumSprintFuelPerSecond", 18, 0, 1000);
        SMALL_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("小型船舰娘状态待机耗油率（mB/秒）", "Idle fuel consumption rate for small ships while transformed (mB/s).")
                .translation("piranport.configuration.smallIdleFuelPerSecond")
                .defineInRange("smallIdleFuelPerSecond", 4, 0, 1000);
        SMALL_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("小型船舰娘状态水面巡航耗油率（mB/秒）", "Water cruise fuel consumption rate for small ships while transformed (mB/s).")
                .translation("piranport.configuration.smallCruiseFuelPerSecond")
                .defineInRange("smallCruiseFuelPerSecond", 8, 0, 1000);
        SMALL_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("小型船舰娘状态水面冲刺耗油率（mB/秒）", "Water sprint fuel consumption rate for small ships while transformed (mB/s).")
                .translation("piranport.configuration.smallSprintFuelPerSecond")
                .defineInRange("smallSprintFuelPerSecond", 12, 0, 1000);
        BUILDER.pop();
        BUILDER.pop();

        // 装备与消耗品分组。
        BUILDER.comment("装备耐久与快修/损管消耗品配置", "Equipment durability and consumable item settings.")
                .translation("piranport.configuration.equipment")
                .push("equipment");
        RETAIN_BROKEN_EQUIPMENT = BUILDER
                .comment("是否保留耐久归零的损坏装备；仅影响后续耗损结算，不追溯删除已有损坏件",
                        "Keep equipment when its durability reaches zero. Only future wear is affected; existing broken items are not removed retroactively.")
                .translation("piranport.configuration.retainBrokenEquipment")
                .define("retainBrokenEquipment", true);
        ALLOW_AUTO_QUICK_REPAIR_FROM_INVENTORY_AND_CARGO = BUILDER
                .comment("变身态自动快修时，除核心设备栏外是否允许顺延消耗舰船仓库与玩家背包中的快修；默认开启",
                        "Allow automatic quick repair while transformed to also consume quick repair tools from ship cargo and player inventory after equipment slots. Enabled by default.")
                .translation("piranport.configuration.allowAutoQuickRepairFromInventoryAndCargo")
                .define("allowAutoQuickRepairFromInventoryAndCargo", true);
        ALLOW_MANUAL_QUICK_REPAIR = BUILDER
                .comment("是否允许玩家手动手持快修右键瞬时回血（不限是否变身态，满血且未着火禁止使用）；默认开启",
                        "Allow players to manually right-click quick repair tools for instant healing regardless of transformed state (blocked when full health and not burning). Enabled by default.")
                .translation("piranport.configuration.allowManualQuickRepair")
                .define("allowManualQuickRepair", true);
        QUICK_REPAIR_COOLDOWN_TICKS = BUILDER
                .comment("快修的手动与自动共享冷却时长（tick，20 tick = 1 秒）；默认 40 tick（2 秒）",
                        "Shared cooldown in ticks for both automatic and manual quick repair (20 ticks = 1 second). Default is 40 ticks (2 seconds).")
                .translation("piranport.configuration.quickRepairCooldownTicks")
                .defineInRange("quickRepairCooldownTicks", 40, 10, 600);
        ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY = BUILDER
                .comment("变身态除核心设备栏外是否允许顺延消耗舰船仓库与玩家背包中的损管；非变身态触发亦须开启此项；默认开启",
                        "Allow damage control consumption from ship cargo and player inventory after equipment slots while transformed. Also required for untransformed damage control. Enabled by default.")
                .translation("piranport.configuration.allowDamageControlFromPlayerInventory")
                .define("allowDamageControlFromPlayerInventory", true);
        ALLOW_DAMAGE_CONTROL_WHEN_UNTRANSFORMED = BUILDER
                .comment("是否允许非变身态触发损管免死；须与允许背包损管开关同时开启，且仅消耗玩家原版背包",
                        "Allow damage control to trigger while untransformed; requires allowDamageControlFromPlayerInventory and only consumes from the player's vanilla inventory.")
                .translation("piranport.configuration.allowDamageControlWhenUntransformed")
                .define("allowDamageControlWhenUntransformed", false);
        ALLOW_QUICK_REPAIR_IMMEDIATE_FLOODING_CLEAR = BUILDER
                .comment("是否允许进水后立即消耗快修消除进水状态；默认关闭（须至少进水 6 秒后吃快修才可清除）",
                        "Allow quick repair tools to clear flooding immediately; disabled by default (requires at least 6 seconds of flooding before quick repair clears it).")
                .translation("piranport.configuration.allowQuickRepairImmediateFloodingClear")
                .define("allowQuickRepairImmediateFloodingClear", false);
        BUILDER.pop();

        // 火炮与海战战斗分组。
        BUILDER.comment("火炮、鱼雷、深弹与副炮战斗配置", "Naval artillery, torpedo, depth charge, and secondary auto-defense combat settings.")
                .translation("piranport.configuration.combat")
                .push("combat");
        SHELL_TERRAIN_DESTRUCTION = BUILDER
                .comment("允许玩家和深海的高爆弹、航弹爆炸破块，穿甲弹沿弹道破块，鱼雷和深弹仅在水下撞块时破坏地形。反舰导弹单独设置，默认关闭。",
                        "Allow player and abyssal HE shells and bombs to blast terrain, AP shells to penetrate blocks, and torpedoes and depth charges to break blocks on underwater contact. Anti-ship missiles use a separate setting. Disabled by default.")
                .translation("piranport.configuration.shellTerrainDestruction")
                .define("shellTerrainDestruction", false);
        PVP_DAMAGE_MULTIPLIER = BUILDER
                .comment("舰炮、鱼雷与深水炸弹对玩家目标的伤害倍率；用于避免高口径齐射在 PVP 中单发秒杀玩家",
                        "Damage multiplier applied when naval shells, torpedoes, or depth charges hit player targets.")
                .translation("piranport.configuration.pvpDamageMultiplier")
                .defineInRange("pvpDamageMultiplier", 0.5, 0.0, 2.0);
        FLOODING_DURATION_SECONDS = BUILDER
                .comment("鱼雷有效命中后附加「进水」减速状态的默认持续时长（秒）",
                        "Default duration in seconds of the Flooding slowness effect applied on direct or proximity torpedo hits.")
                .translation("piranport.configuration.floodingDurationSeconds")
                .defineInRange("floodingDurationSeconds", 12, 2, 60);
        ANTI_SHIP_MISSILE_TERRAIN_DESTRUCTION = BUILDER
                .comment("允许双方反舰导弹命中时破坏地形。直接撞块为全额威力，命中目标时减半，被拦截时不破块。默认关闭。",
                        "Allow anti-ship missiles on both sides to break terrain at full power on block impact and half power on target hits. Intercepted missiles never break blocks. Disabled by default.")
                .translation("piranport.configuration.antiShipMissileTerrainDestruction")
                .define("antiShipMissileTerrainDestruction", false);
        ENABLE_MAWS_WARNING = BUILDER
                .comment("是否启用玩家变身态来袭导弹逼近告警（MAWS）",
                        "Enable Missile Approach Warning System (MAWS) alerts for transformed players.")
                .translation("piranport.configuration.enableMawsWarning")
                .define("enableMawsWarning", true);
        MK10_AUTO_GUARD_COOLDOWN_TICKS = BUILDER
                .comment("MK-10 自动反导警戒触发后的玩家级共享冷却时长（tick，20 tick = 1 秒）；配置重载不影响已开始的冷却",
                        "Player-wide shared cooldown in ticks after MK-10 auto anti-missile guard fires (20 ticks = 1 second). Reloading does not reset active cooldowns.")
                .translation("piranport.configuration.mk10AutoGuardCooldownTicks")
                .defineInRange("mk10AutoGuardCooldownTicks", 120, 20, 600);
        PLAYER_NAVAL_DAMAGE_MULTIPLIER = BUILDER
                .comment("玩家舰装对海战实体（深海舰/决战 Boss/要塞炮台）的全局伤害倍率（默认 1.0）",
                        "Global damage multiplier applied when player rigging weapons hit naval targets (Abyssal ships, Bosses, Fortress Turrets). Default 1.0.")
                .translation("piranport.configuration.playerNavalDamageMultiplier")
                .defineInRange("playerNavalDamageMultiplier", 1.0, 0.1, 10.0);
        NON_NAVAL_TARGET_DAMAGE_MULTIPLIER = BUILDER
                .comment("玩家舰装对原版与外部模组生物（不含靶船与 PvP 玩家）的独立伤害倍率（默认 1.0）",
                        "Independent damage multiplier applied when player rigging weapons hit vanilla or other modded mobs (excludes target dummies and PvP players). Default 1.0.")
                .translation("piranport.configuration.nonNavalTargetDamageMultiplier")
                .defineInRange("nonNavalTargetDamageMultiplier", 1.0, 0.1, 10.0);
        ABYSSAL_HEALTH_MULTIPLIER = BUILDER
                .comment("深海敌舰基础生命值倍率（默认 1.0；未安装 AttributeFix 时受原版 MAX_HEALTH=1024 上限钳制）",
                        "Base max health multiplier for Abyssal ships (default 1.0; clamped to vanilla MAX_HEALTH=1024 unless AttributeFix is installed).")
                .translation("piranport.configuration.abyssalHealthMultiplier")
                .defineInRange("abyssalHealthMultiplier", 1.0, 0.25, 10.0);
        ENABLE_ABYSSAL_EPF_PIERCE = BUILDER
                .comment("是否开启高阶深海对原版 Protection 附魔的温和穿透（T1/T2 0%、T3 15%、T4/精英 25%、Boss 35%）；默认开启",
                        "Enable mild Protection enchantment penetration for high-tier Abyssal units (T1/T2 0%, T3 15%, T4/Elite 25%, Boss 35%). Enabled by default.")
                .translation("piranport.configuration.enableAbyssalEpfPierce")
                .define("enableAbyssalEpfPierce", true);
        ENABLE_NAVAL_WEATHER_MODIFIERS = BUILDER
                .comment("是否开启极简昼夜与雨天海战环境联动（主世界夜间无雷达锁距 -15% 与鱼雷气泡减半；雨/雷暴缩短易燃时长 30%；绝不禁飞）",
                        "Enable minimalist day/night & rain naval combat modifiers (Overworld night -15% lock range without radar & halved torpedo bubbles; rain/thunder -30% flammable duration; never bans aircraft).")
                .translation("piranport.configuration.enableNavalWeatherModifiers")
                .define("enableNavalWeatherModifiers", true);
        ENABLE_HOSTILE_HE_IGNITION = BUILDER
                .comment("是否开启高阶深海（T3 15%/T4与精英 20%/院长 25%）HE 直击低概率点火（仅直击且实际扣血 > 0 时触发，溅射绝不点火）；默认开启",
                        "Enable low-chance ignition from high-tier Abyssal HE direct hits (T3 15%, T4/Elite 20%, Boss 25%; direct hits with post-mitigation damage > 0 only). Enabled by default.")
                .translation("piranport.configuration.enableHostileHeIgnition")
                .define("enableHostileHeIgnition", true);
        BUILDER.pop();

        // 深海标靶与敌舰分组。
        BUILDER.comment("深海标靶与深海敌舰配置", "Abyssal target and hostile ship settings.")
                .translation("piranport.configuration.abyssal")
                .push("abyssal");
        ENABLE_ABYSSAL_NATURAL_SPAWN = BUILDER
                .comment("是否允许深海重巡等敌舰在深海群系开阔水面低概率自然生成（自动避开在册提督府半径 + 32 格安全区）；默认开启",
                        "Allow Abyssal ships to naturally spawn rarely on open deep ocean water (automatically excluded within registered Admiralty radius + 32 blocks). Enabled by default.")
                .translation("piranport.configuration.enableAbyssalNaturalSpawn")
                .define("enableAbyssalNaturalSpawn", true);
        STRUCTURE_RESPAWN_MODE = BUILDER
                .comment("主世界战斗遗迹重刷模式。DISABLED 仅初始驻军，LIMITED 清场 5 分钟后限量巡逻，VANILLA 原有自然重刷。",
                        "Overworld ruins. DISABLED keeps initial guards only, LIMITED allows patrols five minutes after clearing, VANILLA retains natural respawns.")
                .translation("piranport.configuration.structureRespawnMode")
                .defineEnum("structureRespawnMode", Mode.LIMITED);
        ABYSSAL_DAMAGE_MULTIPLIER = BUILDER
                .comment("深海敌舰全武器渠道的 PVE 伤害倍率（不影响玩家间 PVP 倍率）",
                        "PVE damage multiplier applied to Abyssal ship weapons (independent from PVP damage scaling).")
                .translation("piranport.configuration.abyssalDamageMultiplier")
                .defineInRange("abyssalDamageMultiplier", 1.0, 0.1, 3.0);
        ABYSSAL_FRIENDLY_FIRE_MODE = BUILDER
                .comment("深海敌舰之间的默认友伤策略：NEVER=免疫、SPLASH_ONLY=直击穿模且溅射生效（默认）、FULL=直击与溅射均生效；单型号/武器/环境可按四级优先级覆写",
                        "Default friendly-fire policy between Abyssal units: NEVER, SPLASH_ONLY (default, direct hits pass through while AOE splash applies), or FULL.")
                .translation("piranport.configuration.abyssalFriendlyFireMode")
                .defineEnum("abyssalFriendlyFireMode", AbyssalFriendlyFireMode.SPLASH_ONLY,
                        AbyssalFriendlyFireMode.NEVER, AbyssalFriendlyFireMode.SPLASH_ONLY, AbyssalFriendlyFireMode.FULL);
        ABYSSAL_FRIENDLY_FIRE_DAMAGE_MULTIPLIER = BUILDER
                .comment("深海默认友伤的伤害倍率（默认 0.25，即 25% 溅射误伤，支持玩家拉怪借刀杀人且避免自相残杀）",
                        "Default damage multiplier for Abyssal friendly fire (default 0.25).")
                .translation("piranport.configuration.abyssalFriendlyFireDamageMultiplier")
                .defineInRange("abyssalFriendlyFireDamageMultiplier", 0.25, 0.0, 2.0);
        ENABLE_ABYSSAL_DIMENSION_NATURAL_SPAWN = BUILDER
                .comment("是否启用深海意志世界（piranport:abyssal_will）独立的自然深海巡逻刷新；默认开启，与主世界开关完全解耦",
                        "Enable independent natural Abyssal patrol spawning in the Abyssal Will dimension (piranport:abyssal_will). Enabled by default.")
                .translation("piranport.configuration.enableAbyssalDimensionNaturalSpawn")
                .define("enableAbyssalDimensionNaturalSpawn", true);
        ABYSSAL_DIMENSION_PATROL_SQUAD_CHANCE = BUILDER
                .comment("深海意志世界自然巡逻以 2–3 艘微型编队出击的概率（其余为单舰游弋）；默认 0.30",
                        "Probability that a natural patrol in the Abyssal Will dimension spawns as a 2-3 ship mini-squad instead of a solo ship (default 0.30).")
                .translation("piranport.configuration.abyssalDimensionPatrolSquadChance")
                .defineInRange("abyssalDimensionPatrolSquadChance", 0.30, 0.0, 1.0);
        ABYSSAL_DIMENSION_MAX_NEARBY_HOSTILES = BUILDER
                .comment("深海意志世界单名玩家周边 128 格内的敌对深海自然巡逻并发上限；默认 12",
                        "Maximum nearby hostile Abyssal ships allowed within 128 blocks of a player for Abyssal Will natural patrols (default 12).")
                .translation("piranport.configuration.abyssalDimensionMaxNearbyHostiles")
                .defineInRange("abyssalDimensionMaxNearbyHostiles", 12, 0, 48);
        CAMPAIGN_SITE_COOLDOWN_SECONDS = BUILDER
                .comment("海域战役单站胜利后的休整冷却时长（秒）；0 表示无冷却，默认 600 秒（10 分钟）",
                        "Cooldown duration in seconds for a single Sea Campaign site after victory (0 disables cooldown, default 600s).")
                .translation("piranport.configuration.campaignSiteCooldownSeconds")
                .defineInRange("campaignSiteCooldownSeconds", CampaignRewardMath.DEFAULT_COOLDOWN_SECONDS, 0, 3600);
        BUILDER.pop();

        // 世界结构生成密度分组。
        BUILDER.comment(
                        "世界结构生成密度配置（倍率 0.0=禁用新生成与未加载预测，0.25–4.0 按二维面积等比缩放，默认 1.0）。",
                        "注意：① 仅作用于新生成区块，不会删除或移动老存档已生成结构；② 既有主世界遗迹保留固定区块距离的 exclusion_zone 互斥，调高某一遗迹密度可能略微压低相邻遗迹密度；③ 海域战役浮标密度与单站冷却共同决定远洋复刷节奏。",
                        "Worldgen structure density multipliers (0.0 disables new generation & unloaded predictions; 0.25–4.0 scales 2D area density; default 1.0). Affects newly generated chunks only.")
                .translation("piranport.configuration.worldgen")
                .push("worldgen");
        PORTAL_RUIN_DENSITY = BUILDER
                .comment("主世界传送门遗迹生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Overworld Abyssal Portal Ruin density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.portalRuinDensity")
                .defineInRange("portalRuinDensity", 1.0, 0.0, 4.0);
        SUPPLY_STATION_DENSITY = BUILDER
                .comment("主世界深海补给站生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Overworld Abyssal Supply Station density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.supplyStationDensity")
                .defineInRange("supplyStationDensity", 1.0, 0.0, 4.0);
        OUTPOST_DENSITY = BUILDER
                .comment("主世界深海前哨站与沿海前哨站生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Overworld Abyssal Outpost & Coastal Outpost density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.outpostDensity")
                .defineInRange("outpostDensity", 1.0, 0.0, 4.0);
        ABYSSAL_BASE_DENSITY = BUILDER
                .comment("主世界深海基地生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Overworld Abyssal Base density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.abyssalBaseDensity")
                .defineInRange("abyssalBaseDensity", 1.0, 0.0, 4.0);
        OVERWORLD_CAMPAIGN_SITE_DENSITY = BUILDER
                .comment("主世界海域战役指挥浮标塔生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Overworld Sea Campaign Buoy site density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.overworldCampaignSiteDensity")
                .defineInRange("overworldCampaignSiteDensity", 1.0, 0.0, 4.0);
        ABYSSAL_WILL_CAMPAIGN_SITE_DENSITY = BUILDER
                .comment("深海意志世界海域战役指挥浮标塔生成密度倍率（默认 1.0；0.0 禁用新生成）",
                        "Abyssal Will dimension Sea Campaign Buoy site density multiplier (default 1.0; 0.0 disables new generation).")
                .translation("piranport.configuration.abyssalWillCampaignSiteDensity")
                .defineInRange("abyssalWillCampaignSiteDensity", 1.0, 0.0, 4.0);
        DECISIVE_MAIN_ISLAND_DENSITY = BUILDER
                .comment("深海意志世界决战主副岛群生成密度倍率（默认 1.0，上限 2.0 保零跨簇撞岛；0.0 同步禁用主岛与伴生副岛）",
                        "Abyssal Will Decisive Main & Companion Sub-Island cluster density multiplier (default 1.0, max 2.0; 0.0 disables both).")
                .translation("piranport.configuration.decisiveMainIslandDensity")
                .defineInRange("decisiveMainIslandDensity", 1.0, 0.0, 2.0);
        BUILDER.pop();

        // NPC 港务体系与初始舰礼包分组。
        BUILDER.comment("港务 NPC、委托周期与初始舰礼包配置", "Port NPC, commission cycle, and starter ship pack settings.")
                .translation("piranport.configuration.npc")
                .push("npc");
        GIVE_STARTER_SHIP_PACK = BUILDER
                .comment("玩家首次进入存档时是否自动发放 1 个初始舰礼包（四选一入门核心与起步物资）；默认开启",
                        "Grant one Starter Ship Pack to players upon first joining the world. Enabled by default.")
                .translation("piranport.configuration.giveStarterShipPack")
                .define("giveStarterShipPack", true);
        GIVE_HARBOR_MANUAL_ON_JOIN = BUILDER
                .comment("玩家首次进入存档时是否同批发放 1 本《港区指南》；默认开启",
                        "Grant one Harbor Guide book to players upon first joining the world. Enabled by default.")
                .translation("piranport.configuration.giveHarborManualOnJoin")
                .define("giveHarborManualOnJoin", true);
        NPC_DAILY_CYCLE_DAYS = BUILDER
                .comment("港务日常委托与日常限购的刷新周期（游戏日，1 游戏日 = 24000 tick）；默认 1 天",
                        "Refresh cycle in Minecraft days for daily port commissions and daily trade limits. Default is 1 day.")
                .translation("piranport.configuration.npcDailyCycleDays")
                .defineInRange("npcDailyCycleDays", 1, 1, 30);
        NPC_WEEKLY_CYCLE_DAYS = BUILDER
                .comment("港务周常委托与周常限购的刷新周期（游戏日）；默认 7 天",
                        "Refresh cycle in Minecraft days for weekly port commissions and weekly trade limits. Default is 7 days.")
                .translation("piranport.configuration.npcWeeklyCycleDays")
                .defineInRange("npcWeeklyCycleDays", 7, 1, 90);
        NPC_RESPAWN_COOLDOWN_TICKS = BUILDER
                .comment("独立港务 NPC 死亡后的锚点重招冷却时长（tick，20 tick = 1 秒）；默认 600 tick（30 秒）",
                        "Cooldown in ticks before a killed independent Port NPC can be re-summoned at its anchor desk. Default is 600 ticks (30s).")
                .translation("piranport.configuration.npcRespawnCooldownTicks")
                .defineInRange("npcRespawnCooldownTicks", 600, 20, 12_000);
        ENABLE_CORE_LOOT_DROPS = BUILDER
                .comment("是否允许在遗迹宝箱与原版末地城奖励箱中低概率打捞基础舰装核心；默认开启",
                        "Allow low-chance Rigging Core drops in marine ruins and vanilla End City treasure chests. Enabled by default.")
                .translation("piranport.configuration.enableCoreLootDrops")
                .define("enableCoreLootDrops", true);
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    public static double densityForConfigKey(String configKey) {
        if (configKey == null || !SPEC.isLoaded()) {
            return 1.0;
        }
        return switch (configKey) {
            case StructureDensityMath.KEY_PORTAL_RUIN -> PORTAL_RUIN_DENSITY.get();
            case StructureDensityMath.KEY_SUPPLY_STATION -> SUPPLY_STATION_DENSITY.get();
            case StructureDensityMath.KEY_OUTPOST -> OUTPOST_DENSITY.get();
            case StructureDensityMath.KEY_ABYSSAL_BASE -> ABYSSAL_BASE_DENSITY.get();
            case StructureDensityMath.KEY_OVERWORLD_CAMPAIGN -> OVERWORLD_CAMPAIGN_SITE_DENSITY.get();
            case StructureDensityMath.KEY_ABYSSAL_CAMPAIGN -> ABYSSAL_WILL_CAMPAIGN_SITE_DENSITY.get();
            case StructureDensityMath.KEY_DECISIVE_MAIN_ISLAND -> DECISIVE_MAIN_ISLAND_DENSITY.get();
            default -> 1.0;
        };
    }

    public static boolean areAllCampaignSitesDisabled() {
        if (!SPEC.isLoaded()) {
            return false;
        }
        return !StructureDensityMath.isDensityEnabled(OVERWORLD_CAMPAIGN_SITE_DENSITY.get())
                && !StructureDensityMath.isDensityEnabled(ABYSSAL_WILL_CAMPAIGN_SITE_DENSITY.get());
    }

    public static double playerNavalDamageMultiplier() {
        return SPEC.isLoaded() ? PLAYER_NAVAL_DAMAGE_MULTIPLIER.get() : 1.0;
    }

    public static double nonNavalTargetDamageMultiplier() {
        return SPEC.isLoaded() ? NON_NAVAL_TARGET_DAMAGE_MULTIPLIER.get() : 1.0;
    }

    public static double abyssalHealthMultiplier() {
        return SPEC.isLoaded() ? ABYSSAL_HEALTH_MULTIPLIER.get() : 1.0;
    }

    public static boolean isAbyssalEpfPierceEnabled() {
        return !SPEC.isLoaded() || ENABLE_ABYSSAL_EPF_PIERCE.get();
    }

    public static boolean isNavalWeatherModifiersEnabled() {
        return !SPEC.isLoaded() || ENABLE_NAVAL_WEATHER_MODIFIERS.get();
    }

    public static boolean isHostileHeIgnitionEnabled() {
        return !SPEC.isLoaded() || ENABLE_HOSTILE_HE_IGNITION.get();
    }

    public static boolean isAdmiraltyChunkLoadingEnabled() {
        return !SPEC.isLoaded() || ENABLE_ADMIRALTY_CHUNK_LOADING.get();
    }

    public static int maxChunkLoadedHarborsPerPlayer() {
        return SPEC.isLoaded() ? Math.clamp(MAX_CHUNK_LOADED_HARBORS_PER_PLAYER.get(), 1, 4) : 1;
    }

    public static int minTransformFuelMb() {
        return SPEC.isLoaded() ? Math.max(0, MIN_TRANSFORM_FUEL_MB.get()) : 100;
    }

    public static int mk10AutoGuardCooldownTicks() {
        return SPEC.isLoaded()
                ? Math.max(20, MK10_AUTO_GUARD_COOLDOWN_TICKS.get())
                : com.lex0v0.piranport.domain.combat.MissileBallisticsMath.MK10_AUTO_GUARD_COOLDOWN_TICKS;
    }
}
