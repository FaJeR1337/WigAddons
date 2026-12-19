package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;

import java.util.Locale;

/**
 * Detects "Sparkling" critters via their real vanilla custom name (confirmed
 * via /sparkling nametags debug on a "Tepid" critter, since real Sparkling
 * ones are rare - Hypixel uses an actual entity custom name, not a separate
 * TextDisplay). Scans every tick for maximum responsiveness. This is now the
 * sole detection source for Sparkling critters (the earlier wax_on particle
 * detection was removed as redundant, since it only existed to catch
 * critters with no visible nametag, and it turns out every critter carries
 * its name this same way regardless of visibility). Triggers the chat/title/
 * sound/party-announce pipeline via SparklingSafariClient.tryAnnounce().
 */
public final class SparklingNametags {

	private static final String NAME_MATCH = "Sparkling";

	private SparklingNametags() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("nametags")
								.then(ClientCommands.literal("debug").executes(context -> {
									debugPrintNearbyNames(context.getSource());
									return 1;
								})))));
	}

	private static void tick() {
		if (!SparklingSafariClient.isInTargetArea()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) {
			return;
		}

		for (Entity entity : client.level.entitiesForRendering()) {
			var customName = entity.getCustomName();
			if (customName == null) {
				continue;
			}
			String critterName = extractNameAfterMatch(customName.getString());
			if (critterName != null) {
				var pos = entity.blockPosition();
				SparklingSafariClient.tryAnnounce(pos.getX(), pos.getY(), pos.getZ(), critterName);
			}
		}
	}

	/**
	 * If nameText contains NAME_MATCH (case-insensitive), returns whatever
	 * comes after it, trimmed (e.g. "SPARKLING Tepid" -> "Tepid"). Returns
	 * null if there's no match at all.
	 */
	private static String extractNameAfterMatch(String nameText) {
		String upper = nameText.toUpperCase(Locale.ROOT);
		String matchUpper = NAME_MATCH.toUpperCase(Locale.ROOT);
		int index = upper.indexOf(matchUpper);
		if (index < 0) {
			return null;
		}
		return nameText.substring(index + NAME_MATCH.length()).trim();
	}

	// --- Debug tool ---

	private static final double SEARCH_RADIUS = 10.0;

	private static void debugPrintNearbyNames(FabricClientCommandSource source) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) {
			return;
		}

		var searchArea = client.player.getBoundingBox().inflate(SEARCH_RADIUS);
		var nearby = client.level.getEntities(client.player, searchArea, entity -> true);

		int found = 0;
		for (Entity entity : nearby) {
			// Possibility 1: a real vanilla custom name on the entity itself.
			if (entity.getCustomName() != null) {
				found++;
				source.sendFeedback(Component.literal(
								entity.getType() + " at " + entity.blockPosition()
										+ " has a real custom name:")
						.withStyle(ChatFormatting.YELLOW));
				source.sendFeedback(Component.literal("  \"" + entity.getCustomName().getString() + "\"")
						.withStyle(ChatFormatting.GRAY));
			}

			// Possibility 2: a separate TextDisplay entity floating nearby.
			if (entity instanceof Display.TextDisplay textDisplay) {
				found++;
				source.sendFeedback(Component.literal(
								"TextDisplay at " + entity.blockPosition() + ":")
						.withStyle(ChatFormatting.YELLOW));
				source.sendFeedback(Component.literal("  \"" + textDisplay.getText().getString() + "\"")
						.withStyle(ChatFormatting.GRAY));
			}
		}

		if (found == 0) {
			source.sendFeedback(Component.literal("No custom names or text displays found nearby.")
					.withStyle(ChatFormatting.RED));
		}
	}
}
