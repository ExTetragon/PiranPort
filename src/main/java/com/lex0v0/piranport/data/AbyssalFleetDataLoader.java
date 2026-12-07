package com.lex0v0.piranport.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetMemberSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetTemplate;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationRole;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireMode;
import com.lex0v0.piranport.domain.abyssal.AbyssalFriendlyFireSpec;
import com.lex0v0.piranport.domain.abyssal.AbyssalGarrisonSite;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.codec.RecordCodec;
import com.lex0v0.piranport.util.ModLog;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

// 纯服务端深海编队模板加载器：读取 data/<ns>/piranport/abyssal_fleets/*.json 并原子替换 AbyssalFleetCatalog。
public final class AbyssalFleetDataLoader extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "piranport/abyssal_fleets";

    private record MemberDto(AbyssalFormationRole role, boolean required, String minDifficulty,
                             @Nullable Boolean flagshipCandidate, @Nullable ResourceLocation spec,
                             @Nullable String hull, @Nullable String garrisonSite) {}
    private record RootDto(@Nullable String id, AbyssalFormationType formation,
                           boolean allowFlagshipHandover, List<MemberDto> members) {}

    private static final Codec<MemberDto> MEMBER_CODEC = RecordCodec.builder(MemberDto.class)
            .defaultValue("role", AbyssalFormationRole.MAIN_LINE).defaultValue("required", true)
            .defaultValue("minDifficulty", "EASY").nullable("flagshipCandidate", "spec", "hull", "garrisonSite").build();
    private static final Codec<RootDto> ROOT_CODEC = RecordCodec.builder(RootDto.class)
            .nullable("id").defaultValue("formation", AbyssalFormationType.DOUBLE_LINE)
            .defaultValue("allowFlagshipHandover", false).codec("members", MEMBER_CODEC.listOf()).build();

    public AbyssalFleetDataLoader() {
        super(CodecDataLoader.GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, AbyssalFleetTemplate> loaded = CodecDataLoader.parseIdMap(
                "abyssal_fleets", objects, AbyssalFleetDataLoader::parseTemplate, AbyssalFleetTemplate::id, false);
        AbyssalFleetCatalog.replaceFromData(loaded);
        ModLog.debug(ModLog.Event.DATA_CATALOG, "catalog", "abyssal_fleets",
                "loaded", loaded.size(), "totalActive", AbyssalFleetCatalog.allMap().size());
    }

    public static @Nullable AbyssalFleetTemplate parseTemplate(ResourceLocation fileId, JsonObject root) {
        RootDto d = CodecDataLoader.decode(ROOT_CODEC, root);
        ResourceLocation parsedId = d.id != null ? ResourceLocation.tryParse(d.id) : null;
        ResourceLocation id = parsedId != null ? parsedId : fileId;
        if (d.members.isEmpty()) throw new IllegalArgumentException("Fleet template has no members: " + id);
        List<AbyssalFleetMemberSpec> members = d.members.stream().map(m -> {
            int minDiff = AbyssalFleetMemberSpec.parseMinDifficulty(m.minDifficulty);
            boolean flagCand = m.flagshipCandidate != null ? m.flagshipCandidate : m.role == AbyssalFormationRole.FLAGSHIP;
            if (m.spec != null) {
                return new AbyssalFleetMemberSpec(m.role, m.spec, null, null, flagCand, m.required, minDiff);
            }
            AbyssalHullClass hull = AbyssalHullClass.tryParse(m.hull != null ? m.hull : "");
            if (hull == null || hull == AbyssalHullClass.TARGET_DUMMY) {
                throw new IllegalArgumentException("Invalid or missing hull in fleet template " + id);
            }
            AbyssalGarrisonSite site = AbyssalGarrisonSite.tryParse(m.garrisonSite != null ? m.garrisonSite : "OUTPOST");
            return new AbyssalFleetMemberSpec(m.role, null, hull, site != null ? site : AbyssalGarrisonSite.OUTPOST,
                    flagCand, m.required, minDiff);
        }).toList();
        return new AbyssalFleetTemplate(id, d.formation, d.allowFlagshipHandover, parseFriendlyFire(root), members);
    }

    private static AbyssalFriendlyFireSpec parseFriendlyFire(JsonObject root) {
        JsonElement elem = root.get("friendly_fire_override");
        if (elem == null || elem.isJsonNull()) return AbyssalFriendlyFireSpec.INHERIT;
        if (elem.isJsonPrimitive()) {
            AbyssalFriendlyFireMode mode = AbyssalFriendlyFireMode.tryParse(elem.getAsString());
            return mode == null ? AbyssalFriendlyFireSpec.INHERIT
                    : new AbyssalFriendlyFireSpec(mode, AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER);
        }
        if (elem.isJsonObject()) {
            JsonObject obj = elem.getAsJsonObject();
            AbyssalFriendlyFireMode mode = AbyssalFriendlyFireMode.tryParse(GsonHelper.getAsString(obj, "mode", "INHERIT"));
            float mult = obj.has("damage_multiplier")
                    ? GsonHelper.getAsFloat(obj, "damage_multiplier")
                    : AbyssalFriendlyFireSpec.INHERIT_MULTIPLIER;
            return new AbyssalFriendlyFireSpec(mode == null ? AbyssalFriendlyFireMode.INHERIT : mode, mult);
        }
        return AbyssalFriendlyFireSpec.INHERIT;
    }
}
