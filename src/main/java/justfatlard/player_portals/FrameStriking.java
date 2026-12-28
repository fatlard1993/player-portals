package justfatlard.player_portals;

import java.util.Optional;

import justfatlard.player_portals.integration.FesteringPortals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalShape;

/**
 * What striking a frame does to the world, whoever or whatever struck it: a striker in the hand or
 * an arrow. What it costs and what is said about it are the caller's.
 */
final class FrameStriking {
	private FrameStriking() {}

	/**
	 * The portal at this spot, lighting the frame first if it is dark.
	 *
	 * @return its anchor, or null if there is no frame here to be a portal
	 */
	static PortalAnchor light(ServerLevel level, BlockPos inside) {
		PortalAnchor lit = PortalAnchor.of(level, inside);
		if (lit != null) return lit;

		// X first and Z as the fallback, which is what findEmptyPortalShape does with the axis
		// it is handed: the same call vanilla's fire makes when it lands inside a frame.
		Optional<PortalShape> shape = PortalShape.findEmptyPortalShape(level, inside, Direction.Axis.X);
		if (shape.isEmpty()) return null;

		shape.get().createPortalBlocks(level);
		return PortalAnchor.of(level, inside);
	}

	static void playStrike(ServerLevel level, BlockPos inside) {
		level.playSound(null, inside, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS,
			1.0F, level.getRandom().nextFloat() * 0.4F + 0.8F);
	}

	static void playLink(ServerLevel level, BlockPos inside) {
		level.playSound(null, inside, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.4F, 1.6F);
	}

	/** Whether an end held from earlier is still a portal. Loads its chunk to look. */
	static boolean stands(MinecraftServer server, PortalAnchor held) {
		ServerLevel level = server.getLevel(held.dimension());
		return level != null && level.getBlockState(held.pos()).is(Blocks.NETHER_PORTAL);
	}

	/** A first end: the portal is ours from here and dark until it leads somewhere. */
	static void first(MinecraftServer server, PortalRegistry registry, PortalAnchor anchor) {
		registry.strike(anchor);
		// One that already leads somewhere still does until it is tied elsewhere, and keeps its colour with it.
		Integer colour = registry.colourOf(anchor);
		PortalColors.broadcast(server, anchor, colour == null ? PortalColors.UNPAIRED : colour);
	}

	/**
	 * What an end is about to stop being part of, undone where it shows: the old name down from both
	 * its ends, and the one left behind dark. Before the registry forgets which signs those were.
	 */
	private static void leaveOldLink(MinecraftServer server, PortalRegistry registry, PortalAnchor end) {
		PortalAnchor old = registry.partnerOf(end);
		if (old == null) return;
		boolean both = end.equals(registry.partnerOf(old));
		if (both) PortalSigns.takeDown(server, registry, end);
		else PortalSigns.takeDownOne(server, registry, end);
		registry.untie(end);
		if (both) PortalColors.broadcast(server, old, PortalColors.UNPAIRED);
	}

	/** Two ends tied for good, in a colour off the dye palette and under this name if there is one. */
	static void tie(MinecraftServer server, PortalRegistry registry, PortalAnchor held, PortalAnchor anchor, String name) {
		// A colour off the dye palette, so the one chance hands you gave you is always a colour
		// you could have chosen yourself, and always one the portal beside it can be told from.
		int argb = PortalColors.random(server.overworld().getRandom());
		leaveOldLink(server, registry, held);
		leaveOldLink(server, registry, anchor);
		registry.tie(held, anchor, argb, name);

		PortalColors.broadcast(server, held, argb);
		PortalColors.broadcast(server, anchor, argb);
		PortalSigns.raise(server, registry, held, name);
		PortalSigns.raise(server, registry, anchor, name);

		// Crying obsidian in the frame means this end leaks, and what it leaks is the other end.
		// Only now, at the tie: before it there is no other end to leak.
		fester(server, held, anchor);
		fester(server, anchor, held);
	}

	/** One more way in to a hub, pointing at it without turning it round. */
	static void spoke(MinecraftServer server, PortalRegistry registry, PortalAnchor anchor, PortalAnchor hub) {
		leaveOldLink(server, registry, anchor);
		registry.point(anchor, hub);

		// A spoke has a far end like any other portal, so crying obsidian in its frame leaks the
		// hub's country the same way a tied pair's does.
		fester(server, anchor, hub);

		Integer colour = registry.colourOf(anchor);
		if (colour != null) PortalColors.broadcast(server, anchor, colour);
		PortalSigns.raise(server, registry, anchor, registry.nameOf(anchor));
	}

	/**
	 * Hand this end to festering-portal, if it is installed and there is anything to leak.
	 *
	 * <p>Three things have to be true. The frame has to be crying, or nothing leaks at all. The
	 * end has to be in the overworld, which is the only place festering-portal spreads anything -
	 * a nether-side portal registered here would sit in its records forever and never tick. And
	 * the two ends have to be different sorts of place: a portal from one plain to another has
	 * nothing to spread, and corrupting ground into itself is an effect nobody would ever see.
	 */
	private static void fester(MinecraftServer server, PortalAnchor end, PortalAnchor other) {
		if (!end.dimension().equals(Level.OVERWORLD)) return;
		if (!FesteringPalette.mismatched(server, end, other)) return;

		ServerLevel where = server.getLevel(end.dimension());
		if (where == null) return;

		FesteringPortals.begin(where, end.pos(), FesteringPortals.cryingObsidianIn(where, end.pos()));
	}
}
