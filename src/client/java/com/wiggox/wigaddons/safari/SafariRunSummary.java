package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;


/**
 * A top-of-screen summary showing total critters caught this run across all
 * four biomes (e.g. "Forest 3/9  Cavern 0/9  Icy 2/9  Haunted 0/10"), plus an
 * upkeep timer counting up from 0:00 since the run started.
 *
 * A "run" begins the moment you enter the target area after being outside it
 * (detected by watching for that transition each frame) - at that point both
 * the elapsed timer and CritterChecklist's caught-progress are reset, so
 * re-entering the safari always starts a fresh count rather than
 * accumulating indefinitely across visits.
 */
public final class SafariRunSummary {

	private static final String MOD_ID = "sparklingsafari";

	private static volatile boolean enabled = ModConfig.INSTANCE.summaryEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}
	private static volatile boolean wasInArea = false;
	private static volatile long runStartMillis = 0L;

	private SafariRunSummary() {
	}

	/** Seconds elapsed since the current run started, or 0 if no run is active. */
	static long getElapsedSeconds() {
		if (runStartMillis == 0L) {
			return 0L;
		}
		return (System.currentTimeMillis() - runStartMillis) / 1000;
	}

	public static void init() {
		HudElementRegistry.attachElementBefore(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "run_summary"),
				SafariRunSummary::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("summary").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		ModConfig.INSTANCE.summaryEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Run summary: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	// Top-center position.
	private static final int START_Y = 20;

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}

		boolean inArea = SparklingSafariClient.isInTargetArea();
		if (inArea && !wasInArea) {
			// Just entered after being outside - a fresh run starts.
			runStartMillis = System.currentTimeMillis();
			CritterChecklist.resetCaught();
		}
		wasInArea = inArea;

		if (!enabled || !inArea) {
			return;
		}

		long elapsedSeconds = (System.currentTimeMillis() - runStartMillis) / 1000;
		String timeText = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60);

		MutableComponent summary = biomeText("Forest", Quadrants.Quadrant.FOREST)
				.append("  ")
				.append(biomeText("Cavern", Quadrants.Quadrant.CAVERN))
				.append("  ")
				.append(biomeText("Icy", Quadrants.Quadrant.ICY))
				.append("  ")
				.append(biomeText("Haunted", Quadrants.Quadrant.HAUNTED))
				.append("  ")
				.append(Component.literal(timeText).withStyle(ChatFormatting.GRAY));

		int screenWidth = client.getWindow().getGuiScaledWidth();
		int width = client.font.width(summary);
		int x = (screenWidth - width) / 2;
		graphics.text(client.font, summary, x, START_Y, 0xFFFFFFFF, true);

		int totalCaught = 0;
		int totalPossible = 0;
		for (Quadrants.Quadrant q : Quadrants.Quadrant.values()) {
			totalCaught += CritterChecklist.caughtCount(q);
			totalPossible += CritterChecklist.totalCount(q);
		}
		float targetProgress = totalPossible == 0 ? 0f : (float) totalCaught / totalPossible;

		// the progress bar under the text, drawn here (no part of the vanilla boss bar is touched)
		Component caught = Component.literal("Critters Caught: " + totalCaught + "/" + totalPossible).withStyle(ChatFormatting.GOLD);
		graphics.text(client.font, caught, (screenWidth - client.font.width(caught)) / 2, START_Y + 12, 0xFFFFFFFF, true);
		int barWidth = 182;
		int barLeft = (screenWidth - barWidth) / 2;
		int barTop = START_Y + 24;
		graphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 5, 0x99000000);
		graphics.fill(barLeft, barTop, barLeft + Math.round(barWidth * targetProgress), barTop + 5, 0xFFFFAA00);
	}

	private static MutableComponent biomeText(String label, Quadrants.Quadrant quadrant) {
		String text = label + " " + CritterChecklist.caughtCount(quadrant) + "/" + CritterChecklist.totalCount(quadrant);
		return Component.literal(text).withStyle(Quadrants.color(quadrant));
	}
}
