package justfatlard.player_portals;

import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public class Main implements ModInitializer {
	public static final String MOD_ID = "player-portals-justfatlard";

	public static final Identifier PORTAL_STRIKER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "portal_striker");

	public static final ResourceKey<Item> PORTAL_STRIKER_KEY = ResourceKey.create(Registries.ITEM, PORTAL_STRIKER_ID);

	public static final PortalStrikerItem PORTAL_STRIKER = new PortalStrikerItem(
		// One use, and the second strike spends it. Stacking is what would make that read wrong:
		// a stack of eight would look like eight portals, and the first end is held per player,
		// so eight of them are one plan whatever the count says.
		new Item.Properties().stacksTo(1).setId(PORTAL_STRIKER_KEY)
	);

	public static final Identifier LINKED_STRIKER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "linked_striker");
	public static final ResourceKey<Item> LINKED_STRIKER_KEY = ResourceKey.create(Registries.ITEM, LINKED_STRIKER_ID);

	/** A striker carrying its first end. Never crafted: a plain striker becomes one. */
	public static final LinkedStrikerItem LINKED_STRIKER = new LinkedStrikerItem(
		new Item.Properties().stacksTo(1).setId(LINKED_STRIKER_KEY)
	);

	public static final Identifier PORTAL_ARROW_ID = Identifier.fromNamespaceAndPath(MOD_ID, "portal_arrow");
	public static final ResourceKey<Item> PORTAL_ARROW_KEY = ResourceKey.create(Registries.ITEM, PORTAL_ARROW_ID);

	public static final PortalArrowItem PORTAL_ARROW = new PortalArrowItem(
		new Item.Properties().setId(PORTAL_ARROW_KEY).dispensed(DispenseBehaviorIds.DEFAULT_PROJECTILE)
	);

	/** Vanilla's portal colour over the grey texture; printed by generate_textures.py. */
	private static final int VANILLA_PORTAL = 0xFF7A0FFF;

	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		if (PandoricalApi.isAvailable()) {
			// A world with player portals in it is a world of portals built near each other, which
			// is exactly where vanilla's nearest-portal rule sends a trip out of the wrong one. So
			// ordinary portals pair up and go back the way they came - an op can still turn it off
			// on Pandorical's page - and ours stay out of the pairing: a struck portal goes where it
			// was told, and is nobody's way home.
			PandoricalApi.portals().pairNetherPortals(true);
			PandoricalApi.portals().keepOutOfPairing((level, pos) -> {
				PortalAnchor anchor = PortalAnchor.of(level, pos);
				return anchor != null && PortalRegistry.get(level.getServer()).isStruck(anchor);
			});
			// Its own class: it names Pandorical types a Pandorical before 15.24.1 does not have.
			if (PandoricalVersion.atLeast("15.24.1")) PortalViews.register();
			// The ends on the minimap and any other map reading Pandorical's markers.
			if (PandoricalVersion.atLeast("15.47.0")) PortalMarkers.register();

			PandoricalApi.content().registerItem(MOD_ID + ":portal_striker", new ItemRegistration()
				.maxStackSize(1)
				.model(MOD_ID + ":item/portal_striker"));
			PandoricalApi.content().registerItem(MOD_ID + ":linked_striker", new ItemRegistration()
				.maxStackSize(1)
				.model(MOD_ID + ":item/linked_striker"));
			PandoricalApi.content().registerItem(MOD_ID + ":portal_arrow", new ItemRegistration()
				.maxStackSize(64)
				.model(MOD_ID + ":item/portal_arrow"));
			PandoricalApi.content().registerModAssets(MOD_ID);
			ArrowSettings.register();

			// A nether portal's model carries no tint index, so nothing can colour it as vanilla
			// ships it. The scan above also sends assets/minecraft/models/block/nether_portal_ns and
			// _ew: vanilla's own two models with one added, served above vanilla's copy by the
			// synced pack, and the reason the colour has anywhere to land.
			// The portal texture the client draws is vanilla's drained to grey, so the tint is the
			// whole of the colour: white is white and yellow is yellow, where a tint over the
			// purple original made half the palette look like no dye at all. Untouched portals
			// get their purple back from the fallback, which generate_textures.py works out as
			// the one tint that lands the grey where vanilla was.
			PandoricalApi.blockTints().positional(VANILLA_PORTAL, "minecraft:nether_portal");
		}

		Registry.register(BuiltInRegistries.ITEM, PORTAL_STRIKER_ID, PORTAL_STRIKER);
		Registry.register(BuiltInRegistries.ITEM, LINKED_STRIKER_ID, LINKED_STRIKER);

		Registry.register(BuiltInRegistries.ITEM, PORTAL_ARROW_ID, PORTAL_ARROW);

		// Beside the flint and steel it is the portal-lighting cousin of. The linked striker stays
		// out: it is a striker carrying a first end, never handed out blank.
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output ->
			output.insertAfter(Items.FLINT_AND_STEEL, PORTAL_STRIKER));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output ->
			output.insertAfter(Items.SPECTRAL_ARROW, PORTAL_ARROW));

		PortalMarking.register();
		OpenPortals.register();

		// Nothing about a colour survives a reconnect, so every one is stated again on the way in,
		// and again per chunk as the far ones come into range.
		PandoricalApi.onPlayerReady(PortalColors::stateAll);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register(
			(level, chunk, newlyGenerated) -> {
				PortalColors.onChunkLoad(level, chunk);
			});
		// The painting and the signs' upkeep, once the tick is out of chunk loading.
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
			PortalColors::paintArrived);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(
			server -> {
				PortalColors.forgetArrived();
				PortalArrows.forget();
			});

		LOGGER.info("Loaded (server-side with Pandorical)");
	}
}
