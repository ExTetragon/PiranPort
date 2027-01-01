# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official dishes, build riggings and naval armaments, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension. Content is organized into Combat, Logistics, and Exploration.

> **In development · Version `0.7.2`**　All 24 built-in shipgirls, five harbor NPCs, and the riggings and armaments for nine ship types share a unified voxel design, paired with a customizable Combat HUD, three rigging visibility settings per perspective, wireless harbor logistics and high-tier Abyssal Will Sea Campaigns.

### 0.7.2 Progression overhaul, sectioned guide, JEI auto-fill and visual/text polish

- **59-Advancement single-tab tree**　Rebuilt the 22 flat advancements into a 59-entry, three-branch single-tab tree (26 tasks, 21 goals, and 12 challenges including 1 hidden challenge), folded in the standalone blueprint tabs, and added hooks across transformation, sea-air combat, shipbuilding, harbor facilities, expeditions, campaigns, Decisive bosses, and collections.
- **Sectioned Harbor Guide**　Split the bilingual guide into 6 chapters and 30 sections with independent two-column scrolling, cross-chapter search, and direct section links. Bound 48 chapter milestones, live-updated item and keybind references, preserved reading position when returning from JEI, and restored drafts when opening help from the HUD Layout Editor.
- **JEI visual overhaul & auto-fill**　Matched machine recipe pages to harbor GUI layouts with crafting animations and ingot/nugget breakdowns. Moved blueprint duplication and merging to crafting table recipes, replaced text-only pages with graphical shop, combat reward, chest, and Abyssal loot views synced from the server, added `+` recipe transfer for the Shipyard, Development Factory, Ammunition Factory, and Port Sorting Refinery, and synced Port Refinery recipes to remote clients.
- **HD NPC avatars, creative tab sorting & bilingual polish**　Upgraded harbor NPCs (Ella, Yubari, Victory) and the five Canteen chefs to dedicated `128×128` avatars across harbor GUIs and JEI previews. Sorted the *Shipgirls & Armaments* creative tab into Shipgirls (by ship type, then star rating descending), Equipment (by category, caliber/role subtype, then star rating descending), and Ammunition (existing order preserved). Streamlined bilingual tooltips and config text and localized Abyssal command feedback.
- **Logistics permissions & manufacturing fixes**　Delivered shop and canteen purchases to player inventory before writable ship cargo and fixed balance refreshes; enforced harbor collaboration permissions when switching wireless ammunition output; blocked late machine actions after player death; switched batch repair and dismantling totals to `long` with overflow protection and cleared dismantle confirmations on manual slot changes; aligned Port Refinery data-loader and sync limits; and displayed per-currency Combat Spoils bonuses accurately in the Engineering Bureau.

**Multiplayer upgrade**　`0.7.2` bumps the harbor NPC ledger and Expedition Desk network protocols. Update both clients and servers to `0.7.2` together.

### 0.7.1 RC2 Abyssal attacks, ruin patrols and shell penetration

- **Staggered attacks**　Abyssal ships aiming at the same target space out attacks based on expected impact times and damage across weapon types. Several ships can still attack in the same wave. Decisive Battle bosses keep their own timing.
- **Clearing ruins**　By default, patrols can appear at Overworld Supply Stations, Outposts and Abyssal Bases five minutes after you clear the garrison and fixed turrets. On Hard, bases send one ship at a time, at least 60 seconds apart, with up to four active patrol ships.
- **Terrain damage**　When enabled, AP shells lose power as they pass through blocks. Shell damage and block blast resistance determine how far they penetrate. HE shells and bombs scale with damage. Torpedoes and depth charges only break blocks on underwater contact.
- **End Crystals**　Manually lock the main gun onto a visible crystal or aim directly at it. Secondary guns and carrier aircraft ignore crystals when picking targets.
- **Building materials and loot**　The stonecutter recipe for Abyssal Hull Plates has been replaced. Combine four Abyssal Steel Decks and one Steel Ingot in any arrangement to craft four plates. Portal ruin chests can contain 0–3 obsidian.
- **Visual and gameplay fixes**　Fixed first-person arm textures after transformation, frozen animations on dropped rigging cores and stale equipment icons after data reloads. Aligned reload and repair rules and corrected engineering discounts, expedition permissions and campaign cooldown cleanup.

**Server upgrade**　In the `[abyssal]` section of `piranport-common.toml`, `structureRespawnMode` replaces `enableStructureAbyssalRespawn`. Choose `LIMITED` for capped patrols (default) or `VANILLA` for the previous natural respawns. If you previously turned respawns off, set `structureRespawnMode = "DISABLED"` to keep only the initial garrison.

In `[combat]`, `shellTerrainDestruction` and `antiShipMissileTerrainDestruction` control terrain damage from conventional weapons and anti-ship missiles separately. Both default to off.

### 0.7.0 RC Character polish, UX upgrades, and vanilla resource balance

- **Character visuals & hair-pitch polish**　Refined faces, sidelocks, eye textures, and pitch-up back-hair clearance across all 24 shipgirls and harbor NPCs.
- **Combat Mode & 3-state rigging toggles**　Renamed "Fire Control" to Combat Mode and added config-synced 3-state rigging visibility toggles to both first- and third-person Tactical Wheels.
- **Config & tooltip cleanup**　Embedded the HUD Layout Editor directly in Client Config and clarified locked-slot, transformed fuel-drain, and mod description text.
- **Vanilla resources & Abyssal fuel barrels**　Increased vanilla resource yields across combat, ruins, campaigns, decisive battles, and expeditions, and replaced Abyssal Will fuel buckets with pre-filled Fuel Barrels.

---

## Implemented Systems (as of `0.7.2`)

### Combat
- **Riggings, Transformation & Surface Movement**: Includes 24 built-in shipgirl rigging cores (21 craftable in the Shipyard plus 3 ships available for Merit in the Harbor Shop), shipgirl transformation, proficiency growth, and per-core cargo storage; paired with a customizable Combat HUD, Tactical Wheel, sea-surface jumping, direct 1-block step-up from water, surface fire persistence, and fire extinguishing via Quick Repair.
- **Integrated Sea-Air Warfare**: Includes 72 weapons and equipment items, 2 combat consumables, and 8 ammunition types—covering multi-barrel main-gun salvos, quick ammo switching, straight-running and homing torpedoes, anti-submarine depth charges, submarine diving and stealth, anti-ship and surface-to-air missiles, anti-missile close-defense secondaries, and 16 carrier aircraft types supporting multi-pass strikes, in-flight reassignment, recall, and recon relay.
- **Survival, Detection & Exercise Range**: Provides armor-class damage differentiation, hull-size knockback resistance, heavy-shell overpenetration, lethal-hit protection, automatic and manual Quick Repair plus Damage Control rescue, passive radar and sonar detection, optical zoom, friendly-fire protection, and an exercise target range with sea, underwater, and aerial targets.
- **Abyssal Fleets & Audio-Visuals**: Features 61 Abyssal enemy types, 14 fleet templates, and 5 formations with shared awareness, escort screening, obstacle avoidance, and ruin garrisons; backed by 3D models for all 24 built-in shipgirls, universal friendly and Abyssal 3D riggings and weapons, carrier deck takeoff and arrested landing animations, 3D combat projectiles, and custom naval battle sound effects.

### Logistics
- **Resources, Oil & Industry**: Adds custom minerals, metals, crude and fuel oil fluids, and multi-axis fuel barrels; includes the Shipyard, Development Factory (crafting, repair, and dismantling), Ammunition Production Line with continuous production and redstone control, and blueprint merging, expansion, and duplication.
- **Harbor Facilities & Harbor Canteen**: Covers the Admiralty (4-tier upgrades, adjustable territory radius and boundary preview, owner-online chunk loading, and history-preserving relocation), cross-dimensional remote Admiralty Terminal, Harbor Shop, 20-node Engineering Bureau tech tree, 10-tactic Harbor Academy, and Harbor Canteen serving all 48 official dishes with tiered buffs; all harbor GUIs can directly use items from both ship cargo and player inventory.
- **Wireless Logistics & Automation**: Supports wireless harbor item and fluid transfer, self-heating Crude Oil Refineries, Expedition Desks with 12 routes, salvage crates, and Port Sorting Refineries with duty-ship bonuses and automatic sorting.
- **UI & Visuals**: Features unified naval-blue GUIs across facilities, split creative tabs (*PiranPort* and a type- and star-sorted *Shipgirls & Armaments*), Abyssal ruin building blocks with connected textures, final block models for harbor and industrial facilities, and complete core portraits, HD harbor NPC and chef avatars, status icons, and equipment icons.

### Exploration, Dimensions & Progression
- **Overworld Exploration**: Adds the Abyssal Waters biome, Portal Ruins, Supply Stations, offshore Outposts, and Abyssal Bases, alongside a Radar Sea Chart showing terrain contours, ruins, and home-port markers.
- **Abyssal Will & Decisive Battles**: Introduces the Abyssal Will dimension with distinct sea biomes, portals, and homing buoys; features 12 cross-dimensional Sea Campaigns (with multiple mission modes, high-difficulty affixes, and bonus pursuit waves) and rotating three-boss Decisive Fortresses (Pachina, Shinano, and Erika) awarding T4 weapons and Merit via reward chests.
- **Guides & Mod Compatibility**: Includes a 59-advancement, three-branch progression tree covering gathering, industry, combat, harbor building, expeditions, cooking, and exploration, paired with the 6-chapter, 30-section *Harbor Guide* book, in-screen help buttons, graphical JEI recipe/loot lookup with machine auto-fill, and compatibility with character model mods.

---

## Version History

| Version | Highlights | Status |
|---|---|---|
| `0.1` | Official dishes, custom minerals, crude and fuel oil, fuel barrels, blueprints, initial rigging cores and equipment, plus the Shipyard, Development Factory, and Ammunition Production Line. | Completed |
| `0.2` | Player rigging slot and transformation, back-mounted rigging rendering, sea-air combat (guns, secondaries, torpedoes, depth charges, missiles, carrier aircraft), submarine diving, sensor detection and optical zoom, exercise target range, prototype Abyssals, and the Tactical Wheel. | Completed |
| `0.3` | Abyssal Waters biome, Overworld sea ruins and Abyssal Bases, Radar Sea Chart, expanded Abyssal ship classes and fleet formations, plus the Admiralty, Harbor Shop, Engineering Bureau, Harbor Canteen, Harbor Academy, and Admiralty Terminal. | Completed |
| `0.4` | Abyssal Will dimension, portals and homing buoys, Sea Campaigns, Decisive Fortresses and boss Pachina, Abyssal building blocks and initial character models, plus Admiralty upgrades, Harbor Canteen, wireless logistics, crude/port refineries, and expeditions. | Completed |
| `0.5` | Expanded to 24 shipgirls, 72 weapons and equipment items, and effects for all 48 dishes; added bosses Shinano and Erika, multi-mode Sea Campaigns, upgraded carrier aircraft, custom battle sound effects, JEI support, and the *Harbor Guide*. | Completed |
| `0.6` | Added 3D models and wandering AI for all shipgirls and harbor NPCs, universal 3D riggings and weapons, final icons and facility models, upgraded harbor GUIs and Combat HUD, plus sea jumping, auto Quick Repair, and Admiralty chunk loading. | Completed |
| `0.7` | Refined character models, rigging visibility toggles, and vanilla resource yields; added staggered Abyssal attacks, limited ruin patrols, and AP block penetration; rebuilt the 59-advancement tree and 6-chapter *Harbor Guide*, overhauled JEI pages with machine auto-fill, and added HD NPC avatars plus sorted *Shipgirls & Armaments* creative tabs. | Current (`0.7.2`) |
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
| Current artifact | `piranport-0.7.2.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` (external standalone dependency, not jar-in-jar) |

---

## Build

Requires JDK 21. Run `./gradlew.bat build` from the project directory.

---

## License

GPL-3.0
