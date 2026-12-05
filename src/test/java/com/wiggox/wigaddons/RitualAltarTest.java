package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RitualAltarTest {
	private static final RitualAltar.Settings PLAIN = new RitualAltar.Settings(0, 0, 0, 0, false, false, 0, false);

	/** Every product at the same price both ways, so the results can be worked out by hand. */
	private static RitualAltar.Quote flat(double price) {
		return new RitualAltar.Quote(price, price);
	}

	@Test
	void theBonusChanceIs45PercentAndRisesWithTheMythicEndermitePet() {
		assertEquals(0.45, RitualAltar.bonusChance(0), 1e-9);
		assertEquals(0.5, RitualAltar.bonusChance(50), 1e-9);
		assertEquals(0.55, RitualAltar.bonusChance(100), 1e-9);
		assertEquals(0.55, RitualAltar.bonusChance(500), 1e-9); // capped at level 100
	}

	@Test
	void theEssenceMultiplierStacksTheThreeAttributes() {
		assertEquals(1.0, RitualAltar.essenceMultiplier(0, 10, 10), 1e-9); // Echoes of nothing do nothing
		assertEquals(1.1, RitualAltar.essenceMultiplier(10, 0, 0), 1e-9);
		assertEquals(1.1 + 0.1 * 0.2, RitualAltar.essenceMultiplier(10, 10, 0), 1e-9);
		assertEquals(1 + 0.1 * (1 + 0.2 * 1.5), RitualAltar.essenceMultiplier(10, 10, 10), 1e-9); // 1.13
	}

	@Test
	void buyingAndSellingPricesFollowTheOrderTypesAndTheTax() {
		RitualAltar.Quote q = new RitualAltar.Quote(120, 100);
		assertEquals(100.1, RitualAltar.buyPrice(q, true), 1e-9);
		assertEquals(120, RitualAltar.buyPrice(q, false), 1e-9);
		assertEquals(100, RitualAltar.sellPrice(q, false, 0), 1e-9);
		assertEquals(119.9, RitualAltar.sellPrice(q, true, 0), 1e-9);
		assertEquals(100 * 0.9875, RitualAltar.sellPrice(q, false, 1.25), 1e-9);
	}

	@Test
	void aSacrificeWorksOutFromTheWikisNumbers() {
		// everything at 1000 coins, no tax, no pet and no attributes
		RitualAltar.Result r = RitualAltar.calculate(RitualAltar.DRAGONS.get(0), PLAIN, id -> flat(1000));
		assertEquals(40 * 1000, r.cost(), 1e-6);
		assertEquals(20 * 1000, r.essenceValue(), 1e-6);
		// 0.45 of: 17.5 fragments at 81.93%, and 1 of each of the rest at their shares
		double perBonus = (0.8193 * 17.5 + 0.1084 + 0.0482 + 0.0241) * 1000;
		assertEquals(0.45 * perBonus, r.bonusValue(), 1e-6);
		assertEquals(r.essenceValue() + r.bonusValue() - r.cost(), r.profit(), 1e-6);
	}

	@Test
	void theBonusSharesAddUpToAWholeRoll() {
		assertEquals(1.0, RitualAltar.FRAGMENTS_SHARE + RitualAltar.RESIDUE_SHARE + RitualAltar.EYE_SHARE + RitualAltar.HORN_SHARE, 1e-9);
	}

	@Test
	void superiorAndHolyBootsGiveMoreEssence() {
		assertEquals(40, RitualAltar.DRAGONS.stream().filter(d -> d.name().equals("Superior")).findFirst().orElseThrow().bootsEssence());
		assertEquals(30, RitualAltar.DRAGONS.stream().filter(d -> d.name().equals("Holy")).findFirst().orElseThrow().bootsEssence());
		assertEquals(8, RitualAltar.DRAGONS.size());
	}

	@Test
	void aMissingPriceLeavesTheDragonOut() {
		Map<String, RitualAltar.Quote> prices = Map.of(
			RitualAltar.ESSENCE, flat(1), RitualAltar.RESIDUE, flat(1), RitualAltar.EYE, flat(1), RitualAltar.HORN, flat(1), "YOUNG_FRAGMENT", flat(1));
		assertNull(RitualAltar.calculate(RitualAltar.DRAGONS.get(1), PLAIN, prices::get));
		assertEquals(1, RitualAltar.calculateAll(PLAIN, prices::get).size());
	}

	@Test
	void theResultsComeBestFirst() {
		List<RitualAltar.Result> all = RitualAltar.calculateAll(PLAIN, id -> id.equals("SUPERIOR_FRAGMENT") ? flat(100_000) : flat(1000));
		for (int i = 1; i < all.size(); i++) {
			assertTrue(all.get(i - 1).profit() >= all.get(i).profit());
		}
		assertEquals("Superior", all.get(all.size() - 1).dragon().name());
	}

	@Test
	void thePetAndTheAttributesRaiseTheProfit() {
		RitualAltar.Settings maxed = new RitualAltar.Settings(100, 10, 10, 10, false, false, 0, false);
		RitualAltar.Result plain = RitualAltar.calculate(RitualAltar.DRAGONS.get(0), PLAIN, id -> flat(1000));
		RitualAltar.Result better = RitualAltar.calculate(RitualAltar.DRAGONS.get(0), maxed, id -> flat(1000));
		assertTrue(better.profit() > plain.profit());
		assertEquals(plain.cost(), better.cost(), 1e-6);
	}

	@Test
	void recyclingTheFragmentsBuysFewerAndLeavesThemOutOfTheProfit() {
		RitualAltar.Settings recycle = new RitualAltar.Settings(100, 0, 0, 0, false, false, 0, true);
		RitualAltar.Result r = RitualAltar.calculate(RitualAltar.DRAGONS.get(0), recycle, id -> flat(1000));
		double gained = 0.55 * 0.8193 * 17.5;
		assertEquals(gained, r.fragmentsRecycled(), 1e-9);
		assertEquals(40 - gained, r.fragmentsBought(), 1e-9);
		assertEquals((40 - gained) * 1000, r.cost(), 1e-6);
		// the rest of the bonus items are still sold, the fragments are not
		assertEquals(0.55 * (0.1084 + 0.0482 + 0.0241) * 1000, r.bonusValue(), 1e-6);
		// at the same price in and out (no spread, no tax) recycling and selling the fragments come to the same profit
		RitualAltar.Result sold = RitualAltar.calculate(RitualAltar.DRAGONS.get(0), new RitualAltar.Settings(100, 0, 0, 0, false, false, 0, false), id -> flat(1000));
		assertEquals(sold.profit(), r.profit(), 1e-6);
	}

	@Test
	void recyclingBeatsSellingWhenThereIsASpreadAndATax() {
		RitualAltar.Quote spread = new RitualAltar.Quote(1200, 1000);
		RitualAltar.Settings sell = new RitualAltar.Settings(100, 0, 0, 0, true, false, 1.25, false);
		RitualAltar.Settings recycle = new RitualAltar.Settings(100, 0, 0, 0, true, false, 1.25, true);
		assertTrue(RitualAltar.calculate(RitualAltar.DRAGONS.get(0), recycle, id -> spread).profit() > RitualAltar.calculate(RitualAltar.DRAGONS.get(0), sell, id -> spread).profit());
	}

	@Test
	void theAreaIsReadFromTheTabListLine() {
		assertEquals("Void Slate", RitualAltar.areaFromTab("Area: Void Slate"));
		assertEquals("Void Slate", RitualAltar.areaFromTab("\u00a7b\u00a7lArea: \u00a77\u23e3 Void Slate "));
		assertNull(RitualAltar.areaFromTab("Server: mini117DJ"));
		assertNull(RitualAltar.areaFromTab(null));
	}

	@Test
	void theBootsOfADragonAreRecognisedByTheirItemId() {
		assertEquals("Holy", RitualAltar.bootsOf("HOLY_DRAGON_BOOTS").name());
		assertEquals("Young", RitualAltar.bootsOf("YOUNG_DRAGON_BOOTS").name());
		assertNull(RitualAltar.bootsOf("HOLY_DRAGON_HELMET"));
		assertNull(RitualAltar.bootsOf("ENDER_BOOTS"));
		assertNull(RitualAltar.bootsOf(null));
	}

	@Test
	void theSacrificeAndBonusLinesAreRead() {
		RitualAltar.Sacrificed sacrificed = RitualAltar.parseSacrificed("SACRIFICE! You turned Holy Dragon Boots into 36 Dragon Essence!");
		assertEquals("Holy Dragon Boots", sacrificed.item());
		assertEquals(36, sacrificed.essence());
		RitualAltar.Bonus bonus = RitualAltar.parseBonus("BONUS LOOT! You also received 20x Holy Dragon Fragment from your sacrifice!");
		assertEquals(20, bonus.amount());
		assertEquals("Holy Dragon Fragment", bonus.item());
		RitualAltar.Bonus horn = RitualAltar.parseBonus("BONUS LOOT! You also received Dragon Horn from your sacrifice!");
		assertEquals(1, horn.amount());
		assertEquals("Dragon Horn", horn.item());
		assertNull(RitualAltar.parseSacrificed("BONUS LOOT! You also received 20x Holy Dragon Fragment from your sacrifice!"));
		assertNull(RitualAltar.parseBonus("hello"));
		assertEquals("HOLY_FRAGMENT", RitualAltar.productOf("Holy Dragon Fragment"));
		assertEquals(RitualAltar.RESIDUE, RitualAltar.productOf("Ritual Residue"));
		assertNull(RitualAltar.productOf("Something Else"));
	}

	@Test
	void sackLinesAreRead() {
		assertEquals(6700, RitualAltar.parseAmount("6.7k"), 1e-9);
		assertEquals(1234, RitualAltar.parseAmount("1,234"), 1e-9);
		assertEquals(1_200_000, RitualAltar.parseAmount("1.2M"), 1e-9);
		assertEquals(16, RitualAltar.storedIn("Stored: 16/6.7k"), 1e-9);
		assertEquals(-1, RitualAltar.storedIn("Right-Click for stack!"), 1e-9);
		assertEquals(6720, RitualAltar.capacityIn("Capacity: 6,720 of each item"));
		assertEquals(-1, RitualAltar.capacityIn("Multiple sacks sum their capacity!"));
	}
}
