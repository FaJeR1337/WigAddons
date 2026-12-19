package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds floor drops in Critter Safari and draws a see-through-walls
 * wireframe box around each one.
 *
 * <p>Detection: Hypixel marks a floor drop with exactly 3 string item
 * displays sitting at one block position (confirmed against a real working
 * mod's source) - that count of 3 is what actually identifies one, since
 * single/scattered string item displays can just be scenery. Scans once a
 * second as a baseline. Hypixel also sends "FLOOR DROP!" in chat the moment
 * you pick one up, which triggers an immediate scan (after a short delay) that
 * clears the highlight right away instead of waiting out the normal grace period.
 * A drop's highlight is also cleared the instant its block is hit (mined),
 * ahead of either of those.
 *
 * <p>Rendering: this Minecraft version replaced the old RenderType/depth-test
 * toggling approach with an explicit RenderPipeline model. Every vanilla line
 * type is depth-tested (so a box drawn with one would vanish behind the wall
 * you're trying to find), so this registers its own pipeline - the vanilla
 * lines one with the depth test forced to always-pass - confirmed against
 * the same real reference implementation as the detection logic above.
 */
public final class FloorDrops {

	private static final String MOD_ID = "sparklingsafari";

	// Runtime toggle, flipped via /sparkling floor. Persisted in ModConfig.
	private static volatile boolean enabled = ModConfig.INSTANCE.floorDropsEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	// --- Detection ---

	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final int STRING_DISPLAYS = 3;
	private static final long HOLD_MILLIS = 1_500;

	// Delay between the "FLOOR DROP!" chat message and the immediate rescan
	// it triggers, so the displays have a moment to actually despawn first.
	private static final int PICKUP_RESCAN_DELAY_TICKS = 7;

	private static final Map<BlockPos, Long> confirmed = new HashMap<>();
	private static int ticks;
	private static int pendingPickupRescanTicks;

	private FloorDrops() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		LevelRenderEvents.BEFORE_GIZMOS.register(FloorDrops::render);

		// Hypixel sends "FLOOR DROP!" in chat the moment you pick one up -
		// use that to clear its highlight shortly after instead of waiting
		// out the normal grace period below. Also resets the regular
		// periodic scan counter, so it can't fire in the gap between this
		// message and the immediate-removal rescan below and re-confirm the
		// drop (from stale entity data) right before it's actually removed,
		// making it flicker back on.
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (enabled && message.getString().contains("FLOOR DROP!")) {
				pendingPickupRescanTicks = PICKUP_RESCAN_DELAY_TICKS;
				ticks = 0;
			}
		});

		// Clear a drop's highlight the instant its block is hit, rather than
		// waiting for pickup confirmation or the next scheduled scan.
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (enabled) {
				confirmed.remove(pos);
			}
			return InteractionResult.PASS;
		});
	}

	/** Flips the feature on/off, clearing any currently-known drops. Returns the new state. */
	public static boolean toggle() {
		enabled = !enabled;
		confirmed.clear();
		ModConfig.INSTANCE.floorDropsEnabled = enabled;
		ModConfig.INSTANCE.save();
		return enabled;
	}

	private static void tick() {
		if (!enabled) {
			return;
		}

		if (pendingPickupRescanTicks > 0) {
			pendingPickupRescanTicks--;
			if (pendingPickupRescanTicks == 0) {
				scanForFloorDrops(true);
			}
		}

		if (++ticks < SCAN_INTERVAL_TICKS) {
			return;
		}
		ticks = 0;

		scanForFloorDrops(false);
	}

	/**
	 * @param immediateRemoval if true, any previously-confirmed position not
	 *                         seen in this scan is dropped right away (used
	 *                         after a pickup is confirmed via chat) instead
	 *                         of waiting out the normal grace period (used
	 *                         for the routine once-a-second scan, so a
	 *                         display that's briefly out of view for one
	 *                         scan doesn't make the highlight flicker).
	 */
	private static void scanForFloorDrops(boolean immediateRemoval) {
		if (!SparklingSafariClient.isInTargetArea()) {
			confirmed.clear();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null) {
			return;
		}

		Quadrants.Quadrant playerQuadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (playerQuadrant == null) {
			// In the gap between quadrants - nothing to scope the scan to.
			confirmed.clear();
			return;
		}

		Map<BlockPos, Integer> strings = new HashMap<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof Display.ItemDisplay display)) {
				continue;
			}
			if (!isString(display)) {
				continue;
			}
			BlockPos pos = entity.blockPosition();
			if (Quadrants.of(pos.getX(), pos.getZ()) != playerQuadrant) {
				continue;
			}
			strings.merge(pos, 1, Integer::sum);
		}

		long now = System.currentTimeMillis();
		for (Map.Entry<BlockPos, Integer> entry : strings.entrySet()) {
			if (entry.getValue() == STRING_DISPLAYS) {
				confirmed.put(entry.getKey(), now);
			}
		}

		if (immediateRemoval) {
			confirmed.keySet().removeIf(pos -> {
				Integer count = strings.get(pos);
				return count == null || count < STRING_DISPLAYS;
			});
		} else {
			confirmed.values().removeIf(seen -> now - seen > HOLD_MILLIS);
		}
	}

	private static boolean isString(Display.ItemDisplay display) {
		Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
		if (state == null) {
			return false;
		}
		ItemStack stack = state.itemStack();
		return !stack.isEmpty() && stack.getItem().equals(Items.STRING);
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 64.0f;
	private static final int COLOR = 0xB84CFF4C;

	private static void render(LevelRenderContext context) {
		if (!enabled) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		Vec3 eye = client.player.getEyePosition();
		try {
			for (BlockPos pos : positions()) {
				if (Vec3.atCenterOf(pos).distanceToSqr(eye) > MAX_DISTANCE * MAX_DISTANCE) {
					continue;
				}
				Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 3.0f)).setAlwaysOnTop();
			}
		} catch (IllegalStateException e) {
			// no gizmo collector at this point of the frame
		}
	}

	/** The floor drop block positions currently known. */
	public static List<BlockPos> positions() {
		return new ArrayList<>(confirmed.keySet());
	}
}
