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
                .comment("记录本模组状态变化，高频操作约每 5 秒汇总",
                        "Log PiranPort state changes and summarize frequent actions about every 5 seconds")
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
                .comment("将有主港区的港务人员显示、秘书舰任免、扩建、远征调度和物流管理限于港主及管理员",
                        "In owned harbors, only the owner and operators can toggle staff visibility, appoint or dismiss the secretary ship, expand the harbor, dispatch expeditions or manage logistics")
                .translation("piranport.configuration.restrictLogisticsToOwner")
                .define("restrictLogisticsToOwner", false);
        ENABLE_ADMIRALTY_CHUNK_LOADING = BUILDER
                .comment("仅在港主在线时保持港区范围内的区块加载",
                        "Keep chunks within the harbor loaded only while its owner is online")
                .translation("piranport.configuration.enableAdmiraltyChunkLoading")
                .define("enableAdmiraltyChunkLoading", true);
        MAX_CHUNK_LOADED_HARBORS_PER_PLAYER = BUILDER
                .comment("每名港主可常加载的港区数，默认 1，范围 1–4。达到上限后，再开启会关闭其他港区的常加载",
                        "Harbors kept loaded per owner (default 1, range 1–4). At the limit, enabling chunk loading here disables it in other harbors")
                .translation("piranport.configuration.maxChunkLoadedHarborsPerPlayer")
                .defineInRange("maxChunkLoadedHarborsPerPlayer", 1, 1, 4);
        BUILDER.pop();

        // 舰装与变身分组。
        BUILDER.comment("舰装界面、变身冷却、热换装与舰载机自动补油配置", "Rigging screen, transformation, hot-swap warmup, and aircraft refueling settings.")
                .translation("piranport.configuration.rigging")
                .push("rigging");
        ALLOW_CORE_RIGHT_CLICK_OPEN = BUILDER
                .comment("手持核心且未潜行时，右键打开舰装界面，默认关闭",
                        "Right-click with a rigging core while not sneaking to open the rigging screen. Disabled by default")
                .translation("piranport.configuration.allowCoreRightClickOpen")
                .define("allowCoreRightClickOpen", false);
        TRANSFORM_COOLDOWN_SECONDS = BUILDER
                .comment("变身和解除后均需等待指定秒数，设为 0 可取消冷却",
                        "Seconds to wait after transforming or reverting. Set to 0 to remove the cooldown")
                .translation("piranport.configuration.transformCooldownSeconds")
                .defineInRange("transformCooldownSeconds", 10, 0, 3600);
        MIN_TRANSFORM_FUEL_MB = BUILDER
                .comment("生存和冒险模式变身所需的最低核心油量（mB）",
                        "Minimum core fuel in mB to transform in Survival or Adventure mode")
                .translation("piranport.configuration.minTransformFuelMb")
                .defineInRange("minTransformFuelMb", 100, 0, 64_000);
        HOT_SWAP_WARMUP_SECONDS = BUILDER
                .comment("变身时更换的武器或设备需预热后生效，单位为秒",
                        "Warmup in seconds for weapons and equipment swapped while transformed")
                .translation("piranport.configuration.hotSwapWarmupSeconds")
                .defineInRange("hotSwapWarmupSeconds", 4, 0, 60);
        AIRCRAFT_REFUEL_RESERVE_SECONDS = BUILDER
                .comment("为核心预留指定秒数的巡航燃油，至少保留变身所需燃油",
                        "Seconds of cruise fuel kept in the core during aircraft refueling, with at least enough to transform")
                .translation("piranport.configuration.aircraftRefuelReserveSeconds")
                .defineInRange("aircraftRefuelReserveSeconds", 60, 0, 3600);
        SUBMARINE_MAX_DIVE_SECONDS = BUILDER
                .comment("潜艇变身态的最大独立潜航时长（秒）；眼部露出水面按 4 倍速率回充",
                        "Maximum independent dive duration in seconds for transformed submarines; recharges at 4x rate while eyes are above water.")
                .translation("piranport.configuration.submarineMaxDiveSeconds")
                .defineInRange("submarineMaxDiveSeconds", 120, 30, 600);

        // 按舰体大小与航行状态设置基础耗油率。
        BUILDER.comment("变身后的基础耗油率，实际耗油受配装和战术影响",
                        "Base fuel use while transformed. Actual fuel use depends on loadout and tactics")
                .translation("piranport.configuration.fuel_rates")
                .push("fuel_rates");
        LARGE_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("大型舰待机耗油（mB/s）", "Large Ship Idle Fuel (mB/s)")
                .translation("piranport.configuration.largeIdleFuelPerSecond")
                .defineInRange("largeIdleFuelPerSecond", 8, 0, 1000);
        LARGE_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("大型舰巡航耗油（mB/s）", "Large Ship Cruise Fuel (mB/s)")
                .translation("piranport.configuration.largeCruiseFuelPerSecond")
                .defineInRange("largeCruiseFuelPerSecond", 16, 0, 1000);
        LARGE_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("大型舰冲刺耗油（mB/s）", "Large Ship Sprint Fuel (mB/s)")
                .translation("piranport.configuration.largeSprintFuelPerSecond")
                .defineInRange("largeSprintFuelPerSecond", 24, 0, 1000);
        MEDIUM_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("中型舰待机耗油（mB/s）", "Medium Ship Idle Fuel (mB/s)")
                .translation("piranport.configuration.mediumIdleFuelPerSecond")
                .defineInRange("mediumIdleFuelPerSecond", 6, 0, 1000);
        MEDIUM_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("中型舰巡航耗油（mB/s）", "Medium Ship Cruise Fuel (mB/s)")
                .translation("piranport.configuration.mediumCruiseFuelPerSecond")
                .defineInRange("mediumCruiseFuelPerSecond", 12, 0, 1000);
        MEDIUM_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("中型舰冲刺耗油（mB/s）", "Medium Ship Sprint Fuel (mB/s)")
                .translation("piranport.configuration.mediumSprintFuelPerSecond")
                .defineInRange("mediumSprintFuelPerSecond", 18, 0, 1000);
        SMALL_IDLE_FUEL_PER_SECOND = BUILDER
                .comment("小型舰待机耗油（mB/s）", "Small Ship Idle Fuel (mB/s)")
                .translation("piranport.configuration.smallIdleFuelPerSecond")
                .defineInRange("smallIdleFuelPerSecond", 4, 0, 1000);
        SMALL_CRUISE_FUEL_PER_SECOND = BUILDER
                .comment("小型舰巡航耗油（mB/s）", "Small Ship Cruise Fuel (mB/s)")
                .translation("piranport.configuration.smallCruiseFuelPerSecond")
                .defineInRange("smallCruiseFuelPerSecond", 8, 0, 1000);
        SMALL_SPRINT_FUEL_PER_SECOND = BUILDER
                .comment("小型舰冲刺耗油（mB/s）", "Small Ship Sprint Fuel (mB/s)")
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
                .comment("变身时自动快修先使用设备栏的快修，再依次使用舰舱和背包中的快修",
                        "While transformed, use Quick Repair from equipment slots first, then cargo, then inventory")
                .translation("piranport.configuration.allowAutoQuickRepairFromInventoryAndCargo")
                .define("allowAutoQuickRepairFromInventoryAndCargo", true);
        ALLOW_MANUAL_QUICK_REPAIR = BUILDER
                .comment("非作战态下，受伤或着火时可手持快修右键使用。与自动快修共用冷却",
                        "Outside combat mode, right-click with a Quick Repair Tool Set when hurt or on fire. Shares a cooldown with automatic repair")
                .translation("piranport.configuration.allowManualQuickRepair")
                .define("allowManualQuickRepair", true);
        QUICK_REPAIR_COOLDOWN_TICKS = BUILDER
                .comment("手动与自动快修共享冷却，单位为刻",
                        "Shared cooldown in ticks for manual and automatic Quick Repair")
                .translation("piranport.configuration.quickRepairCooldownTicks")
                .defineInRange("quickRepairCooldownTicks", 40, 10, 600);
        ALLOW_DAMAGE_CONTROL_FROM_PLAYER_INVENTORY = BUILDER
                .comment("变身时优先使用设备栏损管，再依次使用舰舱和背包中的损管。关闭后，未变身时也无法使用损管",
                        "While transformed, use Damage Control from equipment slots first, then cargo, then inventory. Disabling this also blocks Damage Control outside shipgirl form")
                .translation("piranport.configuration.allowDamageControlFromPlayerInventory")
                .define("allowDamageControlFromPlayerInventory", true);
        ALLOW_DAMAGE_CONTROL_WHEN_UNTRANSFORMED = BUILDER
                .comment("需同时开启「允许使用舰舱与背包损管」，仅使用背包中的损管",
                        "Requires “Allow Damage Control from Cargo & Inventory”. Only uses Damage Control from your inventory")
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
                .comment("同一玩家的 MK-10 共享反导冷却，单位为刻。重载配置不影响已开始的冷却",
                        "One interception cooldown in ticks applies to all MK-10s equipped by the same player. Reloading does not reset active cooldowns")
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
                .comment("夜间无雷达时水面锁定距离缩短 15%。夜间鱼雷气泡减半。雨天或雷暴时易燃时间缩短 30%。深海意志世界不受影响",
                        "At night, surface lock range without radar drops by 15% and torpedoes release half as many bubbles. Rain and thunderstorms cut flammable time by 30%. Abyssal Will is unaffected")
                .translation("piranport.configuration.enableNavalWeatherModifiers")
                .define("enableNavalWeatherModifiers", true);
        ENABLE_HOSTILE_HE_IGNITION = BUILDER
                .comment("高阶深海高爆弹直击并造成伤害时有机会点火，溅射不会点火。T3 为 15%，T4 和精英为 20%，院长为 25%",
                        "Only damaging direct HE hits can start fires. The chance is 15% for T3, 20% for T4 and elites, and 25% for bosses")
                .translation("piranport.configuration.enableHostileHeIgnition")
                .define("enableHostileHeIgnition", true);
        BUILDER.pop();

        // 深海标靶与敌舰分组。
        BUILDER.comment("深海标靶与深海敌舰配置", "Abyssal target and hostile ship settings.")
                .translation("piranport.configuration.abyssal")
                .push("abyssal");
        ENABLE_ABYSSAL_NATURAL_SPAWN = BUILDER
                .comment("允许深海敌舰在开阔深海水面自然生成，避开在册港区及其外侧 32 格，战斗遗迹和深海意志世界单独设置",
                        "Allow Abyssal ships to spawn on open water in deep oceans, outside registered harbors and their 32-block buffer. Combat ruins and Abyssal Will have separate settings")
                .translation("piranport.configuration.enableAbyssalNaturalSpawn")
                .define("enableAbyssalNaturalSpawn", true);
        STRUCTURE_RESPAWN_MODE = BUILDER
                .comment("DISABLED　仅初始驻军。LIMITED（默认）　清场 5 分钟后可少量生成深海。VANILLA　按遗迹原有规则自然生成",
                        "DISABLED keeps only the initial garrison. LIMITED (default) allows a few Abyssals to spawn 5 minutes after clearing the site. VANILLA uses the original natural spawning rules for the ruins")
                .translation("piranport.configuration.structureRespawnMode")
                .defineEnum("structureRespawnMode", Mode.LIMITED);
        ABYSSAL_DAMAGE_MULTIPLIER = BUILDER
                .comment("深海敌舰全武器渠道的 PVE 伤害倍率（不影响玩家间 PVP 倍率）",
                        "PVE damage multiplier applied to Abyssal ship weapons (independent from PVP damage scaling).")
                .translation("piranport.configuration.abyssalDamageMultiplier")
                .defineInRange("abyssalDamageMultiplier", 1.0, 0.1, 3.0);
        ABYSSAL_FRIENDLY_FIRE_MODE = BUILDER
                .comment("NEVER 免疫友伤。SPLASH_ONLY 直击穿过友军、仅溅射生效。FULL 直击和溅射均生效",
                        "NEVER prevents friendly fire. SPLASH_ONLY lets direct shots pass through allies but allows splash damage. FULL allows direct and splash damage")
                .translation("piranport.configuration.abyssalFriendlyFireMode")
                .defineEnum("abyssalFriendlyFireMode", AbyssalFriendlyFireMode.SPLASH_ONLY,
                        AbyssalFriendlyFireMode.NEVER, AbyssalFriendlyFireMode.SPLASH_ONLY, AbyssalFriendlyFireMode.FULL);
        ABYSSAL_FRIENDLY_FIRE_DAMAGE_MULTIPLIER = BUILDER
                .comment("只调整当前模式允许的深海友伤，默认造成原伤害的 25%",
                        "Only scales Abyssal friendly fire allowed by the current mode. Defaults to 25% of the original damage")
                .translation("piranport.configuration.abyssalFriendlyFireDamageMultiplier")
                .defineInRange("abyssalFriendlyFireDamageMultiplier", 0.25, 0.0, 2.0);
        ENABLE_ABYSSAL_DIMENSION_NATURAL_SPAWN = BUILDER
                .comment("独立控制深海意志世界的深海舰船自然生成，不受普通海域设置影响",
                        "Control natural Abyssal ship spawning in Abyssal Will independently of the ocean setting")
                .translation("piranport.configuration.enableAbyssalDimensionNaturalSpawn")
                .define("enableAbyssalDimensionNaturalSpawn", true);
        ABYSSAL_DIMENSION_PATROL_SQUAD_CHANCE = BUILDER
                .comment("默认有 30% 概率尝试生成 2–3 艘编队，剩余名额不足 3 艘时只尝试单舰",
                        "By default, there is a 30% chance to try spawning 2–3 ships together. With fewer than 3 slots left, the game only tries to spawn one ship")
                .translation("piranport.configuration.abyssalDimensionPatrolSquadChance")
                .defineInRange("abyssalDimensionPatrolSquadChance", 0.30, 0.0, 1.0);
        ABYSSAL_DIMENSION_MAX_NEARBY_HOSTILES = BUILDER
                .comment("玩家 128 格内深海舰船达到上限后，暂停为该玩家自然生成，默认 12 艘",
                        "Pause natural spawning for a player when the number of Abyssal ships within 128 blocks reaches the limit. Defaults to 12 ships")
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
                        "默认 1，设为 0 后停止生成，已有遗迹保留",
                        "设为 0 时，雷达海图不再标出尚未生成的目标",
                        "Defaults to 1. Set to 0 to stop new structures from generating and remove ungenerated targets from the Radar Sea Chart. Existing structures remain")
                .translation("piranport.configuration.worldgen")
                .push("worldgen");
        PORTAL_RUIN_DENSITY = BUILDER
                .comment("调整主世界的传送门遗迹",
                        "Applies to portal ruins in the Overworld")
                .translation("piranport.configuration.portalRuinDensity")
                .defineInRange("portalRuinDensity", 1.0, 0.0, 4.0);
        SUPPLY_STATION_DENSITY = BUILDER
                .comment("调整主世界的深海补给站",
                        "Applies to Abyssal supply stations in the Overworld")
                .translation("piranport.configuration.supplyStationDensity")
                .defineInRange("supplyStationDensity", 1.0, 0.0, 4.0);
        OUTPOST_DENSITY = BUILDER
                .comment("同时调整海上和沿海前哨站",
                        "Applies to both offshore and coastal outposts")
                .translation("piranport.configuration.outpostDensity")
                .defineInRange("outpostDensity", 1.0, 0.0, 4.0);
        ABYSSAL_BASE_DENSITY = BUILDER
                .comment("调整主世界的深海基地",
                        "Applies to Abyssal bases in the Overworld")
                .translation("piranport.configuration.abyssalBaseDensity")
                .defineInRange("abyssalBaseDensity", 1.0, 0.0, 4.0);
        OVERWORLD_CAMPAIGN_SITE_DENSITY = BUILDER
                .comment("调整主世界的海域战役站点",
                        "Applies to sea campaign sites in the Overworld")
                .translation("piranport.configuration.overworldCampaignSiteDensity")
                .defineInRange("overworldCampaignSiteDensity", 1.0, 0.0, 4.0);
        ABYSSAL_WILL_CAMPAIGN_SITE_DENSITY = BUILDER
                .comment("调整深海意志世界的海域战役站点",
                        "Applies to sea campaign sites in Abyssal Will")
                .translation("piranport.configuration.abyssalWillCampaignSiteDensity")
                .defineInRange("abyssalWillCampaignSiteDensity", 1.0, 0.0, 4.0);
        DECISIVE_MAIN_ISLAND_DENSITY = BUILDER
                .comment("主岛和副岛一起调整，上限 2",
                        "Affects the main island and its companion islands together, up to 2")
                .translation("piranport.configuration.decisiveMainIslandDensity")
                .defineInRange("decisiveMainIslandDensity", 1.0, 0.0, 2.0);
        BUILDER.pop();

        // NPC 港务体系与初始舰礼包分组。
        BUILDER.comment("港务 NPC、委托周期与初始舰礼包配置", "Port NPC, commission cycle, and starter ship pack settings.")
                .translation("piranport.configuration.npc")
                .push("npc");
        GIVE_STARTER_SHIP_PACK = BUILDER
                .comment("首次进入存档时自动发放1个初始舰补给礼包",
                        "Automatically grant one Starter Ship Pack on a player's first join")
                .translation("piranport.configuration.giveStarterShipPack")
                .define("giveStarterShipPack", true);
        GIVE_HARBOR_MANUAL_ON_JOIN = BUILDER
                .comment("玩家首次进入存档时是否在背包额外发放一本《港区指南》",
                        "Whether to grant a Harbor Guide book once upon a player's first join")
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
                .comment("独立港务 NPC 死亡后重新召唤的等待时间，单位为刻",
                        "Ticks to wait after an independent harbor NPC dies before summoning them again")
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
