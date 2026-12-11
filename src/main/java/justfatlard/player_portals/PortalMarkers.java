package justfatlard.player_portals;

import justfatlard.pandorical.api.MapMarker;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each end of every linked portal, in its pair's colour, on every map that reads Pandorical's markers:
 * the minimap among them. Portals are there to be seen in the world, so the marks are everyone's. Its
 * own class, since it names types a Pandorical before 15.47.0 lacks.
 */
final class PortalMarkers {
	static final String KIND = Main.MOD_ID + ":portal";

	private PortalMarkers() {}

	static void register() {
		PandoricalApi.maps().markers(new MapMarker.Kind(KIND, "Portals", 0xFFB06CFF, null), PortalMarkers::ends);
	}

	private static List<MapMarker> ends(MinecraftServer server) {
		PortalRegistry registry = PortalRegistry.get(server);
		Map<PortalAnchor, PortalAnchor> links = registry.everyLink();
		// A hub is only ever led to, so it is found among the far ends as well
		Set<PortalAnchor> ends = new LinkedHashSet<>(links.keySet());
		ends.addAll(links.values());
		List<MapMarker> out = new ArrayList<>(ends.size());
		for (PortalAnchor end : ends) {
			Integer colour = registry.colourOf(end);
			String name = registry.nameOf(end);
			MapMarker marker = MapMarker.at(KIND, end.dimension().identifier() + "/" + end.pos().asLong(), end.dimension(),
				end.pos().getX(), end.pos().getZ(), name == null ? "Portal" : name);
			out.add(colour == null ? marker : marker.color(colour));
		}
		return out;
	}
}
