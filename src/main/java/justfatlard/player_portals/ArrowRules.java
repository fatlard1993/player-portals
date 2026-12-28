package justfatlard.player_portals;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * What one player's portal arrows may do. The server's own settings answer unless something nearer
 * has claimed the player: a game sets its own through {@link #provide}, so a round can keep portals
 * open for good or say which blocks take one.
 *
 * @param waitTicks how long a first portal waits for its second; {@link #FOREVER} for until it is replaced
 * @param openTicks how long a pair stays open, again or {@link #FOREVER}
 * @param where     whether a portal may stand on this block's face, or a frame there be struck
 * @param surface   which blocks a portal may lie on
 */
public record ArrowRules(int waitTicks, int openTicks, Place where, Surface surface) {
	public ArrowRules(int waitTicks, int openTicks, Place where) {
		this(waitTicks, openTicks, where, Surface.ANY);
	}

	public static final int FOREVER = 0;

	@FunctionalInterface
	public interface Place {
		/** @param inFront the open block the portal would stand in, or the frame would be lit through */
		boolean allows(ServerPlayer shooter, ServerLevel level, BlockPos inFront, Direction face);
	}

	/** Where the shooter could have set a block by hand. */
	public static final Place WHERE_THEY_MAY_BUILD = (shooter, level, inFront, face) ->
		shooter.mayBuild() && level.mayInteract(shooter, inFront);

	private static final List<Function<ServerPlayer, ArrowRules>> PROVIDERS = new CopyOnWriteArrayList<>();

	/** Once, at init: answer with this player's rules, or null to leave them to the next provider and then the server. */
	public static void provide(Function<ServerPlayer, ArrowRules> provider) {
		PROVIDERS.add(provider);
	}

	static ArrowRules of(ServerPlayer shooter) {
		for (Function<ServerPlayer, ArrowRules> provider : PROVIDERS) {
			ArrowRules rules = provider.apply(shooter);
			if (rules != null) return rules;
		}
		return ArrowSettings.rules(shooter.level().getServer());
	}
}
