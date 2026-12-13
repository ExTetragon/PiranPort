# PiranPort

[简体中文](README.md) | English

*"I believe Lexington is the sovereign of this world, and all should become her loyal servants."*

**PiranPort** — a comprehensive **Warship Girls R**-themed mod for **Minecraft 1.21.1 (NeoForge)**: play as a shipgirl, gather resources, cook official canteen dishes, build riggings and naval weapons, automate home-port expeditions and wireless refining, and battle Abyssal fleets across the Overworld, Sea Campaigns, and the Abyssal Will dimension.

> **Status: in active development, version 0.6.4 (building on the 0.6.2 GUI overhaul and 0.6.3 Combat HUD / Tactical Wheel / 5-module layout editor redesign: adds water-surface jumping, direct 1-block step-up from water, surface water-extinguish fire exemption for transformed shipgirls and Abyssal surface vessels, and Quick Repair fire extinguishing; overhauls the Radar Sea Chart with multi-core 3-stage streaming scans [protocol v5], dark grid, 60 FPS radar sweep, `280 ms` radial sharpen, and Abyssal Will crash fix; completes all 5 MobEffect icons, portrait list icon reuse, and multiple `32×32`/`16×16` texture passes).**

---

## Implemented Systems (as of `0.6.4`)

### Combat
- **Riggings & Transformation**: `24` built-in ship rigging cores (`21` Shipyard-buildable + `3` merit-exclusive `T4` ships Missouri, Lion, and Taihou), transformation controls with the smoked-graphite/signal-amber Combat HUD (incl. 5-module layout editor and segmented Tactical Wheel), enhanced water-surface navigation (compensated sea-surface jumping, direct 1-block step-up from water, and surface water-extinguish fire exemption), proficiency progression, core storage, per-core isolated dive and truncated-health runtime states, and initial character models.
- **Integrated Sea-Air Warfare**: Physical converged multi-barrel main-gun salvos with same-tick muzzle flashes, 40% quick ammo/torpedo switching, torpedoes (incl. `96m`-range Type 93 Mod 3 oxygen torpedoes) & depth charges (with land-dud alignment), submarine diving, stealth & sub-launched AShMs, automated close-defense secondaries with per-mount `can_intercept_missiles` filtering (incl. `0.4s` sextuple Bofors CIWS), full `T1–T4` `72`-item durable equipment roster (including `16` Tier-2 carrier aircraft: per-plane discrete HP & wingman loss VFX, `2–4t` ripple drops, `45t` `REGROUP` multi-pass orbits, `32m` auto-retarget, ASW `1.8×` Gannet, A-4 Skyhawk jet bomber, and left-click in-flight reassign/recall) & recon relay, plus bucketed combat rate limiting.
- **Survival & Perception**: Three-class armor × 6-channel damage matrix, reference-scaled nonlinear armor protection, anti-shock mitigation incorporating `0.50×` base hull armor, configurable tiered mild EPF pierce, 4 modpack combat scaling toggles, size-based knockback resistance (`0.8/0.6/0.4`), heavy AP naval-only overpenetration, high-HP one-shot lethal guard, dynamic quick repair (`4.0 + 0.12 × MaxHP`, also extinguishes fire and allows manual full-HP extinguish) & damage control, weighted diminishing-return radar/sonar detection, dynamic equipment combat tooltips (including anti-missile capability flags), aiming zoom, friendly-fire protection, and an exercise target range.
- **Abyssal Fleets & Audio-Visuals**: 61 Abyssal specifications (`11` base prototypes + `50` named hulls & rotating `960/860/820 HP` regional bosses with locked torpedo telegraphs & role-weighted target selection), deterministic pooled AA decay (`0.65^(i-1)`), shared ±35° surface/submerged avoidance, 14 fleet formation templates, shared target awareness, escort screening, and garrison/patrol weight tables, paired with 3D projectile models and battle SFX v1.

### Logistics
- **Resources & Oil**: New minerals, metal materials, crude and fuel oil fluids, and fuel storage containers.
- **Military Industry & Blueprints**: Shipyard, Development Factory (crafting, repair, and metal-nugget dismantling), Ammunition Production Line with continuous production and wireless supply, and blueprint merging, 3×3 shapeless expansion, and duplication.
- **Harbor Facilities & Canteen**: Admiralty (expansion, relocation, clean deregistration, and machine auto-rebind), cross-dimensional remote Admiralty Terminal, Harbor Shop (Ella Trophy weekly endurance supplies / Requisition Ticket unlocks & unlimited `2→1` Outfitting Blueprint exchange / `9` Merit offers), Engineering Bureau pure tech tree (`20` nodes spending Outfitting Blueprints), Harbor Academy tactical training (spending Outfitting Blueprints), and Public Canteen granting tiered effects across all `48` official dishes, with harbor facility GUIs recognizing and consuming the active inventory/cargo tab first.
- **Wireless Logistics & Automation**: Wireless harbor item transfer, crude oil refining, expedition fleet dispatch, salvage crates, and automated port sorting and refining with duty bonuses and category sorting.
- **Visuals & Art Assets**: Unified Abyssal ruin building blocks, harbor facility models, connected textures, rigging core portraits, and item icons.

### Exploration, Dimensions & Advancements
- **Overworld Exploration**: Abyssal Waters biome, varied offshore ruins and bases, and a fast 3-stage streaming radar sea chart with 60 FPS sweep visuals and home-port markers.
- **Abyssal Will & Endgame**: Abyssal Will dimension with distinct sea biomes, portals and homing gear, `12`-station cross-dimensional Sea Campaigns (Annihilation / Convoy Intercept / Flagship Decapitation, `7` affixes, free `30s` Pursuit wave, Overworld night/weather modifiers, and 3-line battle reports), and `1:1:1` Decisive Fortresses featuring Pachina, Shinano, and Erika with distinct breakable Phase-3 mechanics, sea-chart pins, linked `6★/T4` drops, and unified completion physical reward chests (fixed Outfitting Blueprints + additive online participant *Combat Spoils* scaling).
- **Onboarding & Harbor Guide**: A unified advancement tree guiding gathering, military industry, rigging combat, harbor logistics, canteen cooking, ruins, and campaigns—paired with the zero-dependency *Harbor Guide* book (`?` quick-jump buttons in core terminals, Portal Ruin Ch.5 clue, and JEI recipe lookup).

---

## Roadmap

| Phase | Focus | Status |
|---|---|---|
| `0.1.x–0.4.5` | Minerals, cooking, industry, sea-air combat, Abyssal fleets, 5 harbor buildings, Abyssal Will `M1–M4`, visual overhaul, initial character models | Completed |
| `0.4.6–0.4.9` | Admiralty foundation & Public Canteen, wireless logistics & expeditions, sorting refinery & ammo auto-repeat, dead blueprint cleanup, unified advancement tree & doc trim | Completed |
| `0.5.0` | Performance refactor, code simplification, formal verification, lossless JAR & texture compression, security hardening & doc trim | Completed |
| `0.5.1` | Merged naval combat upgrade: battle SFX v1, combat tooltips, persistent encounters & sub-island reward chests, damaged vault rebalance, `CL18`/`CL13`, physical converged salvos, 40% quick reload, aerial bombs, damage differentiation & 3D textured projectiles | Completed |
| `0.5.2` | Unified balance foundation & carrier aircraft Tier 2: 3-class × 6-channel armor matrix, 4 modpack scaling toggles, mild EPF pierce & pooled AA, dynamic quick repair & weighted sensors, discrete wingman HP / ripple drops / multi-pass `REGROUP` / left-click reassign, 12-ship & 21-equipment rebalance, Gearing/Fubuki/Z16 (4/4 starter pack) & CVL Unicorn, CVL blueprint restoration & `monitor` advancement unlock fix | Completed |
| `0.5.3` | Transition equipment & Abyssal expansion: `+38` `T1–T2` equipment (`21 → 59` durable items incl. 11 Tier-2 aircraft and secondary `can_intercept_missiles` toggle), B-25 shifted to Merit Shop, `T1` starter pack weapons, Yubari expanded to 39 offers & 6 chest loot tables `max_damage`-aligned, 36 legacy Abyssals calibrated (Pachina `960 HP` + `torpedo_tube` fix) & 12 new specialists/flagships (`59` total specs) | Completed |
| `0.5.4` | Ship & endgame equipment completion + 48 canteen dishes: `+8` ships (`16 → 24` incl. merit-exclusive `T4` BB Lion), `+14` endgame `T3–T4` equipment (`59 → 73` durable gear), Yubari `50` / Ella `10` merit offers, Taihou small/medium-light gun exceptions, and full `48`-dish `food_effects` rollout | Completed |
| `0.5.5` | Full Abyssal campaign & Three-Boss Decisive: 12 stations (3 modes / 7 affixes / 30s Pursuit / weather & 3-line reports), shared 3-way avoidance & 14 fleet templates, `1:1:1` Pachina / Shinano / Erika Decisive rotation with breakable P3 mechanics & linked `6★/T4` drops | Completed |
| `0.5.6` | Ecosystem closure & 1.0 warmup: JEI 6-workshop & 48-dish tooltips, 14 WGR SFX v2 clips, ClientConfig HUD/first-person pose offsets, 3-class splits, native `lexington_cv2` body replacement & YSM soft compat, `CL11` fuel barrel fix & zero-error `art_lint` | Completed |
| `0.5.7` | Harbor Guide & onboarding: zero-dependency `420×252` dual-pane naval manual (`6` unlocked chapters, live advancement badges, search & `SceneSlot` extension), independent join grant + config toggle, Portal Ruin Ch.5 preset & clue, JEI recipe lookup & header `?` quick-jump buttons | Completed |
| `0.6.1` | Copy audit, UX polish & economy split: full bilingual copy tightening & unit normalization, pruned tooltips & removed window close buttons, split creative inventory tabs, clean Admiralty deregistration with expedition recall & auto-rebind, animated Expedition Desk wheel, active-tab-first ship cargo consumption in harbor GUIs, top-tab held-item drop guard; separated Requisition Tickets (unlocks + permanent unlimited `2→1` blueprint exchange) from Outfitting Blueprints (Engineering Bureau `[2,3,5]` & Harbor Academy tactics), stripped directional requisition & dismantle blueprint drops, added 3 weekly endurance shop offers & dropped trophy/merit weekly blueprint offers, reworked *Combat Spoils*, retired `PendingReward` in favor of unified physical reward chests with additive online participant scaling & expected-value killer trophy drop bonus on Abyssal supply ships; synced all 24 core portraits, `72` WGR-aligned durable equipment items, and GUI-only `64×64 D1` rarity backdrops | Completed |
| `0.6.2` | GUI overhaul & consistency unification: split the naval backdrop into 6 modular 4× textures supporting arbitrary window sizes; merged harbor NPC visibility toggle and summon into a single hide/summon button; redesigned all 6 harbor facility GUIs under the flat ≤3-layer spec (Engineering Bureau `v2.1` dandelion tech tree, Expedition Desk `v1.3` direct refuel & wireless routing, Admiralty `v1.1`, Canteen `v1.0`, Shop `v1.4` 1C showcase with `1..10` batch purchase, Academy `v1.0` Victory chalkboard); consolidated `NavalGuiTheme` palette, 3-tier typography scale (`1.0 / 0.75 / 0.625`), uniform header `?` anchor, warm-amber `3s` in-place confirm, `18×18` mini NPC avatars, `4px` draggable thin scroll rails, unscaled raw-viewport tooltips & unified `UI_CLICK` audio; refactored Ammunition Factory (`renderFakeItem` icons & input UX), modernized Target Beacon, Oil/Port Refineries, Starter Ship Pack, *Harbor Guide* (scaled `enableScissor` fix) & dynamic-scaled Tactical Wheel, alongside slot-whitelisted `64×64 D1` rarity backdrops | Completed |
| `0.6.3` | Combat HUD overhaul: redesigned the combat HUD in smoked-graphite × signal-amber (bottom-left hull bar, bottom-right bare-icon weapon tray with reload wipe, top-center lock bar clearing boss bars, crosshair micro-arcs/scope scale & vector ruler), upgraded the W1 segmented Tactical Wheel (flick snap, hides unlearned Land Navigation), and added a 5-module 9-anchor drag layout editor accessible from Mods config and the Rigging screen | Completed |
| `0.6.4` | Surface navigation physics, fast sea-chart scanning & art polish: added compensated sea-surface jumping (`+0.035` draft offset, preserving creative flight/elytra/submarine ascent safety and `12t` airborne grace) and direct 1-block step-up from water (`1.4` surface / `1.1` land step height); exempted floating transformed shipgirls and Abyssal surface vessels from shallow feet-water fire extinguishing (preserving deep-sink/submerge/rain/powder-snow/detransform extinguish) and linked Quick Repair to extinguish fire (including manual full-HP fire clear); overhauled Radar Sea Chart with zero-wait first frame, multi-core tile scanning, density pruning, `32×32` 3-stage streaming (protocol v5), dark grid, 60 FPS radar sweep, breathing LED, `280 ms` radial sharpen, and Abyssal Will marker crash fix; completed all 5 `18×18` MobEffect icons, core-portrait list icon reuse, renamed Advanced Depth Charge Projector, and refined multiple equipment & `16×16` item textures | **Completed** |
| `0.6.5+` | Parallel `0.5.3-Art` 3D pipeline & 1.0 release preparation | Planned |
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
| Current artifact | `piranport-0.6.4.jar` |
| Dependencies | Minecraft `1.21.1` / NeoForge `>=21.1.148` (dev baseline `21.1.259`) / GeckoLib 4 `[4.9.0,5.0)` (external standalone dependency, not jar-in-jar) |

---

## Build and Local Files

Use JDK 21 and run `./gradlew.bat build` from the project directory. The default build uses only release sources and resources inside this repository.

Local documents live in `../docs/`, reference mods in `../../mc-refs/`, and unit tests, GameTests, and tools in `../dev/1.21.1-neoforge/`. These directories are kept outside this repository. To run local unit tests or GameTests, use `./gradlew.bat -PwithLocalTests=true test`, `./gradlew.bat -PwithLocalTests=true runGameTestServer`, or `python ../dev/1.21.1-neoforge/tools/run_acceptance.py --offline --client-smoke`.

---

## License

GPL-3.0
