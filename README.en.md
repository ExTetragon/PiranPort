# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official dishes, build riggings and naval armaments, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension. Content is organized into Combat, Logistics, and Exploration.

> **In development · Version `0.6.8`**　The 24 built-in shipgirls, national rigging variants for nine ship types and their armaments now share a voxel design. Harbor and industrial facilities have dedicated models alongside harbor interfaces, the Combat HUD and the Radar Sea Chart.

### 0.6.8 Shipgirls, rigging and armaments

- **Shipgirls** use three height groups and shared guidelines for faces and body proportions. All 24 retain their individual features, hair colors and headwear.
- **Rigging** uses seven base hulls for nine ship types, with 56 variants across eight nations. Port and starboard sections fold and deploy as the shipgirl moves between idle, movement and combat in first and third person.
- **Armaments** have dedicated GeckoLib geometry for 72 equipment types. All 16 friendly aircraft share their deck and flight models. The Advanced Depth Charge Projector now follows the equipment of the same name in Warship Girls R (No. 112), with three inclined tubes on a blue-gray cradle and wide base.
- **Ammunition** uses nine projectile models and separate friendly and Abyssal textures. Aerial bombs and air-dropped torpedoes render at 64% scale until impact or water entry. Ship- and submarine-launched torpedoes retain their full size. Item icons, ammunition costs and combat stats are unchanged.

---

## Implemented Systems (as of `0.6.8`)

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
| `0.6` | Added 3D models for all 24 shipgirls, universal friendly and Abyssal 3D riggings and weapons, carrier takeoff and landing animations, plus final equipment icons, core portraits, and harbor/industrial block models; upgraded harbor GUIs, the Combat HUD, and the drag-and-drop HUD layout editor; added sea-surface jumping and step-up, surface fire persistence, auto Quick Repair, owner-online Admiralty chunk loading, and boundary preview. | Current (`0.6.8`) |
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
| Current artifact | `piranport-0.6.8.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` (external standalone dependency, not jar-in-jar) |

---

## Build

Requires JDK 21. Run `./gradlew.bat build` from the project directory.

---

## License

GPL-3.0
