# Player Portals

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/player-portals"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Portals that go where you say: a striker that ties two obsidian frames to each other instead of to the map, and arrows that open a way between wherever two of them land.

![An obsidian portal frame on open grass, its sheet lit cyan instead of nether purple, the colour its pair was struck in](screenshots/portal.jpg)

## What this mod does

A nether portal does not go somewhere. It goes to whatever the game finds nearest a divided-by-eight coordinate, which is why a portal you built on purpose comes out somewhere you did not, and why linking two of them reliably is a job with a spreadsheet in it.

A **Portal Striker**, flint and steel with lapis where the flint was, answers the question directly. Strike one frame, walk to another, strike that. The two now lead to each other, and the striker is spent.

## Using a striker

1. Build two portal frames, wherever you want them.
2. Strike the first. It lights, near black, and the striker in your hand becomes a **Linked Striker** holding that end. Unnamed, it carries the portal's coordinates in its name; named on an anvil, it keeps the name, and hovering it says where it points either way.
3. Strike the second with the linked striker. It lights, the pair is tied, and the striker is gone.

Either end takes you to the other. **Any mix of dimensions**: overworld to nether, nether to end, end to overworld, or both ends in one world: the two are tied to each other, and where they happen to be is not part of the arrangement.

**You come out in front of the far portal, not inside it**, on whichever face you were looking toward, turned to face away from it and still moving. If that side is a long drop you come out on the other, and if both are, you stay standing in the frame.

- **Names**: name a striker on an anvil before you use it and the pair it makes wears that name, hanging in the top-middle of both portals.
- **Colour**: tying the pair lights both ends in **one colour, picked at random** from the sixteen dyes. **Right-click either frame with a dye** to choose a different one.
- **Hubs**: **sneak and strike an existing portal** to wire yourself to it. Every frame you strike after that becomes a way *to* it.
- **Break either end and the link is gone.** **Everything untouched is untouched**: an ordinary nether portal is still an ordinary nether portal.
- **Crafting**: an iron ingot and a lapis lazuli, shapeless.

## Portal arrows

![Two brick walls on a lawn, a cyan portal two blocks tall on each, and a pig stepping out of the one on the right](screenshots/arrow-portals.jpg)

Shoot a **portal arrow** at a wall, then another somewhere else. Where each lands a portal opens, no frame needed, and the two lead to each other for **a minute**. Walls, floors and ceilings all take one. Your speed goes through with you, so a long drop into a floor comes out of a wall as a long throw.

- **Shot at an obsidian frame**, the arrow does what a striker does: lights it, and a second frame shot is linked to the first **for good**.
- **Nothing is broken or built.** A temporary portal lies on the wall and leaves it as it was. An arrow with no room for a portal just lands, still good to shoot.
- **Crafting**: an ender pearl, a lapis lazuli and four arrows make four, shapeless.

## Learn more

- [Details worth knowing](docs/details.md): where you come out, striking a lit portal, a struck portal waiting for its pair, the linked striker, re-aiming, ordinary portals, the minimap, and the recipe.
- [Portal arrows](docs/arrows.md): where a portal opens, how long it lasts, what goes through, and mixing arrows with frames.
- [Names and colour](docs/names-and-colour.md): naming and renaming a pair, its sign, and its colour.
- [Hubs](docs/hubs.md): many portals leading one way to one.
- [Festering, where Festering Portal is installed](docs/festering.md): a crying-obsidian player portal leaks the far end's country.

## For server owners

### Pandorical

Player Portals goes on the server only, beside [Fabric API](https://modrinth.com/mod/fabric-api), and **[Pandorical](https://github.com/fatlard1993/pandorical) is required there and on every player's client**: the strikers and the arrow are new items, and a client without Pandorical has no entry for them. The portals themselves are vanilla nether portals, and their name signs are vanilla text displays; the colours are drawn by Pandorical (see [Names and colour](docs/names-and-colour.md)). An arrow's portal is a vanilla item display, never saved with the world: a server that stops, or crashes, comes back with none.

How long arrows' portals last, and which blocks they open on, is on Pandorical's settings page, for ops.

### Lithium

**Lithium's faster portal search is switched off.** It replaces the search this mod keeps struck portals out of, and with both the server stops at startup, so the mod turns off that one Lithium option (`mixin.ai.poi.fast_portals`) itself; the rest of Lithium stays on and there is nothing to configure.

### Development

Installing, the map of the source and the art pipeline are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
