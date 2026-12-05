package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * The profit of a stay in the ritual area. While the area (the place the scoreboard names, Void Slate) is the one the settings name, each pair of
 * dragon boots that leaves the hand at the altar counts as a sacrifice worth what the calculator says it earns.
 */
public final class RitualSession {
	/** Set by the dev test to stand in for the tab list. */
	public static volatile String forcedArea;

	private static final Map<String, Double> profits = new java.util.HashMap<>();
	private static double total;
	private static long startedAt;
	private static boolean inArea;
	private static String heldBoots;
	private static String lastBoots;
	private static int heldCount;
	private static long lastPriceTry;

	private RitualSession() {
	}

	private static final String AREA = "Void Slate";
	private static final long IDLE_MS = 30_000;
	private static final int TITLE = 0xFFAA55FF;
	private static final int GOLD = 0xFFFFAA00;
	private static final int AQUA = 0xFF55FFFF;
	private static final int RED = 0xFFFF5555;

	private static int sacrificed;
	private static long uptimeMs;
	private static long lastSacrifice;
	private static long lastTick;

	private static int boxLeft;
	private static int boxTop;
	private static int boxWidth;
	private static int boxHeight;
	private static boolean dragging;
	private static double grabX;
	private static double grabY;

	private static boolean over(double x, double y) {
		return x >= boxLeft - 2 && x <= boxLeft + boxWidth + 2 && y >= boxTop - 2 && y <= boxTop + boxHeight + 2;
	}

	/** In the inventory (or any container), the box can be picked up with the left mouse button and put down somewhere else. */
	private static void hookScreen(net.minecraft.client.gui.screens.Screen screen) {
		net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
			if (WigState.config.ritualSession && inArea && event.button() == 0 && over(event.x(), event.y())) {
				dragging = true;
				grabX = event.x() - boxLeft;
				grabY = event.y() - boxTop;
				return false;
			}
			return true;
		});
		net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseDrag(screen).register((s, event, dx, dy) -> {
			if (!dragging) {
				return true;
			}
			Minecraft mc = Minecraft.getInstance();
			WigState.config.ritualHudX = Math.max(0, Math.min(1, (event.x() - grabX) / Math.max(1, mc.getWindow().getGuiScaledWidth())));
			WigState.config.ritualHudY = Math.max(0, Math.min(1, (event.y() - grabY) / Math.max(1, mc.getWindow().getGuiScaledHeight())));
			return false;
		});
		net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> {
			if (!dragging) {
				return true;
			}
			dragging = false;
			WigState.saveConfig();
			return false;
		});
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RitualSession::tick);
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				onMessage(message);
			}
		});
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
				dragging = false;
				hookScreen(screen);
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("wigaddons", "ritual_hud"), (graphics, tracker) -> {
			Minecraft mc = Minecraft.getInstance();
			if (!WigState.config.ritualSession || !inArea) {
				return;
			}
			draw(graphics, mc);
		});
	}

	public static boolean inArea() {
		return inArea;
	}

	public static void reset() {
		sacrificed = 0;
		total = 0;
		uptimeMs = 0;
		lastSacrifice = 0;
	}

	public static void resetTotal() {
		WigState.config.ritualTotalProfit = 0;
		WigState.saveConfig();
	}

	private static boolean paused() {
		return lastSacrifice == 0 || System.currentTimeMillis() - lastSacrifice > IDLE_MS;
	}

	static String uptime() {
		long totalSeconds = uptimeMs / 1000;
		if (totalSeconds < 60) {
			return String.format("%.1fs", uptimeMs / 1000.0);
		}
		long h = totalSeconds / 3600;
		long m = totalSeconds % 3600 / 60;
		long sec = totalSeconds % 60;
		return (h > 0 ? h + "h " : "") + m + "m " + sec + "s";
	}

	private static void draw(net.minecraft.client.gui.GuiGraphicsExtractor graphics, Minecraft mc) {
		WigConfig config = WigState.config;
		net.minecraft.client.gui.Font font = mc.font;
		Component title = Component.literal("Ritual Profit Tracker").withStyle(net.minecraft.ChatFormatting.BOLD);
		String items = sacrificed + (sacrificed == 1 ? " Item Sacrificed" : " Items Sacrificed");
		String session = "Session Profit: ";
		String sessionValue = String.format("%,.0f coins", total);
		String totalLabel = "Total Profit: ";
		String totalValue = String.format("%,.0f coins", config.ritualTotalProfit);
		String upLabel = "Total Uptime: ";
		String upValue = uptime();
		String pausedText = paused() ? " (Paused!)" : "";
		int width = Math.max(Math.max(font.width(title), font.width(items)),
			Math.max(Math.max(font.width(session + sessionValue), font.width(totalLabel + totalValue)), font.width(upLabel + upValue + pausedText)));
		int lineHeight = font.lineHeight + 2;
		int height = lineHeight * 5;
		double scale = config.hudScale;
		// the top left corner stays where it is put: the box only grows to the right and down (until it would leave the screen)
		int left = (int) Math.round(Math.max(0, Math.min(config.ritualHudX * mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledWidth() - width * scale)));
		int top = (int) Math.round(Math.max(0, Math.min(config.ritualHudY * mc.getWindow().getGuiScaledHeight(), mc.getWindow().getGuiScaledHeight() - height * scale)));
		boxLeft = left;
		boxTop = top;
		boxWidth = (int) Math.round(width * scale);
		boxHeight = (int) Math.round(height * scale);
		if (Compat.screen(mc) instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
			// a thin frame while the inventory is open: this is the part that can be dragged
			int frame = dragging ? 0xFFFFFFFF : 0x88FFFFFF;
			graphics.fill(left - 2, top - 2, left + boxWidth + 2, top - 1, frame);
			graphics.fill(left - 2, top + boxHeight + 1, left + boxWidth + 2, top + boxHeight + 2, frame);
			graphics.fill(left - 2, top - 1, left - 1, top + boxHeight + 1, frame);
			graphics.fill(left + boxWidth + 1, top - 1, left + boxWidth + 2, top + boxHeight + 1, frame);
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(left, top);
		graphics.pose().scale((float) scale, (float) scale);
		graphics.text(font, title, 0, 0, TITLE, true);
		graphics.text(font, items, 0, lineHeight, GOLD, true);
		graphics.text(font, session, 0, lineHeight * 2, GOLD, true);
		graphics.text(font, sessionValue, font.width(session), lineHeight * 2, GOLD, true);
		graphics.text(font, totalLabel, 0, lineHeight * 3, GOLD, true);
		graphics.text(font, totalValue, font.width(totalLabel), lineHeight * 3, GOLD, true);
		graphics.text(font, upLabel, 0, lineHeight * 4, GOLD, true);
		graphics.text(font, upValue, font.width(upLabel), lineHeight * 4, AQUA, true);
		if (!pausedText.isEmpty()) {
			graphics.text(font, pausedText, font.width(upLabel + upValue), lineHeight * 4, RED, true);
		}
		graphics.pose().popMatrix();
	}

	/** The area named by the scoreboard's side panel, or null. */
	private static String area(Minecraft mc) {
		if (forcedArea != null) {
			return forcedArea;
		}
		String sidebar = sidebarArea(mc);
		if (sidebar != null) {
			return sidebar;
		}
		return null;
	}

	/** The place the scoreboard's side panel names (the line with the pin: "Void Slate"), or null. */
	private static String sidebarArea(Minecraft mc) {
		if (mc.level == null) {
			return null;
		}
		net.minecraft.world.scores.Scoreboard board = mc.level.getScoreboard();
		net.minecraft.world.scores.Objective objective = board.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
		if (objective == null) {
			return null;
		}
		String wanted = AREA;
		for (net.minecraft.world.scores.PlayerScoreEntry entry : board.listPlayerScores(objective)) {
			net.minecraft.world.scores.PlayerTeam team = board.getPlayersTeam(entry.owner());
			String text = net.minecraft.world.scores.PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner())).getString();
			String plain = text.replaceAll("\u00a7.", "").replaceAll("[^\\p{L}\\p{N} ']", "").trim();
			if (plain.equalsIgnoreCase(wanted)) {
				return plain;
			}
		}
		return null;
	}

	private static String bootsId(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		String id = data.copyTag().getStringOr("id", "");
		return RitualAltar.bootsOf(id) == null ? null : id;
	}

	private static void tick(Minecraft mc) {
		WigConfig config = WigState.config;
		if (!config.ritualSession || mc.player == null) {
			inArea = false;
			return;
		}
		String area = area(mc);
		boolean now = area != null && area.equalsIgnoreCase(AREA);
		long clock = System.currentTimeMillis();
		if (now && !paused() && lastTick != 0) {
			uptimeMs += Math.min(1000, clock - lastTick);
		}
		lastTick = clock;
		if (now && !inArea) {
			reset();
		}
		inArea = now;
		if (!now) {
			heldBoots = null;
			return;
		}
		ItemStack held = mc.player.getMainHandItem();
		String id = bootsId(held);
		int count = id == null ? 0 : held.getCount();
		// remembered for the sacrifice message, which does not always say which boots it was
		if (id != null) {
			lastBoots = id;
		}
		heldBoots = id;
		heldCount = count;
	}

	/** The chat message a sacrifice at the altar prints: it has "SACRIFICE!" in it. */
	static boolean isSacrifice(String plain) {
		return plain != null && plain.contains("SACRIFICE!");
	}

	/** The dragon a sacrifice message names ("... Holy Dragon Boots ..."), or null. */
	static RitualAltar.Dragon dragonIn(String plain) {
		for (RitualAltar.Dragon dragon : RitualAltar.DRAGONS) {
			if (plain.toLowerCase().contains(dragon.name().toLowerCase() + " dragon")) {
				return dragon;
			}
		}
		return null;
	}

	private static void onMessage(Component message) {
		if (!WigState.config.ritualSession || !inArea) {
			return;
		}
		String plain = message.getString().replaceAll("\u00a7.", "");
		if (!isSacrifice(plain)) {
			return;
		}
		RitualAltar.Dragon dragon = dragonIn(plain);
		if (dragon == null) {
			dragon = RitualAltar.bootsOf(lastBoots);
		}
		record(dragon);
	}

	/** One more sacrifice, worth what the calculator says that dragon's boots earn (nothing, when it is not known which boots). */
	private static void record(RitualAltar.Dragon dragon) {
		if (dragon == null) {
			Minecraft.getInstance().execute(() -> count("?", 1, 0));
			return;
		}
		Double profit = profits.get(dragon.name());
		if (profit != null) {
			Minecraft.getInstance().execute(() -> count(dragon.name(), 1, profit));
			return;
		}
		RitualPrices.fetch().thenAccept(prices -> {
			double p = RitualAltar.calculate(dragon, RitualReport.settings(), prices::get).profit();
			profits.put(dragon.name(), p);
			Minecraft.getInstance().execute(() -> count(dragon.name(), 1, p));
		});
	}

	private static void count(String name, int number, double profit) {
		sacrificed += number;
		total += profit * number;
		lastSacrifice = System.currentTimeMillis();
		WigState.config.ritualTotalProfit += profit * number;
		WigState.saveConfig();
	}

	/** Forget the prices worked out, after the settings changed. */
	public static void settingsChanged() {
		profits.clear();
	}
}
