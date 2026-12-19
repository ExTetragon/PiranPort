# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official dishes, build riggings and naval armaments, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension. Content is organized into Combat, Logistics, and Exploration.

> **In development · Version `0.7.0` (RC)**　All 24 built-in shipgirls, five harbor NPCs, nine hull-type national riggings and armaments share a unified voxel design, paired with a customizable Combat HUD, per-perspective 3-state rigging display wheel toggles, wireless harbor logistics and Abyssal Will endgame campaigns.

### 0.7.0 RC Character polish, UX upgrades, and vanilla resource balance

- **Character face, sidelock, eye, and hair-pitch polish**　Rebuilt all 24 built-in shipgirls and Yubari with wide flat fronts, subtle 9° cheek bevels, and gentle chins to eliminate trapezoidal or blocky protrusions; refined sidelocks across 19 characters and closed-eye corner lines, repainted square-eye textures for Ella, Yubari, Missouri, Renown, and Hood; split low-hanging back hair and added runtime pitch-up counter-rotation and shoulder-turn clearance to eliminate hair clipping when looking up.
- **Combat Mode rename & 3-state wheel rigging display**　Renamed "Fire Control" mode across player-facing text to **Combat Mode**; added a per-perspective 3-state rigging visibility toggle (`Off` / `Combat Only` / `Always`) to the first- and third-person Tactical Wheel, independently synced with the client config options, while fixing an issue where hiding your own rigging also hid the 3D shipgirl body.
- **Config & tooltip cleanup**　Removed the redundant intermediate config hub by embedding the HUD Layout Editor directly inside the Client Config screen; clarified locked rigging slot and transformed fuel-drain tooltips, and updated the mod description.
- **Vanilla resource boost & Abyssal pre-filled fuel barrels**　Significantly increased vanilla material yields across Abyssal ship drops, ruin chests, Sea Campaigns, Decisive Fortresses (adding `0–2` Netherite Ingots alongside Ancient Debris on the main boss chest), all 12 expeditions, salvage crates, and Ella's shop; replaced fuel bucket rewards in the Abyssal Will dimension with pre-filled Fuel Barrels holding `1/4–1/2` capacity rounded to whole buckets to save inventory slots.

---

## Implemented Systems (as of `0.7.0`)

### Combat
- **Riggings, Transformation & Surface Movement**: Includes 24 built-in shipgirl rigging cores (21 craftable in the Shipyard plus 3 merit-exclusive legendary ships), shipgirl transformation, proficiency growth, and per-core cargo storage; paired with a customizable Combat HUD, Tactical Wheel, sea-surface jumping, direct 1-block step-up from water, surface fire persistence, and fire extinguishing via Quick Repair.
- **Integrated Sea-Air Warfare**: Includes 72 weapons and equipment items, 2 combat consumables, and 8 ammunition types—covering multi-barrel main-gun salvos, quick ammo switching, straight-running and homing torpedoes, anti-submarine depth charges, submarine diving and stealth, anti-ship and surface-to-air missiles, anti-missile close-defense secondaries, and 16 carrier aircraft types supporting multi-pass strikes, in-flight reassignment, recall, and recon relay.
- **Survival, Detection & Exercise Range**: Provides armor-class damage differentiation, hull-size knockback resistance, heavy-shell overpenetration, lethal-hit protection, automatic and manual Quick Repair plus Damage Control rescue, passive radar and sonar detection, optical zoom, friendly-fire protection, and an exercise target range with sea, underwater, and aerial targets.
- **Abyssal Fleets & Audio-Visuals**: Features 61 Abyssal enemy types, 14 fleet templates, and 5 formations with shared awareness, escort screening, obstacle avoidance, and ruin garrisons; backed by 3D models for all 24 built-in shipgirls, universal friendly and Abyssal 3D riggings and weapons, carrier deck takeoff and arrested landing animations, 3D combat projectiles, and custom naval battle sound effects.

### Logistics
- **Resources, Oil & Industry**: Adds custom minerals, metals, crude and fuel oil fluids, and multi-axis fuel barrels; includes the Shipyard, Development Factory (crafting, repair, and dismantling), Ammunition Production Line with continuous production and redstone control, and blueprint merging, expansion, and duplication.
- **Harbor Facilities & Public Canteen**: Covers the Admiralty (4-tier upgrades, adjustable territory radius and boundary preview, owner-online chunk loading, and history-preserving relocation), cross-dimensional remote Admiralty Terminal, multi-currency Harbor Shop, 20-node Engineering Bureau tech tree, 10-tactic Harbor Academy, and Public Canteen serving all 48 official dishes with tiered buffs; all harbor GUIs can directly use items from both ship cargo and player inventory.
- **Wireless Logistics & Automation**: Supports wireless harbor item and fluid transfer, self-heating Crude Oil Refineries, Expedition Desks with 12 routes, salvage crates, and Port Sorting Refineries with duty-ship bonuses and automatic sorting.
- **UI & Visuals**: Features unified naval-blue GUIs across facilities, split creative tabs (*PiranPort* and *Shipgirls & Armaments*), Abyssal ruin building blocks with connected textures, final block models for harbor and industrial facilities, and complete core portraits, status icons, and equipment icons.

### Exploration, Dimensions & Progression
- **Overworld Exploration**: Adds the Abyssal Waters biome, Portal Ruins, Supply Stations, offshore Outposts, and Abyssal Bases, alongside a Radar Sea Chart showing terrain contours, ruins, and home-port markers.
- **Abyssal Will & Endgame**: Introduces the Abyssal Will dimension with distinct sea biomes, portals, and homing buoys; features 12 cross-dimensional Sea Campaigns (with multiple mission modes, high-difficulty affixes, and bonus pursuit waves) and rotating three-boss Decisive Fortresses (Pachina, Shinano, and Erika) awarding endgame loot via reward chests.
- **Guides & Mod Compatibility**: Includes a main advancement tree covering gathering, industry, combat, harbor building, expeditions, cooking, and exploration, paired with the built-in *Harbor Guide* book, in-screen help buttons, JEI recipe lookup, and compatibility with character model mods.

---

## Version History

| Version | Highlights | Status |
|---|---|---|
| `0.1` | Official dishes, custom minerals, crude and fuel oil, fuel barrels, blueprints, initial rigging cores and equipment, plus the Shipyard, Development Factory, and Ammunition Production Line. | Completed |
| `0.2` | Player rigging slot and transformation, back-mounted rigging rendering, sea-air combat (guns, secondaries, torpedoes, depth charges, missiles, carrier aircraft), submarine diving, sensor detection and optical zoom, exercise target range, prototype Abyssals, and the Tactical Wheel. | Completed |
| `0.3` | Abyssal Waters biome, Overworld sea ruins and Abyssal Bases, Radar Sea Chart, expanded Abyssal ship classes and fleet formations, plus the Admiralty, Harbor Shop, Engineering Bureau, Harbor Canteen, Harbor Academy, and Admiralty Terminal. | Completed |
| `0.4` | Abyssal Will dimension, portals and homing buoys, Sea Campaigns, Decisive Fortresses and boss Pachina, Abyssal building blocks and initial character models, plus Admiralty upgrades, Public Canteen, wireless logistics, crude/port refineries, and expeditions. | Completed |
| `0.5` | Expanded to 24 shipgirls, 72 weapons and equipment items, and effects for all 48 dishes; added bosses Shinano and Erika, multi-mode Sea Campaigns, upgraded carrier aircraft, custom battle sound effects, JEI support, and the *Harbor Guide*. | Completed |
| `0.6` | Added 3D models for all 24 shipgirls and harbor NPCs, villager-style harbor NPC wandering AI, universal friendly and Abyssal 3D riggings and weapons, carrier takeoff and landing animations, plus final equipment icons, core portraits, and harbor/industrial block models; upgraded harbor GUIs, the Combat HUD, and the drag-and-drop HUD layout editor; added sea-surface jumping and step-up, surface fire persistence, auto Quick Repair, owner-online Admiralty chunk loading, and boundary preview. | Completed |
| `0.7` | Refined wide flat faces, sidelocks, square-eye textures, and pitch-up back-hair collision across shipgirls and harbor NPCs; renamed to Combat Mode and added per-perspective 3-state rigging display toggles to the Tactical Wheel; flattened the client config screen and clarified tooltips; boosted vanilla resource yields across combat, ruins, campaigns, decisive battles, and expeditions, and replaced Abyssal Will fuel bucket rewards with pre-filled Fuel Barrels. | Current (`0.7.0` RC) |
| `1.1` | Remaining Abyssal Will sea biomes, lore ruins and clues, the final world boss, and Sanctuary PiranPort. | Planned |
| `1.2` | Overworld wild ports, Touhou Little Maid (TLM) compatibility, more themed Decisive Fortresses and legendary gear, and a story archive book. | Planned |

---

## Mod Metadata

| Item | Value |
|---|---|
| Display name | PiranPort |
| Mod ID | `piranport` |
| Package / Maven Group | `com.lex0v0.piranport` |
| Organization | lex0v0 |
| Current artifact | `piranport-0.7.0.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` (external standalone dependency, not jar-in-jar) |

---

## Build

Requires JDK 21. Run `./gradlew.bat build` from the project directory.

---

## License

GPL-3.0
