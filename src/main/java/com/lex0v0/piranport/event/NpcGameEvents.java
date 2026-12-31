package com.lex0v0.piranport.event;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.advancement.ModAdvancements;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.content.worldgen.structure.LoadedSeaMarkerIndex;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModDamageTypes;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import com.lex0v0.piranport.util.InventoryUtil;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Game 总线港区 NPC 事件：首登初始舰礼包、击杀/防空/制造委托推进、零强载遗迹简报自动解锁。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class NpcGameEvents {
    private static final ResourceLocation VANILLA_KILL_A_MOB =
            ResourceLocation.withDefaultNamespace("adventure/kill_a_mob");

    private record BriefingCheckState(
            ResourceKey<Level> dimension,
            long chunkKey,
            long blockPosLong,
            long structureGen,
            long catalogRev,
            boolean chunkClear) {}

    private static final Map<UUID, BriefingCheckState> BRIEFING_CHECK_CACHE = new ConcurrentHashMap<>();

    private NpcGameEvents() {}

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            BRIEFING_CHECK_CACHE.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BRIEFING_CHECK_CACHE.clear();
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        boolean gaveStarter = false;
        if (Config.GIVE_STARTER_SHIP_PACK.get() && !ledger.starterPackGranted()) {
            ledger.markStarterPackGranted();
            InventoryUtil.giveOrDrop(sp, new ItemStack(ModItems.STARTER_SHIP_PACK.get()));
            sp.displayClientMessage(Component.translatable("message.piranport.starter_pack.granted"), false);
            gaveStarter = true;
        }
        if (Config.GIVE_HARBOR_MANUAL_ON_JOIN.get() && !ledger.harborManualGranted()) {
            ledger.markHarborManualGranted();
            InventoryUtil.giveOrDrop(sp, new ItemStack(ModItems.HARBOR_MANUAL.get()));
            if (!gaveStarter) {
                sp.displayClientMessage(Component.translatable("message.piranport.harbor_manual.granted"), false);
            }
        }
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), sp.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);
        NpcNetworking.syncLedgerTo(sp, null);
    }

    @SubscribeEvent
    public static void onItemPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer sp
                && event.getOriginalStack().is(ModItems.ABYSSAL_PORTAL_FRAGMENT.get())) {
            hintPortalGuideOnce(sp);
        }
    }

    @SubscribeEvent
    public static void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp
                && "piranport:exploration/discover_portal_ruin".equals(event.getAdvancement().id().toString())) {
            hintPortalGuideOnce(sp);
        }
    }

    private static void hintPortalGuideOnce(ServerPlayer sp) {
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        if (!ledger.portalFragmentHinted()) {
            ledger.markPortalFragmentHinted();
            sp.displayClientMessage(Component.translatable("message.piranport.harbor_manual.portal_fragment_hint"), true);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        // 演习标靶绝不计入任何战斗委托。
        if (victim instanceof NavalTargetDummyEntity || victim instanceof AerialTargetDummyEntity) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        ServerPlayer sp = attacker instanceof ServerPlayer direct
                ? direct
                : (victim.getKillCredit() instanceof ServerPlayer credit ? credit : null);
        if (sp == null || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity abyssalVictim =
                victim instanceof com.lex0v0.piranport.content.entity.abyssal.AbstractAbyssalShipEntity ship ? ship : null;
        if (abyssalVictim != null || victim.getType().is(ModDamageTypes.ABYSSAL_ENTITIES)) {
            grantMonsterHunterIfNeeded(sp);
        }
        if (!(attacker instanceof ServerPlayer)) {
            return;
        }
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), sp.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);

        ResourceLocation victimId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        boolean changed = ledger.advanceMatchingCommissions(def -> {
            if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ENTITY_TYPE) {
                return def.target().equals(victimId);
            }
            if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ENTITY_TAG) {
                TagKey<EntityType<?>> tag = TagKey.create(Registries.ENTITY_TYPE, def.target());
                return victim.getType().is(tag);
            }
            if (abyssalVictim != null && def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ABYSSAL_SPEC) {
                return def.target().equals(abyssalVictim.specId());
            }
            if (abyssalVictim != null && def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ABYSSAL_TIER) {
                var required = com.lex0v0.piranport.domain.abyssal.AbyssalTier.tryParse(def.target().getPath());
                return required != null && abyssalVictim.activeSpec().tier().isAtLeast(required);
            }
            return false;
        }, 1);
        if (changed) {
            NpcNetworking.syncLedgerTo(sp, null);
        }
        // 0.3.8 实战击杀推进单核熟练度、战术研修进度与弹药整备触发（演习靶与友方 NPC 已排除）。
        com.lex0v0.piranport.rigging.CoreTacticRuntime.onRealEnemyKill(sp, victim);
    }

    // 原版 minecraft:adventure/kill_a_mob（怪物猎人）硬编码 36 种原版生物列表；击杀深海舰/深海要塞炮台时补发该原版进度，不覆写原版数据包且不干扰“怪物狩猎大全”。
    private static void grantMonsterHunterIfNeeded(ServerPlayer player) {
        var server = player.getServer();
        if (server == null) return;
        var advancement = server.getAdvancements().get(VANILLA_KILL_A_MOB);
        if (advancement == null) return;
        var progress = player.getAdvancements().getOrStartProgress(advancement);
        if (progress.isDone()) return;
        for (String criterion : advancement.value().criteria().keySet()) {
            player.getAdvancements().award(advancement, criterion);
            return;
        }
    }

    public static void recordHostileAircraftKill(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return;
        ModAdvancements.grant(player, ModAdvancements.AIR_DEFENSE_ACE);
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);
        if (ledger.advanceMatchingCommissions(
                def -> def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_HOSTILE_AIRCRAFT, 1)) {
            NpcNetworking.syncLedgerTo(player, null);
        }
    }

    public static void recordManufacturingAction(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return;
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ADMIRALTY_PROFILE_ID);
        if (ledger.advanceMatchingCommissions(
                def -> def.objectiveType() == NpcCommissionDefinition.ObjectiveType.CRAFT_SHIPYARD_OR_FACTORY, 1)) {
            NpcNetworking.syncLedgerTo(player, null);
        }
    }

    // 低频（40t）零强载检测玩家是否踏入遗迹结构包围盒，自动免费解锁对应调查简报；按全解锁/无结构区块/坐标早退。
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.tickCount % 40 != 0 || !(sp.level() instanceof ServerLevel sl)) return;

        NpcCatalog.Snapshot catalog = NpcCatalog.snapshot();
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        boolean hasPendingBriefing = false;
        for (NpcBriefingDefinition briefing : catalog.briefings().values()) {
            if (!briefing.autoUnlockStructures().isEmpty() && !ledger.isBriefingUnlocked(briefing.id())) {
                hasPendingBriefing = true;
                break;
            }
        }
        if (!hasPendingBriefing) {
            return;
        }

        BlockPos pos = sp.blockPosition();
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        long chunkKey = ChunkPos.asLong(cx, cz);
        long posLong = pos.asLong();
        long structGen = LoadedSeaMarkerIndex.structureGeneration(sl);
        long catalogRev = catalog.revision();
        ResourceKey<Level> dim = sl.dimension();
        UUID playerId = sp.getUUID();
        BriefingCheckState prev = BRIEFING_CHECK_CACHE.get(playerId);
        if (prev != null && prev.dimension() == dim && prev.structureGen() == structGen && prev.catalogRev() == catalogRev) {
            if (prev.chunkKey() == chunkKey && (prev.chunkClear() || prev.blockPosLong() == posLong)) {
                return;
            }
        }

        if (!AbyssalSpawnGuard.chunkIntersectsAnyExpandedStructure(sl, cx, cz)) {
            BRIEFING_CHECK_CACHE.put(playerId, new BriefingCheckState(dim, chunkKey, posLong, structGen, catalogRev, true));
            return;
        }
        BRIEFING_CHECK_CACHE.put(playerId, new BriefingCheckState(dim, chunkKey, posLong, structGen, catalogRev, false));

        Set<ResourceLocation> structures = AbyssalSpawnGuard.findLoadedStructureIdsAt(sl, pos);
        if (structures.isEmpty()) return;

        boolean unlockedAny = false;
        for (NpcBriefingDefinition briefing : catalog.briefings().values()) {
            if (ledger.isBriefingUnlocked(briefing.id())) continue;
            for (ResourceLocation structId : briefing.autoUnlockStructures()) {
                if (structures.contains(structId)) {
                    if (ledger.unlockBriefing(briefing.id())) {
                        unlockedAny = true;
                        sp.displayClientMessage(Component.translatable(
                                "message.piranport.briefing.unlocked",
                                Component.translatable(briefing.titleKey())), true);
                    }
                    break;
                }
            }
        }
        if (unlockedAny) {
            NpcNetworking.syncLedgerTo(sp, null);
        }
    }
}
