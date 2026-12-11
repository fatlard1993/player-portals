package justfatlard.player_portals.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_portals.PortalAnchor;
import justfatlard.player_portals.PortalLinks;
import justfatlard.player_portals.PortalRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;

import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A struck portal leads nowhere while the world it stands in is sealed (spawn-lock's lobby is one),
 * which nothing from outside crosses into or out of, and leads on again once the seal is off. The
 * seal is a stand-in on the overworld, switched by the test. Nobody waiting at the gate goes through
 * either, though they stand in no realm at all; the gate is a stand-in too.
 */
public final class SealedEnds implements FabricClientGameTest {
	private static final AtomicBoolean SEALED = new AtomicBoolean();
	/** The gate's stand-in: holds the player, outside any realm, while set. */
	private static final AtomicBoolean HELD = new AtomicBoolean();

	static {
		PandoricalApi.heldWhile(player -> HELD.get());
		PandoricalApi.realms().register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("player-portals-gametest", "sealed"),
			Component.literal("the sealed stand-in"), dimension -> SEALED.get() && dimension == Level.OVERWORLD,
			EnumSet.of(RealmApi.Trait.SEALED)));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			try {
				server.runOnServer(s -> {
					ServerLevel level = s.overworld();
					BlockPos spawn = connection.getServerPlayer().blockPosition();
					BlockPos near = spawn.offset(0, 20, 6);
					BlockPos far = spawn.offset(30, 20, 6);
					build(level, near);
					build(level, far);
					PortalRegistry.get(s).tie(PortalAnchor.of(level, near), PortalAnchor.of(level, far), 0xFF7A0FFF, null);
					var player = connection.getServerPlayer();
					check(PortalLinks.destinationFrom(level, player, near) != null, "a tied portal led nowhere");

					SEALED.set(true);
					check(PortalLinks.destinationFrom(level, player, near) == null, "a tied portal led out of a sealed world");
					check(PortalLinks.leadsNowhere(level, near), "a struck portal in a sealed world fell back to vanilla's nether");
					SEALED.set(false);

					check(PortalLinks.destinationFrom(level, player, near) != null, "a tied portal led nowhere once the seal was off");

					// Held at the gate, in no realm at all: the player goes nowhere, anything else goes on.
					HELD.set(true);
					check(PortalLinks.destinationFrom(level, player, near) == null, "a tied portal carried somebody waiting at the gate");
					check(PortalLinks.leadsNowhere(level, near), "a struck portal fell back to vanilla's nether for somebody waiting at the gate");
					ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
					stand.setPos(near.getX() + 0.5, near.getY(), near.getZ() + 0.5);
					check(PortalLinks.destinationFrom(level, stand, near) != null, "a tied portal refused something that is not a player while somebody waited at the gate");
					HELD.set(false);

					check(PortalLinks.destinationFrom(level, player, near) != null, "a tied portal led nowhere once the gate let them through");
				});
			} finally {
				SEALED.set(false);
				HELD.set(false);
			}
		}
	}

	/** A 2 wide, 3 tall sheet facing north and south, with its lower corner at {@code corner}, framed. */
	private static void build(ServerLevel level, BlockPos corner) {
		for (int a = -1; a <= 2; a++) {
			for (int up = -1; up <= 3; up++) {
				BlockPos at = corner.relative(Direction.EAST, a).above(up);
				boolean frame = a == -1 || a == 2 || up == -1 || up == 3;
				level.setBlock(at, frame ? Blocks.OBSIDIAN.defaultBlockState()
					: Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X), 18);
			}
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
