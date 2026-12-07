package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.domain.equipment.EquipmentCategory;
import com.lex0v0.piranport.domain.rigging.RiggingFitEvaluator;
import com.lex0v0.piranport.domain.rigging.RiggingFitExceptions;
import com.lex0v0.piranport.domain.ship.ShipType;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 服务端配装特许例外加载器：读取 data/<ns>/piranport/rigging_fit_exceptions/*.json 并原子替换 RiggingFitExceptions。
public final class RiggingFitExceptionDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/rigging_fit_exceptions";

    private record RuleDto(String action, @Nullable ResourceLocation ship, @Nullable ShipType shipType,
                           @Nullable ResourceLocation equipment, @Nullable EquipmentCategory category) {}

    private static final Codec<RuleDto> RULE_CODEC = RecordCodec.builder(RuleDto.class)
            .nullable("ship", "shipType", "equipment", "category").build();

    public RiggingFitExceptionDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<RiggingFitExceptions.Rule> rules = parseAll(objects);
        RiggingFitExceptions.replaceAll(rules);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "rigging_fit_exceptions", "count", rules.size());
    }

    public static List<RiggingFitExceptions.Rule> parseAll(Map<ResourceLocation, JsonElement> objects) {
        List<RiggingFitExceptions.Rule> out = new ArrayList<>();
        CodecDataLoader.forEachObject("rigging_fit_exceptions", objects, true, (fileId, root) -> {
            if (root.has("rules") && root.get("rules").isJsonArray()) {
                for (JsonElement item : root.getAsJsonArray("rules")) {
                    if (!item.isJsonObject()) continue;
                    RiggingFitExceptions.Rule rule = parseRule(fileId, item.getAsJsonObject());
                    if (rule != null) out.add(rule);
                }
            } else if (root.has("action")) {
                RiggingFitExceptions.Rule rule = parseRule(fileId, root);
                if (rule != null) out.add(rule);
            }
        });
        return List.copyOf(out);
    }

    private static @Nullable RiggingFitExceptions.Rule parseRule(ResourceLocation fileId, JsonObject obj) {
        try {
            RuleDto d = CodecDataLoader.decode(RULE_CODEC, obj);
            RiggingFitEvaluator.ModelException action = switch (d.action.trim().toLowerCase(Locale.ROOT)) {
                case "allow" -> RiggingFitEvaluator.ModelException.ALLOW;
                case "forbid" -> RiggingFitEvaluator.ModelException.FORBID;
                default -> throw new IllegalArgumentException("invalid action " + d.action);
            };
            RiggingFitExceptions.Scope scope;
            if (d.ship != null) scope = RiggingFitExceptions.Scope.SHIP;
            else if (d.shipType != null) scope = RiggingFitExceptions.Scope.SHIP_TYPE;
            else throw new IllegalArgumentException("missing ship or ship_type");

            RiggingFitExceptions.TargetKind targetKind;
            if (d.equipment != null) targetKind = RiggingFitExceptions.TargetKind.EQUIPMENT;
            else if (d.category != null) targetKind = RiggingFitExceptions.TargetKind.CATEGORY;
            else throw new IllegalArgumentException("missing equipment or category");

            return new RiggingFitExceptions.Rule(scope, d.ship, d.shipType, targetKind, d.equipment, d.category, action);
        } catch (RuntimeException ex) {
            ModLog.warn(ModLog.Event.DATA_CATALOG, "fit_exception_file", fileId, "error", ex.getMessage());
            return null;
        }
    }
}
