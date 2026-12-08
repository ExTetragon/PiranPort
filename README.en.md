# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official canteen dishes, build riggings and naval weapons, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension.

> **Status: in active development, version 0.5.1 (Naval combat upgrade complete: battle SFX v1, physical converged multi-barrel salvos, aerial bombs, ship-class damage differentiation, 3D textured projectile models & persistent campaigns; advancing into 0.6.x content expansion).**

---

## Implemented Systems (as of `0.5.1`)

### Combat
- **Riggings & Transformation**: Built-in rigging cores, transformation controls, proficiency progression, core storage, per-core isolated dive and truncated-health runtime states, and initial character models.
- **Integrated Sea-Air Warfare**: Physical converged multi-barrel main-gun salvos with same-tick muzzle flashes, 40% quick ammo/torpedo switching, torpedoes & depth charges (with land-dud alignment), submarine diving and stealth, missile warfare and interception, physical falling aerial bombs & carrier aircraft recon, automated close-defense secondaries, and bucketed combat rate limiting.
- **Survival & Perception**: Reference-scaled nonlinear armor protection, size-based knockback resistance (`0.8/0.6/0.4`), heavy AP overpenetration against light small naval hulls, high-HP one-shot lethal guard, automatic and manual quick repair and damage control, passive devices, radar/sonar detection, dynamic equipment combat tooltips, aiming zoom, friendly-fire protection, and an exercise target range.
- **Abyssal Fleets & Audio-Visuals**: Multi-class and multi-tier Abyssal enemies, coordinated fleet formations, shared target awareness, escort screening and disruption mechanics, and ruin garrisons, paired with lightweight textured 3D projectile models and custom battle SFX pack v1.

### Logistics
- **Resources & Oil**: New minerals, metal materials, crude and fuel oil fluids, and fuel storage containers.
- **Military Industry & Blueprints**: Shipyard, Development Factory (crafting, repair, and dismantling), Ammunition Production Line with continuous production and wireless supply, and blueprint merging, 3×3 shapeless expansion, and duplication.
- **Harbor Facilities & Canteen**: Admiralty (expansion, relocation, and management), cross-dimensional remote Admiralty Terminal, Harbor Shop, Engineering Bureau tech tree, Academy tactical training, and Public Canteen with buff-granting official dishes.
- **Wireless Logistics & Automation**: Wireless harbor item transfer, crude oil refining, expedition fleet dispatch, salvage crates, and automated port sorting and refining with duty bonuses and category sorting.
- **Visuals & Art Assets**: Unified Abyssal ruin building blocks, harbor facility models, connected textures, rigging core portraits, and item icons.

### Exploration, Dimensions & Advancements
- **Overworld Exploration**: Abyssal Waters biome, varied offshore ruins and bases, and a radar sea chart with home-port markers.
- **Abyssal Will & Endgame**: Abyssal Will dimension with distinct sea biomes, portals and navigation/homing gear, persistent cross-dimensional Sea Campaigns & decisive island fortresses (with sub-island reward chests), rebalanced damaged base vault loot, and the multi-phase regional boss Pachina with obstacle-aware bay navigation and phase auras.
- **Onboarding Advancements**: A unified progression tree guiding players through resource gathering, military industry, rigging combat, harbor construction, expeditions and refining, canteen cooking, ruin exploration, and endgame campaigns.

---

## Roadmap

| Phase | Focus | Status |
|---|---|---|
| `0.1.x–0.4.5` | Minerals, cooking, industry, sea-air combat, Abyssal fleets, 5 harbor buildings, Abyssal Will `M1–M4`, visual overhaul, initial character models | Completed |
| `0.4.6–0.4.9` | Admiralty foundation & Public Canteen, wireless logistics & expeditions, sorting refinery & ammo auto-repeat, dead blueprint cleanup, unified advancement tree & doc trim | Completed |
| `0.5.0` | Performance refactor, code simplification, formal verification, lossless JAR & texture compression, security hardening & doc trim | Completed |
| `0.5.1` | Merged naval combat upgrade: battle SFX v1, combat tooltips, persistent encounters & sub-island reward chests, damaged vault rebalance, `CL18`/`CL13`, physical converged salvos, 40% quick reload, aerial bombs, damage differentiation & 3D textured projectiles | **Completed** |
| `0.6.x–0.9.x` | Enable remaining 3 starter destroyers (Gearing/Fubuki/Z16), add CVL/BM & more ships/equipment, remaining 32 dish effects, 3D character/aircraft/rigging models & YSM compat, JEI integration & full SFX pack v2 | Next up |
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
| Current artifact | `piranport-0.5.1.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` |

---

## Build and Local Files

Use JDK 21 and run `./gradlew.bat build` from the project directory. The default build uses only release sources and resources inside this repository.

Local documents live in `../docs/`, reference mods in `../../mc-refs/`, and unit tests, GameTests, and tools in `../dev/1.21.1-neoforge/`. These directories are kept outside this repository. To run local unit tests or GameTests, use `./gradlew.bat -PwithLocalTests=true test`, `./gradlew.bat -PwithLocalTests=true runGameTestServer`, or `python ../dev/1.21.1-neoforge/tools/run_acceptance.py --offline --client-smoke`.

---

## License

GPL-3.0
