package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The Critter Safari helpers, brought in from the Sparkling Critter Finder mod: find the sparkling critters, floor drops, mounds, walls, nests and hiding critters, and keep the run's checklist and timers. */
public final class SparklingSafariClient {

	// Whether a find also gets announced to the party with Hypixel's /pc shortcut (/safari partymsg, or the settings tab).
	private static volatile boolean partyMessageEnabled = ModConfig.INSTANCE.partyMessageEnabled;

	public static void setPartyMessage(boolean value) {
		partyMessageEnabled = value;
	}

	// Minimum time between repeated announcements for the same spot, so a
	// detection that fires repeatedly (e.g. scanning every tick) doesn't spam chat.
	private static final long COOLDOWN_MS = 5000L;

	// Keyed by rounded block position -> last time we reported it.
	private static final Map<String, Long> lastReported = new ConcurrentHashMap<>();

	// Global cooldown: once any announcement fires (including the /pc party
	// message), no further announcements go out until this much time has
	// passed, regardless of location - avoids getting flagged for chat spam.
	private static final long GLOBAL_COOLDOWN_MS = 5000L;
	private static volatile long lastGlobalAnnouncement = 0L;

	// Only announce while a scoreboard sidebar line contains this text.
	// "Captured Mobs:" is a stat line that only appears in the Critter
	// Safari sidebar, which avoids the ambiguity of matching the area name
	// itself (an icon next to it made an exact match unreliable, and a plain
	// "Critter Safari" substring also matched the separate "Critter Safari
	// Entrance" area).
	private static final String REQUIRED_AREA_TEXT = "Captured Mobs";
	private static final String[] EXCLUDED_AREA_TEXT = {};

	static boolean isInTargetArea() {
		for (String line : getCachedSidebarLines()) {
			if (!line.contains(REQUIRED_AREA_TEXT)) {
				continue;
			}
			boolean excluded = false;
			for (String excludedText : EXCLUDED_AREA_TEXT) {
				if (line.contains(excludedText)) {
					excluded = true;
					break;
				}
			}
			if (!excluded) {
				return true;
			}
		}
		return false;
	}

	// Scanning the scoreboard every rendered frame is unnecessary - the area
	// and rank only change at most a few times a minute. This caches the
	// result and only re-reads the scoreboard once per second.
	private static volatile List<String> cachedSidebarLines = Collections.emptyList();
	private static volatile long lastSidebarScanMs = 0L;
	private static final long SIDEBAR_SCAN_INTERVAL_MS = 1000L;

	static List<String> getCachedSidebarLines() {
		long now = System.currentTimeMillis();
		if (now - lastSidebarScanMs >= SIDEBAR_SCAN_INTERVAL_MS) {
			cachedSidebarLines = getSidebarLines();
			lastSidebarScanMs = now;
		}
		return cachedSidebarLines;
	}

	/**
	 * Returns the text of every scoreboard sidebar entry currently visible,
	 * with each team's prefix/suffix already applied - i.e. exactly what
	 * shows up on screen.
	 */
	private static List<String> getSidebarLines() {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return Collections.emptyList();
		}

		Scoreboard scoreboard = client.level.getScoreboard();
		Objective sidebarObjective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebarObjective == null) {
			return Collections.emptyList();
		}

		List<String> lines = new ArrayList<>();
		for (ScoreHolder holder : scoreboard.getTrackedPlayers()) {
			// Only look at entries actually scored under the sidebar objective.
			if (scoreboard.getPlayerScoreInfo(holder, sidebarObjective) == null) {
				continue;
			}

			String rawName = holder.getScoreboardName();
			PlayerTeam team = scoreboard.getPlayersTeam(rawName);

			StringBuilder lineText = new StringBuilder();
			if (team != null) {
				lineText.append(team.getPlayerPrefix().getString());
			}
			lineText.append(rawName);
			if (team != null) {
				lineText.append(team.getPlayerSuffix().getString());
			}
			lines.add(lineText.toString());
		}
		return lines;
	}

	public static void init() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("debug").executes(context -> {
							debugPrintSidebar(context.getSource());
							return 1;
						}))
						.then(ClientCommands.literal("floor").executes(context -> {
							boolean nowEnabled = FloorDrops.toggle();
							Component status = Component.literal("Floor drop highlighting: " + (nowEnabled ? "ON" : "OFF"))
									.withStyle(nowEnabled ? ChatFormatting.GREEN : ChatFormatting.RED);
							context.getSource().sendFeedback(status);
							return 1;
						}))
						.then(ClientCommands.literal("partymsg").executes(context -> {
							partyMessageEnabled = !partyMessageEnabled;
							ModConfig.INSTANCE.partyMessageEnabled = partyMessageEnabled;
							ModConfig.INSTANCE.save();
							context.getSource().sendFeedback(Component.literal("Sparkling party message: " + (partyMessageEnabled ? "ON" : "OFF"))
									.withStyle(partyMessageEnabled ? ChatFormatting.GREEN : ChatFormatting.RED));
							return 1;
						}))));

		ClientTickEvents.END_CLIENT_TICK.register(client -> tickDings());

		MiriaTimer.init();
		FloorDrops.init();
		Mounds.init();
		Walls.init();
		Troodon.init();
		SummaryMsg.init();
		Hideonbox.init();
		Nest.init();
		Hidey.init();
		SafariGlow.init();
		SparklingNametags.init();
		CritterChecklist.init();
		SafariRunSummary.init();
	}

	/**
	 * Prints every scoreboard sidebar line the mod currently sees, exactly as
	 * it reads them (prefix + name + suffix combined). Use this while standing
	 * in the real target area to confirm what REQUIRED_AREA_TEXT should be set to.
	 */
	private static void debugPrintSidebar(FabricClientCommandSource source) {
		List<String> lines = getSidebarLines();
		if (lines.isEmpty()) {
			source.sendFeedback(Component.literal("No sidebar objective is currently showing.")
					.withStyle(ChatFormatting.RED));
			source.sendFeedback(Component.literal("NO MATCH - detection would NOT trigger here.")
					.withStyle(ChatFormatting.RED));
			return;
		}

		source.sendFeedback(Component.literal("Current sidebar lines:").withStyle(ChatFormatting.YELLOW));
		for (String line : lines) {
			source.sendFeedback(Component.literal("\"" + line + "\"").withStyle(ChatFormatting.GRAY));
		}

		boolean match = isInTargetArea();
		Component verdict = match
				? Component.literal("MATCH - detection would trigger here.").withStyle(ChatFormatting.GREEN)
				: Component.literal("NO MATCH - detection would NOT trigger here (needs a line containing \""
								+ REQUIRED_AREA_TEXT + "\" without any excluded text).")
						.withStyle(ChatFormatting.RED);
		source.sendFeedback(verdict);
	}

	/**
	 * Runs the same area check, per-location cooldown, and global cooldown
	 * used across all detection sources, then announces if all pass. Shared so
	 * other detection sources (e.g. SparklingNametags) trigger identical
	 * behavior instead of duplicating the cooldown logic.
	 *
	 * @param critterName the exact nametag text (e.g. "Tepid"), shown in the
	 *                    subtitle. Pass null if no name info is available.
	 */
	static void tryAnnounce(int blockX, int blockY, int blockZ, String critterName) {
		if (!isInTargetArea()) {
			return;
		}

		long now = System.currentTimeMillis();
		if (now - lastGlobalAnnouncement < GLOBAL_COOLDOWN_MS) {
			return;
		}

		String key = blockX + "," + blockY + "," + blockZ;
		Long last = lastReported.get(key);
		if (last != null && now - last < COOLDOWN_MS) {
			return;
		}
		lastReported.put(key, now);
		lastGlobalAnnouncement = now;

		announce(blockX, blockY, blockZ, critterName);
	}

	private static void announce(int x, int y, int z, String critterName) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}

		String displayName = critterName != null ? critterName : "Critter";
		ChatFormatting rarityColor = CritterChecklist.rarityColor(displayName);

		String coordsForCopy = x + " " + y + " " + z;
		Style interactive = Style.EMPTY
				.withClickEvent(new ClickEvent.CopyToClipboard(coordsForCopy))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy coordinates")));

		MutableComponent prefix = Component.literal("SPARKLING ")
				.withStyle(interactive.withColor(ChatFormatting.GOLD).withBold(true));
		MutableComponent name = Component.literal(displayName)
				.withStyle(interactive.withColor(rarityColor).withBold(false));
		MutableComponent label = Component.literal(" found: ")
				.withStyle(interactive.withColor(ChatFormatting.WHITE).withBold(false));
		MutableComponent coords = Component.literal(x + " " + y + " " + z)
				.withStyle(interactive.withColor(ChatFormatting.GREEN).withBold(true));

		MutableComponent message = prefix.append(name).append(label).append(coords);

		if (ModConfig.INSTANCE.alertChatEnabled) {
			client.player.sendSystemMessage(message);
		}

		// Announce the find to the party, unless switched off (/safari partymsg).
		if (partyMessageEnabled) {
			client.player.connection.sendCommand("pc Sparkling Critter Found: x: " + x + " y: " + y + " z: " + z);
		}

		// A "found something" notification: 3 dings in a row.
		if (ModConfig.INSTANCE.alertSoundEnabled) {
			queueNotificationDings();
		}
		if (!ModConfig.INSTANCE.alertTitleEnabled) {
			return;
		}

		// On-screen title: "SPARKLING!" in bold gold for ~3 seconds total
		// (5 ticks fade in, 50 ticks stay, 5 ticks fade out = 60 ticks = 3s at 20 tps).
		com.wiggox.wigaddons.Compat.setTitle(client, Component.literal("SPARKLING!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		if (critterName != null) {
			com.wiggox.wigaddons.Compat.setSubtitle(client, Component.literal(critterName)
					.withStyle(rarityColor, ChatFormatting.BOLD));
		}
		com.wiggox.wigaddons.Compat.setTimes(client, 5, 50, 5);
	}

	// --- Notification sound: 3 dings in a row, 5 ticks apart ---

	private static final int DING_COUNT = 3;
	private static final int DING_GAP_TICKS = 5;

	private static int pendingDings;
	private static int ticksUntilNextDing;

	private static void queueNotificationDings() {
		pendingDings = DING_COUNT;
		ticksUntilNextDing = 0;
	}

	private static void tickDings() {
		if (pendingDings <= 0) {
			return;
		}
		if (ticksUntilNextDing > 0) {
			ticksUntilNextDing--;
			return;
		}

		Minecraft client = Minecraft.getInstance();
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F));

		pendingDings--;
		ticksUntilNextDing = DING_GAP_TICKS;
	}
}
