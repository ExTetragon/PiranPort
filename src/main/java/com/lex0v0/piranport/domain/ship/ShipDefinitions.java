package com.lex0v0.piranport.domain.ship;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.domain.ReloadableCatalog;
import java.util.Collection;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 舰船目录动态只读门面：由 sync_builtins.py 按 ships/*.json 生成（24 艘默认舰），运行期由服务端数据包重载与同步包原子替换。
public final class ShipDefinitions {
    public static final ResourceLocation DEFAULT_ICON_SHIP_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "lexington_cv2");

    public static final List<ShipDefinition> BUILTINS = List.of(
            ship("lexington_cv2", ShipType.AIRCRAFT_CARRIER, ShipNationality.UNITED_STATES, List.of("列克星敦（CV-2）", "Lexington (CV-2)"), 44, 7.5, 33.2, NavalTier.T4),
            ship("saratoga", ShipType.AIRCRAFT_CARRIER, ShipNationality.UNITED_STATES, List.of("萨拉托加", "Saratoga"), 40, 6.0, 33.2, NavalTier.T3),
            ship("vittorio_veneto", ShipType.BATTLESHIP, ShipNationality.ITALY, List.of("维托里奥·维内托", "Vittorio Veneto"), 46, 10.0, 31.0, NavalTier.T3),
            ship("bismarck", ShipType.BATTLESHIP, ShipNationality.GERMANY, List.of("俾斯麦", "Bismarck"), 50, 11.0, 30.0, NavalTier.T3),
            ship("richelieu", ShipType.BATTLESHIP, ShipNationality.FRANCE, List.of("黎塞留", "Richelieu"), 45, 9.5, 32.0, NavalTier.T3),
            ship("renown", ShipType.BATTLECRUISER, ShipNationality.UNITED_KINGDOM, List.of("声望", "Renown", "战神声望"), 32, 5.5, 31.5, NavalTier.T1),
            ship("hood", ShipType.BATTLECRUISER, ShipNationality.UNITED_KINGDOM, List.of("胡德", "Hood"), 38, 7.0, 31.0, NavalTier.T2),
            ship("quincy", ShipType.HEAVY_CRUISER, ShipNationality.UNITED_STATES, List.of("昆西", "Quincy"), 27, 5.5, 32.7, NavalTier.T2),
            ship("prinz_eugen", ShipType.HEAVY_CRUISER, ShipNationality.GERMANY, List.of("欧根亲王", "Prinz Eugen"), 32, 6.5, 32.0, NavalTier.T2),
            ship("unicorn", ShipType.LIGHT_AIRCRAFT_CARRIER, ShipNationality.UNITED_KINGDOM, List.of("独角兽", "Unicorn", "I72"), 21, 3.5, 24.0, NavalTier.T1),
            ship("yat_sen", ShipType.LIGHT_CRUISER, ShipNationality.CHINA, List.of("逸仙", "Yat Sen"), 18, 3.5, 20.0, NavalTier.T1),
            ship("helena", ShipType.LIGHT_CRUISER, ShipNationality.UNITED_STATES, List.of("海伦娜", "Helena", "CL-50"), 24, 4.5, 32.5, NavalTier.T2),
            ship("kirov", ShipType.LIGHT_CRUISER, ShipNationality.SOVIET_UNION, List.of("基洛夫", "Kirov"), 29, 5.5, 36.0, NavalTier.T3),
            ship("glowworm", ShipType.DESTROYER, ShipNationality.UNITED_KINGDOM, List.of("萤火虫", "Glowworm"), 11, 2.0, 36.0, NavalTier.T1),
            ship("gearing", ShipType.DESTROYER, ShipNationality.UNITED_STATES, List.of("基林", "Gearing", "DD-710"), 12, 2.5, 34.6, NavalTier.T1),
            ship("fubuki", ShipType.DESTROYER, ShipNationality.JAPAN, List.of("吹雪", "Fubuki", "特型1号舰"), 10, 1.5, 37.0, NavalTier.T1),
            ship("z16", ShipType.DESTROYER, ShipNationality.GERMANY, List.of("Z16", "Z-16", "弗里德里希·埃科尔特"), 12, 2.0, 36.5, NavalTier.T1),
            ship("shimakaze", ShipType.DESTROYER, ShipNationality.JAPAN, List.of("岛风", "Shimakaze"), 19, 3.5, 40.9, NavalTier.T3),
            ship("changchun", ShipType.DESTROYER, ShipNationality.CHINA, List.of("长春", "Changchun"), 22, 4.5, 39.0, NavalTier.T4),
            ship("u47", ShipType.SUBMARINE, ShipNationality.GERMANY, List.of("U-47"), 13, 2.0, 18.0, NavalTier.T2),
            ship("albacore", ShipType.SUBMARINE, ShipNationality.UNITED_STATES, List.of("大青花鱼", "Albacore", "SS-218"), 17, 3.0, 20.5, NavalTier.T3),
            ship("missouri", ShipType.BATTLESHIP, ShipNationality.UNITED_STATES, List.of("密苏里（BB-63）", "Missouri (BB-63)"), 54, 13.0, 33.0, NavalTier.T4),
            ship("lion", ShipType.BATTLESHIP, ShipNationality.UNITED_KINGDOM, List.of("狮", "Lion", "Lion BB"), 57, 14.0, 29.5, NavalTier.T4),
            ship("taihou", ShipType.AIRCRAFT_CARRIER, ShipNationality.JAPAN, List.of("大凤", "Taihou"), 46, 10.0, 33.3, NavalTier.T4));

    private static final ReloadableCatalog<ResourceLocation, ShipDefinition> CATALOG =
            ReloadableCatalog.withBuiltins(BUILTINS, ShipDefinition::id, 1L);

    // 动态只读列表视图：兼容历史 ShipDefinitions.ALL 调用并始终反映当前活跃数据包快照。
    public static final List<ShipDefinition> ALL = CATALOG.dynamicList();

    private ShipDefinitions() {}

    public static double speedFromReferenceKnots(double referenceSpeed) {
        return referenceSpeed * 0.2 + 0.4;
    }

    private static ShipDefinition ship(String path, ShipType type, ShipNationality nationality, List<String> aliases,
                                       double health, double armor, double referenceSpeed, NavalTier tier) {
        return new ShipDefinition(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path), type, nationality,
                aliases, new ShipStats(health, armor, speedFromReferenceKnots(referenceSpeed)), tier);
    }

    public static List<ShipDefinition> all() { return CATALOG.all(); }
    public static List<ShipDefinition> builtins() { return CATALOG.builtins(); }
    public static @Nullable ShipDefinition byId(@Nullable ResourceLocation id) { return CATALOG.get(id); }

    // 原子替换活跃舰船目录；空集合保护回退内置快照，避免非法空包导致全服无舰。
    public static void replaceAll(@Nullable Collection<ShipDefinition> entries) { CATALOG.replaceAll(entries); }
    public static void resetToBuiltins() { CATALOG.resetToBuiltins(); }
}
