package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

// 0.3.9 深海具体型号管理与调试指令：支持按 SpecId 自由召唤任意型号/旗舰并列出当前数据包已加载型号目录。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalCommands {
    private static final SuggestionProvider<CommandSourceStack> SPEC_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(
                    AbyssalShipSpecCatalog.allMap().entrySet().stream()
                            .filter(e -> e.getValue().hullClass() != AbyssalHullClass.TARGET_DUMMY)
                            .map(java.util.Map.Entry::getKey),
                    builder);

    private AbyssalCommands() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("piranport")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("abyssal")
                                .then(Commands.literal("list")
                                        .executes(ctx -> listSpecs(ctx.getSource())))
                                .then(Commands.literal("spawn")
                                        .then(Commands.argument("spec", ResourceLocationArgument.id())
                                                .suggests(SPEC_SUGGESTIONS)
                                                .executes(ctx -> spawnSpec(
                                                        ctx.getSource(),
                                                        ResourceLocationArgument.getId(ctx, "spec"),
                                                        ctx.getSource().getPosition(),
                                                        false))
                                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                                        .executes(ctx -> spawnSpec(
                                                                ctx.getSource(),
                                                                ResourceLocationArgument.getId(ctx, "spec"),
                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                false))
                                                        .then(Commands.argument("flagship", BoolArgumentType.bool())
                                                                .executes(ctx -> spawnSpec(
                                                                        ctx.getSource(),
                                                                        ResourceLocationArgument.getId(ctx, "spec"),
                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                        BoolArgumentType.getBool(ctx, "flagship")))))))));
    }

    private static int listSpecs(CommandSourceStack source) {
        int total = (int) AbyssalShipSpecCatalog.allMap().values().stream()
                .filter(s -> s.hullClass() != AbyssalHullClass.TARGET_DUMMY)
                .count();
        source.sendSuccess(() -> Component.literal("[PiranPort] Loaded abyssal ship specs: " + total), false);
        return total;
    }

    private static int spawnSpec(CommandSourceStack source, ResourceLocation specId, Vec3 pos, boolean flagship) {
        AbstractAbyssalShipEntity spawned = AbyssalShipSpawner.spawnBySpec(
                source.getLevel(), specId, pos, null, MobSpawnType.COMMAND, flagship);
        if (spawned == null) {
            source.sendFailure(Component.literal("[PiranPort] Unknown or non-spawnable abyssal spec: " + specId));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[PiranPort] Spawned ")
                .append(spawned.getDisplayName())
                .append(Component.literal(" (" + specId + (flagship ? ", flagship" : "") + ")")), true);
        return 1;
    }
}
