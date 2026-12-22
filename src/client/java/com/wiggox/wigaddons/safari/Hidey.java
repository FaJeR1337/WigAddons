package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * Hideyho: a fake player/NPC-style entity whose profile name is "Hideyho " (trailing space, hence trim()),
 * in the Haunted quadrant. It gets the game's glow outline (see SafariGlow); this class holds the toggle,
 * the name check and a debug command.
 */
public final class Hidey {

	private static final String HIDEY_NAME = "Hideyho";

	private static volatile boolean enabled = ModConfig.INSTANCE.hideyGlowEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	private Hidey() {
	}

	/** True for the Hideyho entity. */
	static boolean isHidey(Entity entity) {
		return entity instanceof AbstractClientPlayer player && HIDEY_NAME.equalsIgnoreCase(player.getGameProfile().name().trim());
	}

	public static void init() {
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
		ModConfig.INSTANCE.hideyGlowEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Hideyho glow: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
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
