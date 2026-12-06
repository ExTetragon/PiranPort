# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official canteen dishes, build riggings and naval weapons, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension.

> **Status: in active development, version 0.4.9 (`1.0` core mechanics closure complete; transitioning into content expansion).**

---

## Implemented Systems (as of `0.4.9`)

### Combat
- **Rigging Cores & Transformation**: 12 data-driven built-in ship cores (including 6★ Missouri & Taihou), 4-region core inventories, `0–200` proficiency, GeckoLib rendering, initial anime-voxel character models (Ella & Lexington tech validation), and streamlined 5-key controls (`G` rigging GUI / `R` tap fire-control & hold transform / `Tab` tactical wheel / Middle-click lock / `Left Shift` dive).
- **Integrated Sea-Air Warfare**: Naval guns (HE/AP/AA), depth charges, torpedoes (straight-running & acoustic homing with flooding slow), 6-way submarine diving & stealth, missiles & shared airspace (with anti-missile intercept), 4 carrier aircraft types with C6N recon relay, and automated close-defense secondaries.
- **Survival & Perception**: Impact-resistant armor layering, dual-track auto/manual quick repair & damage control, 6 passive devices, BVR radar & underwater sonar dual-pool IFF perception, smooth right-click optical zoom, friendly-fire safety toggles, and the Exercise Target Beacon block.
- **Abyssal Fleet AI**: 10 hull skeletons + 35 data-driven specs (`Α`–`Ψ` including 8 `TIER_4` variants), 5 vector formations, shared contact boards, Diamond screening, flagship decapitation disruption, ruin garrisons, and `/piranport abyssal fleet` commands.

### Logistics
- **Minerals & Oil**: Bauxite, aluminum, saltpeter, steel, copper nuggets, crude/fuel oil fluids, and axially connecting Fuel Barrels.
- **Military Industry & Blueprints**: Shipyard, Development Factory (22 craftable recipes + equipment repair & dismantling; legacy `experimental_coilgun` recipe removed), Ammunition Production Line (8 ammo types + `MANUAL / AUTO_CONTINUOUS / AUTO_REDSTONE` continuous modes & harbor wireless output), blueprint merging/expansion/1→2 duplication (dead zero-recipe ship types removed from chest loot tables), and shared bottom Inventory/Cargo bridge across facilities.
- **5 Harbor Buildings & Public Canteen**: Admiralty (persistent `UUID harborId` relocation, `Lv.0–3` material expansion `±12..±24`, dual-track renaming, per-player cap with vanilla confirm-screen deregistration), zero-chunk-load Admiralty Terminal with cross-dimensional relay, Harbor Shop Ella (multi-currency shelves), Yuubari Engineering Bureau (20-node tech tree), block-bound Public Canteen (48 `32×32` official WGR dishes, 16 with active base effects; first-5 harbor binding & packing), and Harbor Academy Instructor Victory (10 core tactics).
- **Wireless Logistics & Expedition Automation**: Push-only external container binding via Shift+right-click with the Admiralty Terminal within `8` blocks (cross-chunk double-chest load guard & canonicalization, on-demand unicast flow overlays), `1×1` coal-free `10:9` Oil Refinery (watermark-prioritized fuel return), `1×2` 6-fleet Expedition Desk with 12 data-driven routes (Overworld `gameTime` single-roll completion, residual ammo point change, zero-loss `PENDING_CLAIM` holding, proficiency hard cap `100`), `1×1` Port Sorting Refinery (30 anti-perpetual-loop whitelist recipes + dynamic `#c:raw_materials/*` fallback, hidden duty core granting up to `1.5×` speed and `1.5×` per-ore nugget bonus yield exclusively on irreversible raw-ore-to-ingot steps, 8-category + 6 exact item/tag override rules), and 3-variant `salvage_crate` items.
- **Visuals & Connected Textures**: Zero-dependency client CTM engine, 33 overhauled Abyssal architectural blocks, 1:1 scale Harbor facilities, 4-layer runtime-decoupled `64×64` core portraits, and 130 `art_lint`-verified 2D item icons.

### Exploration, Dimensions & Advancements
- **Overworld Exploration**: Cellular Abyssal Waters biome, open-stilt offshore ruins, Portal Ruins, Supply Stations, Ocean/Coastal Outposts, Abyssal Bases, configurable structure density, and 11-column hybrid-terrain Radar Sea Chart (with home-port anchor badges).
- **Abyssal Will & Endgame**: Zero-Mixin `piranport:abyssal_will` dimension (Darktide Ocean / Shrouded Fjord / Crimson Tide Sea), free-rectangle waterlogged portals & Abyssal Compass, dual-dimension Homing Buoy, dual-dimension Sea Campaigns (9 subjects + ominous Combat Archive affix), modular decisive fortress & companion sub-islands, and 3-phase regional Boss "Pachina".
- **Unified Onboarding Advancements**: `piranport:story/root` chaining minerals & oil, the industrial triad, rigging & equipment, all five harbor buildings, expeditions & port refining, canteen dishes, portal ruins, sea campaigns, and decisive victories.

---

## Roadmap

| Phase | Focus | Status |
|---|---|---|
| `0.1.x–0.4.5` | Minerals, cooking, industry, sea-air combat, Abyssal fleets, 5 harbor buildings, Abyssal Will `M1–M4`, visual overhaul, initial character models | Completed |
| `0.4.6–0.4.9` | Admiralty foundation & Public Canteen, wireless logistics & expeditions, sorting refinery & ammo auto-repeat, dead blueprint cleanup, unified advancement tree & doc trim | **Completed** |
| `1.0` Content Fill | Enable remaining 3 starter destroyers (Gearing/Fubuki/Z16), add CVL/BM & more ships/equipment, custom sounds, JEI/EMI integration, remaining 32 dish effects, character model batch & YSM compat | Next up |
| `1.1` | 3 remaining Abyssal biomes (`M5`), dual-state ruins & lore (`M6`), final world boss (`M7`), Sanctuary PiranPort (`M8`) | Design locked |
| `1.2+` | Overworld wild ports (`M9`), TLM soft compat (`M10`), more decisive fortresses & legendary gear (`M11`), story archive book (`M12`) | Design locked |

---

## Mod Metadata

| Item | Value |
|---|---|
| Display name | PiranPort |
| Mod ID | `piranport` |
| Package / Maven Group | `com.lex0v0.piranport` |
| Organization | lex0v0 |
| Current artifact | `piranport-0.4.9.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` |

---

## Build and Local Files

Use JDK 21 and run `./gradlew.bat build` from the project directory. The default build uses only release sources and resources inside this repository.

Local documents live in `../docs/`, reference mods in `../../mc-refs/`, and unit tests, GameTests, and tools in `../dev/1.21.1-neoforge/`. These directories are kept outside this repository. To run local unit tests or GameTests, use `./gradlew.bat -PwithLocalTests=true test`, `./gradlew.bat -PwithLocalTests=true runGameTestServer`, or `python ../dev/1.21.1-neoforge/tools/run_acceptance.py --offline --client-smoke`.

---

## License

GPL-3.0
