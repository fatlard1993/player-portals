package justfatlard.player_portals;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.mojang.math.Transformation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * One portal a portal arrow opened: where it stands, whose it is, where it leads and how long it
 * has. Known only to the running server. What a player sees is a display entity that is never
 * written to disk, so however the server stops, there is nothing of it to clean up.
 */
final class OpenPortal {
	private static final Identifier MODEL = Identifier.fromNamespaceAndPath(Main.MOD_ID, "open_portal");
	/** Clear of the wall it lies on, so the two do not fight over the same pixels. */
	private static final double PROUD = 0.03;
	private static final int GROW_TICKS = 5;
	/** How long before it closes a portal starts to gutter. */
	private static final int GUTTER_TICKS = 100;
	static final int LASTS = -1;

	final Opening opening;
	final UUID owner;
	int argb;
	/** Ticks until it closes, or {@link #LASTS}. */
	int left;
	/** Where it leads: another of these, or a frame, or neither while it waits. Never both. */
	OpenPortal partner;
	PortalAnchor frame;
	/** Whoever came out of here and has not stepped clear, by id: they are not sent straight back. */
	final Set<UUID> arrived = new HashSet<>();

	private Display.ItemDisplay display;
	private int age;
	private boolean lit;

	OpenPortal(Opening opening, UUID owner, int argb) {
		this.opening = opening;
		this.owner = owner;
		this.argb = argb;
	}

	boolean leads() {
		return partner != null || frame != null;
	}

	ServerLevel level() {
		return opening.level();
	}

	/** Keep what is seen in step: put it back when its chunk returns, and gutter near the end. */
	void draw() {
		age++;
		if (!opening.isLoaded()) return;
		if (display == null || display.isRemoved()) {
			display = new Unsaved(level());
			Vec3 at = opening.centre().add(opening.normal().scale(PROUD));
			display.setPos(at.x, at.y, at.z);
			display.setItemTransform(ItemDisplayContext.NONE);
			display.setBrightnessOverride(Brightness.FULL_BRIGHT);
			display.setTransformation(transformation(age > 1 ? 1 : 0.05F));
			colour();
			level().addFreshEntity(display);
		} else if (age == 2) {
			display.setTransformationInterpolationDelay(0);
			display.setTransformationInterpolationDuration(GROW_TICKS);
			display.setTransformation(transformation(1));
		}
		if (shining() != lit) colour();
		if (age % 5 == 0 && leads()) {
			Vec3 at = opening.centre().add(opening.normal().scale(0.2));
			level().sendParticles(ParticleTypes.PORTAL, at.x, at.y - 0.3, at.z, 2, 0.25, 0.3, 0.25, 0.3);
		}
	}

	private boolean shining() {
		return leads() && (left == LASTS || left > GUTTER_TICKS || left / 5 % 2 == 0);
	}

	/** The rim wears the pair's colour from the first shot; the middle is dark until it leads somewhere. */
	void colour() {
		lit = shining();
		if (display == null) return;
		ItemStack drawn = new ItemStack(Main.PORTAL_ARROW);
		drawn.set(DataComponents.ITEM_MODEL, MODEL);
		drawn.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(),
			List.of(argb, lit ? argb : PortalColors.UNPAIRED)));
		display.setItemStack(drawn);
	}

	/** The model faces south and stands up; this turns it to face out of its wall and lie along it. */
	private Transformation transformation(float scale) {
		Matrix3f turned = new Matrix3f(opening.across().toVector3f(), opening.along().toVector3f(), opening.normal().toVector3f());
		return new Transformation(null, new Quaternionf().setFromNormalized(turned), new Vector3f(scale), null);
	}

	void erase() {
		if (display != null) display.discard();
		display = null;
	}

	private static final class Unsaved extends Display.ItemDisplay {
		Unsaved(Level level) {
			super(EntityTypes.ITEM_DISPLAY, level);
		}

		@Override
		public boolean shouldBeSaved() {
			return false;
		}
	}
}
