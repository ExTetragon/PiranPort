package com.lex0v0.piranport.domain.decisive;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

// 决战副岛标识与削弱位。
public enum DecisiveSubNodeType {
    SUB_A_AIRFIELD(1 << 0, "sub_a", 0xFF33D6FF, 0.0),
    SUB_B_FORTRESS(1 << 1, "sub_b", 0xFFFF8A33, 120.0),
    SUB_C_PORT(1 << 2, "sub_c", 0xFFB855FF, 240.0);

    public static final int ALL_WEAKENED_MASK = 0b111;

    private final int bitMask;
    private final String id;
    private final ResourceLocation specId;
    private final int beamColorArgb;
    private final double baseAngleDeg;

    DecisiveSubNodeType(int bitMask, String id, int beamColorArgb, double baseAngleDeg) {
        this.bitMask = bitMask;
        this.id = id;
        this.specId = ResourceLocation.fromNamespaceAndPath("piranport", "decisive_node_" + id);
        this.beamColorArgb = beamColorArgb;
        this.baseAngleDeg = baseAngleDeg;
    }

    public int bitMask() {
        return bitMask;
    }

    public String id() {
        return id;
    }

    public ResourceLocation specId() {
        return specId;
    }

    public int beamColorArgb() {
        return beamColorArgb;
    }

    public double baseAngleDeg() {
        return baseAngleDeg;
    }

    public String displayNameKey() {
        return "decisive.piranport.sub_node." + id;
    }

    public String weakenedMessageKey() {
        return "message.piranport.decisive.weakened." + id;
    }

    public boolean isWeakened(int mask) {
        return (mask & bitMask) != 0;
    }

    public static int countWeakened(int mask) {
        return Integer.bitCount(mask & ALL_WEAKENED_MASK);
    }

    public static Optional<DecisiveSubNodeType> fromBitMask(int bitMask) {
        for (DecisiveSubNodeType node : values()) {
            if (node.bitMask == bitMask) return Optional.of(node);
        }
        return Optional.empty();
    }

    public static Optional<DecisiveSubNodeType> fromId(String id) {
        for (DecisiveSubNodeType node : values()) {
            if (node.id.equals(id)) return Optional.of(node);
        }
        return Optional.empty();
    }
}
