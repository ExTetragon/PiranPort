package com.lex0v0.piranport.client;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;

// 舰装模型显示三档模式（第三人称本人背挂与第一人称侧翼共用，与战术轮盘实时同步）。
public enum RiggingDisplayMode implements TranslatableEnum {
    ALWAYS("always"),
    COMBAT_ONLY("combat_only"),
    OFF("off");

    private final String keySuffix;

    RiggingDisplayMode(String keySuffix) {
        this.keySuffix = keySuffix;
    }

    public boolean shouldRender(boolean combatModeActive) {
        return switch (this) {
            case ALWAYS -> true;
            case COMBAT_ONLY -> combatModeActive;
            case OFF -> false;
        };
    }

    public RiggingDisplayMode next() {
        RiggingDisplayMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public String translationKey() {
        return "gui.piranport.rigging_display_mode." + keySuffix;
    }

    @Override
    public Component getTranslatedName() {
        return Component.translatable(translationKey());
    }
}
