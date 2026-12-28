package justfatlard.player_portals;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * The striker: lights a frame and becomes a {@link LinkedStrikerItem} holding it; that one,
 * struck on a second frame, ties the two together and is spent.
 *
 * <p>The first end rides on the item. It used to be held against the player instead, and a
 * striker that had struck one end looked exactly like one that had not, which is the one thing
 * a half-used striker has to say. Vanilla's custom data component carries the end, so nothing
 * new crosses the wire.
 *
 * <p>An already-lit portal can be struck too, and that is the common case for the second end:
 * you built the far one last week. Nothing here needs the frame to be dark, only to be a portal
 * by the time we look. Either way, a portal a striker has touched is a player portal from then
 * on: it leads where it is told, and until it is told, nowhere.
 */
public class PortalStrikerItem extends Item {
	public PortalStrikerItem(Properties settings) {
		super(settings);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		Player player = context.getPlayer();
		if (player == null) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.SUCCESS;

		// The space the frame encloses, reached from the obsidian you clicked: the same place
		// flint and steel would have put its fire.
		BlockPos inside = context.getClickedPos().relative(context.getClickedFace());

		// Sneaking picks a portal to wire things to rather than lighting one. Only an existing
		// portal: the gesture means "this one", and there is nothing to mean it about until the
		// frame is lit.
		if (player.isSecondaryUseActive()) {
			return sync(serverLevel, player, inside);
		}

		PortalAnchor anchor = FrameStriking.light(serverLevel, inside);
		if (anchor == null) {
			player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.no_frame"));
			return InteractionResult.FAIL;
		}

		FrameStriking.playStrike(serverLevel, inside);

		PortalRegistry registry = PortalRegistry.get(serverLevel.getServer());

		// A synced hub answers first: while one is set, every frame struck is a way to it, and
		// nothing here is making pairs.
		PortalAnchor hub = registry.syncedFor(player.getUUID());
		if (hub != null) {
			return spoke(serverLevel, player, registry, anchor, hub, inside, context.getItemInHand());
		}

		ItemStack striking = context.getItemInHand();
		PortalAnchor held = LinkedStrikerItem.endOf(striking);

		if (held == null) {
			// The first end. The portal is ours from here and dark until it leads somewhere,
			// and the striker in the hand becomes the one that is carrying it.
			FrameStriking.first(serverLevel.getServer(), registry, anchor);
			becomeLinked(player, context.getHand(), striking, LinkedStrikerItem.holding(anchor, striking));
			player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.first_end"));
			return InteractionResult.SUCCESS;
		}

		if (held.equals(anchor)) {
			// Struck the same portal twice. The striker keeps its end, because the mistake is
			// obvious and losing the first end over it would mean walking back.
			player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.same_portal"));
			return InteractionResult.SUCCESS;
		}

		if (!FrameStriking.stands(serverLevel.getServer(), held)) {
			// The end it was carrying has been mined out since. Back to a plain striker, holding
			// this portal as its first end instead: the walk here was not for nothing.
			FrameStriking.first(serverLevel.getServer(), registry, anchor);
			becomeLinked(player, context.getHand(), striking,
				LinkedStrikerItem.holding(anchor, LinkedStrikerItem.unlinked(striking)));
			player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.end_gone"));
			return InteractionResult.SUCCESS;
		}

		// Whatever the striker was called on the anvil. Naming one is optional and most will not
		// be; a pair with no name simply has no sign over it.
		Component named = striking.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
		String name = named == null ? null : named.getString();

		FrameStriking.tie(serverLevel.getServer(), registry, held, anchor, name);

		// Spent outright, creative or not. consume() lets a creative player keep it, which is
		// right for flint and wrong here: a linked striker holds one particular end, and one
		// that survives the tie is still pointing at a portal that is now tied to something.
		striking.shrink(1);

		FrameStriking.playLink(serverLevel, inside);
		player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.linked"));

		return InteractionResult.SUCCESS;
	}

	/**
	 * One striker out of the hand becomes the linked one; the rest of the stack stays.
	 *
	 * <p>Swapping the whole hand for the linked striker looked right with one striker in it
	 * and threw the others away with more: a stack of five struck once was one linked striker.
	 */
	private static void becomeLinked(Player player, net.minecraft.world.InteractionHand hand,
			ItemStack striking, ItemStack linked) {
		if (striking.getCount() <= 1) {
			player.setItemInHand(hand, linked);
			return;
		}
		striking.shrink(1);
		if (!player.addItem(linked)) player.drop(linked, false, net.minecraft.util.Prediction.PREDICTED);
	}

	/**
	 * Wire this striker's owner to the portal they are sneaking at.
	 *
	 * <p>Nothing is spent. Choosing where the spokes go is not itself a portal, and charging a
	 * striker for the choice would mean a hub costs one more than the ways into it.
	 */
	private static InteractionResult sync(ServerLevel level, Player player, BlockPos inside) {
		PortalAnchor hub = PortalAnchor.of(level, inside);
		if (hub == null) {
			player.sendSystemMessage(
				Component.translatable("player-portals-justfatlard.striker.nothing_to_sync"));
			return InteractionResult.FAIL;
		}

		PortalRegistry registry = PortalRegistry.get(level.getServer());

		// Sneaking at the portal you are already wired to unwires it, so there is a way back to
		// making ordinary pairs that does not involve remembering a second gesture.
		if (hub.equals(registry.syncedFor(player.getUUID()))) {
			registry.unsync(player.getUUID());
			player.sendSystemMessage(
				Component.translatable("player-portals-justfatlard.striker.unsynced"));
			return InteractionResult.SUCCESS;
		}

		registry.syncTo(player.getUUID(), hub);
		level.playSound(null, inside, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7F, 1.4F);

		String name = registry.nameOf(hub);
		player.sendSystemMessage(name == null
			? Component.translatable("player-portals-justfatlard.striker.synced")
			: Component.translatable("player-portals-justfatlard.striker.synced_named", name));

		return InteractionResult.SUCCESS;
	}

	/** One more way in to a hub, pointing at it without turning it round. */
	private static InteractionResult spoke(ServerLevel level, Player player, PortalRegistry registry,
			PortalAnchor anchor, PortalAnchor hub, BlockPos inside, ItemStack striking) {
		if (anchor.equals(hub)) {
			player.sendSystemMessage(
				Component.translatable("player-portals-justfatlard.striker.same_portal"));
			return InteractionResult.SUCCESS;
		}

		FrameStriking.spoke(level.getServer(), registry, anchor, hub);
		striking.consume(1, player);

		FrameStriking.playLink(level, inside);
		player.sendSystemMessage(Component.translatable("player-portals-justfatlard.striker.spoke"));

		return InteractionResult.SUCCESS;
	}
}
