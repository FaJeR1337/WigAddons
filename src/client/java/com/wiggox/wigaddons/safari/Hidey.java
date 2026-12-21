package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Finds "Hidey" - a fake player/NPC-style entity with the fixed profile
 * name "Hideyho" (note: the real name has a trailing space, "Hideyho ",
 * hence the trim() below - its UUID is randomized on every spawn, so name
 * is the only stable identifier) - only active in the Haunted quadrant,
 * since Hideyho is a Haunted-biome critter, drawing a see-through-walls
 * line from the player's crosshair out to it.
 *
 * Tried three other approaches first, all dead ends: vanilla's Glowing flag/
 * effect (real Player-type entities appear excluded from the outline render
 * entirely, confirmed via extensive testing), a plain wireframe box
 * (technically worked but wanted silhouette instead), and AzureAaron's
 * "renderchest" library used by Skyblocker for custom glow colors (turned
 * out not to be a standalone dependency - the package doesn't exist even
 * after adding every repo/dependency Skyblocker's own real build.gradle
 * declares, meaning it's most likely embedded directly in Skyblocker's own
 * codebase rather than published separately). The crosshair-line technique
 * is confirmed used by a real mod (SkyHanni) for this same purpose, and
 * reuses the same proven line-drawing pipeline as FloorDrops/Mounds/Walls.
 */
public final class Hidey {

	private static final String MOD_ID = "sparklingsafari";
	private static final String HIDEY_NAME = "Hideyho";

	private static volatile boolean enabled = ModConfig.INSTANCE.hideyEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	private Hidey() {
	}

	public static void init() {
		LevelRenderEvents.BEFORE_GIZMOS.register(Hidey::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("hidey")
								.executes(context -> {
									toggle(context.getSource());
									return 1;
								})
								.then(ClientCommands.literal("debug").executes(context -> {
									debugPrintNearbyPlayers(context.getSource());
									return 1;
								})))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		ModConfig.INSTANCE.hideyEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Hidey highlighting: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 64.0f;
	// Dark purple.
	private static final int COLOR = 0xD9AA00AA;
	// How far in front of the camera the line starts from.
	private static final float CROSSHAIR_DISTANCE = 3.0f;

	private static void render(LevelRenderContext context) {
		if (!enabled) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null || !SparklingSafariClient.isInTargetArea()) {
			return;
		}

		Quadrants.Quadrant quadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (quadrant != Quadrants.Quadrant.HAUNTED) {
			return;
		}

		AbstractClientPlayer hidey = null;
		for (AbstractClientPlayer player : client.level.players()) {
			if (HIDEY_NAME.equalsIgnoreCase(player.getGameProfile().name().trim())) {
				hidey = player;
				break;
			}
		}
		if (hidey == null) {
			return;
		}

		Vec3 targetPoint = hidey.getBoundingBox().getCenter();
		Vec3 eye = client.player.getEyePosition();
		if (targetPoint.distanceToSqr(eye) > MAX_DISTANCE * MAX_DISTANCE) {
			return;
		}

		// A point a short distance in front of the camera, roughly where the crosshair sits: the line starts here, not on the eye itself
		Vec3 crosshairPoint = eye.add(client.player.getViewVector(1.0f).scale(CROSSHAIR_DISTANCE));
		double distance = targetPoint.distanceTo(eye);
		try {
			// a line of small cubes: thin line gizmos are unreliable, cuboids always draw
			int steps = (int) Math.min(80, Math.max(2, Math.round(crosshairPoint.distanceTo(targetPoint) / 0.4)));
			for (int i = 1; i < steps; i++) {
				Vec3 at = crosshairPoint.lerp(targetPoint, i / (double) steps);
				Gizmos.cuboid(new net.minecraft.world.phys.AABB(at.x - 0.03, at.y - 0.03, at.z - 0.03, at.x + 0.03, at.y + 0.03, at.z + 0.03),
					GizmoStyle.strokeAndFill(COLOR, 2.0F, COLOR)).setAlwaysOnTop();
			}
			var box = hidey.getBoundingBox();
			if (ModConfig.INSTANCE.hideyGlowEnabled) {
				// a glow: a filled box around it that pulses (the game's own outline glow does not draw on player-type entities)
				double pulse = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 250.0);
				int fillAlpha = 0x30 + (int) Math.round(pulse * 0x50);
				int fill = (fillAlpha << 24) | 0xFF55FF;
				int stroke = (0xB0 + (int) Math.round(pulse * 0x4F) << 24) | 0xFF55FF;
				Gizmos.cuboid(box.inflate(0.08), GizmoStyle.strokeAndFill(stroke, 3.0F, fill)).setAlwaysOnTop();
			}
			Gizmos.billboardText("Hideyho \u00a77" + Math.round(distance) + "m", new Vec3(box.getCenter().x, box.maxY + 0.4, box.getCenter().z),
				TextGizmo.Style.forColorAndCentered(0xFFAA00AA).withScale(0.6F)).setAlwaysOnTop();
		} catch (IllegalStateException e) {
			// no gizmo collector at this point of the frame
		}
	}

	// --- Debug tool ---

	private static final double SEARCH_RADIUS = 10.0;

	private static void debugPrintNearbyPlayers(FabricClientCommandSource source) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) {
			return;
		}

		var searchArea = client.player.getBoundingBox().inflate(SEARCH_RADIUS);
		var nearby = client.level.getEntities(client.player, searchArea, entity -> true);

		int found = 0;
		for (Entity entity : nearby) {
			if (!(entity instanceof AbstractClientPlayer player)) {
				continue;
			}

			found++;
			source.sendFeedback(Component.literal("Player-type entity at " + entity.blockPosition() + ":")
					.withStyle(ChatFormatting.YELLOW));
			source.sendFeedback(Component.literal("  name: " + player.getGameProfile().name())
					.withStyle(ChatFormatting.GRAY));
			source.sendFeedback(Component.literal("  id: " + player.getGameProfile().id())
					.withStyle(ChatFormatting.GRAY));
		}

		if (found == 0) {
			source.sendFeedback(Component.literal("No nearby player-type entities found.")
					.withStyle(ChatFormatting.RED));
		}
	}
}
