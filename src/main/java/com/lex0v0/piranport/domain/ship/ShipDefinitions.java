package com.lex0v0.piranport.domain.ship;

import com.lex0v0.piranport.domain.NavalTier;
import com.lex0v0.piranport.PiranPort;
import java.util.AbstractList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 舰船目录动态只读门面：内置 12 艘默认舰供无服务端/测试/登出兜底，运行期由服务端数据包重载与同步包原子替换。
public final class ShipDefinitions {
    public static final ResourceLocation DEFAULT_ICON_SHIP_ID = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "lexington_cv2");

    public static final List<ShipDefinition> BUILTINS = List.of(
            ship("lexington_cv2", ShipType.AIRCRAFT_CARRIER, ShipNationality.UNITED_STATES, "列克星敦（CV-2）", "Lexington (CV-2)", 32, 4, 33.2, NavalTier.T3),
            ship("saratoga", ShipType.AIRCRAFT_CARRIER, ShipNationality.UNITED_STATES, "萨拉托加", "Saratoga", 32, 4, 33.2, NavalTier.T3),
            ship("vittorio_veneto", ShipType.BATTLESHIP, ShipNationality.ITALY, "维托里奥·维内托", "Vittorio Veneto", 38, 8, 31, NavalTier.T3),
            ship("hood", ShipType.BATTLECRUISER, ShipNationality.UNITED_KINGDOM, "胡德", "Hood", 38, 6, 31, NavalTier.T2),
            ship("quincy", ShipType.HEAVY_CRUISER, ShipNationality.UNITED_STATES, "昆西", "Quincy", 22, 4, 32.7, NavalTier.T2),
            ship("prinz_eugen", ShipType.HEAVY_CRUISER, ShipNationality.GERMANY, "欧根亲王", "Prinz Eugen", 28, 5, 32, NavalTier.T2),
            ship("yat_sen", ShipType.LIGHT_CRUISER, ShipNationality.CHINA, "逸仙", "Yat Sen", 10, 2, 20, NavalTier.T1),
            ship("glowworm", ShipType.DESTROYER, ShipNationality.UNITED_KINGDOM, "萤火虫", "Glowworm", 10, 1, 36, NavalTier.T1),
            ship("changchun", ShipType.DESTROYER, ShipNationality.CHINA, "长春", "Changchun", 16, 2, 39, NavalTier.T3),
            ship("u47", ShipType.SUBMARINE, ShipNationality.GERMANY, "U-47", "U-47", 10, 1, 18, NavalTier.T2),
            ship("missouri", ShipType.BATTLESHIP, ShipNationality.UNITED_STATES, "密苏里（BB-63）", "Missouri (BB-63)", 42, 9, 33.0, NavalTier.T4),
            ship("taihou", ShipType.AIRCRAFT_CARRIER, ShipNationality.JAPAN, "大凤", "Taihou", 36, 8, 33.3, NavalTier.T4));

    private record Snapshot(List<ShipDefinition> list, Map<ResourceLocation, ShipDefinition> byId) {
        static Snapshot of(Collection<ShipDefinition> entries) {
            LinkedHashMap<ResourceLocation, ShipDefinition> map = new LinkedHashMap<>();
            if (entries != null) {
                for (ShipDefinition def : entries) {
                    if (def != null && def.id() != null) {
                        map.put(def.id(), def);
                    }
                }
            }
            return new Snapshot(List.copyOf(map.values()), Map.copyOf(map));
        }
    }

    private static final Snapshot BUILTIN_SNAPSHOT = Snapshot.of(BUILTINS);
    private static volatile Snapshot active = BUILTIN_SNAPSHOT;

    // 动态只读列表视图：兼容历史 ShipDefinitions.ALL 调用并始终反映当前活跃数据包快照。
    public static final List<ShipDefinition> ALL = new DynamicList();

    private static final class DynamicList extends AbstractList<ShipDefinition> implements RandomAccess {
        @Override
        public ShipDefinition get(int index) {
            return active.list().get(index);
        }

        @Override
        public int size() {
            return active.list().size();
        }
    }

    private ShipDefinitions() {}

    public static double speedFromReferenceKnots(double referenceSpeed) {
        return referenceSpeed * 0.2 + 0.4;
    }

    private static ShipDefinition ship(String path, ShipType type, ShipNationality nationality, String chinese, String english,
                                       double health, double armor, double referenceSpeed, NavalTier tier) {
        return new ShipDefinition(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, path), type, nationality,
                java.util.stream.Stream.of(chinese, english).distinct().toList(),
                new ShipStats(health, armor, speedFromReferenceKnots(referenceSpeed)), tier);
    }

    public static List<ShipDefinition> all() {
        return active.list();
    }

    public static List<ShipDefinition> builtins() {
        return BUILTIN_SNAPSHOT.list();
    }

    public static @Nullable ShipDefinition byId(@Nullable ResourceLocation id) {
        return id == null ? null : active.byId().get(id);
    }

    // 原子替换活跃舰船目录；空集合保护回退内置快照，避免非法空包导致全服无舰。
    public static void replaceAll(@Nullable Collection<ShipDefinition> entries) {
        Snapshot next = Snapshot.of(entries);
        active = next.list().isEmpty() ? BUILTIN_SNAPSHOT : next;
    }

    public static void resetToBuiltins() {
        active = BUILTIN_SNAPSHOT;
    }
}
