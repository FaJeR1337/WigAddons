package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * /wig scan: one snapshot of what is around the mob you are looking at (or the nearest named thing), as a few readable lines in chat and the
 * whole text on the clipboard, with the spacing of the head-wearing armor stands: for working out how a segmented mob is built.
 */
public final class ScanDebug {
	private static final double AREA = 6.0;
	private static final int MAX_LINES = 18;

	private ScanDebug() {
	}

	public static int run() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return 0;
		}
		Entity target = mc.crosshairPickEntity;
		if (target == null) {
			double best = 20 * 20;
			for (Entity e : mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(20))) {
				if (e != mc.player && !(e instanceof Player) && e.hasCustomName() && mc.player.distanceToSqr(e) < best) {
					best = mc.player.distanceToSqr(e);
					target = e;
				}
			}
		}
		if (target == null) {
			Chat.error("Look at the mob (or stand near a named one) and try again.");
			return 0;
		}
		List<Entity> near = new ArrayList<>();
		for (Entity e : mc.level.getEntities((Entity) null, target.getBoundingBox().inflate(AREA))) {
			if (e == mc.player || e instanceof Player && !e.hasCustomName() && e != target) {
				continue;
			}
			String type = typeOf(e);
			if (type.equals("item") || type.equals("experience_orb")) {
				continue;
			}
			near.add(e);
		}
		final Entity centre = target;
		near.sort(Comparator.comparingDouble(e -> e.distanceTo(centre)));
		StringBuilder text = new StringBuilder("Looking at: " + describe(target, target) + "\n");
		Chat.info("Looking at: " + describe(target, target));
		int shown = 0;
		for (Entity e : near) {
			if (e == target) {
				continue;
			}
			String line = describe(e, target);
			text.append(line).append('\n');
			if (shown++ < MAX_LINES) {
				Chat.info(line);
			}
		}
		if (shown > MAX_LINES) {
			Chat.info("... and " + (shown - MAX_LINES) + " more (all of them are on the clipboard).");
		}
		// the head-wearing stands: how far apart they are, and from the target
		List<ArmorStand> heads = new ArrayList<>();
		for (Entity e : near) {
			if (e instanceof ArmorStand s && !s.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
				heads.add(s);
			}
		}
		StringBuilder spacing = new StringBuilder("Head stands: " + heads.size() + ". Each one's nearest other head stand:");
		for (ArmorStand s : heads) {
			double nearest = Double.MAX_VALUE;
			for (ArmorStand other : heads) {
				if (other != s) {
					nearest = Math.min(nearest, s.distanceTo(other));
				}
			}
			spacing.append(nearest == Double.MAX_VALUE ? " -" : String.format(" %.2f", nearest));
		}
		double toNearest = Double.MAX_VALUE;
		for (ArmorStand s : heads) {
			toNearest = Math.min(toNearest, s.distanceTo(target));
		}
		spacing.append(heads.isEmpty() ? "" : String.format(". Nearest to the target: %.2f", toNearest));
		Chat.info(spacing.toString());
		text.append(spacing).append('\n');
		mc.keyboardHandler.setClipboard(text.toString());
		Chat.info("Copied to the clipboard: paste it where you want to send it.");
		return 1;
	}

	private static String typeOf(Entity e) {
		return e.getType().builtInRegistryHolder().key().identifier().getPath();
	}

	private static String item(ItemStack stack) {
		return stack.isEmpty() ? "-" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	/** One line: id, type, the distance to the target, invisible or not, the name and the items held or worn. */
	private static String describe(Entity e, Entity target) {
		StringBuilder out = new StringBuilder();
		out.append('#').append(e.getId()).append(' ').append(typeOf(e)).append(String.format(" d=%.1f", e.distanceTo(target)));
		if (e.isInvisible()) {
			out.append(" INVISIBLE");
		}
		if (e.hasCustomName() && e.getCustomName() != null) {
			out.append(" name=\"").append(e.getCustomName().getString()).append('"');
		}
		if (e instanceof ArmorStand s) {
			out.append(" head=").append(item(s.getItemBySlot(EquipmentSlot.HEAD)));
			out.append(" hand=").append(item(s.getItemBySlot(EquipmentSlot.MAINHAND)));
		} else if (e instanceof net.minecraft.world.entity.Display.ItemDisplay display) {
			out.append(" shows=").append(item(display.getSlot(0).get()));
		} else if (e instanceof LivingEntity living && living.isBaby()) {
			out.append(" baby");
		}
		return out.toString();
	}
}
