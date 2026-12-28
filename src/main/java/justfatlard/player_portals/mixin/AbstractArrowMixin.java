package justfatlard.player_portals.mixin;

import justfatlard.player_portals.PortalArrows;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where a portal arrow flies and lands; see {@link PortalArrows}. */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {

	/** Before it moves, as a lit portal in its way would carry it off within the same step. */
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void playerPortals$flying(CallbackInfo ci) {
		if (PortalArrows.flying((AbstractArrow) (Object) this)) ci.cancel();
	}

	@Inject(method = "onHitBlock", at = @At("HEAD"), cancellable = true)
	private void playerPortals$struck(BlockHitResult hit, CallbackInfo ci) {
		if (PortalArrows.struck((AbstractArrow) (Object) this, hit)) ci.cancel();
	}
}
