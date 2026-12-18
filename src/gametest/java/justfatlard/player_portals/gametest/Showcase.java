package justfatlard.player_portals.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.portal.ImmersivePortals;
import justfatlard.player_portals.PortalAnchor;
import justfatlard.player_portals.PortalColors;
import justfatlard.player_portals.PortalRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme and the mod page: a struck portal standing in a meadow, its sheet lit
 * cyan, the colour its pair came out, tied to a frame far off in a desert.
 *
 * <p>Pandorical's immersive portals are on, and the test waits for the far end to be drawn, but
 * the swirl over it keeps the desert faint: the colour is what reads at a glance.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261218L;
	/** Cyan off the dye palette, as a struck pair can come out: far from vanilla's purple, so it reads as struck. */
	private static final int CYAN = 0xFF169C9C;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos[] ends = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos near = Pictures.dryGround(level, spawn.getX(), spawn.getZ(), 24);
				BlockPos desert = Pictures.near(level, spawn, "minecraft:desert");
				if (near == null || desert == null) throw new AssertionError("no meadow or no desert: " + near + " " + desert);
				BlockPos far = Pictures.flattest(level, desert, "minecraft:desert", 96, 16);
				if (far == null) far = desert;
				far = Pictures.ground(level, far.getX(), far.getZ());
				return new BlockPos[] {near, far};
			});
			BlockPos near = ends[0], far = ends[1];
			server.runCommand("forceload add %d %d %d %d".formatted(far.getX() - 24, far.getZ() - 24, far.getX() + 24, far.getZ() + 24));
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				Pictures.clearAround(level, near, 10, 8);
				// Level ground round the near frame and the camera's side of it, and open air above.
				for (BlockPos pos : BlockPos.betweenClosed(near.offset(-7, -1, -4), near.offset(8, -1, 10))) {
					level.setBlock(pos.below(), Blocks.DIRT.defaultBlockState(), 18);
					level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), 18);
					for (int up = 1; up <= 8; up++) level.setBlock(pos.above(up), Blocks.AIR.defaultBlockState(), 18);
				}
				for (BlockPos pos : BlockPos.betweenClosed(far.offset(-4, 0, -4), far.offset(5, 6, 4))) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
				}
				build(level, near, Blocks.GRASS_BLOCK);
				build(level, far, Blocks.SAND);
				// Cactus about the far end, either side of it, so the desert reads through the sheet.
				for (int[] spot : new int[][] {{-2, -3}, {3, -2}, {0, -5}, {-3, 3}, {2, 4}, {1, 6}, {-1, -7}}) {
					BlockPos cactus = far.offset(spot[0], 0, spot[1]);
					for (int up = 0; up < 3; up++) level.setBlock(cactus.above(up), Blocks.CACTUS.defaultBlockState(), 18);
				}
				PortalAnchor a = PortalAnchor.of(level, near), b = PortalAnchor.of(level, far);
				PortalRegistry.get(s).tie(a, b, CYAN, null);
				PortalColors.broadcast(s, a, CYAN);
				PortalColors.broadcast(s, b, CYAN);
				ImmersivePortals.choose(s, true);
			});

			// Square on to the sheet from the south, a little off centre and a little above.
			Pictures.look(server, Vec3.atBottomCenterOf(near).add(0.5, 0.0, 4.5), Vec3.atBottomCenterOf(near).add(0.5, 1.6, 0));
			// The far side arrives through Pandorical's portal views on their own clock.
			for (int waited = 0; context.computeOnClient(client -> farBlocksShowing()) == 0; waited += 10) {
				if (waited >= 600) throw new AssertionError("the struck portal showed nothing past it");
				context.waitTicks(10);
			}
			context.waitTicks(40);
			Pictures.shoot(context, connection, "portal");
		}
	}

	/**
	 * How many far blocks Pandorical is drawing. Its client classes are in the game this test runs
	 * in but not on the classpath this mod compiles against, so it is asked by name.
	 */
	private static int farBlocksShowing() {
		try {
			return (int) Class.forName("justfatlard.pandorical.client.portal.PortalViews").getMethod("showing").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pandorical's portal views are not where this test looks for them", e);
		}
	}

	/** A 2 wide, 3 tall sheet running east and west, its lower west corner at {@code corner}, on a floor with room either side. */
	private static void build(ServerLevel level, BlockPos corner, net.minecraft.world.level.block.Block floor) {
		for (int a = -1; a <= 2; a++) {
			for (int up = -1; up <= 3; up++) {
				BlockPos at = corner.east(a).above(up);
				boolean frame = a == -1 || a == 2 || up == -1 || up == 3;
				level.setBlock(at, frame ? Blocks.OBSIDIAN.defaultBlockState()
					: Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X), 18);
			}
			for (int side = -3; side <= 3; side++) {
				if (side != 0) level.setBlock(corner.east(a).south(side).below(), floor.defaultBlockState(), 18);
			}
		}
	}
}
