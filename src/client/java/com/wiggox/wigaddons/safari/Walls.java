package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Highlights a fixed set of breakable walls in Critter Safari, in light
 * blue, until each one is broken (turns to air). Uses the same periodic
 * scan + grace period + chat-triggered rescan pattern as FloorDrops/Mounds,
 * rather than checking world state every rendered frame.
 */
public final class Walls {

	private static final String MOD_ID = "sparklingsafari";

	// The known wall block positions to highlight until broken.
	private static final List<BlockPos> WALL_POSITIONS = List.of(
			new BlockPos(-96, 40, 17),
			new BlockPos(-95, 40, 42),
			new BlockPos(-126, 39, 74),
			new BlockPos(-113, 39, 87),
			new BlockPos(-70, 39, 68)
	);

	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final long HOLD_MILLIS = 1_500;

	// Delay between a wall-destroyed chat message and the rescan it
	// triggers, so the block has a moment to actually turn to air first.
	private static final int DESTROYED_RESCAN_DELAY_TICKS = 2;
	private static int pendingDestroyedRescanTicks;

	// Confirmed-still-standing walls, keyed by position -> last confirmed time.
	private static final Map<BlockPos, Long> confirmed = new HashMap<>();
	private static int ticks;
	private static volatile boolean enabled = ModConfig.INSTANCE.wallsEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	private Walls() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		LevelRenderEvents.BEFORE_GIZMOS.register(Walls::render);

		// Hypixel announces a wall's destruction in chat - rescan shortly
		// after to refresh the boxes instead of waiting out the normal
		// periodic scan.
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!enabled) {
				return;
			}
			if (message.getString().contains("You destroyed the wall! Maybe something was hiding behind it...")) {
				pendingDestroyedRescanTicks = DESTROYED_RESCAN_DELAY_TICKS;
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("walls").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		if (!enabled) {
			confirmed.clear();
		}
		ModConfig.INSTANCE.wallsEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Wall highlighting: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	private static void tick() {
		if (!enabled) {
			return;
		}

		if (pendingDestroyedRescanTicks > 0) {
			pendingDestroyedRescanTicks--;
			if (pendingDestroyedRescanTicks == 0) {
				scanForWalls(true);
			}
		}

		if (++ticks < SCAN_INTERVAL_TICKS) {
			return;
		}
		ticks = 0;

		scanForWalls(false);
	}

	/**
	 * @param immediateRemoval if true, any previously-confirmed wall not
	 *                         still standing is dropped right away (used
	 *                         after a destruction is confirmed via chat)
	 *                         instead of waiting out the normal grace period
	 *                         (used for the routine periodic scan).
	 */
	private static void scanForWalls(boolean immediateRemoval) {
		if (!SparklingSafariClient.isInTargetArea()) {
			confirmed.clear();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		if (level == null || client.player == null) {
			return;
		}

		Quadrants.Quadrant playerQuadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (playerQuadrant == null) {
			confirmed.clear();
			return;
		}

		long now = System.currentTimeMillis();
		for (BlockPos pos : WALL_POSITIONS) {
			if (Quadrants.of(pos.getX(), pos.getZ()) != playerQuadrant) {
				continue;
			}
			if (!level.getBlockState(pos).isAir()) {
				confirmed.put(pos, now);
			} else if (immediateRemoval) {
				confirmed.remove(pos);
			}
		}

		if (!immediateRemoval) {
			confirmed.values().removeIf(seen -> now - seen > HOLD_MILLIS);
		}
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 128.0f;
	private static final int COLOR = 0xB866BFFF;

	private static void render(LevelRenderContext context) {
		if (!enabled || confirmed.isEmpty()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		Vec3 eye = client.player.getEyePosition();
		try {
			for (BlockPos pos : confirmed.keySet()) {
				if (Vec3.atCenterOf(pos).distanceToSqr(eye) > MAX_DISTANCE * MAX_DISTANCE) {
					continue;
				}
				Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 3.0f)).setAlwaysOnTop();
			}
		} catch (IllegalStateException e) {
			// no gizmo collector at this point of the frame
		}
	}
}
