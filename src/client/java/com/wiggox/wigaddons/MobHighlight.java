package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Boxes the mobs whose name has one of the listed words in it, in a colour of your choice, through walls with ESP on. The name is the one over the
 * mob (a name tag stand floating above it counts for the mob under it) or the mob's own kind, so "zombie" finds every zombie.
 */
public final class MobHighlight {
	private static final double NAME_TAG_REACH = 1.6;
	private static final int SCAN_TICKS = 4;

	private static int ticks;
	/** The mobs found by the last scan, by entity id. */
	private static final Map<Integer, Integer> found = new HashMap<>();

	private MobHighlight() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(MobHighlight::tick);
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
			try {
				draw();
			} catch (IllegalStateException e) {
				// no gizmo collector at this point of the frame
			}
		});
	}

	/** The colour in the settings (#rrggbb) as an opaque ARGB number. */
	static int colour() {
		try {
			String digits = WigState.config.mobHighlightColor.trim().replace("#", "");
			return 0xFF000000 | Integer.parseInt(digits, 16);
		} catch (RuntimeException e) {
			return 0xFFFF5555;
		}
	}

	/** Whether a name has one of the words in it, ignoring capitals. */
	static boolean matches(String name, List<String> words) {
		if (name == null) {
			return false;
		}
		String lower = name.toLowerCase(Locale.ROOT);
		for (String word : words) {
			if (word != null && !word.isBlank() && lower.contains(word.trim().toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	private static void tick(Minecraft mc) {
		WigConfig config = WigState.config;
		if (!config.mobHighlightOn || mc.level == null || mc.player == null || config.mobHighlightNames.isEmpty()) {
			found.clear();
			return;
		}
		if (++ticks < SCAN_TICKS) {
			return;
		}
		ticks = 0;
		List<String> words = new ArrayList<>(config.mobHighlightNames);
		double range = config.mobHighlightRange;
		List<Entity> around = mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(range));
		found.clear();
		for (Entity entity : around) {
			if (entity == mc.player || !entity.isAlive()) {
				continue;
			}
			if (entity instanceof ArmorStand) {
				// a name tag stand floating over a mob: the mob under it is the one to box
				if (entity.hasCustomName() && entity.getCustomName() != null && matches(entity.getCustomName().getString(), words)) {
					Entity body = null;
					double best = Double.MAX_VALUE;
					for (Entity other : around) {
						if (!(other instanceof LivingEntity) || other instanceof ArmorStand || other instanceof Player) {
							continue;
						}
						double flat = Math.hypot(other.getX() - entity.getX(), other.getZ() - entity.getZ());
						double above = entity.getY() - other.getY();
						if (flat < NAME_TAG_REACH && above > -0.5 && above < 4.0 && flat < best) {
							best = flat;
							body = other;
						}
					}
					if (body != null) {
						found.put(body.getId(), body.getId());
					}
				}
				continue;
			}
			if (!(entity instanceof LivingEntity)) {
				continue;
			}
			String own = entity.hasCustomName() && entity.getCustomName() != null ? entity.getCustomName().getString() : "";
			if (matches(own, words) || matches(entity.getType().getDescription().getString(), words)) {
				found.put(entity.getId(), entity.getId());
			}
		}
	}

	private static void draw() {
		WigConfig config = WigState.config;
		Minecraft mc = Minecraft.getInstance();
		if (!config.mobHighlightOn || mc.level == null || found.isEmpty()) {
			return;
		}
		int colour = colour();
		int fill = (0x38 << 24) | (colour & 0xFFFFFF);
		for (int id : found.values()) {
			Entity entity = mc.level.getEntity(id);
			if (entity == null || !entity.isAlive()) {
				continue;
			}
			AABB box = entity.getBoundingBox().inflate(0.05);
			var gizmo = config.mobHighlightFill ? Gizmos.cuboid(box, GizmoStyle.strokeAndFill(colour, 2.5F, fill)) : Gizmos.cuboid(box, GizmoStyle.stroke(colour, 2.5F));
			if (config.mobHighlightEsp) {
				gizmo.setAlwaysOnTop();
			}
		}
	}
}
