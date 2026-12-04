package com.lex0v0.piranport.domain.npc;

import com.lex0v0.piranport.domain.ship.ShipSize;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

// 无目标船型的分支始终生效，船型分支只在对应变身态生效。
public enum EngineeringBranch {
    GENERAL_READINESS("general_readiness", null),
    PORT_LOGISTICS("port_logistics", null),
    SMALL_SHIP("small_ship", ShipSize.SMALL),
    MEDIUM_SHIP("medium_ship", ShipSize.MEDIUM),
    LARGE_SHIP("large_ship", ShipSize.LARGE);

    private final String id;
    private final @Nullable ShipSize targetShipSize;

    EngineeringBranch(String id, @Nullable ShipSize targetShipSize) {
        this.id = id;
        this.targetShipSize = targetShipSize;
    }

    public String id() { return id; }
    public String translationKey() { return "engineering.piranport.branch." + id; }
    public @Nullable ShipSize targetShipSize() { return targetShipSize; }

    public static Optional<EngineeringBranch> tryParse(@Nullable String raw) {
        if (raw == null) return Optional.empty();
        String key = raw.trim();
        for (EngineeringBranch branch : values()) {
            if (branch.id.equalsIgnoreCase(key) || branch.name().equalsIgnoreCase(key)) return Optional.of(branch);
        }
        return Optional.empty();
    }

    public static EngineeringBranch parse(@Nullable String raw) {
        return tryParse(raw).orElse(GENERAL_READINESS);
    }
}
