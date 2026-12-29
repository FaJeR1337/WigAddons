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
	/** How far to the side of the mob its name tag stand may be (a moving mob's tag lags a little behind). */
	private static final double NAME_TAG_REACH = 0.8;
	private static final int SCAN_TICKS = 4;

	private static int ticks;
	/** The mobs found by the last scan, by entity id. */
	private static final Map<Integer, WigConfig.MobHighlightEntry> found = new HashMap<>();
	/** The found mobs that the player can see right now (no block in the way); updated every tick. */
	private static final java.util.Set<Integer> visible = new java.util.HashSet<>();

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

	private static final java.util.regex.Pattern PET_NAME = java.util.regex.Pattern.compile("^\\s*\\[Lv\\s*\\d+\\]\\s+\\S+'s\\s");

	/** Whether an armor stand name is a pet's: the level, then the owner's name with 's ("[Lv100] Wiggox's Wolf"). */
	static boolean isPetName(String name) {
		return name != null && PET_NAME.matcher(name).find();
	}

	/** A colour kept as #rrggbb as an opaque ARGB number. */
	static int colour(String hex) {
		try {
			return 0xFF000000 | Integer.parseInt(hex.trim().replace("#", ""), 16);
		} catch (RuntimeException e) {
			return 0xFFFF5555;
		}
	}

	/** The first listed mob that has its word in the name, or null. */
	static WigConfig.MobHighlightEntry match(String name, List<WigConfig.MobHighlightEntry> mobs) {
		if (name == null) {
			return null;
		}
		String lower = name.toLowerCase(Locale.ROOT);
		for (WigConfig.MobHighlightEntry mob : mobs) {
			if (mob.name != null && !mob.name.isBlank() && lower.contains(mob.name.trim().toLowerCase(Locale.ROOT))) {
				return mob;
			}
		}
		return null;
	}

	private static void tick(Minecraft mc) {
		WigConfig config = WigState.config;
		if (!config.mobHighlightOn || mc.level == null || mc.player == null || config.mobHighlightMobs.isEmpty()) {
			found.clear();
			visible.clear();
			return;
		}
		visible.clear();
		for (Integer id : found.keySet()) {
			Entity seen = mc.level.getEntity(id);
			if (seen != null && mc.player.hasLineOfSight(seen)) {
				visible.add(id);
			}
		}
		if (++ticks < SCAN_TICKS) {
			return;
		}
		ticks = 0;
		List<WigConfig.MobHighlightEntry> mobs = new ArrayList<>(config.mobHighlightMobs);
		double range = config.mobHighlightRange;
		List<Entity> around = mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(range));
		found.clear();
		for (Entity entity : around) {
			if (entity == mc.player || !entity.isAlive()) {
				continue;
			}
			if (entity instanceof ArmorStand stand) {
				// a name tag stand floating over a mob: the mob under it is the one to box
				String standName = entity.hasCustomName() && entity.getCustomName() != null ? entity.getCustomName().getString() : null;
				// a pet ("[Lv100] Name's Wolf") is not a mob to highlight
				WigConfig.MobHighlightEntry tagged = standName != null && !isPetName(standName) ? match(standName, mobs) : null;
				if (tagged != null && !stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
					// a stand wearing a head is the mob itself (the segments of a worm), not a label over one
					found.put(entity.getId(), tagged);
				} else if (tagged != null) {
					Entity body = null;
					double best = Double.MAX_VALUE;
					for (Entity other : around) {
						if (!(other instanceof LivingEntity) || other instanceof ArmorStand || other == mc.player) {
							continue;
						}
						double flat = Math.hypot(other.getX() - entity.getX(), other.getZ() - entity.getZ());
						double above = entity.getY() - other.getY();
						// right above this mob: from its feet up to a little over its head (the tag of a tall mob floats higher)
						if (flat < NAME_TAG_REACH && above > -0.2 && above < other.getBbHeight() + 1.5 && flat < best) {
							best = flat;
							body = other;
						}
					}
					if (body != null) {
						found.put(body.getId(), tagged);
						addSegments(body, tagged, around);
						if (body.isInvisible()) {
							found.remove(body.getId()); // an invisible hitbox is never shown: its visible parts, if any, carry the highlight
						}
					}
				}
				continue;
			}
			if (!(entity instanceof LivingEntity)) {
				continue;
			}
			// a player NPC has no custom name: its name is the profile's
			String own = entity.hasCustomName() && entity.getCustomName() != null ? entity.getCustomName().getString()
				: entity instanceof Player player ? player.getGameProfile().name().trim() : "";
			WigConfig.MobHighlightEntry hit = match(own, mobs);
			if (hit != null) {
				found.put(entity.getId(), hit);
				addSegments(entity, hit, around);
				if (entity.isInvisible()) {
					found.remove(entity.getId());
				}
			}
		}
	}

	/** The furthest a chain of segments may reach from the mob. */
	private static final double SEGMENT_REACH = 20.0;
	/** How close the next segment has to be to the one before it for it to be part of the chain (the segments of a water snake are 0.03 apart). */
	private static final double SEGMENT_LINK = 0.5;
	/** How close the first segment has to be to the invisible mob: its hitbox parts sit a little away from the visible ones. */
	private static final double BODY_LINK = 3.0;
	/** How far from an invisible mob an item display that shows it may be. */
	private static final double DISPLAY_REACH = 2.5;

	/**
	 * A segmented mob (a worm) is an invisible mob that holds the name and the hitbox, with armor stands wearing heads for the body
	 * (or an item display showing one): those are what is to be seen, so they get the highlight too, and the invisible mob itself is then
	 * left out (true when parts were found). The stands are taken as a chain: one only counts when it is within {@link #BODY_LINK}
	 * blocks of the mob or within {@link #SEGMENT_LINK} of a segment already in the chain, so stray stands that are not part of it are left out. Pets and named stands that are not parts are left out.
	 */
	private static boolean addSegments(Entity body, WigConfig.MobHighlightEntry hit, List<Entity> around) {
		if (!body.isInvisible()) {
			return false;
		}
		boolean any = false;
		List<Entity> candidates = new ArrayList<>();
		for (Entity other : around) {
			// a mob shown by an item display (a rat: an invisible zombie, with a head shown in its place) has it right on top of the hitbox
			if (other instanceof net.minecraft.world.entity.Display.ItemDisplay display && other.distanceTo(body) <= DISPLAY_REACH
				&& !display.getSlot(0).get().isEmpty()) {
				found.putIfAbsent(other.getId(), hit);
				any = true;
				continue;
			}
			if (!(other instanceof ArmorStand stand) || other.distanceTo(body) > SEGMENT_REACH) {
				continue;
			}
			// worn on the head: pets carry theirs in the hand, and are not parts of a mob
			boolean wearing = !stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty();
			if (wearing && !(stand.hasCustomName() && stand.getCustomName() != null && isPetName(stand.getCustomName().getString()))) {
				candidates.add(other);
			}
		}
		// the chain: the mob, then every stand close to one already in it, until no more join
		List<Entity> chain = new ArrayList<>();
		chain.add(body);
		boolean grew = true;
		while (grew) {
			grew = false;
			for (java.util.Iterator<Entity> it = candidates.iterator(); it.hasNext();) {
				Entity next = it.next();
				for (Entity link : chain) {
					if (next.distanceTo(link) <= (link == body ? BODY_LINK : SEGMENT_LINK)) {
						chain.add(next);
						it.remove();
						found.putIfAbsent(next.getId(), hit);
						any = true;
						grew = true;
						break;
					}
				}
			}
		}
		return any;
	}

	/** The colour (ARGB) of the game's own glow outline for this entity, or 0 when it should not get one. */
	public static int glowColour(Entity entity) {
		int safari = com.wiggox.wigaddons.safari.SafariGlow.colour(entity);
		if (safari != 0) {
			return safari;
		}
		WigConfig config = WigState.config;
		if (!config.mobHighlightOn || !config.mobHighlightFill || found.isEmpty()) {
			return 0;
		}
		WigConfig.MobHighlightEntry mob = found.get(entity.getId());
		// the game's glow is always seen through walls: without ESP it is only switched on while the mob is in view
		return mob != null && (mob.esp || visible.contains(entity.getId())) ? colour(mob.color) : 0;
	}

	private static void draw() {
		WigConfig config = WigState.config;
		Minecraft mc = Minecraft.getInstance();
		if (!config.mobHighlightOn || mc.level == null || found.isEmpty()) {
			return;
		}
		for (Map.Entry<Integer, WigConfig.MobHighlightEntry> hit : found.entrySet()) {
			Entity entity = mc.level.getEntity(hit.getKey());
			if (entity == null || !entity.isAlive()) {
				continue;
			}
			WigConfig.MobHighlightEntry mob = hit.getValue();
			if (glowColour(entity) != 0) {
				continue; // the game draws a real glow outline on this one
			}
			int rgb = colour(mob.color) & 0xFFFFFF;
			// an item display has next to no hitbox of its own: a box the size of a head around where it is shown
			AABB box = entity instanceof net.minecraft.world.entity.Display
				? AABB.ofSize(entity.position().add(0, 0.25, 0), 0.7, 0.7, 0.7)
				: entity.getBoundingBox().inflate(0.08);
			var gizmo = Gizmos.cuboid(box, GizmoStyle.stroke(0xFF000000 | rgb, 2.5F));
			if (mob.esp) {
				gizmo.setAlwaysOnTop();
			}
		}
	}
}
