package com.lex0v0.piranport.event;

import com.lex0v0.piranport.Config;
import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.entity.abyssal.AerialTargetDummyEntity;
import com.lex0v0.piranport.content.entity.abyssal.NavalTargetDummyEntity;
import com.lex0v0.piranport.content.item.StarterShipPackItem;
import com.lex0v0.piranport.content.worldgen.structure.AbyssalSpawnGuard;
import com.lex0v0.piranport.domain.npc.NpcBriefingDefinition;
import com.lex0v0.piranport.domain.npc.NpcCatalog;
import com.lex0v0.piranport.domain.npc.NpcCommissionDefinition;
import com.lex0v0.piranport.network.NpcNetworking;
import com.lex0v0.piranport.registry.ModAttachments;
import com.lex0v0.piranport.registry.ModItems;
import com.lex0v0.piranport.registry.ModVillagers;
import com.lex0v0.piranport.rigging.npc.PlayerNpcLedgerData;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;

// Game 总线 NPC 事件：首登初始舰礼包、村民交易与退职菜系清空、击杀/防空/制造委托推进、零强载遗迹简报自动解锁。
@EventBusSubscriber(modid = PiranPort.MODID)
public final class NpcGameEvents {
    private NpcGameEvents() {}

    @SubscribeEvent
    public static void onVillagerTrades(VillagerTradesEvent event) {
        ModVillagers.onVillagerTrades(event);
    }

    // 在玩家右键已转职的港区炊事员/海港工匠前，如检测到历史空交易表则自动按现行数据目录补齐，避免旧存档村民摇头拒交易。
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide) return;
        if (event.getTarget() instanceof Villager villager) {
            ModVillagers.repairEmptyOffersIfNeeded(villager);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        if (Config.GIVE_STARTER_SHIP_PACK.get() && !ledger.starterPackGranted()) {
            ledger.markStarterPackGranted();
            StarterShipPackItem.giveOrDrop(sp, new ItemStack(ModItems.STARTER_SHIP_PACK.get()));
            sp.displayClientMessage(Component.translatable("message.piranport.starter_pack.granted"), false);
        }
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), sp.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);
        NpcNetworking.syncLedgerTo(sp, null);
    }

    // 村民未成交退职（NONE 且 xp==0）时清空菜系变种，允许玩家重拆海军锅重选菜系；一旦成交永久锁定。
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        Entity ent = event.getEntity();
        if (ent.level().isClientSide || ent.tickCount % 40 != 0) return;
        if (ent instanceof Villager villager
                && villager.getVillagerData().getProfession() == VillagerProfession.NONE
                && villager.getVillagerXp() == 0) {
            String variant = villager.getData(ModAttachments.VILLAGER_VARIANT);
            if (variant != null && !variant.isBlank()) {
                villager.setData(ModAttachments.VILLAGER_VARIANT, "");
            }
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
        if (!(attacker instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), sp.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);

        ResourceLocation victimId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        boolean changed = ledger.advanceMatchingCommissions(def -> {
            if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ENTITY_TYPE) {
                return def.target().equals(victimId);
            }
            if (def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_ENTITY_TAG) {
                TagKey<EntityType<?>> tag = TagKey.create(Registries.ENTITY_TYPE, def.target());
                return victim.getType().is(tag);
            }
            return false;
        }, 1);
        if (changed) {
            NpcNetworking.syncLedgerTo(sp, null);
        }
    }

    // 供 NavalAircraftEntity 在玩家击落敌方深海舰载机时回调。
    public static void recordHostileAircraftKill(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return;
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);
        if (ledger.advanceMatchingCommissions(
                def -> def.objectiveType() == NpcCommissionDefinition.ObjectiveType.KILL_HOSTILE_AIRCRAFT, 1)) {
            NpcNetworking.syncLedgerTo(player, null);
        }
    }

    // 供船坞与开发工厂开工时回调，推进军工整备日常（不破坏机器无主共享模型）。
    public static void recordManufacturingAction(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return;
        PlayerNpcLedgerData ledger = player.getData(ModAttachments.PLAYER_NPC_LEDGER);
        ledger.ensureCyclesRefreshed(
                sl.getSeed(), player.getUUID(), sl.getDayTime(),
                Config.NPC_DAILY_CYCLE_DAYS.get(), Config.NPC_WEEKLY_CYCLE_DAYS.get(),
                NpcCatalog.ELLA_PROFILE_ID);
        if (ledger.advanceMatchingCommissions(
                def -> def.objectiveType() == NpcCommissionDefinition.ObjectiveType.CRAFT_SHIPYARD_OR_FACTORY, 1)) {
            NpcNetworking.syncLedgerTo(player, null);
        }
    }

    // 低频（40t）零强载检测玩家是否踏入遗迹结构包围盒，自动免费解锁对应调查简报。
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.tickCount % 40 != 0 || !(sp.level() instanceof ServerLevel sl)) return;
        Set<ResourceLocation> structures = AbyssalSpawnGuard.findLoadedStructureIdsAt(sl, sp.blockPosition());
        if (structures.isEmpty()) return;

        PlayerNpcLedgerData ledger = sp.getData(ModAttachments.PLAYER_NPC_LEDGER);
        boolean unlockedAny = false;
        for (NpcBriefingDefinition briefing : NpcCatalog.snapshot().briefings().values()) {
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
