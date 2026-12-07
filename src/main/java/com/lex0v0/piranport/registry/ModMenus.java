package com.lex0v0.piranport.registry;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.content.menu.AbstractHarborFacilityMenu;
import com.lex0v0.piranport.content.menu.RiggingMenu;
import com.lex0v0.piranport.content.menu.ShipyardMenu;
import com.lex0v0.piranport.domain.npc.HarborFacilityType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// 注册制造设施与玩家舰装界面菜单。
public final class ModMenus {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, PiranPort.MODID);
    public static final DeferredHolder<MenuType<?>, MenuType<ShipyardMenu>> SHIPYARD = MENUS.register("shipyard", () -> IMenuTypeExtension.create(ShipyardMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu>> DEVELOPMENT_FACTORY = MENUS.register("development_factory", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.DevelopmentFactoryMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu>> AMMUNITION_FACTORY = MENUS.register("ammunition_factory", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.AmmunitionFactoryMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<RiggingMenu>> RIGGING = MENUS.register("rigging", () -> new MenuType<>(RiggingMenu::clientMenu, FeatureFlags.VANILLA_SET));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.TargetBeaconMenu>> TARGET_BEACON = MENUS.register("target_beacon", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.TargetBeaconMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<AbstractHarborFacilityMenu>> ADMIRALTY = MENUS.register("admiralty", () -> IMenuTypeExtension.create((id, inv, buf) -> AbstractHarborFacilityMenu.fromNetwork(HarborFacilityType.ADMIRALTY, id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<AbstractHarborFacilityMenu>> HARBOR_SHOP = MENUS.register("harbor_shop", () -> IMenuTypeExtension.create((id, inv, buf) -> AbstractHarborFacilityMenu.fromNetwork(HarborFacilityType.SHOP, id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<AbstractHarborFacilityMenu>> ENGINEERING_BUREAU = MENUS.register("engineering_bureau", () -> IMenuTypeExtension.create((id, inv, buf) -> AbstractHarborFacilityMenu.fromNetwork(HarborFacilityType.ENGINEERING, id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<AbstractHarborFacilityMenu>> HARBOR_CANTEEN = MENUS.register("harbor_canteen", () -> IMenuTypeExtension.create((id, inv, buf) -> AbstractHarborFacilityMenu.fromNetwork(HarborFacilityType.CANTEEN, id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<AbstractHarborFacilityMenu>> HARBOR_ACADEMY = MENUS.register("harbor_academy", () -> IMenuTypeExtension.create((id, inv, buf) -> AbstractHarborFacilityMenu.fromNetwork(HarborFacilityType.ACADEMY, id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.StarterShipPackMenu>> STARTER_SHIP_PACK = MENUS.register("starter_ship_pack", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.StarterShipPackMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.OilRefineryMenu>> OIL_REFINERY = MENUS.register("oil_refinery", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.OilRefineryMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.ExpeditionDeskMenu>> EXPEDITION_DESK = MENUS.register("expedition_desk", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.ExpeditionDeskMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.lex0v0.piranport.content.menu.PortRefineryMenu>> PORT_REFINERY = MENUS.register("port_refinery", () -> IMenuTypeExtension.create(com.lex0v0.piranport.content.menu.PortRefineryMenu::new));
    private ModMenus() {}
    public static void register(IEventBus bus) { MENUS.register(bus); }
}
