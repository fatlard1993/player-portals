package justfatlard.player_portals;

import java.util.function.Consumer;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * An arrow that opens a portal where it lands, fired as the game's own arrow marked with
 * {@link PortalArrows#TAG}: the game's, so every client draws it and every bow and crossbow fires it.
 *
 * <p>Only a player's opens anything, as a pair belongs to whoever shot it. From a dispenser or a
 * skeleton it is an arrow that lands, a portal arrow still, to be picked up and shot.
 */
public class PortalArrowItem extends ArrowItem {
	public PortalArrowItem(Properties properties) {
		super(properties);
	}

	@Override
	public AbstractArrow createArrow(Level level, ItemStack itemStack, LivingEntity owner, @Nullable ItemStack firedFromWeapon) {
		Arrow arrow = new Arrow(level, owner, itemStack.copyWithCount(1), firedFromWeapon);
		if (owner instanceof ServerPlayer player) PortalArrows.charge(arrow, player);
		return arrow;
	}

	@Override
	public Projectile asProjectile(Level level, Position position, ItemStack itemStack, Direction direction) {
		Arrow arrow = new Arrow(level, position.x(), position.y(), position.z(), itemStack.copyWithCount(1), null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		return arrow;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("player-portals-justfatlard.arrow.hint").withStyle(net.minecraft.ChatFormatting.GRAY));
	}
}
