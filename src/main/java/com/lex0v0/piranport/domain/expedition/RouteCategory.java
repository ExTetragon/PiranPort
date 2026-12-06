package com.lex0v0.piranport.domain.expedition;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

// 无线物流的固定分类及默认溢出通道。
public enum RouteCategory {
    CRUDE_OIL(true),
    FUEL_OIL(true),
    RAW_ORES(false),
    SALVAGE_CRATES(false),
    METAL_INGOTS(false),
    AMMO_MATERIALS(false),
    BLUEPRINTS_AND_SUPPLIES(false),
    OCEAN_AND_MISC(false),
    DEFAULT_OVERFLOW(false);

    private static final List<RouteCategory> ITEM_CATEGORIES = Arrays.stream(values())
            .filter(category -> !category.isFluid())
            .toList();

    private final String id = name().toLowerCase(Locale.ROOT);
    private final boolean fluid;

    RouteCategory(boolean fluid) {
        this.fluid = fluid;
    }

    public String id() {
        return id;
    }

    public boolean isFluid() {
        return fluid;
    }

    public String translationKey() {
        return "gui.piranport.logistics.category." + id;
    }

    public static @Nullable RouteCategory byId(@Nullable String id) {
        for (RouteCategory category : values()) {
            if (category.id.equals(id)) return category;
        }
        return null;
    }

    public static List<RouteCategory> itemCategories() {
        return ITEM_CATEGORIES;
    }
}
