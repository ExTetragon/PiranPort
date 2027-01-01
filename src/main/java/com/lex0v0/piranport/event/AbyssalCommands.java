package com.lex0v0.piranport.event;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalFleetSquad;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalShipSpawner;
import com.lex0v0.piranport.content.entity.abyssal.AbyssalSquadManager;
import com.lex0v0.piranport.content.harbor.HarborRegistrySavedData;
import com.lex0v0.piranport.domain.abyssal.AbyssalFleetCatalog;
import com.lex0v0.piranport.domain.abyssal.AbyssalFormationType;
import com.lex0v0.piranport.domain.abyssal.AbyssalHullClass;
import com.lex0v0.piranport.domain.abyssal.AbyssalShipSpecCatalog;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

// 0.3.9 / 0.3.11 深海具体型号与编队管理调试指令：支持单舰 SpecId 召唤、编队模板召唤（可选阵型覆盖）及活跃编队检视。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class AbyssalCommands {
    private static final SuggestionProvider<CommandSourceStack> SPEC_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(
                    AbyssalShipSpecCatalog.allMap().entrySet().stream()
                            .filter(e -> e.getValue().hullClass() != AbyssalHullClass.TARGET_DUMMY)
                            .map(java.util.Map.Entry::getKey),
                    builder);

    private static final SuggestionProvider<CommandSourceStack> FLEET_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(AbyssalFleetCatalog.allMap().keySet(), builder);

    private static final SuggestionProvider<CommandSourceStack> FORMATION_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    Arrays.stream(AbyssalFormationType.values()).map(AbyssalFormationType::name),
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
                                                                        BoolArgumentType.getBool(ctx, "flagship")))))))
                                .then(Commands.literal("fleet")
                                        .then(Commands.literal("list")
                                                .executes(ctx -> listFleets(ctx.getSource())))
                                        .then(Commands.literal("inspect")
                                                .executes(ctx -> inspectFleets(ctx.getSource())))
                                        .then(Commands.literal("spawn")
                                                .then(Commands.argument("fleet", ResourceLocationArgument.id())
                                                        .suggests(FLEET_SUGGESTIONS)
                                                        .executes(ctx -> spawnFleet(
                                                                ctx.getSource(),
                                                                ResourceLocationArgument.getId(ctx, "fleet"),
                                                                ctx.getSource().getPosition(),
                                                                null))
                                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                                .executes(ctx -> spawnFleet(
                                                                        ctx.getSource(),
                                                                        ResourceLocationArgument.getId(ctx, "fleet"),
                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                        null))
                                                                .then(Commands.argument("formation", StringArgumentType.word())
                                                                        .suggests(FORMATION_SUGGESTIONS)
                                                                        .executes(ctx -> spawnFleet(
                                                                                ctx.getSource(),
                                                                                ResourceLocationArgument.getId(ctx, "fleet"),
                                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                                StringArgumentType.getString(ctx, "formation")))))))))
                        .then(Commands.literal("harbor")
                                .then(Commands.literal("release")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> releasePlayerHarbors(
                                                        ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))))));
    }

    private static int releasePlayerHarbors(CommandSourceStack source, ServerPlayer target) {
        ServerLevel overworld = source.getServer().overworld();
        int released = HarborRegistrySavedData.get(overworld).deregisterAllOwnedBy(overworld, target.getUUID());
        if (released > 0) {
            source.sendSuccess(() -> Component.translatable(
                    "message.piranport.admiralty.command_released", target.getName(), released), true);
        } else {
            source.sendSuccess(() -> Component.translatable(
                    "message.piranport.admiralty.command_none", target.getName()), false);
        }
        return released;
    }

    private static int listSpecs(CommandSourceStack source) {
        int total = (int) AbyssalShipSpecCatalog.allMap().values().stream()
                .filter(s -> s.hullClass() != AbyssalHullClass.TARGET_DUMMY)
                .count();
        source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.list_specs", total), false);
        return total;
    }

    private static int spawnSpec(CommandSourceStack source, ResourceLocation specId, Vec3 pos, boolean flagship) {
        AbstractAbyssalShipEntity spawned = AbyssalShipSpawner.spawnBySpec(
                source.getLevel(), specId, pos, null, MobSpawnType.COMMAND, flagship);
        if (spawned == null) {
            source.sendFailure(Component.translatable("message.piranport.command.abyssal.unknown_spec", specId.toString()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                flagship ? "message.piranport.command.abyssal.spawned_spec_flagship"
                        : "message.piranport.command.abyssal.spawned_spec",
                spawned.getDisplayName(), specId.toString()), true);
        return 1;
    }

    private static int listFleets(CommandSourceStack source) {
        var map = AbyssalFleetCatalog.allMap();
        String names = map.keySet().stream().map(ResourceLocation::toString).sorted().reduce((a, b) -> a + ", " + b).orElse("-");
        source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.list_fleets", map.size(), names), false);
        return map.size();
    }

    private static int spawnFleet(CommandSourceStack source, ResourceLocation fleetId, Vec3 pos, @Nullable String formationRaw) {
        AbyssalFormationType formationOverride = null;
        if (formationRaw != null && !formationRaw.isBlank()) {
            formationOverride = AbyssalFormationType.tryParse(formationRaw);
            if (formationOverride == null) {
                source.sendFailure(Component.translatable("message.piranport.command.abyssal.unknown_formation", formationRaw));
                return 0;
            }
        }
        AbyssalShipSpawner.FleetSpawnResult result = AbyssalShipSpawner.spawnFleet(
                source.getLevel(), fleetId, pos, null, formationOverride, MobSpawnType.COMMAND);
        if (result == null || result.spawned().isEmpty()) {
            source.sendFailure(Component.translatable("message.piranport.command.abyssal.unknown_fleet", fleetId.toString()));
            return 0;
        }
        String shortId = result.squadId().toString().substring(0, 8);
        source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.spawned_fleet",
                fleetId.toString(), result.formation().name(), shortId, result.spawned().size()), true);
        return result.spawned().size();
    }

    private static int inspectFleets(CommandSourceStack source) {
        ServerLevel sl = source.getLevel();
        Vec3 origin = source.getPosition();
        List<AbyssalFleetSquad> active = new ArrayList<>(AbyssalSquadManager.get(sl).activeSquads());
        if (active.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.inspect_empty"), false);
            return 0;
        }
        active.sort(Comparator.comparingDouble(s -> s.anchorPos().distanceToSqr(origin)));
        source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.inspect_header", active.size()), false);
        int shown = 0;
        for (AbyssalFleetSquad squad : active) {
            if (shown++ >= 8) break;
            String shortId = squad.squadId().toString().substring(0, 8);
            double dist = Math.sqrt(squad.anchorPos().distanceToSqr(origin));
            Component flagName = Component.translatable("message.piranport.command.abyssal.flagship_none");
            if (squad.activeFlagshipUuid() != null) {
                Entity flagEnt = sl.getEntity(squad.activeFlagshipUuid());
                if (flagEnt != null) {
                    flagName = flagEnt.getDisplayName();
                }
            }
            int loadedCount = squad.collectLoadedAliveMembers(sl).size();
            Component rowFlag = flagName;
            String distStr = String.format(Locale.ROOT, "%.1f", dist);
            source.sendSuccess(() -> Component.translatable("message.piranport.command.abyssal.inspect_row",
                    shortId, squad.formation().name(), squad.state().name(),
                    loadedCount, distStr, rowFlag, squad.activeContactCount()), false);
        }
        return active.size();
    }
}
