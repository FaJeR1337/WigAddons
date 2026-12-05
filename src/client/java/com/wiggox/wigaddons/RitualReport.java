package com.wiggox.wigaddons;

import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/** /wig ritual: the profit of the Ritual Altar run for each dragon's boots, from live Bazaar prices and the Ritual Altar settings. */
public final class RitualReport {
	private static final int GREEN = 0x55FF55;
	private static final int RED = 0xFF5555;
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

	private static String rootMessage(Throwable error) {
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
		Chat.info("Ritual Altar, per pair of boots (" + RitualAltar.BOOTS_FRAGMENTS + " fragments): " + (s.buyOrders() ? "fragments from buy orders" : "fragments instant bought")
			+ ", " + (s.sellOffers() ? "sold with sell offers" : "sold instantly") + ", " + s.taxPercent() + "% tax"
			+ (s.recycleFragments() ? ", the fragments gained put into the next boots." : "."), GRAY);
		Chat.info("Pet " + (s.petLevel() > 0 ? "Mythic Endermite " + s.petLevel() + " (" + String.format("%.1f", RitualAltar.bonusChance(s.petLevel()) * 100) + "% bonus roll)" : "none (45% bonus roll)")
			+ ", Essence of Dragons " + s.essenceOfDragons() + ", Echo of Essence " + s.echoOfEssence() + ", Echo of Echoes " + s.echoOfEchoes()
			+ " (essence x" + String.format("%.3f", RitualAltar.essenceMultiplier(s.essenceOfDragons(), s.echoOfEssence(), s.echoOfEchoes())) + ").", GRAY);
		if (results.isEmpty()) {
			Chat.error("Ritual Altar: the Bazaar has no prices for the fragments or the rewards.");
			return;
		}
		int place = 1;
		for (RitualAltar.Result r : results) {
			String line = "#" + place++ + " " + r.dragon().name() + ": " + (r.profit() >= 0 ? "+" : "") + coins(r.profit()) + " coins ("
				+ String.format("%+.0f", r.returnOnCost() * 100) + "%)  cost " + coins(r.cost()) + (s.recycleFragments() ? " (" + String.format("%.1f", r.fragmentsBought()) + " fragments bought)" : "") + ", essence " + coins(r.essenceValue()) + ", bonus items " + coins(r.bonusValue());
			Chat.info(line, r.profit() >= 0 ? GREEN : RED);
		}
		RitualAltar.Result best = results.get(0);
		Chat.info(best.profit() > 0 ? "Best: " + best.dragon().name() + " boots, " + coins(best.profit()) + " coins a sacrifice."
			: "Nothing makes a profit with these settings; the best is " + best.dragon().name() + " at " + coins(best.profit()) + ".", GRAY);
	}
}
