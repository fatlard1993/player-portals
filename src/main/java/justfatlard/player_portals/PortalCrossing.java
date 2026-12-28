package justfatlard.player_portals;

import java.util.Set;

import justfatlard.player_portals.mixin.AbstractArrowAccessor;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Who goes into a frameless portal, and how they come out.
 *
 * <p>Going through is one step with no middle: a traveller is on one side or the other, so a portal
 * that closes can only close before or after. Speed is kept and turned, so a long fall into a floor
 * comes out of a wall as a long throw.
 */
final class PortalCrossing {
	private PortalCrossing() {}

	/** Against the surface, give or take what a tick of standing still leaves. */
	private static final double TOUCHING = 0.08;
	private static final double GRAVITY = 0.08;
	/** Slower than this into a portal that opens upward, you are set down on it, not hopped. */
	private static final double HOP = 0.35;
	/** What walking out of a wall gives you, so you are clear of it however gently you went in. */
	private static final double STEP_OUT = 0.2;
	private static final double FASTEST = 3.9;

	/** Whether this is the kind of thing that can go through a portal at all. */
	static boolean travels(Entity entity) {
		if (entity.isSpectator() || !entity.canUsePortal(false)) return false;
		if (entity instanceof Display || entity instanceof Marker || entity instanceof Interaction) return false;
		if (entity instanceof BlockAttachedEntity || entity instanceof FishingHook) return false;
		if (entity instanceof AbstractArrow arrow && ((AbstractArrowAccessor) arrow).playerPortals$isInGround()) return false;
		return !PortalLinks.closed(entity) && entity.getPassengers().stream().noneMatch(PortalLinks::closed);
	}

	/**
	 * Whether it goes in now. Asked a tick ahead of the surface for anything moving at it, because
	 * by the time a fall has landed its speed is spent and its damage done.
	 */
	static boolean enters(Entity entity, Opening opening) {
		Vec3 motion = entity.getKnownMovement();
		if (entity instanceof Projectile) return flies(entity, motion, opening);

		AABB box = entity.getBoundingBox();
		if (!opening.isBefore(box.getCenter())) return false;
		double gap = opening.gap(box);
		if (gap < -Opening.DEPTH) return false;
		double into = -motion.dot(opening.normal());

		return switch (opening.face()) {
			case UP -> gap <= TOUCHING ? into >= 0 && !entity.isNoGravity() : into > 0 && gap <= into + GRAVITY;
			case DOWN -> into > 0.01 && gap <= into + TOUCHING;
			// Against a wall is not into it: walking along one has to pass a portal by.
			default -> into > 0.01 ? gap <= into + TOUCHING : gap <= TOUCHING && leansInto(entity, opening);
		};
	}

	/** Whether something stopped by the wall is still trying to go that way. */
	private static boolean leansInto(Entity entity, Opening opening) {
		Vec3 inward = opening.normal().reverse();
		Entity steering = entity.getControllingPassenger() instanceof ServerPlayer rider ? rider : entity;
		if (steering instanceof ServerPlayer player) return player.getLastClientMoveIntent().dot(inward) > 0.35;
		return entity instanceof LivingEntity && entity.horizontalCollision
			&& entity.getLookAngle().multiply(1, 0, 1).normalize().dot(inward) > 0.5;
	}

	private static boolean flies(Entity shot, Vec3 motion, Opening opening) {
		if (motion.dot(opening.normal()) >= 0) return false;
		Vec3 from = shot.position();
		HitResult hit = opening.level().clip(new ClipContext(from, from.add(motion),
			ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot));
		return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
			&& block.getDirection() == opening.face() && opening.blocks().contains(block.getBlockPos());
	}

	/** Out of the far side, or null when there is no room for this traveller there. */
	static TeleportTransition through(Entity entity, Opening in, Opening out) {
		Vec3 motion = entity.getKnownMovement();
		Vec3 leaving = turned(motion, in, out);
		Vec3 from = entity.getBoundingBox().getCenter().subtract(in.centre());

		if (entity instanceof Projectile) {
			Vec3 struck = entity.position().subtract(in.centre());
			Vec3 spot = out.centre().add(out.along().scale(Math.clamp(struck.dot(in.along()), -0.95, 0.95)))
				.add(out.across().scale(-Math.clamp(struck.dot(in.across()), -0.45, 0.45)))
				.add(out.normal().scale(0.1));
			return transition(entity, out.level(), spot, leaving, leaving);
		}

		double speed = leaving.dot(out.normal());
		double wanted = switch (out.face()) {
			case UP -> speed < HOP ? 0 : speed;
			case DOWN -> speed;
			default -> Math.max(speed, STEP_OUT);
		};
		leaving = leaving.add(out.normal().scale(wanted - speed));

		Vec3 look = entity.getLookAngle();
		if (in.onWall() && out.onWall()) look = turned(look, in, out);
		else if (out.onWall()) look = out.normal();

		return arrival(entity, out, from.dot(in.across()), leaving, look);
	}

	/** Out of a frameless portal from a frame, which has no surface to be turned from. */
	static TeleportTransition outOf(Entity entity, Opening out) {
		double speed = entity.getKnownMovement().horizontalDistance();
		Vec3 look = out.onWall() ? out.normal() : entity.getLookAngle();
		return arrival(entity, out, 0, out.onWall() ? out.normal().scale(Math.max(speed, STEP_OUT)) : Vec3.ZERO, look);
	}

	private static TeleportTransition arrival(Entity entity, Opening out, double aside, Vec3 leaving, Vec3 look) {
		EntityDimensions size = entity.getDimensions(entity.getPose());
		Vec3 centre = out.centre();
		double most = Math.max(0, 0.5 - size.width() / 2);
		Vec3 slide = out.across().scale(-Math.clamp(aside, -most, most));
		Vec3 spot = switch (out.face()) {
			case UP -> centre;
			case DOWN -> centre.subtract(0, size.height() + 0.01, 0);
			default -> centre.subtract(0, 1, 0).add(out.normal().scale(size.width() / 2 + 0.05)).add(slide);
		};
		if (!out.level().noCollision(entity, size.makeBoundingBox(spot).deflate(1.0E-4))) return null;
		return transition(entity, out.level(), spot, leaving, look);
	}

	private static TeleportTransition transition(Entity entity, ServerLevel level, Vec3 spot, Vec3 leaving, Vec3 look) {
		double speed = leaving.length();
		if (speed > FASTEST) leaving = leaving.scale(FASTEST / speed);
		boolean turned = look != null && look.horizontalDistanceSqr() > 1.0E-6;
		float yaw = turned ? (float) Math.toDegrees(Math.atan2(-look.x, look.z)) : entity.getYRot();
		float pitch = turned ? (float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())) : entity.getXRot();
		if (entity instanceof Projectile) {
			// Arrows and their kind measure both angles the other way round.
			yaw = -yaw;
			pitch = -pitch;
		}
		return new TeleportTransition(level, spot, leaving, yaw, pitch, Set.of(), TeleportTransition.DO_NOTHING);
	}

	/** Into one and out of the other: what went in comes out, what went up still goes up, and right is still right. */
	private static Vec3 turned(Vec3 way, Opening in, Opening out) {
		return out.normal().scale(-way.dot(in.normal()))
			.add(out.along().scale(way.dot(in.along())))
			.add(out.across().scale(-way.dot(in.across())));
	}

	static TeleportTransition intoFrame(Entity entity, Opening in, ServerLevel level, PortalAnchor frame) {
		Direction.Axis sheet = switch (in.face().getAxis()) {
			case X -> Direction.Axis.Z;
			case Z -> Direction.Axis.X;
			case Y -> null;
		};
		return PortalLinks.arriveAt(level, frame, entity, sheet);
	}
}
