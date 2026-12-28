# Player Portals - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Installation

Install server-side alongside its declared dependencies (see `fabric.mod.json`); connecting clients
need only Pandorical. Version targets live in `gradle.properties` (Minecraft, loader, Fabric API)
and `fabric.mod.json` (Java).

## Key Files

| File | Responsibility |
|------|---------------|
| `Main.java` | Entry point; the three items, their creative tabs, and the Pandorical wiring (content sync, portal tint, paired nether portals) |
| `PandoricalVersion.java` | Whether the running Pandorical has a feature newer than the oldest this loads with |
| `PortalViews.java` | Where a struck portal leads, shown through immersive portals; its own class, loaded only beside Pandorical 15.24.1 or newer |
| `PortalStrikerItem.java` | What a striker in the hand does: first end, second end, hub, and what each costs and says |
| `FrameStriking.java` | Lighting a frame, tying a pair and wiring a spoke, shared by the striker and the arrow |
| `LinkedStrikerItem.java` | A striker carrying its first end, held in its own custom data |
| `PortalAnchor.java` | Naming a portal in a way that survives being relit |
| `PortalRegistry.java` | Which portals lead to which, every portal a striker has touched, and who is wired to a hub |
| `PortalLinks.java` | Where a portal actually goes, when somebody has said |
| `PortalColors.java` | What colour a portal is, and getting it onto the glass |
| `PortalSigns.java` | The name a striker was given, hanging in the portal it made |
| `PortalMarking.java` | Changing a pair's colour or its name, after the fact |
| `PortalArrowItem.java`, `PortalArrows.java` | The arrow, and what it does where it lands: strikes a frame or opens a portal |
| `Opening.java` | Where a frameless portal may stand, and its geometry |
| `OpenPortal.java`, `OpenPortals.java` | One temporary portal and how it is drawn; all of them, their pairing, their time and who they carry |
| `PortalCrossing.java` | Who goes into a frameless portal and how they come out of the other |
| `ArrowRules.java`, `Surface.java`, `ArrowSettings.java` | How long portals last, where they may open and on which blocks, for a game to answer; the server's own answer |
| `FesteringPalette.java`, `FesteringSpread.java` | What a crying-obsidian player portal leaks, read off its far end |
| `integration/FesteringPortals.java` | Signing a struck portal up with Festering Portal, by reflection |
| `mixin/NetherPortalBlockMixin.java` | Answering the one question a portal asks |
| `mixin/PortalForcerMixin.java` | Leaving struck portals out of vanilla's search for somewhere to arrive |
| `mixin/AbstractArrowMixin.java` | Asking where a portal arrow is flying and what it struck |
| `mixin/SpreadingAlgorithmMixin.java`, `mixin/BlockTransformationsMixin.java` | Festering Portal's spread answering with the far end's palette (the festering mixin config) |

## Temporary portals

What a portal arrow opens is not a nether portal block. That block goes out without a frame, and one kept standing by force would have to be cleaned up after a crash, or by nobody once the mod was removed. It is an item display on the surface of the wall, of a class that refuses to be saved, with the server carrying across whatever reaches the surface. `OpenPortals` holds them in memory only.

Entities are looked at a tick before they arrive: by the time a fall has landed, its speed is gone and its damage is done.

A game sets its own rules with `ArrowRules.provide(player -> rules)`: how long a first portal waits, how long a pair stays open (`FOREVER` for until it is replaced), and where one may stand, and which blocks take one (`Surface.only(List.of("minecraft:quartz_block", "#minecraft:wool"))`). Null leaves the player to the next provider, then the server's settings. How many arrows a player has is the game's to hand out. `OpenPortals.closeFor` puts a player's away between rounds.

## Portal colour

A vanilla nether portal's model carries no tint index, so nothing can colour it as the game ships it; the mod syncs vanilla's own two portal models with one added, pointed at a copy of the portal texture drained to grey, and paints through Pandorical's per-position block tint. Grey, because a tint multiplies: over the purple original a white tint left a purple portal and a yellow one made brown, so half the palette read as no dye at all. Over grey the tint is the whole of the colour. Portals nobody struck get vanilla's purple back through the tint's fallback.

## Art

`generate_icon.py` and `generate_textures.py` cut the mod's icon, the striker and arrow sprites, the
portal an arrow opens and the grey portal texture the tint paints over out of the vanilla jar. Both are deterministic; re-run either after a Minecraft version bump.
