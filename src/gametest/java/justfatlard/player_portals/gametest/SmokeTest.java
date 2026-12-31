package justfatlard.player_portals.gametest;

import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_portals.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * This mod loads, its mixins bind, and a world comes up with it installed.
 *
 * <p>Nothing is asserted beyond getting there, and getting there proves most of it: a mixin that no
 * longer applies refuses the mod outright, a registration that throws takes the client down, and a
 * datapack that will not parse fails the world. Anything this mod can only be caught doing with a
 * player in hand belongs in the body of {@link Smoke#run}, added here when there is something
 * worth watching for.
 */
public final class SmokeTest implements FabricClientGameTest {
	private static final String MOD_ID = "player-portals-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "player-portals-justfatlard", session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.FLINT_AND_STEEL, Main.PORTAL_STRIKER)
				.verify();
		});
	}
}
