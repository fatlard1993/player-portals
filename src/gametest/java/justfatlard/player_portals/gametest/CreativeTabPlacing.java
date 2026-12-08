package justfatlard.player_portals.gametest;

import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_portals.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * The portal striker sits in the Tools and Utilities tab straight after the flint and steel, not in
 * a tab of its own.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	private static final String MOD_ID = "player-portals-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.FLINT_AND_STEEL, Main.PORTAL_STRIKER)
				.verify();
		});
		System.out.println("[player-portals test] PASSED CreativeTabPlacing");
	}
}
