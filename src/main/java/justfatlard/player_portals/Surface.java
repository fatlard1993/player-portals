package justfatlard.player_portals;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks a portal arrow's portal may lie on, of those with a whole face to give it. A frame is
 * not a surface: what an arrow does to one is a striker's business wherever it stands.
 */
@FunctionalInterface
public interface Surface {
	Surface ANY = block -> true;

	boolean takes(BlockState block);

	/** These blocks and no others, each an id ({@code minecraft:quartz_block}) or a tag ({@code #minecraft:wool}). */
	static Surface only(Collection<String> entries) {
		Set<Block> blocks = new HashSet<>();
		Set<TagKey<Block>> tags = new HashSet<>();
		for (String entry : entries) {
			Identifier id = Identifier.tryParse(entry.startsWith("#") ? entry.substring(1) : entry);
			if (id == null) continue;
			if (entry.startsWith("#")) tags.add(TagKey.create(Registries.BLOCK, id));
			else BuiltInRegistries.BLOCK.getOptional(id).ifPresent(blocks::add);
		}
		return block -> blocks.contains(block.getBlock()) || tags.stream().anyMatch(block::is);
	}

	/** Any block but these, given as {@link #only} takes them. */
	static Surface except(Collection<String> entries) {
		Surface listed = only(entries);
		return block -> !listed.takes(block);
	}

	/** Why these entries will not do, for whoever typed them, or null when they all name something. */
	static String problem(List<String> entries) {
		for (String entry : entries) {
			boolean tag = entry.startsWith("#");
			Identifier id = Identifier.tryParse(tag ? entry.substring(1) : entry);
			if (id == null) return "\"" + entry + "\" is not a block id or a #tag";
			if (tag ? BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, id)).isEmpty() : !BuiltInRegistries.BLOCK.containsKey(id)) {
				return "There is no block " + (tag ? "tag " : "") + "called " + entry;
			}
		}
		return null;
	}
}
