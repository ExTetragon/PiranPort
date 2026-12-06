# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook food, and craft riggings and weapons in survival, fight Abyssal enemies across the Overworld, campaign maps, and the Abyssal World, and explore an independent story. Its content is organized into three systems: combat, logistics, and story.

> **Status: in active development, version 0.4.8.** Implemented systems include 48 official Warship Girls R canteen dishes, minerals and oil fluids, blueprints (with 1→2 anti-extinction duplication), eight ammunition types, rigging cores with full shipgirl transformation, core-bound shipgirl skins, and GeckoLib rendering, three manufacturing stations (Shipyard, Development Factory with equipment repair & dismantling, and Ammunition Production Line), integrated sea-air combat (guns, depth charges, torpedoes, submarine diving/stealth, missiles & shared airspace, four carrier aircraft types, dual-pool IFF radar/sonar perception, friendly-fire safety toggle, and tactical wheel), data-driven catalogs, the overhauled Overworld exploration arc (coherent cellular Abyssal Waters biome, open-stilt offshore ruins with 6-face deck lights, Portal Ruins, Supply Stations, Ocean/Coastal Outposts, Abyssal Bases, and the hybrid-terrain Radar Sea Chart), the **complete 3-phase Abyssal fleet system** (10 hull skeletons + 32 `Α`–`Ψ` concrete specs including 8 `TIER_4` models, 6-slot modular weapons & 8 ship-class doctrines, 4-tier pluggable friendly fire, symmetric terrain-destruction rules, generalized `LivingEntity` retaliation, plus lightweight 5-formation vector squads, shared contact boards, Diamond screening, flagship decapitation disruption, chunk-safe ruin fleet garrisons, and `/piranport abyssal fleet` commands), the **complete 5-building Harbor system** (Admiralty, zero-chunk-load Admiralty Terminal with cross-dimensional relay upgrade, multi-currency Harbor Shop Ella with Trophy / War Readiness Ticket / Merit shelves, Yuubari Engineering Bureau 20-node tech tree, Harbor Canteen 5 chefs / 48 official dishes, and Harbor Academy Instructor Victory `0–200` proficiency & 10 core tactics), the **Abyssal Portal & Abyssal Will dimension foundation** (waterlogged free-rectangle portals, permanent Abyssal Compass, 11×11 semi-submerged Return Dock (Abyssal Will side) & 32-block safe zone, zero-Mixin `piranport:abyssal_will` dimension with Darktide Ocean / Shrouded Fjord / Crimson Tide Sea biomes, independent deep-sea patrols & Shrouded Fjord friendly-fire override, and dual-dimension amphibious Homing Buoy), **Dual-Dimension Sea Campaigns, War Readiness Tickets & Configurable Structure Density** (Overworld & Abyssal Will campaign buoy towers with 9 campaign subjects, normal/ominous dual-track encounters with dimension-level decoupled reward vaults, 128-block wartime terminal jamming & cross-dimensional terminal relay, zero-Mixin `piranport:configurable_spread` structure density multipliers, and 10-column Sea Chart atlas with loaded-buoy preservation), **Abyssal Decisive Fortress Clusters, Regional Boss "Pachina", Merit Economy & First 6★ Legendary Cores** (zero-Mixin companion sub-island placement, 6 modular `.nbt` decisive fortress & sub-island templates with a `worldSeed`-rotated battleship pagoda command tower, 100m deep-ocean stepped splash skirts / `2×2` piers / 12-block waterlogged steel-grate cross-braces, buoyant pillar-free `Sub-C` submarine wet-dock, 3 live-weakening Sub-Islands, zero-block-overwrite adaptive buoyant perimeter turrets, 3-phase Boss Pachina with Combat Archive full-power rematches, one-way Merit shop loop, and 6★ Missouri / Taihou cores), and the **Unified Visual Overhaul & Built-in Connected Textures** (zero-dependency client CTM engine, 33 overhauled Abyssal architectural blocks & 3D stone pillar, floating crystal tactical buoys, 1:1 16px/block Harbor facilities including the `1×2` armillary-globe Admiralty, 4-layer runtime-decoupled `64×64` rigging core portraits, 29 refined 2D items, all 48 `32×32` native pixel-art canteen dishes with softened ammo borders, and the first **single-copy cute anime-voxel character models for Ella & Lexington (Base `29`)** (tech validation milestone sharing one base animation set, zero-scale rigging backpack locator, and optional YSM/TLM compat baselines)), plus the **Admiralty infrastructure foundation & block-bound Public Canteen** (`UUID harborId` auto-reconnecting relocation, `Lv.0–3` material expansion, GUI/anvil dual-track renaming, per-player harbor cap with vanilla confirm-screen deregistration, inert-harbor guard, 11-column Sea Chart harbor anchors, `HarborLogisticsSavedData` skeleton, block-bound canteen XP/supply packing with first-5 binding, and removal of the legacy `experimental_coilgun` factory recipe), and **Wireless Harbor Logistics & the Expedition System** (push-only external container binding via Shift+right-click with the Admiralty Terminal within `8` blocks, cross-chunk double-chest chunk-load safety and canonicalization, on-demand unicast flow overlays, the `1×1` coal-free `10:9` Oil Refinery with watermark-prioritized fuel return, the `1×2` 6-fleet Expedition Desk, 12 data-driven expedition routes synced via `DataCatalogSyncPayload` v7, Overworld `gameTime` single-roll completion, residual ammo point change, zero-loss `PENDING_CLAIM` holding, proficiency hard cap `100`, and dynamic dead-type-free ship blueprint pools), and **Port Sorting Refinery, Salvage Crates & Continuous Ammo Production** (the `1×1` fuel-heated `port_refinery` with 30 anti-perpetual-loop whitelist recipes plus dynamic `#c:raw_materials/*` smelting fallback, a hidden duty ship-core slot granting up to `1.5×` speed and `1.5×` per-ore nugget bonus yield exclusively on irreversible raw-ore-to-ingot steps, 8-category + 6 exact item/tag override routing rules, 3-variant `piranport:salvage_crate` integration for routes `2-3`/`3-2`/`3-3`/`4-2`, `ExpeditionNetworking` v2, and `MANUAL / AUTO_CONTINUOUS / AUTO_REDSTONE` modes plus optional harbor wireless output on the Ammunition Production Line).

The ammunition production line now provides eight recipes, finite production plans, per-cycle charging, pause/resume, graceful interruption, sided item access and copper nugget conversions. Its GUI shows single-cycle or total requirements and preserves the last closed browsing state on the machine.

The shipyard now uses a dedicated block/item model with facing-aware selection and collision shapes matched to its geometry.

The development factory and ammunition production line use dedicated block/item models, custom textures, and collision shapes matched to all four facings. The three manufacturing blocks share a smoother neutral grey ramp and coordinated blue, yellow, olive and brass accents.

All 23 equipment and consumable icons are drawn directly on a 32×32 grid. Warship Girls R references, real weapon photographs and drawings, and a local icon library guide the poses and key features; material ramps and light separate parts without uniform outlines.

The Development Factory centers and enlarges the existing 32×32 item icon for each of its 23 equipment and consumable entries, matching the inventory and catalogue icons.

---

## Planned scope

PiranPort is organized into three systems: combat, logistics, and story.

### Combat system

- **Rigging and load**: hull types and rigging cores, rigging inventory, load
- **Weapons**: guns, torpedoes, aircraft, depth charges, missiles and rockets
- **Equipment**: armor, sonar, melee weapons, other ranged weapons, shields and armor, tools
- **Status effects**: High-Speed Evasion, EXP Boost, Flooding, On Fire, Spotted!, Reload Speed

### Logistics system

- **Resources**: bauxite, saltpeter, crude/fuel oil, aluminum/steel, and fuel barrels; trees and crops remain planned
- **Military industry**: dry dock, blueprints, weapon assembly, ammunition assembly, reloading
- **Cooking**: naval pot, stove, knife and cutting board, millstone, block foods
- **Building and decoration**
- **Skins**: hull models, weapon models, special animations

### Story system

- **NPCs**: Aila, Abyssals
- **Ruins**: portal, supply station, outpost, Abyssal base
- **Campaign map**: sortie gate, stages
- **Abyssal Will World**: main island and boss, outer islands
- **Advancements**

---

## Development roadmap

| Version | Content |
|---|---|
| 0.1.x | Logistics: resources and cooking modules |
| 0.2.x | Combat: weapons 1 (guns and depth charges), equipment, status effects; logistics: military industry |
| 0.3.x | Combat: weapons 2 (torpedoes, aircraft, missiles) |
| 0.4.x | Combat: rigging and load; logistics: skins |
| 0.5.x | Story: ruins; logistics: building and decoration |
| 0.6.x | Story: NPCs |
| 0.7.x | Story: campaign map and advancements |
| 0.8.x | Story: Abyssal Will World |

---

## Mod metadata

| Item | Value |
|---|---|
| Display name | PiranPort |
| Mod ID | `piranport` |
| Package | `com.lex0v0.piranport` |
| Organization | lex0v0 |
| Maven Group | `com.lex0v0.piranport` |
| Artifact | `piranport-0.4.5.jar` |

---

## Build and local files

Use JDK 21 and run `./gradlew.bat build` from the project directory. The default build uses only release sources and resources inside this repository.

Local documents live in `../docs/`, reference mods in `../../mc-refs/`, and unit tests, GameTests, and tools in `../dev/1.21.1-neoforge/`. These directories are kept outside this repository. To run local unit tests or GameTests, use `./gradlew.bat -PwithLocalTests=true test`, `./gradlew.bat -PwithLocalTests=true runGameTestServer`, or `python ../dev/1.21.1-neoforge/tools/run_acceptance.py`.

---

## License

GPL-3.0
