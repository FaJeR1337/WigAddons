package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.regex.Pattern;

/**
 * Sends a local (client-only) chat summary 5 ticks after Hypixel's own
 * "SAFARI REWARD SUMMARY" message appears in chat (signaling a run just
 * ended), e.g.:
 * "[WIG] You Caught 12/37 Unique Critters in 04:32 and found 2 Sparkling Critters."
 *
 * Tracks the run independently (its own enter-area detection, mirroring
 * SafariRunSummary) so this file stays self-contained: total caught/possible
 * comes from CritterChecklist's counts, elapsed time from its own run-start
 * timestamp, and sparkling-critter catches from a dedicated chat pattern -
 * "SPARKLING! oJakey caught a SPARKLING Hideonwall!" (player name and
 * critter name both vary; only the count of matches is tracked here). Both
 * this counter and the run timer reset whenever you enter the area after
 * being outside it, same as the other per-run tracking elsewhere in the mod.
 */
public final class SummaryMsg {

	// Player name and critter name both vary - only used to confirm the
	// shape of the message, not to extract either value.
	private static final Pattern SPARKLING_CATCH_PATTERN =
			Pattern.compile("^SPARKLING! .+ caught a SPARKLING .+!$");

	// Delay between Hypixel's own reward-summary message and sending ours,
	// so it appears as a natural follow-up rather than overlapping it.
	private static final int SUMMARY_DELAY_TICKS = 5;

	private static volatile boolean enabled = ModConfig.INSTANCE.summaryMsgEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}
	private static volatile boolean wasInArea = false;
	private static volatile long runStartMillis = 0L;
	private static volatile int sparklingCaughtCount = 0;
	private static int pendingSummaryTicks;

	private SummaryMsg() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());

		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			String text = message.getString().replaceAll("\u00a7.", "");

			if (SPARKLING_CATCH_PATTERN.matcher(text).find()) {
				sparklingCaughtCount++;
				return;
			}

			if (enabled && text.contains("SAFARI REWARD SUMMARY")) {
				pendingSummaryTicks = SUMMARY_DELAY_TICKS;
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("summarymsg").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		ModConfig.INSTANCE.summaryMsgEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Leave-safari summary message: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	private static void tick() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}

		boolean inArea = SparklingSafariClient.isInTargetArea();
		if (inArea && !wasInArea) {
			// Just entered after being outside - a fresh run starts.
			runStartMillis = System.currentTimeMillis();
			sparklingCaughtCount = 0;
		}
		wasInArea = inArea;

		if (pendingSummaryTicks > 0) {
			pendingSummaryTicks--;
			if (pendingSummaryTicks == 0) {
				sendSummary(client);
			}
		}
	}

	private static void sendSummary(Minecraft client) {
		int totalCaught = 0;
		int totalPossible = 0;
		for (Quadrants.Quadrant q : Quadrants.Quadrant.values()) {
			totalCaught += CritterChecklist.caughtCount(q);
			totalPossible += CritterChecklist.totalCount(q);
		}

		long elapsedSeconds = (System.currentTimeMillis() - runStartMillis) / 1000;
		String timeText = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60);

		MutableComponent sparklingCount = sparklingCaughtCount == 0
				? Component.literal("no").withStyle(ChatFormatting.RED)
				: Component.literal(String.valueOf(sparklingCaughtCount)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);

		MutableComponent message = Component.literal("[").withStyle(ChatFormatting.DARK_BLUE)
				.append(Component.literal("WIG").withStyle(ChatFormatting.AQUA))
				.append(Component.literal("] ").withStyle(ChatFormatting.DARK_BLUE))
				.append(Component.literal("You Caught ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(totalCaught + "/" + totalPossible).withStyle(ChatFormatting.GOLD))
				.append(Component.literal(" Unique Critters in ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(timeText).withStyle(ChatFormatting.GOLD))
				.append(Component.literal(" and found ").withStyle(ChatFormatting.WHITE))
				.append(sparklingCount)
				.append(Component.literal(" ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal("Sparkling Critters").withStyle(ChatFormatting.GOLD))
				.append(Component.literal(".").withStyle(ChatFormatting.WHITE));

		client.player.sendSystemMessage(message);
	}
}
