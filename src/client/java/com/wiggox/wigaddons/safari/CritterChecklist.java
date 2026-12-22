package com.wiggox.wigaddons.safari;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A HUD checklist of the current biome's critters, greying out/striking
 * through whichever ones have already been caught this session. Caught
 * status is parsed from four Hypixel server messages:
 * - "CAPTURE! You caught a Foxtrot and gained a Foxtrot Shard!" (or the "2x
 *   ... (2)" variant when catching more than one) - your own catch.
 * - "CAPTURE! You found the Hideyho, and as a reward it gave you 3x Hideyho
 *   Shard!" - a rare special case, only for Hideyho, which is "found" rather
 *   than "caught" (matching its hide-and-seek mechanic).
 * - "LOOT SHARE! You received a Strongarm Shard from lehurb catching a
 *   Strongarm!" (or the "2x" variant) - someone else's catch shared with you,
 *   "lehurb" being whichever player's name.
 * - "LOOT SHARE! You received 2x Hideyho Shard from RayLinMan finding the
 *   Hideyho!" - the loot-share equivalent of Hideyho's special case: "finding
 *   the X" rather than "catching a X".
 * Quantity and player-name parts vary, so the regexes only extract the
 * critter name itself. Hypixel sends these messages with literal legacy
 * formatting codes (e.g. section-sign + letter) embedded directly in the
 * text rather than as separate Component style data, so those are stripped
 * before matching.
 *
 * Only server-sent messages are considered: this listens on
 * ClientReceiveMessageEvents.GAME specifically, which is Fabric's channel
 * for system/server messages - real player chat goes through a separate
 * CHAT event this doesn't touch at all. As defense-in-depth, all four
 * patterns are also anchored to require the message start with the exact
 * prefix, rather than just containing it anywhere.
 */
public final class CritterChecklist {

	private static final Pattern CAPTURE_PATTERN =
			Pattern.compile("^CAPTURE! You caught a (.+?) and gained");
	private static final Pattern LOOT_SHARE_PATTERN =
			Pattern.compile("^LOOT SHARE! You received .+ from .+ catching a (.+)!$");
	// Rare special case, only for Hideyho: it's "found" rather than "caught",
	// e.g. "CAPTURE! You found the Hideyho, and as a reward it gave you 3x
	// Hideyho Shard!" - the quantity varies.
	private static final Pattern FOUND_PATTERN =
			Pattern.compile("^CAPTURE! You found the (.+?), and as a reward it gave you");
	// The loot-share equivalent of the above - "finding the X" rather than
	// "catching a X".
	private static final Pattern LOOT_SHARE_FOUND_PATTERN =
			Pattern.compile("^LOOT SHARE! You received .+ from .+ finding the (.+)!$");

	private static final Map<Quadrants.Quadrant, List<String>> BIOME_CRITTERS = Map.of(
			Quadrants.Quadrant.CAVERN, List.of(
					"Cavernfish", "Flitter", "Shyworm", "Driftling", "Chuckwalla",
					"Rockmite", "Scrappy", "Snoozle", "Gemzie"),
			Quadrants.Quadrant.ICY, List.of(
					"Strongarm", "Tepid", "Polaris", "Shuddersquid", "Billygoat",
					"Mantis Shrimp", "Nozzlenose", "Troodon", "Wumpa"),
			Quadrants.Quadrant.HAUNTED, List.of(
					"Areita", "Bloodbat", "Duplico", "Gazer", "Litterbug",
					"Solsnatcher", "Gimmiegold", "Hideonwall", "Hideyho", "Doomspiral"),
			Quadrants.Quadrant.FOREST, List.of(
					"Foxtrot", "Bluebird", "Honeybug", "Treefrog", "Woodchucker",
					"Fluffling", "Hideonfloor", "Parakeet", "Macaw"));

	// Rarity tier per critter, used to color its name in the checklist.
	private static final Map<String, ChatFormatting> RARITY_COLORS = buildRarityColors();

	private static Map<String, ChatFormatting> buildRarityColors() {
		Map<String, ChatFormatting> colors = new java.util.HashMap<>();
		for (String name : List.of("Cavernfish", "Flitter", "Shyworm", "Foxtrot", "Strongarm", "Tepid")) {
			colors.put(name, ChatFormatting.WHITE);
		}
		for (String name : List.of("Polaris", "Shuddersquid", "Areita", "Bloodbat", "Duplico", "Gazer",
				"Litterbug", "Solsnatcher", "Bluebird", "Honeybug", "Treefrog", "Woodchucker", "Driftling")) {
			colors.put(name, ChatFormatting.GREEN);
		}
		for (String name : List.of("Chuckwalla", "Rockmite", "Scrappy", "Snoozle", "Fluffling", "Hideonfloor",
				"Parakeet", "Gimmiegold", "Hideonwall", "Hideyho", "Billygoat", "Mantis Shrimp", "Nozzlenose",
				"Troodon")) {
			colors.put(name, ChatFormatting.BLUE);
		}
		colors.put("Gemzie", ChatFormatting.DARK_PURPLE);
		for (String name : List.of("Macaw", "Wumpa", "Doomspiral")) {
			colors.put(name, ChatFormatting.GOLD);
		}
		return colors;
	}

	private static final String MOD_ID = "sparklingsafari";

	private static final Set<String> caught = new HashSet<>();
	private static volatile boolean enabled = ModConfig.INSTANCE.checklistEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	private CritterChecklist() {
	}

	/** How many critters have been caught this run in the given biome. */
	static int caughtCount(Quadrants.Quadrant quadrant) {
		int count = 0;
		for (String critter : BIOME_CRITTERS.get(quadrant)) {
			if (caught.contains(critter)) {
				count++;
			}
		}
		return count;
	}

	/** Total number of critters in the given biome. */
	static int totalCount(Quadrants.Quadrant quadrant) {
		return BIOME_CRITTERS.get(quadrant).size();
	}

	/** The rarity color for a given critter name, or white if unrecognized. */
	static ChatFormatting rarityColor(String critterName) {
		return RARITY_COLORS.getOrDefault(critterName, ChatFormatting.WHITE);
	}

	/** Clears all caught progress - called when a new run/instance starts. */
	static void resetCaught() {
		caught.clear();
	}

	public static void init() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			// Hypixel sends this message with literal legacy formatting codes
			// baked into the text itself (e.g. "\u00a7a\u00a7lCAPTURE! \u00a77You caught a \u00a7aSolsnatcher..."),
			// not as separate Component style metadata - strip them first so
			// the patterns can match plain logical text.
			String text = message.getString().replaceAll("\u00a7.", "");

			Matcher captureMatch = CAPTURE_PATTERN.matcher(text);
			if (captureMatch.find()) {
				caught.add(captureMatch.group(1));
				return;
			}

			Matcher foundMatch = FOUND_PATTERN.matcher(text);
			if (foundMatch.find()) {
				caught.add(foundMatch.group(1));
				return;
			}

			Matcher lootShareMatch = LOOT_SHARE_PATTERN.matcher(text);
			if (lootShareMatch.find()) {
				caught.add(lootShareMatch.group(1));
				return;
			}

			Matcher lootShareFoundMatch = LOOT_SHARE_FOUND_PATTERN.matcher(text);
			if (lootShareFoundMatch.find()) {
				caught.add(lootShareFoundMatch.group(1));
			}
		});

		HudElementRegistry.attachElementBefore(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "critter_checklist"),
				CritterChecklist::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("checklist").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))
						.then(ClientCommands.literal("checklistpos")
								.then(ClientCommands.argument("x", IntegerArgumentType.integer())
										.then(ClientCommands.argument("y", IntegerArgumentType.integer())
												.executes(context -> {
													startX = IntegerArgumentType.getInteger(context, "x");
													startY = IntegerArgumentType.getInteger(context, "y");
													ModConfig.INSTANCE.checklistXPosition = startX;
													ModConfig.INSTANCE.checklistYPosition = startY;
													ModConfig.INSTANCE.save();
													context.getSource().sendFeedback(Component.literal(
																	"Checklist position set to x " + startX + ", y " + startY)
															.withStyle(ChatFormatting.GREEN));
													return 1;
												})))
								.executes(context -> {
									context.getSource().sendFeedback(Component.literal(
													"Current: x " + startX + ", y " + startY)
											.withStyle(ChatFormatting.YELLOW));
									return 1;
								}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		ModConfig.INSTANCE.checklistEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Critter checklist: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	// Adjustable via /sparkling checklistpos <x> <y>.
	private static volatile int startX = ModConfig.INSTANCE.checklistXPosition;
	private static volatile int startY = ModConfig.INSTANCE.checklistYPosition;

	/** Moves the checklist from the settings screen. */
	public static void setPosition(int x, int y) {
		startX = x;
		startY = y;
	}

	/** Draws the list of a biome where the settings put it, and returns where: left, top, width, height. */
	private static int[] drawList(GuiGraphicsExtractor graphics, Minecraft client, Quadrants.Quadrant quadrant) {
		List<String> critters = BIOME_CRITTERS.get(quadrant);
		int lineHeight = client.font.lineHeight + 2;
		int y = startY;
		int width = 0;

		String header = quadrant.name().charAt(0) + quadrant.name().substring(1).toLowerCase() + " Critters:";
		Component title = Component.literal(header).withStyle(Quadrants.color(quadrant), ChatFormatting.BOLD);
		graphics.text(client.font, title, startX, y, 0xFFFFFFFF, true);
		width = client.font.width(title);
		y += lineHeight;

		for (String critter : critters) {
			Component line = caught.contains(critter)
					? Component.literal(critter).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.STRIKETHROUGH)
					: Component.literal(critter).withStyle(RARITY_COLORS.getOrDefault(critter, ChatFormatting.WHITE));
			graphics.text(client.font, line, startX, y, 0xFFFFFFFF, true);
			width = Math.max(width, client.font.width(line));
			y += lineHeight;
		}
		return new int[] {startX, startY, width, y - startY};
	}

	/** For the screen that moves it: draws a Forest list where the checklist is, and returns left, top, width, height. */
	public static int[] preview(GuiGraphicsExtractor graphics, Minecraft client) {
		return drawList(graphics, client, Quadrants.Quadrant.FOREST);
	}

	/** Moves the checklist and saves where it is. */
	public static void moveTo(int x, int y) {
		startX = x;
		startY = y;
		ModConfig.INSTANCE.checklistXPosition = x;
		ModConfig.INSTANCE.checklistYPosition = y;
		ModConfig.INSTANCE.save();
	}

	public static int[] position() {
		return new int[] {startX, startY};
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
		if (!enabled) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.player == null || !SparklingSafariClient.isInTargetArea()) {
			return;
		}

		Quadrants.Quadrant quadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (quadrant == null) {
			return;
		}

		drawList(graphics, client, quadrant);
	}
}
