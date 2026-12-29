package justfatlard.player_portals;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Set;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/** Where a portal actually goes, when somebody has said where it goes. */
public final class PortalLinks {
	/** Blocks anybody falls without being hurt. */
	private static final int HARMLESS_FALL = 3;

	private PortalLinks() {}

	/**
	 * Whether this is a struck portal with nowhere to go, which is a portal that must not go
	 * anywhere.
	 *
	 * <p>Asked after {@link #destinationFrom} has answered null. An ordinary portal answering
	 * null is left to vanilla; a struck one answering null is waiting for its other half, or
	 * has lost it, and the one thing it must not do is fall back to the nether. Somebody built
	 * it to go somewhere in particular, and "nowhere yet" is closer to that than "the nether".
	 */
	public static boolean leadsNowhere(ServerLevel level, BlockPos pos) {
		PortalAnchor here = PortalAnchor.of(level, pos);
		if (here == null) return false;

		return PortalRegistry.get(level.getServer()).isStruck(here);
	}

	/** Pandorical's realms know a sealed world from 15.46.0; before that there are none. */
	private static final boolean SEALS = PandoricalVersion.atLeast("15.46.0");

	/** Whether this world is closed to everything from outside, as the mod it belongs to tells Pandorical. */
	static boolean sealed(ServerLevel level) {
		return SEALS && justfatlard.pandorical.api.PandoricalApi.realms().has(level, justfatlard.pandorical.api.RealmApi.Trait.SEALED);
	}

	/** Pandorical answers who is closed off (held at the gate, or in a sealed world) from 15.47.0. */
	private static final boolean CLOSES = PandoricalVersion.atLeast("15.47.0");

	/**
	 * Whether this traveller is a player closed off from the rest of the server: held at the gate
	 * (spawn-lock's pen, which can stand at the world spawn, in no realm at all) or in a sealed
	 * world. Only players are held; any other entity goes on as before.
	 */
	static boolean closed(Entity entity) {
		return CLOSES && entity instanceof net.minecraft.server.level.ServerPlayer player && isClosed(player);
	}

	/** Kept apart so that an older Pandorical, without isClosed, never has it linked. */
	private static boolean isClosed(net.minecraft.server.level.ServerPlayer player) {
		return justfatlard.pandorical.api.PandoricalApi.isClosed(player);
	}

	/**
	 * The far end of this portal, or null when there is none to give.
	 *
	 * <p>Null covers an ordinary portal, a link whose far end has been mined out, a dimension
	 * that is not loaded, a link into or out of a sealed world, a player waiting at the gate. What null means is decided by
	 * {@link #leadsNowhere}: vanilla's way for a portal we never touched, no way at all for one we did.
	 */
	public static TeleportTransition destinationFrom(ServerLevel level, Entity entity, BlockPos pos) {
		PortalAnchor here = PortalAnchor.of(level, pos);
		if (here == null) return null;

		PortalRegistry registry = PortalRegistry.get(level.getServer());
		PortalAnchor there = registry.partnerOf(here);
		// Tied to nothing, it may still be one end of an arrow's pair for as long as that lasts.
		if (there == null) return OpenPortals.outOfFrame(level, here, entity);

		ServerLevel destination = level.getServer().getLevel(there.dimension());
		if (destination == null) return null;

		// Nothing goes into or out of a sealed world (spawn-lock's lobby) by another mod's door:
		// a struck portal at either end of a link across that edge goes nowhere.
		if (sealed(level) || sealed(destination)) return null;
		// Nor does anybody still waiting at the gate, wherever its pen stands: a linked portal
		// would carry them out of it.
		if (closed(entity)) return null;

		// The far end can be mined, and nothing tells us when it is. Checked on the way through
		// instead: a link with nothing at the other end is untied here and now, and this end
		// goes dark rather than swallowing whoever steps in.
		if (!destination.getBlockState(there.pos()).is(Blocks.NETHER_PORTAL)) {
			// Signs first: untie forgets which entities were showing the name, and an id nobody
			// holds any more is an entity nobody can discard.
			PortalSigns.takeDown(level.getServer(), registry, here);
			registry.untie(here);
			PortalColors.broadcast(level.getServer(), here, OpenPortals.colourOf(here));
			return OpenPortals.outOfFrame(level, here, entity);
		}

		BlockState entry = level.getBlockState(pos);
		return arriveAt(destination, there, entity,
			entry.hasProperty(NetherPortalBlock.AXIS) ? entry.getValue(NetherPortalBlock.AXIS) : null);
	}

	/**
	 * Out of this standing portal, for a traveller who went in through a sheet along {@code from},
	 * or through something with no axis to speak of when that is null.
	 */
	static TeleportTransition arriveAt(ServerLevel destination, PortalAnchor there, Entity entity, Direction.Axis from) {
		TeleportTransition outside = infrontOf(destination, there, entity, from);
		if (outside != null) return outside;

		// Both faces of the far portal are walled up or over a drop, so it is vanilla's arrival after all: inside
		// the frame, momentum and facing carried, and the way out is whichever way it always was.
		Vec3 arrival = PortalShape.findCollisionFreePosition(
			Vec3.atBottomCenterOf(there.pos()), destination, entity,
			entity.getDimensions(entity.getPose()));
		return new TeleportTransition(destination, arrival, Vec3.ZERO,
			entity.getYRot(), entity.getXRot(),
			Relative.union(Relative.DELTA, Relative.ROTATION),
			TeleportTransition.PLAY_PORTAL_SOUND);
	}

	/**
	 * Arriving in front of the far portal rather than inside it.
	 *
	 * <p>Vanilla puts you down inside the destination frame, and everything bad about arriving
	 * follows from that. The screen swirl keeps climbing for as long as you stand in any portal,
	 * so it is at full strength as you try to find the way out; the frame is a portal too, so the
	 * ten-tick cooldown lapses and a fresh crossing starts counting while you dither; and the
	 * momentum vanilla carries is aimed at whatever this frame happens to face. So the far end
	 * sets you down one block out from its sheet, on whichever face you were looking toward,
	 * turned to face away from it with your speed along that line. The swirl starts to fade the
	 * moment you land, and there is nothing to walk out of.
	 *
	 * <p>Between frames facing different ways your look is turned a quarter first, as vanilla turns
	 * a traveller: straight on, it is square to both far faces, and which one it chose came down to
	 * how slightly you were turned. Turned, it picks the face Pandorical's immersive portals show
	 * through the sheet.
	 *
	 * @return the transition, or null when neither face has room to stand and something to stand on
	 */
	private static TeleportTransition infrontOf(ServerLevel destination, PortalAnchor there, Entity entity, Direction.Axis from) {
		BlockState portal = destination.getBlockState(there.pos());
		if (!portal.hasProperty(NetherPortalBlock.AXIS)) return null;
		Direction.Axis axis = portal.getValue(NetherPortalBlock.AXIS);

		// The middle of the bottom row, so a wide portal is left from its centre rather than its corner.
		Set<BlockPos> sheet = PortalAnchor.sheetOf(destination, there.pos());
		if (sheet.isEmpty()) return null;
		int floor = sheet.stream().mapToInt(BlockPos::getY).min().orElse(there.pos().getY());
		double x = 0, z = 0;
		int count = 0;
		for (BlockPos block : sheet) {
			if (block.getY() != floor) continue;
			x += block.getX() + 0.5;
			z += block.getZ() + 0.5;
			count++;
		}
		Vec3 foot = new Vec3(x / count, floor, z / count);

		Direction[] faces = axis == Direction.Axis.X
			? new Direction[] {Direction.SOUTH, Direction.NORTH}
			: new Direction[] {Direction.EAST, Direction.WEST};
		Vec3 look = entity.getLookAngle();
		if (from != null && from != axis) look = new Vec3(-look.z, look.y, look.x);
		if (look.x * faces[1].getStepX() + look.z * faces[1].getStepZ()
				> look.x * faces[0].getStepX() + look.z * faces[0].getStepZ()) {
			faces = new Direction[] {faces[1], faces[0]};
		}

		EntityDimensions size = entity.getDimensions(entity.getPose());
		for (Direction face : faces) {
			Vec3 spot = foot.add(face.getStepX(), 0, face.getStepZ());
			if (!destination.noCollision(entity, size.makeBoundingBox(spot))) continue;
			if (destination.getBlockState(BlockPos.containing(spot)).is(Blocks.NETHER_PORTAL)) continue;
			if (!holds(destination, BlockPos.containing(spot))) continue;

			double speed = entity.getDeltaMovement().horizontalDistance();
			Vec3 onward = new Vec3(face.getStepX() * speed, 0, face.getStepZ() * speed);
			return new TeleportTransition(destination, spot, onward,
				face.toYRot(), entity.getXRot(), Set.of(),
				TeleportTransition.PLAY_PORTAL_SOUND);
		}
		return null;
	}

	/** Whether somebody set down here lands unhurt: on something solid, or in water, no further down than a harmless fall. */
	private static boolean holds(ServerLevel level, BlockPos feet) {
		for (int down = 0; down <= HARMLESS_FALL + 1; down++) {
			BlockPos at = feet.below(down);
			BlockState state = level.getBlockState(at);
			if (state.getFluidState().is(FluidTags.LAVA)) return false;
			if (state.getFluidState().is(FluidTags.WATER) || !state.getCollisionShape(level, at).isEmpty()) return true;
		}
		return false;
	}

	/**
	 * Whether the portal this block belongs to is one of ours, for vanilla's search for somewhere
	 * to come out.
	 *
	 * <p>A struck portal is a nether portal to the game, so an ordinary portal's traveller was
	 * being handed one whenever it was the nearest portal to where they would arrive: step
	 * through an ordinary portal in the nether, come out of somebody's linked portal in the
	 * overworld. A portal that has been told where it goes is not anybody else's way home.
	 *
	 * <p>The chunks round the block are loaded to answer, because a portal is only known as ours
	 * by walking its whole sheet to the corner the registry names, and the far side of a trip is
	 * usually somewhere nobody is standing. Only ever asked on a trip, never from inside chunk
	 * loading. Each sheet is walked once per search: the answer goes into {@code seen} for every
	 * block of it, since a portal is a POI at every one of its blocks.
	 */
	public static boolean struckPortalAt(ServerLevel level, BlockPos pos, PortalRegistry registry,
			java.util.Map<BlockPos, Boolean> seen) {
		Boolean known = seen.get(pos);
		if (known != null) return known;

		// A sheet is at most 23 across, so its blocks lie within the chunks round this one.
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) level.getChunk(cx + dx, cz + dz);
		}

		java.util.Set<BlockPos> sheet = PortalAnchor.sheetOf(level, pos);
		PortalAnchor anchor = sheet.isEmpty() ? null : PortalAnchor.of(level, pos);
		boolean struck = anchor != null && registry.isStruck(anchor);
		for (BlockPos block : sheet) seen.put(block.immutable(), struck);
		seen.put(pos.immutable(), struck);
		return struck;
	}
}
