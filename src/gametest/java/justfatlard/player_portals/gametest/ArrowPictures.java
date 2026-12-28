package justfatlard.player_portals.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.player_portals.ArrowRules;
import justfatlard.player_portals.Main;
import justfatlard.player_portals.OpenPortals;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.CommonColors;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pictures of what portal arrows open: a pair on two garden walls, and, for looking over by eye,
 * one still waiting, one on the ground, one on a side wall, and the arrow in the hand.
 */
public final class ArrowPictures implements FabricClientGameTest {
	private static final long SEED = 20261218L;
	private static boolean lasting;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		ArrowRules.provide(player -> lasting ? new ArrowRules(ArrowRules.FOREVER, ArrowRules.FOREVER, (shooter, level, pos, face) -> true) : null);
		lasting = true;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos mid = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos near = Pictures.dryGround(level, spawn.getX(), spawn.getZ(), 24);
				Pictures.clearAround(level, near, 12, 8);
				for (BlockPos pos : BlockPos.betweenClosed(near.offset(-9, -1, -5), near.offset(9, -1, 10))) {
					level.setBlock(pos.below(), Blocks.DIRT.defaultBlockState(), 18);
					level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), 18);
					for (int up = 1; up <= 8; up++) level.setBlock(pos.above(up), Blocks.AIR.defaultBlockState(), 18);
				}
				wall(level, near.offset(-5, 0, -3), 5, 4, Blocks.STONE_BRICKS);
				wall(level, near.offset(1, 0, -3), 5, 4, Blocks.MUD_BRICKS);
				return near;
			});

			// A pair's colour is drawn by lot; these are cyan, as the words beside the picture say.
			for (int tries = 0; tries < 200; tries++) {
				shoot(context, server, connection, Vec3.atCenterOf(mid.offset(-3, 1, 3)), Vec3.atCenterOf(mid.offset(-3, 1, -3)));
				if (server.computeOnServer(s -> rim(s.overworld(), mid)) == (0xFF000000 | CommonColors.TEXTURE_TINT_COLORS.pick(DyeColor.CYAN))) break;
				server.runOnServer(s -> OpenPortals.closeFor(connection.getServerPlayer().getUUID()));
				if (tries == 199) throw new AssertionError("no cyan portal in two hundred");
			}
			look(server, mid, -2.5, 1, 1.2, -2.5, 1.3, -3);
			study(context, "arrow-portal-waiting");

			shoot(context, server, connection, Vec3.atCenterOf(mid.offset(3, 1, 3)), Vec3.atCenterOf(mid.offset(3, 1, -3)));
			server.runOnServer(s -> {
				Mob pig = EntityTypes.PIG.create(s.overworld(), EntitySpawnReason.COMMAND);
				pig.snapTo(mid.getX() + 3.9, mid.getY(), mid.getZ() - 1.1, -35, 0);
				pig.setYHeadRot(-20);
				pig.setNoAi(true);
				s.overworld().addFreshEntity(pig);
				s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(mid).inflate(30)).forEach(Entity::discard);
			});
			context.waitTicks(20);
			look(server, mid, 0.5, 1.4, 3.6, 0.5, 1.4, -3);
			Pictures.shoot(context, connection, "arrow-portals");

			shoot(context, server, connection, Vec3.atCenterOf(mid.offset(0, 5, 1)), Vec3.atCenterOf(mid.offset(0, -1, 1)));
			look(server, mid, 2.5, 1.6, 4, 0.5, 0, 1);
			study(context, "arrow-portal-ground");

			// The side the game shades darkest.
			server.runOnServer(s -> {
				for (BlockPos pos : BlockPos.betweenClosed(mid.offset(-8, 0, 0), mid.offset(-8, 3, 4))) s.overworld().setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 18);
			});
			shoot(context, server, connection, Vec3.atCenterOf(mid.offset(-4, 1, 2)), Vec3.atCenterOf(mid.offset(-8, 1, 2)));
			look(server, mid, -3.5, 1, 2.5, -7, 1, 2.5);
			study(context, "arrow-portal-side");

			// The one who shoots: bow drawn, arrow on it, its sprite in the bar.
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().setItem(0, new ItemStack(Items.BOW));
				player.getInventory().setItem(1, new ItemStack(Main.PORTAL_ARROW, 8));
				player.getInventory().setItem(2, new ItemStack(Items.ARROW, 8));
				player.getInventory().setItem(3, new ItemStack(Main.PORTAL_STRIKER));
				player.getInventory().setSelectedSlot(1);
			});
			look(server, mid, -4, 0, 2.5, -7, 1, 2.5);
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			context.waitTicks(100);
			study(context, "arrow-in-hand");
			server.runOnServer(s -> OpenPortals.closeFor(connection.getServerPlayer().getUUID()));
		} finally {
			lasting = false;
		}
	}

	private static void shoot(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, Vec3 from, Vec3 at) {
		server.runOnServer(s -> {
			AbstractArrow arrow = Main.PORTAL_ARROW.createArrow(s.overworld(), new ItemStack(Main.PORTAL_ARROW), connection.getServerPlayer(), null);
			arrow.setPos(from);
			arrow.setNoGravity(true);
			Vec3 path = at.subtract(from);
			arrow.shoot(path.x, path.y, path.z, 3, 0);
			s.overworld().addFreshEntity(arrow);
		});
		context.waitTicks(12);
	}

	/** For looking over by eye, and kept nowhere: the view given time to get where it was sent. */
	private static void study(ClientGameTestContext context, String name) {
		context.waitTicks(30);
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTick();
		context.takeScreenshot(name);
	}

	/** The colour of the one portal standing, or nought. */
	private static int rim(ServerLevel level, BlockPos near) {
		for (Display.ItemDisplay drawn : level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(near).inflate(20))) {
			CustomModelData data = drawn.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
			if (data != null && !data.colors().isEmpty()) return data.colors().getFirst();
		}
		return 0;
	}

	private static void look(TestServerContext server, BlockPos mid, double x, double y, double z, double atX, double atY, double atZ) {
		Vec3 corner = Vec3.atLowerCornerOf(mid);
		Pictures.look(server, corner.add(x, y, z), corner.add(atX, atY, atZ));
	}

	private static void wall(ServerLevel level, BlockPos corner, int wide, int high, Block of) {
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(wide - 1, high - 1, 0))) level.setBlock(pos, of.defaultBlockState(), 18);
	}
}
