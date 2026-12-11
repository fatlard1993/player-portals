package justfatlard.player_portals.gametest;

import justfatlard.pandorical.api.MapMarker;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_portals.PortalAnchor;
import justfatlard.player_portals.PortalRegistry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Both ends of a tied pair are markers on every map, in the pair's colour and by its name, and gone once untied. */
public final class PortalsOnMaps implements FabricClientGameTest {
	private static final String KIND = "player-portals-justfatlard:portal";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "player-portals-justfatlard", session -> {
			AtomicReference<String> complaint = new AtomicReference<>();
			session.onServer(server -> {
				PortalRegistry registry = PortalRegistry.get(server);
				PortalAnchor here = new PortalAnchor(Level.OVERWORLD, new BlockPos(100, 70, 200));
				PortalAnchor there = new PortalAnchor(Level.NETHER, new BlockPos(12, 40, 25));
				registry.tie(here, there, 0xFF33CC66, "Farm");
				try {
					PandoricalApi.maps().markersChanged(KIND);
					List<MapMarker> ends = PandoricalApi.maps().markersForEveryone(server).stream()
						.filter(m -> m.kind().equals(KIND) && "Farm".equals(m.label())).toList();
					if (ends.size() != 2) complaint.set("a tied pair should be two markers, not " + ends);
					else if (ends.stream().noneMatch(m -> m.dimension() == Level.OVERWORLD && m.x() == 100 && m.z() == 200))
						complaint.set("the overworld end is not where it was struck: " + ends);
					else if (ends.stream().anyMatch(m -> m.color() != 0xFF33CC66)) complaint.set("the ends are not in the pair's colour: " + ends);
				} finally {
					registry.untie(here);
				}
				if (complaint.get() == null) {
					PandoricalApi.maps().markersChanged(KIND);
					if (PandoricalApi.maps().markersForEveryone(server).stream().anyMatch(m -> "Farm".equals(m.label())))
						complaint.set("an untied pair is still on the map");
				}
			});
			if (complaint.get() != null) throw new AssertionError(complaint.get());
		});
	}
}
