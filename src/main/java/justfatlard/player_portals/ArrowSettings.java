package justfatlard.player_portals;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import net.minecraft.server.MinecraftServer;

/** How long arrows' portals last, for an op to change on Pandorical's settings page. */
final class ArrowSettings {
	private ArrowSettings() {}

	private static final int OPEN_SECONDS = 60;
	private static final int WAIT_SECONDS = 300;

	private static SettingsApi.Setting<Integer> open;
	private static SettingsApi.Setting<Integer> wait;

	static void register() {
		SettingsApi.Group group = PandoricalApi.settings().serverGroup(Main.MOD_ID, "Player Portals");
		open = group.number("arrowOpenSeconds", "Arrow portals stay open", 10, 600, 10, OPEN_SECONDS)
			.describe("Seconds a pair shot with portal arrows lasts before it closes");
		wait = group.number("arrowWaitSeconds", "An arrow portal waits for its pair", 10, 1800, 10, WAIT_SECONDS)
			.describe("Seconds the first of two portals stands before it closes for want of a second");
	}

	static ArrowRules rules(MinecraftServer server) {
		return new ArrowRules(wait.get(server) * 20, open.get(server) * 20, ArrowRules.WHERE_THEY_MAY_BUILD);
	}
}
