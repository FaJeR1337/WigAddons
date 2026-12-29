package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MobHighlightPetTest {
	@Test
	void petNamesAreRecognised() {
		assertTrue(MobHighlight.isPetName("[Lv100] Wiggox's Wolf"));
		assertTrue(MobHighlight.isPetName("[Lv 7] ocKebin's Black Cat"));
		assertTrue(MobHighlight.isPetName("  [Lv1] Steve's Mythic Endermite"));
	}

	@Test
	void mobNamesAreNot() {
		assertFalse(MobHighlight.isPetName("[Lv51] Precursor Drone"));
		assertFalse(MobHighlight.isPetName("Graveyard Zombie 100/100"));
		assertFalse(MobHighlight.isPetName("Scatha"));
		assertFalse(MobHighlight.isPetName(null));
	}
}
