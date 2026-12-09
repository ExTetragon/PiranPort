package com.lex0v0.piranport.domain.equipment;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ReloadableCatalog;
import com.lex0v0.piranport.domain.ship.ShipStats;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 耐久装备目录动态只读门面：由 sync_builtins.py 按 equipment/*.json 生成（59 型耐久装备），运行期由统一装备数据包加载器与同步包原子替换。
public final class EquipmentDefinitions {
    private EquipmentDefinitions() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path);
    }

    public static final List<EquipmentDefinition> BUILTINS = List.of(
            new EquipmentDefinition(id("experimental_coilgun"), EquipmentCategory.MAIN_GUN,
                    List.of("神秘武器", "Experimental Coilgun", "电磁炮", "神秘主炮"), 1800, ShipStats.ZERO, 0, Optional.of(GunClass.SMALL), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T4),
            new EquipmentDefinition(id("british_single_120mm"), EquipmentCategory.MAIN_GUN,
                    List.of("英国单装4.7英寸炮", "British Single 4.7-inch Gun", "英单120", "4.7英寸炮", "120mm"), 1000, ShipStats.ZERO, 0, Optional.of(GunClass.SMALL), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("japanese_twin_127mm_a"), EquipmentCategory.MAIN_GUN,
                    List.of("日本12.7厘米连装炮", "Japanese Twin 12.7 cm Guns (Type A)", "日127连装", "12.7厘米炮", "A型炮"), 1000, ShipStats.ZERO, 0, Optional.of(GunClass.SMALL), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("german_twin_128mm"), EquipmentCategory.MAIN_GUN,
                    List.of("德国双联128毫米高平两用炮", "German Twin 128 mm Dual-Purpose Guns", "德双128", "128mm高平", "KM40"), 1350, ShipStats.ZERO, 0, Optional.of(GunClass.SMALL), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("single_152mm_mk12"), EquipmentCategory.MAIN_GUN,
                    List.of("英国单装6英寸炮", "British Single 6-inch Gun (Mk.XII)", "单装152", "英单6寸", "Mk.XII"), 1100, ShipStats.ZERO, 0, Optional.of(GunClass.MEDIUM_LIGHT), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("british_twin_mkn5_6in"), EquipmentCategory.MAIN_GUN,
                    List.of("英国双联MK.N5型6英寸高平速射炮", "British Twin Mk.N5 6-inch Guns", "MK.N5", "MkN5", "英国六英寸炮"), 1561, ShipStats.ZERO, 0, Optional.of(GunClass.MEDIUM_LIGHT), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("us_triple_6in_mk16"), EquipmentCategory.MAIN_GUN,
                    List.of("美国三联6英寸炮", "US Triple 6-inch Guns (Mk.16)", "美三联152", "三联6寸", "海伦娜炮"), 1561, ShipStats.ZERO, 0, Optional.of(GunClass.MEDIUM_LIGHT), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("us_twin_8in_mk9"), EquipmentCategory.MAIN_GUN,
                    List.of("美国双联8英寸炮", "US Twin 8-inch Guns (Mk.9)", "美双203", "双联8寸", "Mk.9"), 1200, new ShipStats(0.0, 0.0, -0.1), 0, Optional.of(GunClass.MEDIUM_HEAVY), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("german_twin_203mm_skc34"), EquipmentCategory.MAIN_GUN,
                    List.of("德国双联203毫米炮", "German Twin 203 mm Guns (SK C/34)", "德双203", "SK C/34 203", "欧根炮"), 1561, new ShipStats(0.0, 0.0, -0.12), 0, Optional.of(GunClass.MEDIUM_HEAVY), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("us_triple_mk16_8in"), EquipmentCategory.MAIN_GUN,
                    List.of("MK.16三联8英寸自动炮", "Triple Mk.16 8-inch Automatic Guns", "MK16", "德梅因炮", "三联八英寸炮"), 1750, new ShipStats(0.0, 0.0, -0.15), 0, Optional.of(GunClass.MEDIUM_HEAVY), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("twin_14in_356mm"), EquipmentCategory.MAIN_GUN,
                    List.of("英国双联14英寸炮", "British Twin 14-inch Guns", "双联356", "14英寸炮", "356mm"), 1400, new ShipStats(0.0, 0.0, -0.14), 0, Optional.of(GunClass.LARGE), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("british_twin_15in_mki"), EquipmentCategory.MAIN_GUN,
                    List.of("英国双联15英寸炮", "British Twin 15-inch Guns (Mk.I)", "英双381", "15英寸炮", "胡德炮"), 1750, new ShipStats(0.0, 0.0, -0.18), 0, Optional.of(GunClass.LARGE), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("german_twin_380mm_skc34"), EquipmentCategory.MAIN_GUN,
                    List.of("德国双联380毫米炮", "German Twin 380 mm Guns (SK C/34)", "德双380", "SK C/34 380", "俾斯麦炮"), 1750, new ShipStats(0.0, 0.0, -0.17), 0, Optional.of(GunClass.LARGE), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("us_triple_mk6_16in"), EquipmentCategory.MAIN_GUN,
                    List.of("美国三联16英寸炮(MK6)", "US Triple Mk.6 16-inch Guns", "MK6", "MK.6", "三联16英寸炮"), 2031, new ShipStats(0.0, 0.0, -0.26), 0, Optional.of(GunClass.LARGE), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("italian_triple_381mm"), EquipmentCategory.MAIN_GUN,
                    List.of("意大利三联381毫米炮", "Italian Triple 381 mm Guns", "意大利381", "维内托炮", "VV炮"), 2031, new ShipStats(0.0, 0.0, -0.22), 0, Optional.of(GunClass.LARGE), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("triple_533mm_torp"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("三联533毫米鱼雷", "Triple 533 mm Torpedoes", "三联533", "三联鱼雷", "533mm"), 1000, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.GENERAL), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("german_quad_533mm_mag"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("四联533毫米磁性鱼雷", "Quad 533 mm Magnetic Torpedoes", "四联533", "四联磁雷", "磁性鱼雷"), 1400, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.GENERAL), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("japanese_sextuple_610mm"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("日本六联61厘米鱼雷", "Japanese Sextuple 61 cm Torpedoes", "六联610", "六联鱼雷", "六联61厘米鱼雷发射器"), 1750, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.GENERAL), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("early_533mm_sub_torp"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("533毫米磁性鱼雷（潜艇）", "533 mm Magnetic Submarine Torpedoes", "早期潜雷", "G7e磁雷", "533潜艇雷"), 1000, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.SUBMARINE), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("us_mk14_sub_torp"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("21英寸鱼雷（潜艇）", "21-inch Submarine Torpedoes (Mk.14)", "21英寸潜雷", "Mk.14", "Mk14"), 1400, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.SUBMARINE), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("g7e_t10_submarine"), EquipmentCategory.TORPEDO_LAUNCHER,
                    List.of("G7eT10线导鱼雷(潜艇)", "G7e T10 Wire-guided Torpedoes", "G7eT10", "G7e T10", "线导鱼雷", "潜艇鱼雷"), 1750, ShipStats.ZERO, 0, Optional.empty(), Optional.of(TorpedoUse.SUBMARINE), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("standard_dc_projector"), EquipmentCategory.DEPTH_CHARGE_PROJECTOR,
                    List.of("标准型深弹投射器", "Standard Depth Charge Projector", "标准深弹", "深弹投射器"), 1000, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("improved_dc_projector"), EquipmentCategory.DEPTH_CHARGE_PROJECTOR,
                    List.of("改良型深弹投射器", "Improved Depth Charge Projector", "改良深弹", "改进深弹"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("hedgehog_projector"), EquipmentCategory.DEPTH_CHARGE_PROJECTOR,
                    List.of("刺猬弹深弹投射器", "Hedgehog Projector", "刺猬弹", "刺猬", "Hedgehog"), 1850, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("sy1_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    List.of("上游-1发射器", "SY-1 Launcher", "上游1", "SY1", "SY-1"), 1800, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(MissileSpec.SURFACE_ANTI_SHIP), NavalTier.T2),
            new EquipmentDefinition(id("mk10_launcher"), EquipmentCategory.MISSILE_LAUNCHER,
                    List.of("MK-10导弹发射器", "Mk.10 Missile Launcher", "MK10", "MK-10", "Mk.10"), 1800, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(MissileSpec.SURFACE_ANTI_AIR), NavalTier.T2),
            new EquipmentDefinition(id("f4f_wildcat"), EquipmentCategory.FIGHTER,
                    List.of("F4F野猫", "F4F Wildcat", "F4F", "野猫", "Wildcat"), 1100, ShipStats.ZERO, 1500, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("a6m5_zero"), EquipmentCategory.FIGHTER,
                    List.of("零战52型", "A6M5 Zero", "A6M5", "零战", "零式", "Zero"), 1450, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("f6f_hellcat"), EquipmentCategory.FIGHTER,
                    List.of("F6F地狱猫", "F6F Hellcat", "F6F", "地狱猫", "Hellcat"), 1561, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("phantom_fg1"), EquipmentCategory.FIGHTER,
                    List.of("“鬼怪”FG.1战斗机", "Phantom FG.1 Fighter", "鬼怪", "FG1", "FG.1", "F-4K", "Phantom"), 1850, ShipStats.ZERO, 2200, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("sbd_dauntless"), EquipmentCategory.BOMBER,
                    List.of("SBD无畏", "SBD Dauntless", "SBD", "无畏", "Dauntless"), 1100, ShipStats.ZERO, 1500, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("d4y_suisei"), EquipmentCategory.BOMBER,
                    List.of("彗星", "D4Y Suisei", "D4Y", "Suisei", "彗星轰炸机"), 1450, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("gannet_as1"), EquipmentCategory.BOMBER,
                    List.of("塘鹅", "Fairey Gannet AS.1", "Gannet", "反潜机", "塘鹅反潜机"), 1500, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("b25_doolittle"), EquipmentCategory.BOMBER,
                    List.of("B-25(杜立特队)", "B-25 (Doolittle Raiders)", "B25", "B-25", "杜立特", "米切尔"), 2300, ShipStats.ZERO, 2600, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T4),
            new EquipmentDefinition(id("swordfish"), EquipmentCategory.TORPEDO_BOMBER,
                    List.of("剑鱼", "Fairey Swordfish", "Swordfish", "剑鱼鱼雷机", "袋绳"), 1100, ShipStats.ZERO, 1500, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("b6n_tenzan"), EquipmentCategory.TORPEDO_BOMBER,
                    List.of("天山", "B6N Tenzan", "B6N", "Tenzan", "天山鱼雷机"), 1450, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("b7a_ryusei"), EquipmentCategory.TORPEDO_BOMBER,
                    List.of("流星", "B7A Ryusei", "B7A", "Ryusei", "流星鱼雷机"), 1500, ShipStats.ZERO, 1800, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("tu91"), EquipmentCategory.TORPEDO_BOMBER,
                    List.of("图-91", "Tu-91", "图91", "Tu91"), 1850, ShipStats.ZERO, 2200, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("e13a_jake"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
                    List.of("零式水上侦察机", "E13A Jake Recon Seaplane", "E13A", "零水", "零式水侦", "Jake"), 1000, ShipStats.ZERO, 1500, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("soc_seagull"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
                    List.of("“海鸥”侦察机", "SOC Seagull Recon Seaplane", "SOC", "海鸥", "Seagull", "海鸥水侦"), 1450, ShipStats.ZERO, 1900, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("c6n_saiun"), EquipmentCategory.RECONNAISSANCE_AIRCRAFT,
                    List.of("彩云", "C6N Saiun", "C6N", "Saiun", "彩雲"), 1850, ShipStats.ZERO, 2400, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3),
            new EquipmentDefinition(id("additional_armor_small"), EquipmentCategory.ARMOR,
                    List.of("附加装甲（小型）", "Additional Armor (Small)", "小型装甲", "附加装甲(小型)"), 700, new ShipStats(0.0, 2.0, 0.0), 0, Optional.empty(), Optional.empty(), Optional.of(ArmorClass.SMALL), Optional.empty(), NavalTier.T1,
                    Optional.of(new ArmorSpec(1.0, 2.5, 0.0)), Optional.empty(), Optional.empty()),
            new EquipmentDefinition(id("bulge_armor_small"), EquipmentCategory.ARMOR,
                    List.of("防雷鼓包（小型）", "Anti-Torpedo Bulge (Small)", "小防雷鼓包", "小型鼓包", "防雷鼓包(小型)"), 1100, new ShipStats(0.0, 3.5, 0.0), 0, Optional.empty(), Optional.empty(), Optional.of(ArmorClass.SMALL), Optional.empty(), NavalTier.T2,
                    Optional.of(new ArmorSpec(2.0, 4.5, 0.2)), Optional.empty(), Optional.empty()),
            new EquipmentDefinition(id("additional_armor_medium"), EquipmentCategory.ARMOR,
                    List.of("附加装甲（中型）", "Additional Armor (Medium)", "中型装甲", "附加装甲(中型)"), 1200, new ShipStats(0.0, 4.0, -0.09), 0, Optional.empty(), Optional.empty(), Optional.of(ArmorClass.MEDIUM), Optional.empty(), NavalTier.T1,
                    Optional.of(new ArmorSpec(2.0, 4.5, 0.0)), Optional.empty(), Optional.empty()),
            new EquipmentDefinition(id("bulge_armor_medium"), EquipmentCategory.ARMOR,
                    List.of("防雷鼓包（中型）", "Anti-Torpedo Bulge (Medium)", "中防雷鼓包", "中型鼓包", "防雷鼓包(中型)"), 1700, new ShipStats(0.0, 6.0, -0.16), 0, Optional.empty(), Optional.empty(), Optional.of(ArmorClass.MEDIUM), Optional.empty(), NavalTier.T2,
                    Optional.of(new ArmorSpec(3.5, 7.0, 0.15)), Optional.empty(), Optional.empty()),
            new EquipmentDefinition(id("additional_armor_large"), EquipmentCategory.ARMOR,
                    List.of("附加装甲（大型）", "Additional Armor (Large)", "大型装甲", "附加装甲(大型)"), 1800, new ShipStats(0.0, 6.0, -0.16), 0, Optional.empty(), Optional.empty(), Optional.of(ArmorClass.LARGE), Optional.empty(), NavalTier.T2,
                    Optional.of(new ArmorSpec(4.0, 7.5, 0.0)), Optional.empty(), Optional.empty()),
            new EquipmentDefinition(id("standard_propulsion"), EquipmentCategory.PROPULSION_SYSTEM,
                    List.of("标准型动力系统", "Standard Propulsion System", "标准动力", "蓝马达"), 1200, new ShipStats(0.0, 0.0, 0.7), 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1,
                    Optional.empty(), Optional.empty(), Optional.of(new PropulsionSpec(0.98))),
            new EquipmentDefinition(id("improved_propulsion"), EquipmentCategory.PROPULSION_SYSTEM,
                    List.of("改良型动力系统", "Improved Propulsion System", "改良动力", "紫马达"), 1800, new ShipStats(0.0, 0.0, 1.2), 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2,
                    Optional.empty(), Optional.empty(), Optional.of(new PropulsionSpec(0.95))),
            new EquipmentDefinition(id("advanced_propulsion"), EquipmentCategory.PROPULSION_SYSTEM,
                    List.of("先进型动力系统", "Advanced Propulsion System", "先进动力", "彩马达", "马达"), 2200, new ShipStats(0.0, 0.0, 1.75), 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3,
                    Optional.empty(), Optional.empty(), Optional.of(new PropulsionSpec(0.92))),
            new EquipmentDefinition(id("standard_surface_radar"), EquipmentCategory.RADAR,
                    List.of("标准型对海雷达", "Standard Surface Radar", "标准雷达", "蓝雷达"), 1100, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1,
                    Optional.empty(), Optional.of(new SensorSpec(0.65, 0.55, 0.45, 0.0)), Optional.empty()),
            new EquipmentDefinition(id("improved_surface_radar"), EquipmentCategory.RADAR,
                    List.of("改良型对海雷达", "Improved Surface Radar", "改良对海雷达", "紫对海雷达"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2,
                    Optional.empty(), Optional.of(new SensorSpec(1.0, 1.0, 1.0, 0.0)), Optional.empty()),
            new EquipmentDefinition(id("improved_air_radar"), EquipmentCategory.RADAR,
                    List.of("改良型对空雷达", "Improved Air-Search Radar", "改良对空雷达", "CXAM", "紫对空雷达"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2,
                    Optional.empty(), Optional.of(new SensorSpec(0.75, 0.75, 1.45, 0.0)), Optional.empty()),
            new EquipmentDefinition(id("advanced_radar"), EquipmentCategory.RADAR,
                    List.of("先进型雷达", "Advanced Radar", "先进型对海雷达", "先进型对空雷达", "对海雷达", "对空雷达"), 2050, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3,
                    Optional.empty(), Optional.of(new SensorSpec(1.35, 1.4, 1.25, 0.0)), Optional.empty()),
            new EquipmentDefinition(id("standard_sonar"), EquipmentCategory.SONAR,
                    List.of("标准型声呐", "Standard Sonar", "标准声呐", "蓝声呐"), 1100, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1,
                    Optional.empty(), Optional.of(new SensorSpec(0.0, 0.0, 0.0, 0.65)), Optional.empty()),
            new EquipmentDefinition(id("improved_sonar"), EquipmentCategory.SONAR,
                    List.of("改良型声呐", "Improved Sonar", "改良声呐", "紫声呐"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2,
                    Optional.empty(), Optional.of(new SensorSpec(0.0, 0.0, 0.0, 1.0)), Optional.empty()),
            new EquipmentDefinition(id("advanced_sonar"), EquipmentCategory.SONAR,
                    List.of("先进型声呐", "Advanced Sonar", "先进型声纳", "声呐", "声纳", "Sonar"), 2000, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T3,
                    Optional.empty(), Optional.of(new SensorSpec(0.0, 0.0, 0.0, 1.35)), Optional.empty()),
            new EquipmentDefinition(id("bofors_40mm_quad"), EquipmentCategory.SECONDARY_GUN,
                    List.of("美国博福斯40毫米防空炮（四联）", "US Quad 40 mm Bofors AA Gun", "四联博福斯", "博福斯40", "Quad Bofors"), 1000, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T1),
            new EquipmentDefinition(id("us_twin_3in_secondary"), EquipmentCategory.SECONDARY_GUN,
                    List.of("美国双联3英寸副炮", "US Twin 3-inch Secondary Guns", "美国双联3英寸防空炮", "双联3英寸", "3in AA"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2),
            new EquipmentDefinition(id("german_twin_150mm_sec"), EquipmentCategory.SECONDARY_GUN,
                    List.of("德国双联150毫米炮", "German Twin 150 mm Secondary Guns", "德双150", "150mm副炮", "SK C/28"), 1561, ShipStats.ZERO, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), NavalTier.T2)
    );

    private static final ReloadableCatalog<ResourceLocation, EquipmentDefinition> CATALOG =
            ReloadableCatalog.withBuiltins(BUILTINS, EquipmentDefinition::id, 1L);

    // 动态只读列表视图：兼容历史 EquipmentDefinitions.ALL 调用并始终反映当前活跃数据包快照。
    public static final List<EquipmentDefinition> ALL = CATALOG.dynamicList();

    public static List<EquipmentDefinition> all() { return CATALOG.all(); }
    public static List<EquipmentDefinition> builtins() { return CATALOG.builtins(); }
    public static long revision() { return CATALOG.revision(); }
    public static Optional<EquipmentDefinition> find(@Nullable ResourceLocation id) { return CATALOG.find(id); }
    public static void replaceAll(@Nullable Collection<EquipmentDefinition> entries) { CATALOG.replaceAll(entries); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
}
