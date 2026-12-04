package com.lex0v0.piranport.domain.npc;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 港区中枢统一设施枚举（纯领域定义）：覆盖 0.3.7 四设施与 0.3.8 港区学院零重构扩展。
public enum HarborFacilityType {
    ADMIRALTY("admiralty", 1 << 0, "piranport:admiralty", "block.piranport.admiralty", true),
    SHOP("shop", 1 << 1, "piranport:harbor_shop", "block.piranport.harbor_shop", true),
    ENGINEERING("engineering", 1 << 2, "piranport:engineering_bureau", "block.piranport.engineering_bureau", true),
    CANTEEN("canteen", 1 << 3, "piranport:harbor_canteen", "block.piranport.harbor_canteen", true),
    ACADEMY("academy", 1 << 4, "piranport:harbor_academy", "block.piranport.harbor_academy", false);

    private final String id;
    private final int bitMask;
    private final ResourceLocation blockId;
    private final String titleKey;
    private final boolean implemented;

    HarborFacilityType(String id, int bitMask, String blockId, String titleKey, boolean implemented) {
        this.id = id;
        this.bitMask = bitMask;
        this.blockId = ResourceLocation.parse(blockId);
        this.titleKey = titleKey;
        this.implemented = implemented;
    }

    public String id() { return id; }
    public int bitMask() { return bitMask; }
    public ResourceLocation blockId() { return blockId; }
    public String titleKey() { return titleKey; }
    public boolean implemented() { return implemented; }

    public ResourceLocation actionId() {
        return ResourceLocation.fromNamespaceAndPath("piranport", "facility_" + id);
    }

    public boolean isPresentIn(int facilitiesMask) {
        return (facilitiesMask & bitMask) != 0;
    }

    public static @Nullable HarborFacilityType byId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        if (norm.startsWith("facility_")) {
            norm = norm.substring("facility_".length());
        }
        for (var type : values()) {
            if (type.id.equals(norm)) return type;
        }
        return null;
    }

    public static @Nullable HarborFacilityType byActionId(@Nullable ResourceLocation id) {
        if (id == null) return null;
        return byId(id.getPath());
    }

    public static @Nullable HarborFacilityType byBlockId(@Nullable ResourceLocation blockId) {
        if (blockId == null) return null;
        for (var type : values()) {
            if (type.blockId.equals(blockId)) return type;
        }
        return null;
    }
}
