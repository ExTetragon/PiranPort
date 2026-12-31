package com.lex0v0.piranport.network.payload;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.domain.expedition.PortRefineryCatalog;
import com.lex0v0.piranport.domain.expedition.PortRefineryRecipeDefinition;
import com.lex0v0.piranport.network.codec.RecordStreamCodec;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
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
        PortRefineryCatalog.replaceAll(recipes.stream().collect(
                Collectors.toMap(PortRefineryRecipeDefinition::id, Function.identity())));
    }

    @Override public Type<PortRefineryRecipesPayload> type() { return TYPE; }
}
