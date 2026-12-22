package com.wiggox.wigaddons.safari;

import com.mojang.brigadier.arguments.IntegerArgumentType;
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
import net.minecraft.resources.Identifier;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;

/**
 * The Miria contest countdown timer and rank tracker, shown as a HUD overlay
 * while inside the target area. Split out of SparklingSafariClient into its
 * own file for organization.
 */
public final class MiriaTimer {

	private static final String MOD_ID = "sparklingsafari";

	private MiriaTimer() {
	}

	public static void init() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("timer").executes(context -> {
							toggleShowAnywhere(context.getSource());
							return 1;
						}))
						.then(ClientCommands.literal("timerpos")
								.then(ClientCommands.argument("x", IntegerArgumentType.integer())
										.then(ClientCommands.argument("y", IntegerArgumentType.integer())
												.executes(context -> {
													timerXOffset = IntegerArgumentType.getInteger(context, "x");
													timerYPosition = IntegerArgumentType.getInteger(context, "y");
													ModConfig.INSTANCE.timerXOffset = timerXOffset;
													ModConfig.INSTANCE.timerYPosition = timerYPosition;
													ModConfig.INSTANCE.save();
													context.getSource().sendFeedback(Component.literal(
																	"Timer position set to x offset " + timerXOffset
																			+ ", y " + timerYPosition)
															.withStyle(ChatFormatting.GREEN));
													return 1;
												})))
								.executes(context -> {
									context.getSource().sendFeedback(Component.literal(
													"Current: x offset " + timerXOffset + ", y " + timerYPosition)
											.withStyle(ChatFormatting.YELLOW));
									return 1;
								}))));

		HudElementRegistry.attachElementBefore(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "contest_timer"),
				MiriaTimer::renderContestTimer);
	}

	// Adjustable via /sparkling timer - shows the timer/rank HUD regardless
	// of location when true, instead of only inside the target area.
	private static volatile boolean showAnywhere = ModConfig.INSTANCE.timerShowAnywhere;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setShowAnywhere(boolean value) {
		showAnywhere = value;
	}

	private static void toggleShowAnywhere(FabricClientCommandSource source) {
		showAnywhere = !showAnywhere;
		ModConfig.INSTANCE.timerShowAnywhere = showAnywhere;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Timer visible anywhere: " + (showAnywhere ? "ON" : "OFF"))
				.withStyle(showAnywhere ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	/**
	 * Draws the contest countdown in the top-left corner, only while inside
	 * the target area. Contests end at :14:30, :34:30 and :54:30 every hour
	 * (a 20-minute cycle), so this just counts down to whichever of those is
	 * next based on the system clock.
	 */
	// Kept up to date every frame regardless of location. The rank sticks
	// around across area exits, and is only cleared at the same moments the
	// contest ends (:14:30, :34:30, :54:30), not just because you left the area.
	private static volatile String lastKnownRank = null;
	private static volatile LocalDateTime lastKnownRankCycleStart = null;
	private static volatile LocalDateTime lastKnownRankStartCycle = null;
	// -1 means no reset currently scheduled.
	private static volatile long pendingRankResetAtMillis = -1;

	// Adjustable via /sparkling timerpos <x> <y> - x shifts left/right from
	// the auto-centered position, y is the absolute vertical position.
	private static volatile int timerXOffset = ModConfig.INSTANCE.timerXOffset;
	private static volatile int timerYPosition = ModConfig.INSTANCE.timerYPosition;

	/** Moves the timer from the settings screen. */
	public static void setPosition(int xOffset, int y) {
		timerXOffset = xOffset;
		timerYPosition = y;
	}

	/** Draws the countdown and the rank where the settings put them, and returns where: left, top, width, height. */
	private static int[] drawTimer(GuiGraphicsExtractor graphics, Minecraft client) {
		int screenWidth = client.getWindow().getGuiScaledWidth();

		String timerText = formatContestStatus();
		int timerWidth = client.font.width(timerText);
		int timerX = (screenWidth - timerWidth) / 2 + timerXOffset;
		int timerY = timerYPosition;
		graphics.text(client.font, timerText, timerX, timerY, 0xFFFFD700, true);

		Component rankLine = Component.literal("Current Rank: ").withStyle(ChatFormatting.WHITE)
				.append(lastKnownRank != null
						? Component.literal(lastKnownRank).withStyle(getRankColor(lastKnownRank))
						: Component.literal("No Rank").withStyle(ChatFormatting.RED));
		int rankWidth = client.font.width(rankLine);
		int rankX = (screenWidth - rankWidth) / 2 + timerXOffset;
		int rankY = timerY + client.font.lineHeight + 2;
		graphics.text(client.font, rankLine, rankX, rankY, 0xFFFFFFFF, true);
		int left = Math.min(timerX, rankX);
		int right = Math.max(timerX + timerWidth, rankX + rankWidth);
		return new int[] {left, timerY, right - left, rankY + client.font.lineHeight - timerY};
	}

	/** For the screen that moves it: draws the timer where it is, and returns left, top, width, height. */
	public static int[] preview(GuiGraphicsExtractor graphics, Minecraft client) {
		return drawTimer(graphics, client);
	}

	/** Moves the timer (sideways from the middle, and down from the top) and saves where it is. */
	public static void moveTo(int xOffset, int y) {
		timerXOffset = xOffset;
		timerYPosition = y;
		ModConfig.INSTANCE.timerXOffset = xOffset;
		ModConfig.INSTANCE.timerYPosition = y;
		ModConfig.INSTANCE.save();
	}

	public static int[] position() {
		return new int[] {timerXOffset, timerYPosition};
	}

	private static void renderContestTimer(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}

		// If a new contest cycle has started since we last saw a rank,
		// schedule the reset 5 seconds out rather than clearing immediately -
		// the sidebar sometimes hasn't updated to the new cycle's state yet
		// right at the boundary, and clearing right away just lets the
		// still-stale old rank re-latch back in during that gap.
		LocalDateTime currentCycleStart = getCurrentContestCycleStart();
		if (!currentCycleStart.equals(lastKnownRankCycleStart)) {
			lastKnownRankCycleStart = currentCycleStart;
			pendingRankResetAtMillis = System.currentTimeMillis() + RANK_RESET_DELAY_MILLIS;
		}
		if (pendingRankResetAtMillis != -1 && System.currentTimeMillis() >= pendingRankResetAtMillis) {
			lastKnownRank = null;
			pendingRankResetAtMillis = -1;
		}

		// Redundant safety reset: also clear on crossing the contest START
		// moment (:15:00, :35:00, :55:00), in case the end-time reset above
		// is somehow missed.
		LocalDateTime currentStartCycle = getCurrentContestStartCycle();
		if (!currentStartCycle.equals(lastKnownRankStartCycle)) {
			lastKnownRank = null;
			lastKnownRankStartCycle = currentStartCycle;
		}

		// Update the rank whenever we can actually see one, regardless of location.
		String rankNow = getCurrentRank();
		if (rankNow != null) {
			lastKnownRank = rankNow;
		}

		if (!showAnywhere && !SparklingSafariClient.isInTargetArea()) {
			return;
		}

		drawTimer(graphics, client);
	}

	private static ChatFormatting getRankColor(String rank) {
		return switch (rank.toUpperCase(Locale.ROOT)) {
			case "UNCOMMON" -> ChatFormatting.GREEN;
			case "RARE" -> ChatFormatting.BLUE;
			case "EPIC" -> ChatFormatting.DARK_PURPLE;
			case "LEGENDARY" -> ChatFormatting.GOLD;
			default -> ChatFormatting.WHITE;
		};
	}

	// The rank tiers the contest scoreboard shows, checked from best to worst
	// in case more than one keyword is present. Matching is case-insensitive
	// since Hypixel shows the actual rank line in ALL CAPS (e.g. "RARE") but
	// the progress line in normal case (e.g. "Epic").
	private static final String[] RANK_KEYWORDS = {"LEGENDARY", "EPIC", "RARE", "UNCOMMON"};

	// The real current-rank line always reads like " RARE with 1k" or
	// " EPIC with 2.6k" - requiring "WITH" is a positive match on that
	// pattern, rather than trying to blacklist every possible wording the
	// progress line ("Epic requires...", "Legendary requires...") might use,
	// which already missed a real case once.
	private static final String RANK_LINE_MARKER = "WITH";

	// There are different contest types on the sidebar; rank tiers only mean
	// what we expect during a Miria contest, so require that text to appear
	// somewhere on the sidebar before accepting a rank match at all.
	private static final String CONTEST_TYPE_MARKER = "MIRIA";

	private static String getCurrentRank() {
		List<String> lines = SparklingSafariClient.getCachedSidebarLines();

		boolean isMiriaContest = false;
		for (String line : lines) {
			if (line.toUpperCase(Locale.ROOT).contains(CONTEST_TYPE_MARKER)) {
				isMiriaContest = true;
				break;
			}
		}
		if (!isMiriaContest) {
			return null;
		}

		for (String line : lines) {
			String upperLine = line.toUpperCase(Locale.ROOT);

			if (!upperLine.contains(RANK_LINE_MARKER)) {
				continue;
			}

			for (String rank : RANK_KEYWORDS) {
				if (upperLine.contains(rank)) {
					return toTitleCase(rank);
				}
			}
		}
		return null;
	}

	private static String toTitleCase(String word) {
		if (word.isEmpty()) {
			return word;
		}
		return word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT);
	}

	// Contests end at :14:30, :34:30 and :54:30 past the hour (a 20-minute
	// cycle) - the rank resets at these same moments, so this reuses the
	// same phase offset the countdown timer is based on.
	private static LocalDateTime getCurrentContestCycleStart() {
		LocalDateTime now = LocalDateTime.now();
		int secondsOfHour = now.getMinute() * 60 + now.getSecond();
		int elapsed = Math.floorMod(secondsOfHour - CONTEST_PHASE_OFFSET_SECONDS, CONTEST_CYCLE_SECONDS);
		return now.minusSeconds(elapsed).withNano(0);
	}

	// Same idea, but anchored to the contest START moment (:15:00, :35:00,
	// :55:00) instead of the end - a second, redundant reset trigger.
	private static LocalDateTime getCurrentContestStartCycle() {
		LocalDateTime now = LocalDateTime.now();
		int secondsOfHour = now.getMinute() * 60 + now.getSecond();
		int startOffset = CONTEST_PHASE_OFFSET_SECONDS + CONTEST_GAP_SECONDS;
		int elapsed = Math.floorMod(secondsOfHour - startOffset, CONTEST_CYCLE_SECONDS);
		return now.minusSeconds(elapsed).withNano(0);
	}

	private static final int CONTEST_CYCLE_SECONDS = 20 * 60;
	private static final int CONTEST_PHASE_OFFSET_SECONDS = 14 * 60 + 30; // :14:30 past the hour

	// The 30 seconds between a contest ending (:14:30, :34:30, :54:30) and
	// the next one starting (:15:00, :35:00, :55:00) - during this window
	// there's no active countdown, so "Waiting" is shown instead.
	private static final int CONTEST_GAP_SECONDS = 30;

	// How long to wait after a contest ends before actually clearing the
	// tracked rank, giving the sidebar time to catch up to the new cycle.
	private static final long RANK_RESET_DELAY_MILLIS = 5_000;

	private static String formatContestStatus() {
		LocalTime now = LocalTime.now();
		int secondsOfHour = now.getMinute() * 60 + now.getSecond();
		int elapsedSinceEnd = Math.floorMod(secondsOfHour - CONTEST_PHASE_OFFSET_SECONDS, CONTEST_CYCLE_SECONDS);

		if (elapsedSinceEnd < CONTEST_GAP_SECONDS) {
			return "Waiting for next contest...";
		}

		int remaining = CONTEST_CYCLE_SECONDS - elapsedSinceEnd;
		int minutes = remaining / 60;
		int seconds = remaining % 60;
		return "Contest ends in: " + String.format("%02d:%02d", minutes, seconds);
	}
}
