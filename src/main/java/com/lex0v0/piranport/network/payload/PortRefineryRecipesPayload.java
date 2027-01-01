package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeValidator;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import com.lex0v0.piranport.util.ModLog;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PortRefineryRecipesPayload(List<PortRefineryRecipeDefinition> recipes) implements CustomPacketPayload {
    public static final Type<PortRefineryRecipesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "port_refinery_recipes"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PortRefineryRecipesPayload> STREAM_CODEC =
            RecordStreamCodec.of(PortRefineryRecipesPayload.class);

    public void apply() {
        var byId = new LinkedHashMap<ResourceLocation, PortRefineryRecipeDefinition>();
        for (var recipe : recipes) {
            if (byId.put(recipe.id(), recipe) != null) {
                ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", "port_refinery",
                        "rejected", recipe.id(), "reason", "duplicate_id");
                return;
            }
        }
        var validated = PortRefineryRecipeValidator.validate(byId);
        if (!validated.rejected().isEmpty()) {
            var rejected = validated.rejected().getFirst();
            ModLog.warn(ModLog.Event.DATA_CATALOG, "catalog", "port_refinery",
                    "rejected", rejected.id(), "reason", rejected.reason());
            return;
        }
        PortRefineryCatalog.replaceAll(validated.accepted());
    }

    @Override public Type<PortRefineryRecipesPayload> type() { return TYPE; }
}
