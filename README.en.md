# MineColonies: Crossroads / 模拟殖民地：阡陌纵横

[简体中文](README.md) | **English**

A MineColonies add-on: lay out axis-aligned straight roads with the Road Painter, generate real Structurize blueprints, build them through the native builder flow, and then manage, repair and demolish them from the native Decoration Controller.

Requires Minecraft 1.21.1 · NeoForge 21.1.259 · MineColonies 1.1.1403-1.21.1 · Structurize 1.0.835 · BlockUI 1.0.212 · Domum Ornamentum 1.0.236 (the combination that has actually been tested; the minimum versions declared in the mod metadata do not mean every combination works). This mod cannot run on its own.

![Road network in a colony](docs/images/roads-overview.jpg)

*An early colony and the road network joining it.*

## Prerequisites and Installation

1. Install MineColonies and its dependencies (Structurize, BlockUI, Domum Ornamentum), and make sure they run on 1.21.1 / NeoForge 21.1.259.
2. Put `rp_crossroads-1.0.0.jar` into `mods/`. **Do not keep a jar under the old name** (`mcreconstruction`): it is incompatible with the latest version, and having both loads two copies of the mod.
3. The client, the server and every multiplayer player must use the same JAR. A mismatched network protocol (19) is rejected at login.

For single-player, steps 1–2 are enough. On a server, ship the same jar to the server and to all players.

## Release Status and Feedback

### Release status

Feature-complete as of 1.0.0. Units are picked by style / series / tier: the bundled `original` style ships with streets (4 blocks wide, tiers 1–3) and main roads (5 blocks wide, tiers 1–4); drop a third-party style folder with `units/` into the save pack and it appears in the picker.

The save format is frozen from 1.0.0: later patches in the same major version reuse the same road data. Only saves from the old-named version (`mcreconstruction`) are unreadable. Back up your world before upgrading anyway.

### Feedback

Report beta issues to **2909987685@qq.com**, ideally with:

- game version, NeoForge version and MineColonies version;
- single-player or dedicated server;
- steps to reproduce, plus screenshots or a recording;
- `logs/latest.log` (and the file from `crash-reports` if it crashed).

## Tools and Recipes

| Item | Purpose |
|---|---|
| Road Painter `road_wand` | Pick A/B to plan a road, right-click to switch a row's type, shift-right-click to cycle road / dig / fill mode, view the ghost. It has no window of its own: building and management live in the controller panel. |
| Road Register `road_surveyor` | Show a road's extent and manage several at once (Release / Remove). Shift-right-click a Town Hall to bind a colony; while unbound it lists the wilderness roads you may manage. |
| Work Order List `work_order_scroll` | After Shift-right-clicking a Town Hall to bind it, view and bulk-cancel that colony's work orders. |

All three items appear on this mod's creative tab. "Native build tool" below means Structurize's build tool; the same layouts are also listed in the in-game recipe book.

![Road Painter recipe](docs/images/recipe-wand.png)

*Road Painter: iron ingot + native build tool + stick. The two mirrored layouts are equivalent.*

![Road Register recipe](docs/images/recipe-surveyor.png)

*Road Register: native build tool in the top middle, paper in the center, sticks in the other seven slots.*

![Work Order List recipe](docs/images/recipe-scroll.png)

*Work Order List: native build tool in the top middle, paper in the center and in the bottom middle, sticks in the other six slots.*

## Planning and Building for the First Time

1. With the native build tool, select this mod's structure pack `Crossroads` and place the `road` blueprint from the "initial" category. You get a Decoration Controller and the anchor block.
2. Right-click the controller to create a plan, then Shift-right-click it while holding the wand to bind the wand to this road.
3. Holding the wand, left-click to pick A and Shift-left-click to pick B. The two points fix the horizontal endpoints; they must share an X or a Z axis, up to 256 blocks apart.
4. The anchor row is always flat, with the road surface one block below the anchor; the other rows accumulate step height. The Y you clicked for A/B is not a height target.
5. Right-click the controller to open the controller panel and adjust mirroring and lamp spacing (1–8; 1 means no lamps). The road is still an unstarted plan at this point.
6. Click "Build" in the panel. The native tool opens on `generated/`, which holds **one blueprint per level**: a single entry, and opening it lists `Level: 1..N` (streets 3, main road 4) - pick the level for this build there.
7. The tool also lists `units → original → streets`: the mod's road / stair / lamp unit previews. They are for reference and manual placement only; the road flow uses the generated blueprint.

Construction uses the three native modes (Complete / Pretty / Survival): in creative it finishes instantly and consumes no materials, while in survival a colony builder works through the order. A wrong blueprint, a moved anchor or a rotated blueprint are refused.

The tool's red frame (the blueprint primary) sits on the **controller's reserved cell** - the inner cell next to the anchor, where the controller moves once the road is finished. Roads from older saves keep their old frame position until their first Repair or upgrade moves it one cell inwards; that only relocates the reference frame, no world block moves.

Closing the window before confirming rolls back to unstarted the first time; an already confirmed build keeps going. If it really stops, run Repair: it goes through the same flow without re-sampling the target.

## Editing, Repair and Removal

- Point the wand at any block of this road to outline the whole row and show `Row N · current → next` under the crosshair (N counts from the start of the road, not a coordinate), coloured by type (flat white / step up cyan / step down orange).
- Right-click a non-controller block of this road (road mode) to switch it between flat / step up / step down. The anchor row and any active same-level junction must stay flat. For a road that is already built, enable "Edit Blueprint" in the controller panel first.
- - A layered crossing keeps **three blocks of walking clearance**, and the deck still stands on one cell of foundation (main tiers 1-2 are gravel; without it the deck falls in). The two decks are five apart: three of room, one of foundation, one deck. Lamps are avoided and no pillars are placed under the bridge.
- "Redraw from terrain" at the bottom of the panel drops every hand-edited row on the road and re-solves the slope from the current ground. No wand or selection is needed — the endpoints come from the plan. When a relation or height change is blocked by hand edits, the first press explains the conflict and a second press within 60 seconds overrides it: first only the rows near the junction, then the whole road. If it still will not solve with them cleared, the panel says so, instead of sending you to delete rows that were never in the way.
- "Build / Upgrade" is one button: "Build" while the road is unstarted, "Upgrade to N" afterwards, "In progress" and disabled while construction runs. "Mirror" and the lamp spacing apply immediately and are stored on the plan.
- There is no "Clear" button any more: re-picking A/B overwrites the selection, and giving up on the whole road is what "Remove" is for.
- New roads are named by combining words: a stem plus a suffix (`Oak Road`), sometimes with a direction (`North Oak Street`) or an ordinal (`Third Avenue`), prefixed with the colony name. A server can put its own book at `config/rp_crossroads/road_names.json` to **replace** the bundled one wholesale (restart to apply; an unusable file falls back to the bundled book with a single warning), and names already stored in older saves are never rewritten.
- The style and series buttons open one picker in the vanilla pack picker's style (dark backdrop, cover cards): a card shows the style's cover, name, description and authors, "Select" opens that style's series list (each with its tier count) and picking a series applies it. The search box at the top filters by style name. The list comes from the server scanning the save's pack (`units/`), so a third-party style folder appears as soon as it is there; a style may describe itself in `units/<style>/style.json` (name / desc / authors / cover). A switch lands on tier 1 and the panel's Upgrade walks it up (streets 1–3, main 1–4).
- Terrain selections have no button: shift-right-click cycles "road → dig → fill" on a block or in the air (the action bar names the mode; entering dig or fill clears A/B, and switching back to road mode reloads that road's own A/B), then right-click a block or the air to turn the two corners into a blueprint and open the build tool. The entry is named after the selection itself (`dig-100_64_-20-105_70_-15`: corners in click order, no uuid), and preparing the same box again overwrites that one file. An unordered blueprint is kept until it expires (`terrainBlueprintTtlDays`, 7 days by default) and comes back in the tool after a restart.
- A switch that keeps the width (another tier, another style of the same width) is re-laid in place. A switch that changes the width or flips the mirror is demolished and rebuilt: the server first proves the new shape can keep every crossing it touches at the same level (or on the same side of a layered crossing), then queues a demolition order and, once it completes, the build order. The road does not exist while it is being rebuilt, and the cells it shares with a neighbour are protected from that demolition. A shape that fails the check is refused with a reason and nothing changes.
- A confirmed road can only be extended or shortened along its axis; it cannot be moved sideways. Editing never touches the world.
- Repair is unavailable before construction starts. It freezes the target again and runs the same native build; editing is blocked while it runs, and the edited/lost counters reset on success.
- When someone else is building or removing this road, the controller panel's second line names them (`Building: X (preparing/building)`, `Removing: X`) and a rejected Repair says who holds the session; wait, or ask them to close their window or finish.
- The controller's Remove and the register's "Remove selected" share one server-side decision: in normal play they dispatch straight away (survival creates a native REMOVE order; creative also goes through a builder). Only with `/mcrcross dev on` does the "builder / instant" prompt appear, and cancelling it does nothing. A wilderness road with no colony is refused outside developer mode.
- An unstarted road only clears the plan, the controller and the explicit anchor. A built road freezes the demolition target from a trusted snapshot; without one it conservatively keeps the terrain.
- Management records are cleared only after the demolition actually finishes; cancelling does not roll back blocks that are already gone.
- Cancelling work orders from the scroll requires management permission on that colony, and affected online players are notified. The "Upgrade" button is not implemented and stays disabled.

## Junctions and Grade Separations

- A junction forms where the walkable areas of two roads actually overlap, and that stretch is forced flat and level. The pavement is chosen **per junction** (higher tier first, then the main series, then the lower road UUID, so both sides agree); junctions already paved in an old save only change after one Repair. The automatic solver first follows the terrain slope, then compensates near the junction; if it cannot, it reports a planning conflict.
- The same-level / overpass / underpass relation is stored per road pair and applies to both sides at once. Switching when the conditions are not met reports why and keeps the previous relation.
- If you have no permission on a neighboring road, you can send a request from the panel: 2-second debounce, and no answer within 120 seconds counts as a refusal, with both sides notified. Once approved, both roads may change the shared platform height, and the approval lasts until the road is actually built.
- Without approval the solver strictly avoids the neighboring road: for an overpass it yields to the neighbor's actual surface and tallest lamp, and for an underpass it keeps one block of its own foundation plus this road's lamp space.
- If the solve fails only because one of your own hand-edited rows is in the way, it reports "conflicts with N manually edited rows": click the same relation button again within 60 seconds to confirm the override, which drops only the rows that really must change.
- A grade separation guarantees at least 5 blocks of surface difference (3 blocks of clearance + one foundation layer + the deck) and a real 3-block walking clearance, cell by cell; the upper span gets no foundation or piers, the lower road's lamps are fully avoided, and placeholders protect the other layer's actual structure.
- Demolishing a road rebuilds the blueprints of roads adjacent to it and shows a notice. Demolition and Release only affect truly adjacent roads, never a third one.

![Same-level junction](docs/images/junction-same-level.jpg)

*Same-level junction: two roads meet at the same height, and the junction stretch becomes one flat surface.*

![Overpass](docs/images/crossing-overpass.jpg)

*Overpass: the upper road is carried over the lower one, and each layer keeps its own clearance.*

## Permissions and Previews

Permissions are resolved from the controller's position, and colony ownership comes first: having once owned a wilderness road does not override a later colony's management rights.

| Scope | View | Manage and full blueprint |
|---|---|---|
| Inside a colony | ACCESS_HUTS | MANAGE_HUTS |
| Owned wilderness | creator, or a creative OP meeting the vanilla threshold | same |
| Unowned wilderness | public | public |

The native mod's mechanism for bypassing permissions as a creative OP is kept. Greyed-out buttons and the permission display on the client are interaction hints only; the server re-checks every operation.

The wand shows only the road it is bound to, while the surveyor shows your filter range and does not switch as you walk in or out of a colony. Ghosts, index boxes, rollback boxes and arrows are visible within 64 blocks, hidden further out but cached, and restored when you come back.

## Configuration

`config/rp_crossroads-common.toml`:

| Key | Default | Purpose |
|---|---|---|
| `roadAnchorBlock` | `minecraft:dirt` | Initial anchor and controller anchor detection. |
| `lampSpacing` | 4 | Default lamp spacing; the config allows 0–8, ≤1 means no lamps, and the panel offers 1–8. |
| `defaultLampReserveHeight` | 6 | Reserved height for the range and the blueprint. |
| `maxRoadLength` | 256 | Maximum road length; config range 1–2048. |
| `wildernessWorkerMaxDistance` | 256 | For wilderness demolition, the maximum distance from a builder's hut to each target; range 16–2048. |
| `maxGeneratedBlueprintVolume` | 1048576 | Volume cap checked before generating a blueprint; world height is validated as well. |
| `maxTerrainOrderVolume` | 32768 | Volume cap for one dig / fill selection. |
| `terrainBlueprintTtlDays` | 7 | Days an unordered dig/fill blueprint is kept; `0` never expires. |
| `ghostRenderDistance` | 64 | Client side: maximum distance (16–256) at which ghost previews are drawn. |
| `debugLog` | false | Extra diagnostic logging for road generation and completion. |

## Known Limitations

- **Citizen entities disappearing**: occasionally seen after construction is interrupted and restarted; not reliably reproducible and the cause is still unknown. Road recovery itself never deletes, revives or teleports citizens. If you have a lead, email 2909987685@qq.com.

## Documentation

The documents below are written in Chinese.

- [Design document](docs/阡陌纵横-设计文档.md) — the rules currently in effect and future boundaries.
- [Implementation progress](docs/阡陌纵横-实现进度.md) — stage completion and acceptance records.
- [Code structure and mechanics](docs/代码结构与机制.md) — how sources, regression tests and scripts are split, call traces and change scope.
- [Contributing](CONTRIBUTING.md), [Changelog](CHANGELOG.md), [Agent collaboration rules](AGENTS.md).

Released under [GPL-3.0](LICENSE).
