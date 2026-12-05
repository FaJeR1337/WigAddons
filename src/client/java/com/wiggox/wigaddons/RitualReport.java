package com.wiggox.wigaddons;

import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/** /wig ritual: the profit of the Ritual Altar run for each dragon's boots, from live Bazaar prices and the Ritual Altar settings. */
public final class RitualReport {
	private static final int GREEN = 0x55FF55;
	private static final int RED = 0xFF5555;
	private static final int YELLOW = 0xFFFF55;
	private static final int GRAY = 0xAAAAAA;

	private RitualReport() {
	}

	public static RitualAltar.Settings settings() {
		WigConfig c = WigState.config;
		return new RitualAltar.Settings(c.ritualPetLevel, c.ritualEssenceOfDragons, c.ritualEchoOfEssence, c.ritualEchoOfEchoes,
			c.ritualBuyOrders, c.ritualSellOffers, c.ritualTaxPercent, c.ritualRecycle);
	}

	/** Gets the prices, and when they are in prints the table in the chat. */
	public static int run() {
		Chat.info("Ritual Altar: fetching the Bazaar prices...");
		RitualPrices.fetch().whenComplete((prices, error) -> Minecraft.getInstance().execute(() -> {
			if (error != null) {
				Chat.error("Ritual Altar: no prices (" + rootMessage(error) + ").");
			} else {
				print(prices);
			}
		}));
		return 1;
	}

	static String rootMessage(Throwable error) {
		Throwable cause = error;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
	}

	static String coins(double value) {
		return String.format("%,.0f", value);
	}

	private static void print(Map<String, RitualAltar.Quote> prices) {
		RitualAltar.Settings s = settings();
		List<RitualAltar.Result> results = RitualAltar.calculateAll(s, prices::get);
		long age = RitualPrices.ageSeconds();
		if (age > 120) {
			Chat.error("The Bazaar's prices are " + age / 60 + " minutes old.");
		}
		if (results.isEmpty()) {
			Chat.error("Ritual Altar: the Bazaar has no prices for the fragments or the rewards.");
			return;
		}
		for (RitualAltar.Result r : results) {
			double perFragment = r.cost() / Math.max(1e-9, r.fragmentsBought());
			double minimum = WigState.config.ritualMinProfit;
			boolean worth = r.profit() > 0 && r.profit() >= minimum;
			Chat.info(r.dragon().name() + ": " + coins(perFragment) + "/frag, " + (r.profit() >= 0 ? "+" : "") + coins(r.profit()) + " profit"
				+ (r.profit() > 0 && !worth ? " (below the minimum " + coins(minimum) + ")" : ""), worth ? GREEN : r.profit() > 0 ? YELLOW : RED);
		}
	}
}
