package com.lex0v0.piranport.domain.expedition;

import java.util.Collection;
import org.jetbrains.annotations.Nullable;

// 从航线标签确定打捞箱类型。
public enum SalvageCrateKind {
    OCEAN("ocean"),
    MIXED("mixed"),
    RIFT("rift");

    private final String id;

    SalvageCrateKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "item.piranport.salvage_crate." + id;
    }

    public static @Nullable SalvageCrateKind byId(@Nullable String id) {
        for (SalvageCrateKind kind : values()) {
            if (kind.id.equals(id)) return kind;
        }
        return null;
    }

    public static SalvageCrateKind fromRouteTags(Collection<String> tags) {
        if (tags.contains("crate_rift")) return RIFT;
        if (tags.contains("crate_mixed")) return MIXED;
        return OCEAN;
    }
}
