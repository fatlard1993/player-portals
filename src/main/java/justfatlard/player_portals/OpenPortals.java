package justfatlard.player_portals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Every portal arrows have open, on this server, now.
 *
 * <p>Held in memory and nowhere else. A temporary portal is a promise the running server is keeping;
 * written down, it would be one more thing to clean up after a crash, and a world that lost the mod
 * would keep it for good.
 */
public final class OpenPortals {
	private OpenPortals() {}

	/** As far off as anything can be and still arrive within the tick. */
	private static final double REACH = 5;
	/** Two ends inside one realm keep to one stretch of it: arenas share a dimension, plots apart. */
	private static final double SAME_GROUND = 768;

	/** Oldest first. */
	private static final List<OpenPortal> OPEN = new ArrayList<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(OpenPortals::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> closeAll());
		// The server stops ticking once it is empty, which would leave these standing until somebody came back.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (server.getPlayerList().getPlayers().stream().allMatch(player -> player == handler.getPlayer())) closeAll();
		});
		// A landing the tick did not see coming: the portal underneath takes the fall, not the legs.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!source.is(DamageTypeTags.IS_FALL) || !overOne(entity));
	}

	/**
	 * Open one here for this shooter, tied to their last one if it may be, else to the frame they
	 * struck last, else waiting. At most two of anybody's stand at once: a third closes the oldest,
	 * and one shot where an end already stands replaces that end alone.
	 */
	static OpenPortal open(ServerPlayer shooter, Opening opening, ArrowRules rules, PortalAnchor waitingFrame) {
		List<OpenPortal> theirs = ownedBy(shooter.getUUID());
		for (OpenPortal old : theirs) {
			if (!old.opening.overlaps(opening)) continue;
			part(old);
			close(old);
		}
		theirs.removeIf(old -> !OPEN.contains(old));

		OpenPortal last = theirs.isEmpty() ? null : theirs.getLast();
		if (last != null && !mayJoin(last.level(), last.opening.centre(), opening.level(), opening.centre())) {
			theirs.forEach(OpenPortals::close);
			last = null;
		}

		OpenPortal opened = new OpenPortal(opening, shooter.getUUID(),
			last != null ? last.argb : PortalColors.random(opening.level().getRandom()));
		if (last != null) {
			part(last);
			letGo(last);
			last.partner = opened;
			opened.partner = last;
			for (OpenPortal old : theirs) if (old != last) close(old);
			last.left = opened.left = lasting(rules.openTicks());
		} else if (waitingFrame != null) {
			leadToFrame(opened, waitingFrame, rules);
		} else {
			opened.left = lasting(rules.waitTicks());
		}

		// Opened under the one who shot it, it waits for them to step off and on again: a shot at your
		// own feet is not a fall. Anybody else standing there goes through.
		if (opening.isBefore(shooter.position()) && opening.room().intersects(shooter.getBoundingBox())) {
			opened.arrived.add(shooter.getUUID());
		}
		OPEN.add(opened);
		opened.draw();
		if (last != null) last.colour();
		play(opened, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.5F);
		return opened;
	}

	private static int lasting(int ticks) {
		return ticks == ArrowRules.FOREVER ? OpenPortal.LASTS : ticks;
	}

	/** Their portal still waiting for somewhere to lead, now leads to this frame, and back while it stands. */
	static boolean joinWaiting(ServerPlayer shooter, PortalAnchor frame, ArrowRules rules) {
		List<OpenPortal> theirs = ownedBy(shooter.getUUID());
		if (theirs.isEmpty() || theirs.getLast().leads()) return false;
		OpenPortal last = theirs.getLast();
		ServerLevel level = shooter.level().getServer().getLevel(frame.dimension());
		if (level == null || !mayJoin(last.level(), last.opening.centre(), level, Vec3.atCenterOf(frame.pos()))) return false;
		leadToFrame(last, frame, rules);
		last.colour();
		return true;
	}

	private static void leadToFrame(OpenPortal portal, PortalAnchor frame, ArrowRules rules) {
		MinecraftServer server = portal.level().getServer();
		portal.frame = frame;
		portal.left = lasting(rules.openTicks());
		if (PortalRegistry.get(server).partnerOf(frame) == null) PortalColors.broadcast(server, frame, portal.argb);
	}

	/**
	 * Whether a pair may join these two places. A realm keeps its own: an arena, a workshop or a lobby
	 * is never one step from anywhere outside it, nor from another arena on the same map.
	 */
	static boolean mayJoin(ServerLevel a, Vec3 at, ServerLevel b, Vec3 other) {
		if (PortalLinks.sealed(a) || PortalLinks.sealed(b)) return false;
		RealmApi.Realm realm = realmOf(a);
		if (a != b) return realm == null && realmOf(b) == null;
		return realm == null || at.closerThan(other, SAME_GROUND);
	}

	static RealmApi.Realm realmOf(Level level) {
		return PandoricalApi.realms().of(level.dimension());
	}

	private static List<OpenPortal> ownedBy(UUID owner) {
		List<OpenPortal> theirs = new ArrayList<>();
		for (OpenPortal portal : OPEN) if (portal.owner.equals(owner)) theirs.add(portal);
		return theirs;
	}

	/** Whether somebody's portal other than this shooter's own already stands here. */
	static boolean taken(Opening opening, UUID shooter) {
		return OPEN.stream().anyMatch(portal -> !portal.owner.equals(shooter) && portal.opening.overlaps(opening));
	}

	/** Close every portal this player has open, for a game putting its ground back. */
	public static void closeFor(UUID owner) {
		ownedBy(owner).forEach(OpenPortals::close);
	}

	/** How many portals this player has standing. */
	public static int countFor(UUID owner) {
		return ownedBy(owner).size();
	}

	private static void closeAll() {
		List.copyOf(OPEN).forEach(OpenPortals::close);
	}

	/** Undo a pair without closing either end. */
	private static void part(OpenPortal portal) {
		if (portal.partner == null) return;
		portal.partner.partner = null;
		portal.partner = null;
	}

	private static void close(OpenPortal portal) {
		if (!OPEN.remove(portal)) return;
		letGo(portal);
		if (portal.partner != null) {
			OpenPortal partner = portal.partner;
			part(portal);
			close(partner);
		}
		if (portal.opening.isLoaded()) {
			Vec3 at = portal.opening.centre().add(portal.opening.normal().scale(0.2));
			portal.level().sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 20, 0.25, 0.5, 0.25, 0.02);
			play(portal, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 1.6F);
		}
		portal.erase();
	}

	/** Loose this end from a frame it led to, which goes dark again if it has nowhere of its own to lead. */
	private static void letGo(OpenPortal portal) {
		PortalAnchor frame = portal.frame;
		portal.frame = null;
		if (frame == null) return;
		MinecraftServer server = portal.level().getServer();
		if (PortalRegistry.get(server).partnerOf(frame) == null) PortalColors.broadcast(server, frame, PortalColors.UNPAIRED);
	}

	private static void play(OpenPortal portal, SoundEvent sound, float pitch) {
		Vec3 at = portal.opening.centre();
		portal.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 0.7F, pitch);
	}

	private static void tick(MinecraftServer server) {
		for (OpenPortal portal : List.copyOf(OPEN)) {
			if (!OPEN.contains(portal)) continue;
			if (portal.left != OpenPortal.LASTS && --portal.left <= 0) {
				close(portal);
				continue;
			}
			// An unloaded one keeps its time and nothing else: nobody is near enough to use or spoil it.
			if (portal.opening.isLoaded()) {
				if (!portal.opening.stands()) {
					close(portal);
					continue;
				}
				carry(portal);
			}
			if (OPEN.contains(portal)) portal.draw();
		}
	}

	private static void carry(OpenPortal portal) {
		Opening in = portal.opening;
		if (!portal.arrived.isEmpty()) {
			var clear = new HashSet<>(portal.arrived);
			for (Entity near : portal.level().getEntities((Entity) null, in.room())) {
				if (in.gap(near.getBoundingBox()) < Opening.DEPTH) clear.remove(near.getUUID());
			}
			portal.arrived.removeAll(clear);
		}
		if (!portal.leads()) return;
		for (Entity entity : portal.level().getEntities((Entity) null, in.room().inflate(REACH), PortalCrossing::travels)) {
			if (portal.arrived.contains(entity.getUUID()) || !PortalCrossing.enters(entity, in)) continue;
			cross(portal, entity);
			if (!OPEN.contains(portal)) return;
		}
	}

	private static void cross(OpenPortal portal, Entity entity) {
		TeleportTransition way;
		if (portal.partner != null) {
			Opening out = portal.partner.opening;
			// Looking loads the far side, which may have been walled over since anybody was there.
			if (!out.stands()) {
				close(portal);
				return;
			}
			way = PortalCrossing.through(entity, portal.opening, out);
			if (way != null) portal.partner.arrived.add(entity.getUUID());
		} else {
			MinecraftServer server = portal.level().getServer();
			if (!FrameStriking.stands(server, portal.frame)) {
				close(portal);
				return;
			}
			way = PortalCrossing.intoFrame(entity, portal.opening, server.getLevel(portal.frame.dimension()), portal.frame);
		}
		if (way == null) {
			if (entity instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("player-portals-justfatlard.arrow.no_way_out"));
			}
			return;
		}

		Vec3 from = entity.position();
		portal.level().playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.5F);
		Entity there = entity.teleport(way);
		if (there == null) return;
		there.resetFallDistance();
		way.newLevel().playSound(null, way.position().x, way.position().y, way.position().z,
			SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.5F);
	}

	private static boolean overOne(Entity entity) {
		for (OpenPortal portal : OPEN) {
			Opening in = portal.opening;
			if (portal.leads() && portal.level() == entity.level() && in.face() == net.minecraft.core.Direction.UP
				&& in.isBefore(entity.getBoundingBox().getCenter()) && Math.abs(in.gap(entity.getBoundingBox())) < Opening.DEPTH) return true;
		}
		return false;
	}

	/** What a frame tied to nothing wears: the colour of the arrow's portal that leads to it, or dark. */
	static int colourOf(PortalAnchor frame) {
		for (OpenPortal portal : OPEN) if (frame.equals(portal.frame)) return portal.argb;
		return PortalColors.UNPAIRED;
	}

	/** The way out of a frame that an arrow's portal leads to, for as long as one does; null where none does. */
	static TeleportTransition outOfFrame(ServerLevel level, PortalAnchor frame, Entity entity) {
		for (OpenPortal portal : OPEN) {
			if (!frame.equals(portal.frame)) continue;
			if (PortalLinks.sealed(level) || PortalLinks.closed(entity) || !portal.opening.stands()) return null;
			TeleportTransition way = PortalCrossing.outOf(entity, portal.opening);
			if (way != null) portal.arrived.add(entity.getUUID());
			return way;
		}
		return null;
	}
}
