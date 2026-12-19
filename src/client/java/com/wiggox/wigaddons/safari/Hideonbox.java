package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Finds "Hideonbox" - critters (Hideonwall in Haunted, Hideonfloor in
 * Forest) disguised as a shulker box - a real Shulker mob entity (closed up,
 * looking box-like), dyed purple in Haunted or green in Forest. Draws a
 * see-through-walls box around it (always purple, regardless of the real
 * shulker's color) plus a floating nametag label (its real custom name, if
 * it has one) - no crosshair line, unlike Hidey. Only active in the Forest
 * and Haunted quadrants, since that's where these two critters live.
 */
public final class Hideonbox {

	private static final String MOD_ID = "sparklingsafari";

	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final long HOLD_MILLIS = 1_500;

	private static final Map<BlockPos, Long> confirmed = new HashMap<>();
	// Custom name text seen for each confirmed position, for the label.
	private static final Map<BlockPos, String> confirmedNames = new HashMap<>();
	private static int ticks;
	private static volatile boolean enabled = ModConfig.INSTANCE.hideonboxEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	private Hideonbox() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		LevelRenderEvents.BEFORE_GIZMOS.register(Hideonbox::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("hideonbox").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		if (!enabled) {
			confirmed.clear();
			confirmedNames.clear();
		}
		ModConfig.INSTANCE.hideonboxEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Hideonbox highlighting: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	private static void tick() {
		if (!enabled) {
			return;
		}

		if (++ticks < SCAN_INTERVAL_TICKS) {
			return;
		}
		ticks = 0;

		if (!SparklingSafariClient.isInTargetArea()) {
			confirmed.clear();
			confirmedNames.clear();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null) {
			return;
		}

		Quadrants.Quadrant quadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (quadrant != Quadrants.Quadrant.FOREST && quadrant != Quadrants.Quadrant.HAUNTED) {
			confirmed.clear();
			confirmedNames.clear();
			return;
		}

		long now = System.currentTimeMillis();
		DyeColor expectedColor = expectedShulkerColor(quadrant);
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof Shulker shulker)) {
				continue;
			}
			if (shulker.getColor() != expectedColor) {
				continue;
			}

			BlockPos pos = entity.blockPosition();
			if (Quadrants.of(pos.getX(), pos.getZ()) != quadrant) {
				continue;
			}

			confirmed.put(pos, now);
			String nearbyName = findNearbyArmorStandName(client, shulker);
			if (nearbyName != null) {
				confirmedNames.put(pos, nearbyName);
			}
		}
		confirmed.values().removeIf(seen -> now - seen > HOLD_MILLIS);
		confirmedNames.keySet().retainAll(confirmed.keySet());
	}

	/**
	 * Hypixel mobs commonly show their nametag via a separate, nearby
	 * ArmorStand entity rather than the mob's own custom name (confirmed
	 * against a real critter earlier, and matches a known Skyblock pattern) -
	 * this searches just above/below the shulker's own position for one.
	 */
	private static String findNearbyArmorStandName(Minecraft client, Shulker shulker) {
		if (client.level == null) {
			return null;
		}
		AABB searchBox = shulker.getBoundingBox().inflate(0, 2, 0);
		for (ArmorStand stand : client.level.getEntitiesOfClass(ArmorStand.class, searchBox, s -> true)) {
			var customName = stand.getCustomName();
			if (customName != null) {
				return customName.getString();
			}
		}
		return null;
	}

	/** Haunted's disguise shulker is purple; Forest's is green. */
	private static DyeColor expectedShulkerColor(Quadrants.Quadrant quadrant) {
		return quadrant == Quadrants.Quadrant.FOREST ? DyeColor.GREEN : DyeColor.PURPLE;
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 64.0f;
	// Purple, matching the shulker box's own color.
	private static final int COLOR = 0xD9A133D9;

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
				Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 3.0F)).setAlwaysOnTop();
			}
			for (Map.Entry<BlockPos, String> entry : confirmedNames.entrySet()) {
				BlockPos pos = entry.getKey();
				if (Vec3.atCenterOf(pos).distanceToSqr(eye) > MAX_DISTANCE * MAX_DISTANCE) {
					continue;
				}
				Gizmos.billboardText(entry.getValue(), new Vec3(pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5),
					TextGizmo.Style.forColorAndCentered(0xFFAA55FF).withScale(0.6F)).setAlwaysOnTop();
			}
		} catch (IllegalStateException e) {
			// no gizmo collector at this point of the frame
		}
	}
}
