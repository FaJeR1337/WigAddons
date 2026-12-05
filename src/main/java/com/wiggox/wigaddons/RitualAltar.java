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
	 */
	public record Settings(int petLevel, int essenceOfDragons, int echoOfEssence, int echoOfEchoes, boolean buyOrders, boolean sellOffers, double taxPercent) {
	}

	/** A dragon's result, in coins per pair of boots sacrificed. */
	public record Result(Dragon dragon, double cost, double essenceValue, double bonusValue, double profit) {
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
		double cost = BOOTS_FRAGMENTS * buyPrice(fragment, s.buyOrders());
		double essenceValue = dragon.bootsEssence() * essenceMultiplier(s.essenceOfDragons(), s.echoOfEssence(), s.echoOfEchoes())
			* sellPrice(essence, s.sellOffers(), s.taxPercent());
		double perBonus = FRAGMENTS_SHARE * FRAGMENTS_AVERAGE * sellPrice(fragment, s.sellOffers(), s.taxPercent())
			+ RESIDUE_SHARE * sellPrice(residue, s.sellOffers(), s.taxPercent())
			+ EYE_SHARE * sellPrice(eye, s.sellOffers(), s.taxPercent())
			+ HORN_SHARE * sellPrice(horn, s.sellOffers(), s.taxPercent());
		double bonusValue = bonusChance(s.petLevel()) * perBonus;
		return new Result(dragon, cost, essenceValue, bonusValue, essenceValue + bonusValue - cost);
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
