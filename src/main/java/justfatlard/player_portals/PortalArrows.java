package justfatlard.player_portals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a portal arrow does where it lands.
 *
 * <p>In a frame, what a striker does: lights it, and ties it for good to the last frame this player
 * shot. Anywhere else with room, a portal that lasts a while, leading to their last one, or to the
 * frame they shot if there is no other. An arrow that can do neither is not spent: it lands, and is
 * a portal arrow still.
 */
public final class PortalArrows {
	private PortalArrows() {}

	/** Marks a portal arrow that has yet to land. */
	static final String TAG = Main.MOD_ID + ":portal_arrow";

	/** Each shooter's last charged shot, so that of a crossbow's three arrows only the aimed one opens anything. */
	private static final Map<UUID, Long> LAST_SHOT = new HashMap<>();
	/** The frame waiting for a second in a realm, which keeps its own and is not remembered past the server. */
	private static final Map<UUID, PortalAnchor> SHOT_IN_REALM = new HashMap<>();

	static void charge(AbstractArrow arrow, ServerPlayer shooter) {
		long now = shooter.level().getServer().getTickCount();
		Long last = LAST_SHOT.put(shooter.getUUID(), now);
		if (last == null || last != now) arrow.addTag(TAG);
	}

	static void forget() {
		LAST_SHOT.clear();
		SHOT_IN_REALM.clear();
	}

	/**
	 * Before the arrow moves: whether it is about to fly into a frame, lit or dark. The opening is
	 * what anyone aims at, and there is nothing in it for an arrow to hit.
	 *
	 * @return true when the arrow is spent
	 */
	public static boolean flying(AbstractArrow arrow) {
		if (!(arrow.level() instanceof ServerLevel level) || !arrow.entityTags().contains(TAG)) return false;
		if (!(arrow.getOwner() instanceof ServerPlayer shooter)) return false;
		Vec3 motion = arrow.getDeltaMovement();
		double length = motion.length();
		if (length < 0.05) return false;

		Vec3 from = arrow.position();
		Vec3 to = level.clip(new ClipContext(from, from.add(motion), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow)).getLocation();
		int steps = (int) Math.ceil(from.distanceTo(to) / 0.25);
		BlockPos looked = null;
		for (int step = 1; step <= steps; step++) {
			BlockPos cell = BlockPos.containing(from.lerp(to, (double) step / steps));
			if (cell.equals(looked)) continue;
			looked = cell;
			if (isInFrame(level, cell)) return strike(arrow, shooter, level, cell, Direction.getApproximateNearest(motion).getOpposite());
		}
		return false;
	}

	/** An arrow striking a block; true when it is spent and the game should not go on with it. */
	public static boolean struck(AbstractArrow arrow, BlockHitResult hit) {
		if (!(arrow.level() instanceof ServerLevel level) || !arrow.entityTags().contains(TAG)) return false;
		if (!(arrow.getOwner() instanceof ServerPlayer shooter) || shooter.isRemoved()) {
			arrow.removeTag(TAG);
			return false;
		}

		if (hit.getType() == HitResult.Type.BLOCK && level.getBlockState(hit.getBlockPos()).is(BlockTags.NETHER_PORTAL_FRAME)) {
			BlockPos inside = frameRound(level, hit);
			if (inside != null) return strike(arrow, shooter, level, inside, hit.getDirection());
		}
		return open(arrow, shooter, level, hit);
	}

	private static boolean isInFrame(ServerLevel level, BlockPos cell) {
		return level.getBlockState(cell).is(Blocks.NETHER_PORTAL)
			|| PortalShape.findEmptyPortalShape(level, cell, Direction.Axis.X).isPresent();
	}

	/**
	 * The inside of the frame this block is part of, nearest where it was struck, or null. By hand
	 * the inner face is clicked; an arrow comes from anywhere, mostly the front, so every side is tried
	 * and then the corners, which touch the inside only across an edge.
	 */
	private static BlockPos frameRound(ServerLevel level, BlockHitResult hit) {
		BlockPos struck = hit.getBlockPos();
		List<BlockPos> round = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(struck.offset(-1, -1, -1), struck.offset(1, 1, 1))) {
			int away = pos.distManhattan(struck);
			if (away == 1 || away == 2) round.add(pos.immutable());
		}
		round.sort(Comparator.<BlockPos>comparingInt(pos -> pos.distManhattan(struck))
			.thenComparingDouble(pos -> pos.distToCenterSqr(hit.getLocation())));
		for (BlockPos pos : round) if (isInFrame(level, pos)) return pos;
		return null;
	}

	private static boolean strike(AbstractArrow arrow, ServerPlayer shooter, ServerLevel level, BlockPos inside, Direction face) {
		ArrowRules rules = ArrowRules.of(shooter);
		if (!rules.where().allows(shooter, level, inside, face)) return land(arrow, shooter, "arrow.not_here");

		MinecraftServer server = level.getServer();
		PortalRegistry registry = PortalRegistry.get(server);
		PortalAnchor lit = PortalAnchor.of(level, inside);
		PortalAnchor held = frameOf(shooter, level);
		PortalAnchor hub = registry.syncedFor(shooter.getUUID());
		if (lit != null && lit.equals(hub != null ? hub : held)) return land(arrow, shooter, "striker.same_portal");

		PortalAnchor anchor = FrameStriking.light(level, inside);
		if (anchor == null) return land(arrow, shooter, "arrow.no_room");
		FrameStriking.playStrike(level, inside);

		if (hub != null) {
			FrameStriking.spoke(server, registry, anchor, hub);
			FrameStriking.playLink(level, inside);
			say(shooter, "striker.spoke");
		} else if (held != null) {
			Component named = arrow.getPickupItemStackOrigin().getCustomName();
			FrameStriking.tie(server, registry, held, anchor, named == null ? null : named.getString());
			forgetFrame(shooter);
			FrameStriking.playLink(level, inside);
			say(shooter, "arrow.tied", held.pos().getX(), held.pos().getY(), held.pos().getZ());
		} else {
			FrameStriking.first(server, registry, anchor);
			rememberFrame(shooter, level, anchor);
			say(shooter, OpenPortals.joinWaiting(shooter, anchor, rules) ? "arrow.frame_and_open" : "arrow.first_frame");
		}
		arrow.discard();
		return true;
	}

	private static boolean open(AbstractArrow arrow, ServerPlayer shooter, ServerLevel level, BlockHitResult hit) {
		ArrowRules rules = ArrowRules.of(shooter);
		BlockState struck = level.getBlockState(hit.getBlockPos());
		if (!rules.surface().takes(struck)) return land(arrow, shooter, "arrow.not_on_this", struck.getBlock().getName());
		Opening opening = Opening.at(level, hit.getBlockPos(), hit.getDirection(), hit.getLocation(), arrow.getDeltaMovement(), rules.surface());
		if (opening == null || OpenPortals.taken(opening, shooter.getUUID())) return land(arrow, shooter, "arrow.no_room");
		if (PortalLinks.sealed(level) || opening.inFront().stream().anyMatch(pos -> !rules.where().allows(shooter, level, pos, opening.face()))) {
			return land(arrow, shooter, "arrow.not_here");
		}

		PortalAnchor frame = frameOf(shooter, level);
		if (frame != null && !OpenPortals.mayJoin(level, opening.centre(),
				level.getServer().getLevel(frame.dimension()), Vec3.atCenterOf(frame.pos()))) frame = null;
		OpenPortal opened = OpenPortals.open(shooter, opening, rules, frame);
		if (opened.frame != null) say(shooter, "arrow.opened_to_frame", frame.pos().getX(), frame.pos().getY(), frame.pos().getZ());
		else if (opened.partner == null) say(shooter, "arrow.first");
		arrow.discard();
		return true;
	}

	/** It lands as an arrow does, with everything still in it, and does not try again wherever it falls to. */
	private static boolean land(AbstractArrow arrow, ServerPlayer shooter, String why, Object... with) {
		arrow.removeTag(TAG);
		ServerLevel level = (ServerLevel) arrow.level();
		level.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.3F, 1.8F);
		say(shooter, why, with);
		return false;
	}

	private static void say(ServerPlayer shooter, String key, Object... with) {
		shooter.sendOverlayMessage(Component.translatable("player-portals-justfatlard." + key, with));
	}

	/** The frame this player shot and has not tied, if it still stands and could be joined from here. */
	private static PortalAnchor frameOf(ServerPlayer shooter, ServerLevel here) {
		MinecraftServer server = here.getServer();
		boolean realm = OpenPortals.realmOf(here) != null;
		PortalAnchor held = realm ? SHOT_IN_REALM.get(shooter.getUUID()) : PortalRegistry.get(server).shotBy(shooter.getUUID());
		if (held == null) return null;
		ServerLevel level = server.getLevel(held.dimension());
		if (level != null && !OpenPortals.mayJoin(here, shooter.position(), level, Vec3.atCenterOf(held.pos()))) return null;
		if (FrameStriking.stands(server, held)) return held;
		forgetFrame(shooter);
		return null;
	}

	private static void rememberFrame(ServerPlayer shooter, ServerLevel level, PortalAnchor frame) {
		if (OpenPortals.realmOf(level) != null) SHOT_IN_REALM.put(shooter.getUUID(), frame);
		else PortalRegistry.get(level.getServer()).rememberShot(shooter.getUUID(), frame);
	}

	private static void forgetFrame(ServerPlayer shooter) {
		if (OpenPortals.realmOf(shooter.level()) != null) SHOT_IN_REALM.remove(shooter.getUUID());
		else PortalRegistry.get(shooter.level().getServer()).forgetShot(shooter.getUUID());
	}
}
