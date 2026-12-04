# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook food, and craft riggings and weapons in survival, fight Abyssal enemies across the Overworld, campaign maps, and the Abyssal World, and explore an independent story. Its content is organized into three systems: combat, logistics, and story.

> **Status: in active development, version 0.3.8.** Implemented systems include foods, minerals and oil fluids, blueprints (with 1→2 anti-extinction duplication), eight ammunition types, rigging cores with full shipgirl transformation and GeckoLib rendering, three manufacturing stations (Shipyard, Development Factory with equipment repair & dismantling, and Ammunition Production Line), integrated sea-air combat (guns, depth charges, torpedoes, submarine diving/stealth, missiles & shared airspace, four carrier aircraft types, dual-pool IFF radar/sonar perception, friendly-fire safety toggle, and tactical wheel), data-driven catalogs, the overhauled Overworld exploration arc (Abyssal Waters biome, Portal Ruins, Supply Stations, Ocean/Coastal Outposts, Abyssal Bases, all nine Abyssal ship classes, fixed fortress turrets, and the hybrid-terrain Radar Sea Chart), and the **complete 5-building Harbor system**: unified 4-tier IFF, unified ship/equipment star tiers (3★–6★), Starter Ship Pack, ruin/End City core & outfitting blueprint salvage, the **Admiralty** hub (`25×25×25` harbor domain, non-destructive secretary projection, commissions & direct briefing unlocks), zero-chunk-load **Admiralty Terminal** remote access, multi-currency **Harbor Shop (Ella)**, **Yuubari Engineering Bureau** (5-branch 20-node tech tree & targeted requisitions), the **Harbor Canteen** (5 shipgirl chefs, ingredient supply points & 60-dish tiered menu replacing vanilla villagers), the **Harbor Academy (Instructor Victory)** (`0–200` per-core proficiency loop via combat/sailing/live-fire drill, 10 data-driven WGR mechanic-shift core tactics including Land Navigation with Tab-wheel toggle, and fixed-XP training acceleration), plus 14 WGR-referenced Slim skins and all 9 humanoid Abyssal `128×128` dual-zone skin redraws. Sea Trial Arenas and the Abyssal Will World remain under active development.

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
| Artifact | `piranport-0.3.8.jar` |

---

## Build and local files

Use JDK 21 and run `./gradlew.bat build` from the project directory. The default build uses only release sources and resources inside this repository.

Local documents live in `../docs/`, reference mods in `../../mc-refs/`, and unit tests, GameTests, and tools in `../dev/1.21.1-neoforge/`. These directories are kept outside this repository. To run local unit tests or GameTests, use `./gradlew.bat -PwithLocalTests=true test`, `./gradlew.bat -PwithLocalTests=true runGameTestServer`, or `python ../dev/1.21.1-neoforge/tools/run_acceptance.py`.

---

## License

GPL-3.0
