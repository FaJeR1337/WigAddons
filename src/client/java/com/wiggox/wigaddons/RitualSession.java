package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * The profit of a stay in the ritual area. While the area (the tab list's "Area:" line, Void Slate) is the one the settings name, each pair of
 * dragon boots that leaves the hand at the altar counts as a sacrifice worth what the calculator says it earns.
 */
public final class RitualSession {
	/** Set by the dev test to stand in for the tab list. */
	public static volatile String forcedArea;

	private static final Map<String, Integer> sacrifices = new java.util.LinkedHashMap<>();
	private static final Map<String, Double> profits = new java.util.HashMap<>();
	private static double total;
	private static long startedAt;
	private static boolean inArea;
	private static String heldBoots;
	private static int heldCount;
	private static long lastPriceTry;

	private RitualSession() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RitualSession::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("wigaddons", "ritual_hud"), (graphics, tracker) -> {
			Minecraft mc = Minecraft.getInstance();
			if (!WigState.config.ritualSession || !inArea) {
				return;
			}
			HudOverlay.draw(graphics, mc, "Ritual session", TimeFormat.clock((System.currentTimeMillis() - startedAt) / 1000), ItemStack.EMPTY, lines());
		});
	}

	public static boolean inArea() {
		return inArea;
	}

	public static void reset() {
		sacrifices.clear();
		total = 0;
		startedAt = System.currentTimeMillis();
	}

	public static List<String> lines() {
		List<String> lines = new ArrayList<>();
		int count = sacrifices.values().stream().mapToInt(Integer::intValue).sum();
		lines.add(count + (count == 1 ? " sacrifice" : " sacrifices") + ": " + String.format("%+,.0f", total) + " coins");
		double hours = Math.max(1e-9, (System.currentTimeMillis() - startedAt) / 3_600_000.0);
		if (count > 0) {
			lines.add(String.format("%+,.0f coins/h", total / hours));
		}
		return lines;
	}

	/** The area named by the tab list, or null. */
	private static String area(Minecraft mc) {
		if (forcedArea != null) {
			return forcedArea;
		}
		String sidebar = sidebarArea(mc);
		if (sidebar != null) {
			return sidebar;
		}
		if (mc.getConnection() == null) {
			return null;
		}
		for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
			Component name = info.getTabListDisplayName();
			if (name == null) {
				continue;
			}
			String area = RitualAltar.areaFromTab(name.getString());
			if (area != null) {
				return area;
			}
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
		String wanted = WigState.config.ritualArea.trim();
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
		boolean now = area != null && area.equalsIgnoreCase(config.ritualArea.trim());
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
		// the boots in the hand are gone, or one fewer: a sacrifice
		if (heldBoots != null && Compat.screen(mc) == null) {
			boolean sameBoots = heldBoots.equals(id);
			if (!sameBoots || count < heldCount) {
				record(heldBoots, 1);
			}
		}
		heldBoots = id;
		heldCount = count;
	}

	private static void record(String id, int number) {
		RitualAltar.Dragon dragon = RitualAltar.bootsOf(id);
		if (dragon == null) {
			return;
		}
		Double profit = profits.get(dragon.name());
		if (profit == null) {
			long now = System.currentTimeMillis();
			if (now - lastPriceTry > 5000) {
				lastPriceTry = now;
				RitualPrices.fetch().thenAccept(prices -> {
					Double p = RitualAltar.calculate(dragon, RitualReport.settings(), prices::get).profit();
					profits.put(dragon.name(), p);
					count(dragon.name(), number, p);
				});
			}
			return;
		}
		count(dragon.name(), number, profit);
	}

	private static void count(String name, int number, double profit) {
		sacrifices.merge(name, number, Integer::sum);
		total += profit * number;
	}

	/** Forget the prices worked out, after the settings changed. */
	public static void settingsChanged() {
		profits.clear();
	}
}
