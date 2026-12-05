package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * The Draconic Altar's numbers (from the SkyBlock wiki) and the profit of the Ritual Altar run: buy the fragments of a
 * dragon, craft its boots, sacrifice them. All the maths is here, away from the game, so it can be tested.
 *
 * <p>What the wiki says, and what this uses:
 * <ul>
 * <li>Boots of every dragon take 40 of that dragon's fragments to craft.</li>
 * <li>A sacrifice always gives Dragon Essence: 20 for the boots of Young, Old, Strong, Wise, Unstable and Protector, 40 for
 * Superior and 30 for Holy.</li>
 * <li>There is a 45% chance of a bonus roll, raised by up to 10% (0.1% a level) by a Mythic Endermite Pet's Sacrificer.
 * Taken as percentage points: a level 100 pet makes it 55%.</li>
 * <li>A bonus roll is 15 to 20 of the dragon's fragments (81.93%), 1 Ritual Residue (10.84%), 1 Summoning Eye (4.82%) or
 * 1 Dragon Horn (2.41%).</li>
 * <li>Essence of Dragons gives +1% Dragon Essence a level, Echo of Essence makes Essence attributes +2% stronger a level,
 * and Echo of Echoes makes "Echo" attributes +5% stronger a level. Taken as multiplying each other:
 * the essence is {@code 1 + 0.01 * essenceOfDragons * (1 + 0.02 * echoOfEssence * (1 + 0.05 * echoOfEchoes))}.</li>
 * </ul>
 * The wiki doesn't say how the pet's bonus and the attributes combine, nor how the essence is rounded: both are assumptions.
 */
public final class RitualAltar {
	public static final int BOOTS_FRAGMENTS = 40;
	public static final double BONUS_CHANCE = 0.45;
	public static final double FRAGMENTS_SHARE = 0.8193;
	public static final double RESIDUE_SHARE = 0.1084;
	public static final double EYE_SHARE = 0.0482;
	public static final double HORN_SHARE = 0.0241;
	/** 15 to 20 fragments: the average. */
	public static final double FRAGMENTS_AVERAGE = 17.5;

	public static final String ESSENCE = "ESSENCE_DRAGON";
	public static final String RESIDUE = "RITUAL_RESIDUE";
	public static final String EYE = "SUMMONING_EYE";
	public static final String HORN = "DRAGON_HORN";

	/** A dragon: its name, the Bazaar id of its fragment and the essence its boots give. */
	public record Dragon(String name, String fragmentId, int bootsEssence) {
	}

	public static final List<Dragon> DRAGONS = List.of(
		new Dragon("Young", "YOUNG_FRAGMENT", 20),
		new Dragon("Old", "OLD_FRAGMENT", 20),
		new Dragon("Strong", "STRONG_FRAGMENT", 20),
		new Dragon("Wise", "WISE_FRAGMENT", 20),
		new Dragon("Unstable", "UNSTABLE_FRAGMENT", 20),
		new Dragon("Protector", "PROTECTOR_FRAGMENT", 20),
		new Dragon("Superior", "SUPERIOR_FRAGMENT", 40),
		new Dragon("Holy", "HOLY_FRAGMENT", 30));

	/** A Bazaar product's prices: what an instant buy costs, and what an instant sell pays. */
	public record Quote(double instantBuy, double instantSell) {
	}

	/**
	 * What the calculation depends on.
	 *
	 * @param petLevel Mythic Endermite Pet level, 0 for none (1 to 100)
	 * @param essenceOfDragons the attribute's level, 0 to 10
	 * @param echoOfEssence the attribute's level, 0 to 10
	 * @param echoOfEchoes the attribute's level, 0 to 10
	 * @param buyOrders buy the fragments with buy orders (the highest order and 0.1) and not by instant buys
	 * @param sellOffers sell what comes out with sell offers (the lowest offer less 0.1) and not by instant sells
	 * @param taxPercent the Bazaar's tax on selling, as a percentage
	 * @param recycleFragments the fragments a sacrifice gives are not profit: they are put into the next boots, so fewer have to
	 *     be bought (an average of {@code bonusChance * 81.93% * 17.5} fewer for each pair of boots)
	 */
	public record Settings(int petLevel, int essenceOfDragons, int echoOfEssence, int echoOfEchoes, boolean buyOrders, boolean sellOffers, double taxPercent,
		boolean recycleFragments) {
	}

	/** A dragon's result, in coins per pair of boots sacrificed. */
	public record Result(Dragon dragon, double cost, double essenceValue, double bonusValue, double profit, double fragmentsBought, double fragmentsRecycled) {
		public double revenue() {
			return essenceValue + bonusValue;
		}

		/** Profit as a share of the cost. */
		public double returnOnCost() {
			return cost <= 0 ? 0 : profit / cost;
		}
	}

	private RitualAltar() {
	}

	/** What a "SACRIFICE! You turned Holy Dragon Boots into 36 Dragon Essence!" line says. */
	public record Sacrificed(String item, int essence) {
	}

	/** What a "BONUS LOOT! You also received 20x Holy Dragon Fragment from your sacrifice!" line says. */
	public record Bonus(int amount, String item) {
	}

	private static final java.util.regex.Pattern SACRIFICED = java.util.regex.Pattern.compile("SACRIFICE!\\s*You turned (.+?) into ([\\d,]+) Dragon Essence");
	private static final java.util.regex.Pattern BONUS = java.util.regex.Pattern.compile("BONUS LOOT!\\s*You also received (?:([\\d,]+)x )?(.+?) from your sacrifice");

	/** The sacrifice a chat message (colour codes left out) reports, or null. */
	public static Sacrificed parseSacrificed(String plain) {
		java.util.regex.Matcher m = SACRIFICED.matcher(plain);
		return m.find() ? new Sacrificed(m.group(1).trim(), Integer.parseInt(m.group(2).replace(",", ""))) : null;
	}

	/** The bonus loot a chat message (colour codes left out) reports, or null. */
	public static Bonus parseBonus(String plain) {
		java.util.regex.Matcher m = BONUS.matcher(plain);
		return m.find() ? new Bonus(m.group(1) == null ? 1 : Integer.parseInt(m.group(1).replace(",", "")), m.group(2).trim()) : null;
	}

	/** The Bazaar product of a bonus item's name ("Holy Dragon Fragment", "Ritual Residue"), or null when it is not one that is priced. */
	public static String productOf(String itemName) {
		if (itemName.endsWith(" Dragon Fragment")) {
			String type = itemName.substring(0, itemName.length() - " Dragon Fragment".length()).trim();
			for (Dragon dragon : DRAGONS) {
				if (dragon.name().equalsIgnoreCase(type)) {
					return dragon.fragmentId();
				}
			}
			return null;
		}
		return switch (itemName) {
			case "Ritual Residue" -> RESIDUE;
			case "Summoning Eye" -> EYE;
			case "Dragon Horn" -> HORN;
			default -> null;
		};
	}

	private static final java.util.regex.Pattern STORED = java.util.regex.Pattern.compile("Stored:\\s*([\\d.,]+[kKmM]?)\\s*/\\s*([\\d.,]+[kKmM]?)");
	private static final java.util.regex.Pattern CAPACITY = java.util.regex.Pattern.compile("Capacity:\\s*([\\d,]+) of each item");

	/** A number as a sack writes it: "16", "1,234", "6.7k", "1.2M". */
	public static double parseAmount(String text) {
		String t = text.trim().replace(",", "");
		double scale = 1;
		char last = t.charAt(t.length() - 1);
		if (last == 'k' || last == 'K') {
			scale = 1_000;
			t = t.substring(0, t.length() - 1);
		} else if (last == 'm' || last == 'M') {
			scale = 1_000_000;
			t = t.substring(0, t.length() - 1);
		}
		return Double.parseDouble(t) * scale;
	}

	/** How much of an item a sack's line "Stored: 16/6.7k" says is in it, or -1. */
	public static double storedIn(String line) {
		java.util.regex.Matcher m = STORED.matcher(line);
		return m.find() ? parseAmount(m.group(1)) : -1;
	}

	/** What a sack's line "Capacity: 6,720 of each item" says each item may reach, or -1. */
	public static int capacityIn(String line) {
		java.util.regex.Matcher m = CAPACITY.matcher(line);
		return m.find() ? Integer.parseInt(m.group(1).replace(",", "")) : -1;
	}

	/** The area in a tab list line like "Area: Void Slate" (colour codes and a symbol before the name left out), or null for any other line. */
	public static String areaFromTab(String line) {
		if (line == null) {
			return null;
		}
		String plain = line.replaceAll("\u00a7.", "").trim();
		if (!plain.regionMatches(true, 0, "Area:", 0, 5)) {
			return null;
		}
		return plain.substring(5).replaceAll("^[^\\p{L}\\p{N}]+", "").trim();
	}

	/** Which dragon an item id like "HOLY_DRAGON_BOOTS" is the boots of, or null for any other item. */
	public static Dragon bootsOf(String itemId) {
		if (itemId == null || !itemId.endsWith("_DRAGON_BOOTS")) {
			return null;
		}
		String prefix = itemId.substring(0, itemId.length() - "_DRAGON_BOOTS".length());
		for (Dragon dragon : DRAGONS) {
			if (dragon.name().equalsIgnoreCase(prefix)) {
				return dragon;
			}
		}
		return null;
	}

	/** The chance of a bonus roll: 45%, and 0.1% more for each level of a Mythic Endermite Pet. */
	public static double bonusChance(int petLevel) {
		return BONUS_CHANCE + 0.001 * Math.max(0, Math.min(100, petLevel));
	}

	/** What the Dragon Essence of a sacrifice is multiplied by. */
	public static double essenceMultiplier(int essenceOfDragons, int echoOfEssence, int echoOfEchoes) {
		int ed = Math.max(0, Math.min(10, essenceOfDragons));
		int ee = Math.max(0, Math.min(10, echoOfEssence));
		int eoe = Math.max(0, Math.min(10, echoOfEchoes));
		return 1 + 0.01 * ed * (1 + 0.02 * ee * (1 + 0.05 * eoe));
	}

	/** The price paid for one of the product: a buy order's, or an instant buy's. */
	public static double buyPrice(Quote quote, boolean buyOrders) {
		return buyOrders ? quote.instantSell() + 0.1 : quote.instantBuy();
	}

	/** The coins got for selling one of the product, after the tax: by a sell offer, or an instant sell. */
	public static double sellPrice(Quote quote, boolean sellOffers, double taxPercent) {
		double price = sellOffers ? quote.instantBuy() - 0.1 : quote.instantSell();
		return price * (1 - taxPercent / 100.0);
	}

	/** One dragon's result; null when a price it needs is missing. */
	public static Result calculate(Dragon dragon, Settings s, Function<String, Quote> quotes) {
		Quote fragment = quotes.apply(dragon.fragmentId());
		Quote essence = quotes.apply(ESSENCE);
		Quote residue = quotes.apply(RESIDUE);
		Quote eye = quotes.apply(EYE);
		Quote horn = quotes.apply(HORN);
		if (fragment == null || essence == null || residue == null || eye == null || horn == null) {
			return null;
		}
		double chance = bonusChance(s.petLevel());
		double fragmentsGained = chance * FRAGMENTS_SHARE * FRAGMENTS_AVERAGE;
		// recycled, the fragments gained go into the next boots: that many fewer are bought, and they are not sold
		double recycled = s.recycleFragments() ? Math.min(BOOTS_FRAGMENTS, fragmentsGained) : 0;
		double bought = BOOTS_FRAGMENTS - recycled;
		double cost = bought * buyPrice(fragment, s.buyOrders());
		double essenceValue = dragon.bootsEssence() * essenceMultiplier(s.essenceOfDragons(), s.echoOfEssence(), s.echoOfEchoes())
			* sellPrice(essence, s.sellOffers(), s.taxPercent());
		double perBonus = (s.recycleFragments() ? 0 : FRAGMENTS_SHARE * FRAGMENTS_AVERAGE * sellPrice(fragment, s.sellOffers(), s.taxPercent()))
			+ RESIDUE_SHARE * sellPrice(residue, s.sellOffers(), s.taxPercent())
			+ EYE_SHARE * sellPrice(eye, s.sellOffers(), s.taxPercent())
			+ HORN_SHARE * sellPrice(horn, s.sellOffers(), s.taxPercent());
		double bonusValue = chance * perBonus;
		return new Result(dragon, cost, essenceValue, bonusValue, essenceValue + bonusValue - cost, bought, recycled);
	}

	/** Every dragon's result with the best profit first; dragons with a price missing are left out. */
	public static List<Result> calculateAll(Settings s, Function<String, Quote> quotes) {
		List<Result> results = new ArrayList<>();
		for (Dragon dragon : DRAGONS) {
			Result r = calculate(dragon, s, quotes);
			if (r != null) {
				results.add(r);
			}
		}
		results.sort(Comparator.comparingDouble(Result::profit).reversed());
		return results;
	}
}
