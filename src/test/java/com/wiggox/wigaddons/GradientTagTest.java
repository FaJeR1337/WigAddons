package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class GradientTagTest {
	@Test
	void theWiggoxTagGivesTheLettersOfTheOldList() {
		Map.Entry<String, TabNameColor.NameStyle> entry = TabNameColor.gradientEntry("<gradient:#8E2DE2:#4A00E0>Wiggox</gradient>");
		assertEquals("Wiggox", entry.getKey());
		assertArrayEquals(new int[] {0x8E2DE2, 0x8024E2, 0x731BE1, 0x6512E1, 0x5809E0, 0x4A00E0}, entry.getValue().letters());
	}

	@Test
	void boldAndItalicTagsAreRead() {
		Map.Entry<String, TabNameColor.NameStyle> entry = TabNameColor.gradientEntry("<bold><italic><gradient:#FF00FF:#8000FF>ocKebin</gradient></italic></bold>");
		assertEquals("ocKebin", entry.getKey());
		assertEquals(true, entry.getValue().bold());
		assertEquals(true, entry.getValue().italic());
		assertEquals(0xFF00FF, entry.getValue().letters()[0]);
		assertEquals(0x8000FF, entry.getValue().letters()[6]);
		assertEquals(7, entry.getValue().letters().length);
	}
}
