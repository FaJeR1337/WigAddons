package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Which Critter Safari entities get the game's own glow outline: Hideyho (magenta) and sparkling critters (gold). */
public final class SafariGlow {

	private static final int HIDEY_COLOUR = 0xFF55FF;
	private static final int SPARKLING_COLOUR = 0xFFC400;
	private static final int SCAN_TICKS = 5;

	/** Entity id to the RGB colour of its glow, from the last scan. */
	private static volatile Map<Integer, Integer> glowing = new HashMap<>();
	private static int ticks;

	private SafariGlow() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(SafariGlow::tick);
	}

	/** The RGB colour of the glow for this entity, or 0 when it should not glow. */
	public static int colour(Entity entity) {
		Map<Integer, Integer> now = glowing;
		if (now.isEmpty()) {
			return 0;
		}
		Integer colour = now.get(entity.getId());
		return colour == null ? 0 : colour;
	}

	private static void tick(Minecraft client) {
		ModConfig config = ModConfig.INSTANCE;
		if (client.level == null || client.player == null || (!config.hideyGlowEnabled && !config.sparklingGlowEnabled)) {
			glowing = new HashMap<>();
			return;
		}
		if (++ticks < SCAN_TICKS) {
			return;
		}
		ticks = 0;
		if (!SparklingSafariClient.isInTargetArea()) {
			glowing = new HashMap<>();
			return;
		}
		boolean haunted = Quadrants.of(client.player.getX(), client.player.getZ()) == Quadrants.Quadrant.HAUNTED;
		Map<Integer, Integer> next = new HashMap<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity == client.player) {
				continue;
			}
			if (config.hideyGlowEnabled && haunted && Hidey.isHidey(entity)) {
				next.put(entity.getId(), HIDEY_COLOUR);
				continue;
			}
			if (config.sparklingGlowEnabled && entity.getCustomName() != null
					&& entity.getCustomName().getString().toUpperCase(Locale.ROOT).contains("SPARKLING")) {
				next.put(entity.getId(), SPARKLING_COLOUR);
			}
		}
		glowing = next;
	}
}
