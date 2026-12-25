package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AutoclickerToolTest {
	@Test
	void rarityLinesEndingInPickaxeOrDrillCount() {
		assertTrue(Autoclicker.isToolTypeLine("SPECIAL DUNGEON PICKAXE"));
		assertTrue(Autoclicker.isToolTypeLine("LEGENDARY PICKAXE"));
		assertTrue(Autoclicker.isToolTypeLine("MYTHIC DRILL"));
		assertTrue(Autoclicker.isToolTypeLine("  EPIC DRILL a "));
		assertTrue(Autoclicker.isToolTypeLine("MYTHIC PICKAXE"));
		assertTrue(Autoclicker.isToolTypeLine("UNCOMMON PICKAXE"));
	}

	@Test
	void otherLinesDoNot() {
		assertFalse(Autoclicker.isToolTypeLine("LEGENDARY SWORD"));
		assertFalse(Autoclicker.isToolTypeLine("While in The Catacombs, use the pickaxe"));
		assertFalse(Autoclicker.isToolTypeLine("Breaking Power 8 Drill"));
		assertFalse(Autoclicker.isToolTypeLine("PICKAXE POWER 8"));
		assertFalse(Autoclicker.isToolTypeLine(""));
	}
}
