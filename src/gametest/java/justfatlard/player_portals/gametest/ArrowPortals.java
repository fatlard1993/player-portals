package justfatlard.player_portals.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_portals.ArrowRules;
import justfatlard.player_portals.Main;
import justfatlard.player_portals.OpenPortals;
import justfatlard.player_portals.PortalAnchor;
import justfatlard.player_portals.PortalLinks;
import justfatlard.player_portals.PortalRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Portal arrows, in a stone room twenty-four by sixteen by twelve, put back between scenes. Every
 * scene is played whatever became of the others, and the run fails at the end naming each that did.
 */
public final class ArrowPortals implements FabricClientGameTest {
	private static final int LONG = 24, WIDE = 16, HIGH = 12;
	private static final int RIGHT_MOUSE = 3;
	private static final ArrowRules LASTING = new ArrowRules(ArrowRules.FOREVER, ArrowRules.FOREVER, ArrowRules.WHERE_THEY_MAY_BUILD);

	private static ArrowRules rules;
	private static boolean provided;
	/** Whether the end has been made a realm, which is once and for good. */
	private static boolean arenas;

	private ClientGameTestContext context;
	private TestServerContext server;
	private TestServerConnection connection;
	private BlockPos room;
	private final List<String> failures = new ArrayList<>();
	private int played;

	private interface Scene {
		void play() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		this.context = context;
		if (!provided) ArrowRules.provide(player -> rules);
		provided = true;

		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule random_tick_speed 0");
			room = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().offset(-12, 60, -8));

			scene("a bow shot at two walls opens a way between them, and walking takes it", this::shotByHand);
			scene("walking along a wall passes a portal by", this::walkedPast);
			scene("a fall into a floor comes out of a wall as a throw, and hurts nobody", this::flung);
			scene("a pair closes when its time is up, and leaves nothing", this::timesOut);
			scene("a first portal closes when its second never comes", this::neverPaired);
			scene("a third arrow moves the older end", this::third);
			scene("an arrow where one end stands replaces that end alone", this::replaced);
			scene("two players' portals do not join", this::twoShooters);
			scene("two frames are tied for good, struck from the front or through the middle", this::frames);
			scene("an arrow at a linked frame re-aims it as a striker does", this::reaimed);
			scene("a frame and open ground lead to each other for a while, and the frame stands after", this::mixed);
			scene("no room, no portal: nothing is moved and the arrow is still a portal arrow", this::noRoom);
			scene("only the blocks an op lists take a portal, and a shot at a panel's edge finds the panel", this::surfaces);
			scene("no portal where the shooter may not build", this::notAllowed);
			scene("a portal closes when its wall goes or its way is filled", this::spoiled);
			scene("nobody comes out where they do not fit", this::tooBig);
			scene("items, mobs, a ridden cart and arrows go through", this::others);
			scene("an arrow in a creature opens nothing", this::creature);
			scene("a crossbow's three arrows open one portal", this::multishot);
			scene("a dispenser's arrow and a skeleton's land as arrows", this::nobodysArrow);
			scene("underwater it opens, and the water is left alone", this::underwater);
			scene("temporary portals are on no map", this::offTheMap);
			scene("out of sight and back, it is drawn once and keeps its time", this::unloaded);
			scene("a pair joins two dimensions, but never across a realm's edge", this::dimensions);
			scene("two arenas on one map are not joined, and one arena's own ground is", this::arenas);
			save = beforeClosing(world);
		}
		try (TestSingleplayerContext world = save.open()) {
			server = world.getServer();
			connection = world.getConnection();
			connection.waitForChunksRender();
			scene("a stopped server comes back with no portal, and the frame still waiting", this::reopened);
		}
		rules = null;
		System.out.println("[player-portals test] ArrowPortals: " + (played - failures.size()) + " of " + played + " scenes held");
		if (!failures.isEmpty()) throw new AssertionError(failures.size() + " scenes failed:\n  " + String.join("\n  ", failures));
	}

	private void scene(String name, Scene scene) {
		played++;
		try {
			if (!name.startsWith("a stopped server")) reset();
			scene.play();
			System.out.println("[player-portals test] held: " + name);
		} catch (Throwable e) {
			failures.add(name + ": " + e.getMessage());
			System.out.println("[player-portals test] FAILED: " + name + ": " + e);
		}
	}

	private void reset() {
		rules = LASTING;
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseMouse(RIGHT_MOUSE);
		server.runCommand("gamemode survival @a");
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer player = connection.getServerPlayer();
			OpenPortals.closeFor(player.getUUID());
			PortalRegistry.get(s).forgetShot(player.getUUID());
			for (BlockPos pos : BlockPos.betweenClosed(room, room.offset(LONG + 1, HIGH + 1, WIDE + 1))) {
				BlockPos in = pos.subtract(room);
				boolean shell = in.getX() == 0 || in.getY() == 0 || in.getZ() == 0 || in.getX() == LONG + 1 || in.getY() == HIGH + 1 || in.getZ() == WIDE + 1;
				level.setBlock(pos, shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 18);
			}
			player.getInventory().clearContent();
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			player.teleportTo(level, room.getX() + 22.5, room.getY() + 1, room.getZ() + 14.5, Set.of(), 90, 0, true);
			for (Entity entity : level.getEntities((Entity) null, new AABB(room).inflate(40), e -> !(e instanceof ServerPlayer))) entity.discard();
		});
		context.waitTicks(6);
	}

	// ---- scenes ----

	private void shotByHand() {
		stand(12.5, 1, 8.5, 90, 0);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.getInventory().setItem(0, new ItemStack(Items.BOW));
			player.getInventory().setItem(1, new ItemStack(Main.PORTAL_ARROW, 5));
			player.getInventory().setSelectedSlot(0);
		});
		context.waitTicks(5);
		drawAndLoose();
		check(open() == 1, "one arrow into a wall left " + open() + " portals");
		context.getInput().lookAt(-90, 0);
		context.waitTicks(3);
		drawAndLoose();
		check(open() == 2, "two arrows into two walls left " + open() + " portals");
		check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Main.PORTAL_ARROW)) == 3, "two shots did not cost two arrows");
		check(server.computeOnServer(s -> displays(s.overworld())) == 2, "the two portals are not two displays");
		check(context.computeOnClient(client -> {
			int seen = 0;
			for (Entity entity : client.level.entitiesForRendering()) if (entity instanceof Display.ItemDisplay) seen++;
			return seen;
		}) == 2, "the client does not see two portals");

		stand(4.5, 1, 8.5, 90, 0);
		Vec3 out = walkUntil(p -> p.x > 15, 40);
		check(out.x > 15, "walking into the west wall did not come out of the east one, but stood at " + out);
		check(free(), "came out inside something, at " + out);
	}

	private void walkedPast() {
		pairOnEndWalls();
		// Along the west wall, brushing it, looking a little into it: past z 8 and the portal there.
		stand(1.3, 1, 3.5, 0, 0);
		Vec3 end = walk(35);
		check(end.x < 3 && end.z > 9.5, "walking along the wall was taken through its portal, or did not get past: " + end);
	}

	private void flung() {
		shoot(at(12.5, 8, 8.5), at(12.5, 0.9, 8.5));
		shoot(at(8, 6.5, 8.5), at(0.9, 6.5, 8.5));
		check(open() == 2, "a floor and a wall did not take a portal each: " + open());
		stand(12.5, 11, 8.5, 0, 0);
		server.runCommand("effect clear @a");
		double[] far = {0};
		double fastest = 0;
		Vec3 last = where();
		for (int tick = 0; tick < 60; tick++) {
			context.waitTicks(1);
			Vec3 now = where();
			if (now.y > 1.5 && now.x < 11) far[0] = Math.max(far[0], now.x);
			if (now.distanceTo(last) < 4 && now.y > 1.5) fastest = Math.max(fastest, now.x - last.x);
			last = now;
		}
		check(far[0] > 0, "the fall into the floor never came out of the wall: " + last);
		check(fastest > 0.6, "a ten block fall came out at only " + fastest + " a tick");
		// Four and a half blocks down from the wall is a fall of its own: under two hearts. Ten would be over three.
		float health = server.computeOnServer(s -> connection.getServerPlayer().getHealth());
		check(health > 16.5F, "falling through the floor hurt: " + health);
	}

	private void timesOut() {
		rules = new ArrowRules(200, 40, ArrowRules.WHERE_THEY_MAY_BUILD);
		List<String> before = blocks();
		pairOnEndWalls();
		context.waitTicks(15);
		check(open() == 2, "a pair with two seconds to live was gone within one");
		context.waitTicks(40);
		check(open() == 0, "a pair outlived its time: " + open());
		check(server.computeOnServer(s -> displays(s.overworld())) == 0, "closed portals are still drawn");
		check(blocks().equals(before), "a pair that came and went changed blocks");
	}

	private void neverPaired() {
		rules = new ArrowRules(40, 400, ArrowRules.WHERE_THEY_MAY_BUILD);
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		check(open() == 1, "no first portal");
		// Waiting, it leads nowhere: walking into it is walking into a wall.
		stand(3.5, 1, 8.5, 90, 0);
		Vec3 end = walk(12);
		check(end.x < 3, "a portal with no pair took somebody to " + end);
		context.waitTicks(45);
		check(open() == 0, "a first portal waited past its time");
	}

	private void third() {
		pairOnEndWalls();
		shoot(at(12.5, 2.5, 8), at(12.5, 2.5, 0.9));
		check(open() == 2, "after three arrows " + open() + " portals stand, not two");
		// The west wall was first and is gone; the east and north are the pair now.
		stand(22, 1, 8.5, -90, 0);
		Vec3 end = walkUntil(p -> p.x < 15, 30);
		check(Math.abs(end.x - 12.5) < 1.5 && end.z < 8, "the east wall does not lead to the third arrow's: " + end);
	}

	private void replaced() {
		pairOnEndWalls();
		shoot(at(17, 2.5, 8.5), at(25.1, 2.5, 8.5));
		check(open() == 2, "after shooting one end again " + open() + " portals stand, not two");
		stand(22, 1, 8.5, -90, 0);
		Vec3 end = walkUntil(p -> p.x < 15, 30);
		check(end.x < 5, "the end shot again does not lead to the other: " + end);
	}

	private void twoShooters() {
		UUID other = UUID.fromString("00000000-0000-4000-8000-00000000ab1e");
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		server.runOnServer(s -> {
			ServerPlayer second = net.fabricmc.fabric.api.entity.FakePlayer.get(s.overworld(), new com.mojang.authlib.GameProfile(other, "Second"));
			second.setPos(at(12.5, 1, 4.5));
			loose(s.overworld(), second, at(17, 2.5, 8.5), at(25.1, 2.5, 8.5));
		});
		context.waitTicks(10);
		int theirs = server.computeOnServer(s -> OpenPortals.countFor(other));
		stand(3.5, 1, 8.5, 90, 0);
		Vec3 end = walk(12);
		server.runOnServer(s -> OpenPortals.closeFor(other));
		check(theirs == 1 && open() == 1, "two shooters have " + open() + " and " + theirs + " portals, not one each");
		check(end.x < 3, "one player's portal led to another's: " + end);
	}

	private void frames() {
		server.runOnServer(s -> {
			frame(s.overworld(), at(5), Blocks.OBSIDIAN);
			frame(s.overworld(), at(15), Blocks.OBSIDIAN);
		});
		// The first in the face of its left pillar, which by hand would find no frame; the second through the opening.
		shoot(at(4.5, 3.5, 14), at(4.5, 3.5, 8.9));
		PortalAnchor first = server.computeOnServer(s -> PortalAnchor.of(s.overworld(), at(5)));
		check(first != null, "an arrow in the front of a frame did not light it");
		check(server.computeOnServer(s -> PortalRegistry.get(s).isStruck(first)), "the frame an arrow lit is an ordinary portal");
		check(open() == 0, "an arrow in a frame opened a temporary portal too");
		shoot(at(16, 3.5, 14), at(16, 3.5, 2));
		PortalAnchor second = server.computeOnServer(s -> PortalAnchor.of(s.overworld(), at(15)));
		check(second != null, "an arrow through a dark frame did not light it");
		check(server.computeOnServer(s -> second.equals(PortalRegistry.get(s).partnerOf(first)) && first.equals(PortalRegistry.get(s).partnerOf(second))),
			"two arrows in two frames did not tie them");
		check(server.computeOnServer(s -> PortalRegistry.get(s).shotBy(connection.getServerPlayer().getUUID())) == null, "a tied pair left a frame waiting");
		check(server.computeOnServer(s -> s.overworld().getEntitiesOfClass(AbstractArrow.class, new AABB(room).inflate(40)).size()) == 0, "arrows that linked frames are still about");
	}

	private void reaimed() {
		PortalAnchor[] ends = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			PortalAnchor[] made = new PortalAnchor[3];
			for (int i = 0; i < 3; i++) {
				frame(level, at(4 + i * 7), Blocks.OBSIDIAN);
				for (int a = 0; a < 2; a++) for (int up = 0; up < 3; up++) {
					level.setBlock(at(4 + i * 7 + a).above(up), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
				}
				made[i] = PortalAnchor.of(level, at(4 + i * 7));
			}
			PortalRegistry.get(s).tie(made[0], made[1], 0xFF33CC66, "Old");
			justfatlard.player_portals.PortalSigns.raise(s, PortalRegistry.get(s), made[0], "Old");
			justfatlard.player_portals.PortalSigns.raise(s, PortalRegistry.get(s), made[1], "Old");
			return made;
		});
		// A lit frame, in the open sheet: the arrow strikes it and is not carried off through it.
		shoot(at(19, 2.5, 14), at(19, 2.5, 2));
		shoot(at(5, 2.5, 14), at(5, 2.5, 2));
		server.runOnServer(s -> {
			PortalRegistry registry = PortalRegistry.get(s);
			check(ends[2].equals(registry.partnerOf(ends[0])), "the struck frame leads to " + registry.partnerOf(ends[0]) + ", not the one struck before it");
			check(registry.partnerOf(ends[1]) == null, "the end left behind still leads somewhere");
			check(s.overworld().getEntitiesOfClass(Display.TextDisplay.class, new AABB(room).inflate(40)).isEmpty(), "the old pair's name still hangs");
		});
	}

	private void mixed() {
		rules = new ArrowRules(400, 160, ArrowRules.WHERE_THEY_MAY_BUILD);
		server.runOnServer(s -> {
			frame(s.overworld(), at(15), Blocks.OBSIDIAN);
			// It was tied once, to a frame since mined, and nobody has stepped in to find that out.
			PortalRegistry.get(s).tie(new PortalAnchor(Level.OVERWORLD, at(15)), new PortalAnchor(Level.OVERWORLD, at(5)), 0xFF33CC66, null);
		});
		shoot(at(16, 2.5, 14), at(16, 2.5, 2));
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		check(open() == 1, "the wall has no portal");
		stand(3.5, 1, 8.5, 90, 0);
		Vec3 there = walkUntil(p -> p.x > 10, 30);
		check(Math.abs(there.x - 16) < 1.5 && Math.abs(there.z - 8.5) < 3, "the wall did not lead to the frame: " + there);
		check(free(), "came out of the frame inside something");
		// Twice: the first to go back is who finds the old tie dead, and the next finds none.
		for (String who : new String[] {"first", "second"}) {
			Vec3 back = server.computeOnServer(s -> {
				var way = PortalLinks.destinationFrom(s.overworld(), connection.getServerPlayer(), at(15));
				return way == null ? null : way.position();
			});
			check(back != null && back.x < room.getX() + 2, "the frame does not lead the " + who + " back to the wall: " + back);
		}
		context.waitTicks(170);
		check(open() == 0, "the wall's portal outlived its time");
		server.runOnServer(s -> {
			check(PortalAnchor.of(s.overworld(), at(15)) != null, "the frame went out with the portal");
			check(PortalLinks.destinationFrom(s.overworld(), connection.getServerPlayer(), at(15)) == null, "the frame still leads to a closed portal");
			check(PortalLinks.leadsNowhere(s.overworld(), at(15)), "the frame fell back to the nether");
			check(PortalRegistry.get(s).shotBy(connection.getServerPlayer().getUUID()) != null, "the frame no longer waits for a second");
		});
	}

	private void noRoom() {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			// A slot one block high in the west wall's face, and a fence standing in the open.
			for (int z = 7; z <= 9; z++) {
				level.setBlock(room.offset(1, 1, z), Blocks.OAK_PLANKS.defaultBlockState(), 18);
				level.setBlock(room.offset(1, 3, z), Blocks.OAK_PLANKS.defaultBlockState(), 18);
			}
			level.setBlock(room.offset(12, 1, 8), Blocks.OAK_FENCE.defaultBlockState(), 18);
		});
		List<String> before = blocks();
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		check(open() == 0, "a portal opened in a gap one block high");
		shoot(at(16, 1.5, 8.5), at(12.5, 1.5, 8.5));
		check(open() == 0, "a portal opened on a fence");
		check(blocks().equals(before), "arrows with no room changed blocks");
		server.runOnServer(s -> {
			var stuck = s.overworld().getEntitiesOfClass(AbstractArrow.class, new AABB(room).inflate(40));
			check(stuck.size() == 2, "two arrows with no room left " + stuck.size() + " to pick up");
			for (AbstractArrow arrow : stuck) check(arrow.getPickupItemStackOrigin().is(Main.PORTAL_ARROW), "an unspent arrow is now " + arrow.getPickupItemStackOrigin());
		});
	}

	private void surfaces() {
		rules = null;
		try {
			setting("arrowSurface only");
			setting("arrowBlocks minecraft:quartz_block,#minecraft:wool");
			// In the west wall, up from the floor: one quartz, a gap, then two; in the east, wool to the floor.
			server.runOnServer(s -> {
				for (int up : new int[] {1, 4, 5}) s.overworld().setBlock(room.offset(0, up, 8), Blocks.QUARTZ_BLOCK.defaultBlockState(), 18);
				for (int up : new int[] {1, 2}) s.overworld().setBlock(room.offset(25, up, 8), Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState(), 18);
			});
			shoot(at(8, 2.5, 4.5), at(0.9, 2.5, 4.5));
			check(open() == 0, "a portal opened on stone, which is not listed");
			shoot(at(8, 1.5, 8.5), at(0.9, 1.5, 8.5));
			check(open() == 0, "a portal opened on one listed block and one that is not");
			// Low on the lower of the two, where a wall all of one kind would put it half below.
			shoot(at(8, 4.2, 8.5), at(0.9, 4.2, 8.5));
			check(open() == 1, "a shot at the bottom of a listed panel found no portal");
			shoot(at(17, 1.5, 8.5), at(25.1, 1.5, 8.5));
			check(open() == 2, "a block listed by its tag took no portal");
			stand(22, 1, 8.5, -90, 0);
			Vec3 out = walkUntil(p -> p.x < 10, 30);
			check(out.x < 3 && out.y > 3, "the panel's portal is not on the panel: " + out);

			setting("arrowSurface except");
			server.runOnServer(s -> OpenPortals.closeFor(connection.getServerPlayer().getUUID()));
			shoot(at(8, 4.5, 8.5), at(0.9, 4.5, 8.5));
			check(open() == 0, "a portal opened on a block listed as taking none");
			shoot(at(8, 2.5, 4.5), at(0.9, 2.5, 4.5));
			check(open() == 1, "with quartz listed as taking none, stone takes none either");
		} finally {
			setting("reset");
		}
	}

	/** From the server's console, or every one of the mod's put back. */
	private void setting(String keyAndValue) {
		server.runOnServer(s -> {
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), keyAndValue.equals("reset") ? "pandorical settings reset " + Main.MOD_ID : "pandorical settings " + Main.MOD_ID + " " + keyAndValue);
		});
		context.waitTicks(2);
	}

	private void notAllowed() {
		server.runOnServer(s -> frame(s.overworld(), at(15), Blocks.OBSIDIAN));
		server.runCommand("gamemode adventure @a");
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		shoot(at(16, 2.5, 14), at(16, 2.5, 2));
		check(open() == 0, "a portal opened for somebody who may not build");
		check(server.computeOnServer(s -> PortalAnchor.of(s.overworld(), at(15))) == null, "a frame was lit by somebody who may not build");
		// A game may say otherwise.
		rules = new ArrowRules(0, 0, (shooter, level, inFront, face) -> face == Direction.EAST);
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		check(open() == 1, "a game that allows a wall was not heard");
		shoot(at(17, 2.5, 8.5), at(25.1, 2.5, 8.5));
		check(open() == 1, "a game that forbids a wall was not heard");
	}

	private void spoiled() {
		pairOnEndWalls();
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(room.offset(0, 1, 8), Blocks.AIR.defaultBlockState()));
		context.waitTicks(3);
		check(open() == 0, "a portal stands on a wall that is gone");
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(room.offset(0, 1, 8), Blocks.STONE.defaultBlockState()));
		pairOnEndWalls();
		check(open() == 2, "the wall put back takes no portal");
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(room.offset(24, 2, 8), Blocks.STONE.defaultBlockState()));
		stand(2.2, 1, 8.5, 90, 0);
		Vec3 end = walk(8);
		check(open() == 0 && end.x < 5, "a walled up portal still let somebody through: " + end);
		check(free(), "somebody is inside a wall");
	}

	private void tooBig() {
		shoot(at(12.5, 8, 8.5), at(12.5, 0.9, 8.5));
		// The far side is a passage one wide, which a ravager is not.
		server.runOnServer(s -> {
			for (int x = 1; x <= 5; x++) for (int y = 1; y <= 4; y++) for (int z : new int[] {7, 9}) {
				s.overworld().setBlock(room.offset(x, y, z), Blocks.STONE.defaultBlockState(), 18);
			}
		});
		shoot(at(4.5, 2.5, 8.5), at(0.9, 2.5, 8.5));
		check(open() == 2, "no pair to try");
		Entity big = drop(EntityTypes.RAVAGER, at(12.5, 3, 8.5));
		context.waitTicks(30);
		server.runOnServer(s -> {
			check(big.isAlive() && big.getX() > room.getX() + 8, "a ravager came out of a passage it does not fit, at " + big.position());
			check(s.overworld().noCollision(big), "the ravager is inside something");
		});
	}

	private void others() {
		shoot(at(12.5, 8, 8.5), at(12.5, 0.9, 8.5));
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		Entity item = server.computeOnServer(s -> {
			ItemEntity dropped = new ItemEntity(s.overworld(), room.getX() + 12.5, room.getY() + 5, room.getZ() + 8.5, new ItemStack(Items.DIAMOND), 0, 0, 0);
			s.overworld().addFreshEntity(dropped);
			return dropped;
		});
		context.waitTicks(25);
		check(item.getX() < room.getX() + 8, "an item dropped on the floor portal stayed there: " + item.position());
		Entity cow = drop(EntityTypes.COW, at(12.5, 4, 8.5));
		context.waitTicks(20);
		check(cow.getX() < room.getX() + 8, "a cow dropped on the floor portal stayed there: " + cow.position());
		server.runOnServer(s -> cow.discard());

		Entity cart = drop(EntityTypes.MINECART, at(12.5, 4, 8.5));
		Entity rider = drop(EntityTypes.VILLAGER, at(12.5, 5, 8.5));
		server.runOnServer(s -> rider.startRiding(cart, true, true));
		context.waitTicks(25);
		check(cart.getX() < room.getX() + 8, "a cart dropped on the floor portal stayed there: " + cart.position());
		check(rider.getVehicle() == cart, "its rider was left behind");
		server.runOnServer(s -> {
			rider.discard();
			cart.discard();
		});

		// An ordinary arrow down into the floor flies out of the west wall and on to the east one.
		Entity plain = server.computeOnServer(s -> {
			var arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(s.overworld(), room.getX() + 12.5, room.getY() + 9, room.getZ() + 8.5, new ItemStack(Items.ARROW), null);
			arrow.setNoGravity(true);
			arrow.shoot(0, -1, 0, 2, 0);
			s.overworld().addFreshEntity(arrow);
			return arrow;
		});
		context.waitTicks(30);
		check(plain.getX() > room.getX() + 24, "an arrow into the floor portal ended at " + plain.position() + ", not in the far wall");
	}

	private void creature() {
		Entity cow = drop(EntityTypes.COW, at(8.5, 1, 8.5));
		context.waitTicks(3);
		float before = ((LivingEntity) cow).getHealth();
		shoot(at(12.5, 1.8, 8.5), at(8.5, 1.8, 8.5));
		check(((LivingEntity) cow).getHealth() < before, "the arrow missed the cow");
		check(open() == 0, "a portal opened on a cow");
	}

	private void multishot() {
		stand(12.5, 1, 8.5, 90, 0);
		server.runCommand("give @a crossbow[enchantments={multishot:1,quick_charge:3},charged_projectiles=[]]");
		server.runOnServer(s -> {
			connection.getServerPlayer().getInventory().setItem(1, new ItemStack(Main.PORTAL_ARROW, 3));
			connection.getServerPlayer().getInventory().setSelectedSlot(0);
		});
		context.waitTicks(5);
		context.getInput().holdMouseFor(RIGHT_MOUSE, 25);
		context.waitTicks(3);
		context.getInput().pressMouse(RIGHT_MOUSE);
		context.waitTicks(12);
		check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Main.PORTAL_ARROW)) == 2, "the crossbow did not fire one arrow's worth");
		check(open() == 1, "three arrows of one shot opened " + open() + " portals");
	}

	private void nobodysArrow() {
		BlockPos dispenser = room.offset(4, 2, 8);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.setBlockAndUpdate(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.WEST));
			((DispenserBlockEntity) level.getBlockEntity(dispenser)).setItem(0, new ItemStack(Main.PORTAL_ARROW));
			level.setBlockAndUpdate(dispenser.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
		});
		context.waitTicks(15);
		Entity skeleton = drop(EntityTypes.SKELETON, at(12.5, 1, 4.5));
		server.runOnServer(s -> {
			Mob archer = (Mob) skeleton;
			archer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			var arrow = ((net.minecraft.world.item.ArrowItem) Main.PORTAL_ARROW).createArrow(s.overworld(), new ItemStack(Main.PORTAL_ARROW), archer, new ItemStack(Items.BOW));
			arrow.shoot(1, 0, 0, 2, 0);
			s.overworld().addFreshEntity(arrow);
		});
		context.waitTicks(15);
		server.runOnServer(s -> {
			var landed = s.overworld().getEntitiesOfClass(AbstractArrow.class, new AABB(room).inflate(40));
			check(landed.size() == 2, "a dispenser and a skeleton left " + landed.size() + " arrows in the walls");
			check(displays(s.overworld()) == 0, "an arrow nobody shot opened a portal");
		});
	}

	private void underwater() {
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(room.offset(1, 1, 1), room.offset(LONG, 3, WIDE))) s.overworld().setBlock(pos, Blocks.WATER.defaultBlockState(), 18);
		});
		pairOnEndWalls();
		check(open() == 2, "no pair opens underwater");
		check(server.computeOnServer(s -> s.overworld().getBlockState(room.offset(1, 1, 8)).is(Blocks.WATER)), "the water in front of it was moved");
		stand(2.0, 1, 8.5, 90, 0);
		Vec3 end = walkUntil(p -> p.x > 15, 40);
		check(end.x > 15, "it did not take a swimmer through: " + end);
	}

	private void offTheMap() {
		pairOnEndWalls();
		check(open() == 2, "no pair to look for");
		server.runOnServer(s -> {
			PandoricalApi.maps().markersChanged("player-portals-justfatlard:portal");
			var links = PortalRegistry.get(s).everyLink().keySet();
			check(links.stream().noneMatch(end -> new AABB(room).inflate(2).contains(Vec3.atCenterOf(end.pos()))), "a temporary portal is in the registry the web map draws from");
			check(PandoricalApi.maps().markersForEveryone(s).stream().filter(m -> m.kind().equals("player-portals-justfatlard:portal"))
				.noneMatch(m -> Math.abs(m.x() - room.getX()) <= 1 && Math.abs(m.z() - room.getZ() - 8) <= 1), "a temporary portal is a marker on the map");
		});
	}

	private void unloaded() {
		pairOnEndWalls();
		leaveAndReturn();
		int drawn = server.computeOnServer(s -> displays(s.overworld()));
		check(open() == 2 && drawn == 2, "after its chunk went and came back, " + open() + " portals are drawn " + drawn + " times");

		rules = new ArrowRules(20 * 60, 60, ArrowRules.WHERE_THEY_MAY_BUILD);
		reset();
		rules = new ArrowRules(20 * 60, 60, ArrowRules.WHERE_THEY_MAY_BUILD);
		pairOnEndWalls();
		leaveAndReturn();
		drawn = server.computeOnServer(s -> displays(s.overworld()));
		check(open() == 0 && drawn == 0, "time ran out while the chunk was away, and " + open() + " portals stand, " + drawn + " drawn");
	}

	/** Far enough and long enough for the room's chunks to be put away, then back. */
	private void leaveAndReturn() {
		server.runCommand("gamemode creative @a");
		server.runOnServer(s -> {
			connection.getServerPlayer().getAbilities().flying = true;
			connection.getServerPlayer().onUpdateAbilities();
			connection.getServerPlayer().teleportTo(s.overworld(), room.getX() + 4000, room.getY() + 20, room.getZ(), Set.of(), 90, 0, true);
		});
		server.waitFor(s -> !s.overworld().hasChunkAt(room), 1200);
		context.waitTicks(40);
		stand(12.5, 1, 8.5, 90, 0);
		server.waitFor(s -> s.overworld().hasChunkAt(room), 600);
		context.waitTicks(40);
	}

	private void dimensions() {
		BlockPos deck = new BlockPos(200, 90, 200);
		server.runOnServer(s -> {
			ServerLevel end = s.getLevel(Level.END);
			for (BlockPos pos : BlockPos.betweenClosed(deck.offset(-8, 0, -8), deck.offset(8, 0, 8))) end.setBlock(pos, Blocks.END_STONE.defaultBlockState(), 18);
		});
		shoot(at(12.5, 8, 8.5), at(12.5, 0.9, 8.5));
		inEnd(deck);
		check(open() == 2, "an arrow in the overworld and one in the end are not a pair: " + open());
		stand(12.5, 6, 8.5, 0, 0);
		boolean crossed = false;
		for (int tick = 0; tick < 60 && !crossed; tick++) {
			context.waitTicks(1);
			crossed = server.computeOnServer(s -> connection.getServerPlayer().level().dimension() == Level.END);
		}
		check(crossed, "falling into the overworld end did not come out in the end");
		// At once: a fall into one floor is a throw out of the other, and whoever does not steer drops back in.
		check(server.computeOnServer(s -> connection.getServerPlayer().position().closerThan(Vec3.atCenterOf(deck), 9)), "came out somewhere else in the end: " + where());

		reset();
		endIsArenas();
		shoot(at(12.5, 8, 8.5), at(12.5, 0.9, 8.5));
		check(open() == 1, "no portal outside the arena to join");
		inEnd(deck);
		check(open() == 1 && inEndNear(deck) == 1, "of an arrow outside an arena and one in it, " + open() + " portals stand, " + inEndNear(deck) + " of them inside");
	}

	private void arenas() {
		endIsArenas();
		BlockPos here = new BlockPos(200, 90, 200), other = here.east(1000);
		server.runOnServer(s -> {
			for (BlockPos deck : List.of(here, other)) {
				for (BlockPos pos : BlockPos.betweenClosed(deck.offset(-8, 0, -8), deck.offset(8, 0, 8))) s.getLevel(Level.END).setBlock(pos, Blocks.END_STONE.defaultBlockState(), 18);
			}
		});
		inEnd(here);
		server.runOnServer(s -> loose(s.getLevel(Level.END), connection.getServerPlayer(), Vec3.atCenterOf(here.offset(-4, 6, 0)), Vec3.atCenterOf(here.west(4))));
		context.waitTicks(10);
		check(open() == 2 && inEndNear(here) == 2, "two arrows in one arena left " + open() + " portals");
		inEnd(other);
		check(open() == 1 && inEndNear(other) == 1, "of a pair in one arena and an arrow in the next, " + open() + " portals stand, " + inEndNear(other) + " of them there");
	}

	/** Not a realm of closed doors, which Pandorical would keep the player out of before an arrow was shot. */
	private void endIsArenas() {
		if (arenas) return;
		arenas = true;
		server.runOnServer(s -> PandoricalApi.realms().register(RealmApi.Realm.covering(
			Identifier.fromNamespaceAndPath("player-portals-gametest", "arena"), Component.literal("a test arena"), Set.of(Level.END))));
	}

	private int inEndNear(BlockPos deck) {
		return server.computeOnServer(s -> s.getLevel(Level.END).getEntitiesOfClass(Display.ItemDisplay.class, new AABB(deck).inflate(12)).size());
	}

	/** Take the player to the deck in the end and shoot the floor there. */
	private void inEnd(BlockPos deck) {
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(s.getLevel(Level.END), deck.getX() + 5.5, deck.getY() + 1, deck.getZ() + 5.5, Set.of(), 0, 0, true));
		context.waitTicks(40);
		check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension() == Level.END), "the player was kept out of the end");
		server.waitFor(s -> s.getLevel(Level.END).isPositionEntityTicking(deck), 600);
		server.runOnServer(s -> loose(s.getLevel(Level.END), connection.getServerPlayer(), Vec3.atCenterOf(deck.above(6)), Vec3.atCenterOf(deck)));
		context.waitTicks(10);
	}

	private TestWorldSave beforeClosing(TestSingleplayerContext world) {
		reset();
		pairOnEndWalls();
		server.runOnServer(s -> frame(s.overworld(), at(15), Blocks.OBSIDIAN));
		shoot(at(16, 2.5, 14), at(16, 2.5, 2));
		if (open() != 2) failures.add("no pair stood as the server stopped: " + open());
		return world.getWorldSave();
	}

	private void reopened() {
		context.waitTicks(60);
		server.runOnServer(s -> {
			check(s.overworld().hasChunkAt(room), "the room is not loaded to look at");
			check(displays(s.overworld()) == 0, displays(s.overworld()) + " portals came back with the world");
			UUID player = connection.getServerPlayer().getUUID();
			check(OpenPortals.countFor(player) == 0, "portals are still open after a restart");
			check(PortalRegistry.get(s).shotBy(player) != null, "the frame shot before the restart is forgotten");
			check(PortalAnchor.of(s.overworld(), at(15)) != null, "the frame shot before the restart is dark");
		});
	}

	// ---- how they are played ----

	private void pairOnEndWalls() {
		shoot(at(8, 2.5, 8.5), at(0.9, 2.5, 8.5));
		shoot(at(17, 2.5, 8.5), at(25.1, 2.5, 8.5));
	}

	private void shoot(Vec3 from, Vec3 at) {
		server.runOnServer(s -> loose(s.overworld(), connection.getServerPlayer(), from, at));
		context.waitTicks(10);
	}

	/** An arrow of this shooter's, straight and quick, from anywhere. */
	private static void loose(ServerLevel level, ServerPlayer shooter, Vec3 from, Vec3 at) {
		AbstractArrow arrow = Main.PORTAL_ARROW.createArrow(level, new ItemStack(Main.PORTAL_ARROW), shooter, null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		arrow.setPos(from);
		arrow.setNoGravity(true);
		Vec3 path = at.subtract(from);
		arrow.shoot(path.x, path.y, path.z, 3, 0);
		level.addFreshEntity(arrow);
	}

	private void drawAndLoose() {
		context.getInput().holdMouseFor(RIGHT_MOUSE, 25);
		context.waitTicks(15);
	}

	private void stand(double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(s.overworld(),
			room.getX() + x, room.getY() + y, room.getZ() + z, Set.of(), yaw, pitch, true));
		context.waitTicks(3);
	}

	private Vec3 walk(int ticks) {
		context.getInput().holdKeyFor(options -> options.keyUp, ticks);
		context.waitTicks(2);
		return where();
	}

	private Vec3 walkUntil(java.util.function.Predicate<Vec3> there, int ticks) {
		context.getInput().holdKey(options -> options.keyUp);
		Vec3 now = where();
		for (int tick = 0; tick < ticks && !there.test(now); tick++) {
			context.waitTicks(1);
			now = where();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		return now;
	}

	/** Where the player is, from the room's corner. */
	private Vec3 where() {
		return server.computeOnServer(s -> connection.getServerPlayer().position().subtract(Vec3.atLowerCornerOf(room)));
	}

	private boolean free() {
		return server.computeOnServer(s -> connection.getServerPlayer().level().noCollision(connection.getServerPlayer(),
			connection.getServerPlayer().getBoundingBox().deflate(1.0E-3)));
	}

	private int open() {
		return server.computeOnServer(s -> OpenPortals.countFor(connection.getServerPlayer().getUUID()));
	}

	private int displays(ServerLevel level) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(room).inflate(40)).size();
	}

	private Entity drop(EntityType<?> kind, Vec3 at) {
		return server.computeOnServer(s -> {
			Entity entity = kind.create(s.overworld(), EntitySpawnReason.COMMAND);
			if (entity instanceof Mob mob) mob.setPersistenceRequired();
			entity.snapTo(at.x, at.y, at.z);
			s.overworld().addFreshEntity(entity);
			return entity;
		});
	}

	/** Every block of the room and its shell, for telling whether anything moved. */
	private List<String> blocks() {
		return server.computeOnServer(s -> {
			List<String> all = new ArrayList<>();
			for (BlockPos pos : BlockPos.betweenClosed(room.offset(-1, -1, -1), room.offset(LONG + 2, HIGH + 2, WIDE + 2))) all.add(s.overworld().getBlockState(pos).toString());
			return all;
		});
	}

	private Vec3 at(double x, double y, double z) {
		return new Vec3(room.getX() + x, room.getY() + y, room.getZ() + z);
	}

	/** The lower west corner of the inside of a frame standing across the room's middle, this far along it. */
	private BlockPos at(int x) {
		return room.offset(x, 1, 8);
	}

	/** A dark frame round a two by three opening, its floor sunk in the room's. */
	private static void frame(ServerLevel level, BlockPos corner, Block of) {
		for (int a = -1; a <= 2; a++) for (int up = -1; up <= 3; up++) {
			if (a == -1 || a == 2 || up == -1 || up == 3) level.setBlock(corner.east(a).above(up), of.defaultBlockState(), 18);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
