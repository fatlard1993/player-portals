package justfatlard.player_portals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import net.minecraft.server.MinecraftServer;

/** How long arrows' portals last and which blocks take one, for an op to change on Pandorical's settings page. */
final class ArrowSettings {
	private ArrowSettings() {}

	private static final int OPEN_SECONDS = 60;
	private static final int WAIT_SECONDS = 300;

	private static SettingsApi.Setting<Integer> open;
	private static SettingsApi.Setting<Integer> wait;
	private static SettingsApi.Setting<String> surface;
	private static SettingsApi.Setting<List<String>> blocks;

	static void register() {
		SettingsApi.Group group = PandoricalApi.settings().serverGroup(Main.MOD_ID, "Player Portals");
		open = group.number("arrowOpenSeconds", "Arrow portals stay open", 10, 600, 10, OPEN_SECONDS)
			.describe("Seconds a pair shot with portal arrows lasts before it closes");
		wait = group.number("arrowWaitSeconds", "An arrow portal waits for its pair", 10, 1800, 10, WAIT_SECONDS)
			.describe("Seconds the first of two portals stands before it closes for want of a second");
		Map<String, String> surfaces = new LinkedHashMap<>();
		surfaces.put("any", "Any whole block");
		surfaces.put("only", "Only the blocks listed");
		surfaces.put("except", "Any but the blocks listed");
		surface = group.choice("arrowSurface", "Arrow portals open on", surfaces, "any")
			.describe("Obsidian frames can be shot whatever this says");
		blocks = group.strings("arrowBlocks", "Blocks listed", 128, List.of())
			.describe("Block ids, or tags with a # before them: minecraft:quartz_block, #minecraft:wool")
			.check(Surface::problem)
			.shownWhen(player -> !surface.get(player).equals("any"));
	}

	static ArrowRules rules(MinecraftServer server) {
		return new ArrowRules(wait.get(server) * 20, open.get(server) * 20, ArrowRules.WHERE_THEY_MAY_BUILD, switch (surface.get(server)) {
			case "only" -> Surface.only(blocks.get(server));
			case "except" -> Surface.except(blocks.get(server));
			default -> Surface.ANY;
		});
	}
}
