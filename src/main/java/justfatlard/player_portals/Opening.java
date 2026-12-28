package justfatlard.player_portals;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where a frameless portal stands: flat against two blocks, one wide and two long, with the two
 * blocks in front of it open. It is a place and nothing more; no block is changed to make one.
 *
 * @param block the block of the two that {@code up} leads away from
 * @param face  the side of the blocks it stands on, and the way out of it
 * @param up    along its length: up a wall, or away from the shooter on a floor or ceiling
 */
record Opening(ServerLevel level, BlockPos block, Direction face, Direction up) {
	/** How far a traveller may be from the surface and still be at it. */
	static final double DEPTH = 0.5;

	/**
	 * The opening nearest to where an arrow struck, or null when nothing there has room for one.
	 *
	 * @param heading the way the arrow flew, which a portal on a floor or ceiling is laid along
	 * @param surface which blocks it may lie on, so a shot at the edge of a panel finds the panel
	 */
	static Opening at(ServerLevel level, BlockPos struck, Direction face, Vec3 hit, Vec3 heading, Surface surface) {
		List<Direction> ways = new ArrayList<>(2);
		if (face.getAxis().isHorizontal()) {
			ways.add(Direction.UP);
		} else {
			Direction along = Direction.getApproximateNearest(heading.x, 0, heading.z);
			if (along.getAxis().isVertical()) along = Direction.NORTH;
			ways.add(along);
			ways.add(along.getClockWise());
		}

		for (Direction up : ways) {
			Opening from = new Opening(level, struck.immutable(), face, up);
			Opening to = new Opening(level, struck.relative(up.getOpposite()), face, up);
			boolean further = hit.subtract(Vec3.atCenterOf(struck)).dot(up.getUnitVec3()) >= 0;
			Opening first = further ? from : to;
			Opening second = further ? to : from;
			if (first.liesOn(surface) && first.stands()) return first.settled(surface);
			if (second.liesOn(surface) && second.stands()) return second.settled(surface);
		}
		return null;
	}

	/** A portal on a wall a step above the floor comes down to it, so an arrow shot from the eye is walked into, not climbed to. */
	private Opening settled(Surface surface) {
		if (!onWall()) return this;
		Opening lower = new Opening(level, block.below(), face, up);
		BlockPos floor = lower.block.relative(face).below();
		return lower.liesOn(surface) && lower.stands() && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) ? lower : this;
	}

	private boolean liesOn(Surface surface) {
		return blocks().stream().allMatch(pos -> surface.takes(level.getBlockState(pos)));
	}

	List<BlockPos> blocks() {
		return List.of(block, block.relative(up));
	}

	List<BlockPos> inFront() {
		return blocks().stream().map(pos -> pos.relative(face)).toList();
	}

	/** Both blocks still give it a whole face, and nothing solid, and no other portal, is in the way. */
	boolean stands() {
		for (BlockPos pos : blocks()) {
			if (!level.getBlockState(pos).isFaceSturdy(level, pos, face)) return false;
			BlockPos open = pos.relative(face);
			BlockState there = level.getBlockState(open);
			if (!there.getCollisionShape(level, open).isEmpty()) return false;
			if (there.getFluidState().is(FluidTags.LAVA)) return false;
			if (there.is(Blocks.NETHER_PORTAL) || there.is(Blocks.END_PORTAL) || there.is(Blocks.END_GATEWAY)) return false;
			if (!level.getWorldBorder().isWithinBounds(open)) return false;
		}
		return true;
	}

	boolean overlaps(Opening other) {
		return other.level == level && other.inFront().stream().anyMatch(inFront()::contains);
	}

	boolean isLoaded() {
		return level.hasChunkAt(block) && level.hasChunkAt(block.relative(up));
	}

	Vec3 normal() {
		return face.getUnitVec3();
	}

	Vec3 along() {
		return up.getUnitVec3();
	}

	/** To the right of somebody inside it looking out. */
	Vec3 across() {
		return along().cross(normal());
	}

	/** The middle of it, on the surface itself. */
	Vec3 centre() {
		return Vec3.atCenterOf(block).add(along().scale(0.5)).add(normal().scale(0.5));
	}

	boolean onWall() {
		return face.getAxis().isHorizontal();
	}

	/** How far off the surface the nearest side of this box is: nought when it is against it. */
	double gap(AABB box) {
		double near = switch (face) {
			case UP -> box.minY;
			case DOWN -> -box.maxY;
			case SOUTH -> box.minZ;
			case NORTH -> -box.maxZ;
			case EAST -> box.minX;
			case WEST -> -box.maxX;
		};
		return near - centre().dot(normal());
	}

	/** Whether this point, whatever its distance from the surface, is over the opening. */
	boolean isBefore(Vec3 point) {
		Vec3 from = point.subtract(centre());
		return Math.abs(from.dot(along())) <= 1.0 && Math.abs(from.dot(across())) <= 0.5;
	}

	/** The two open blocks in front of it. */
	AABB room() {
		List<BlockPos> open = inFront();
		return AABB.encapsulatingFullBlocks(open.get(0), open.get(1));
	}
}
