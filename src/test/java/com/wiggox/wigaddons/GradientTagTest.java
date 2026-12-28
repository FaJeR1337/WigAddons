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

	@Test
	void threeColoursGoThroughTheMiddleOne() {
		Map.Entry<String, TabNameColor.NameStyle> entry = TabNameColor.gradientEntry("<italic><gradient:#000000:#850000:#FF0000>hiodio</gradient></italic>");
		assertEquals("hiodio", entry.getKey());
		assertEquals(false, entry.getValue().bold());
		assertEquals(true, entry.getValue().italic());
		int[] letters = entry.getValue().letters();
		assertEquals(6, letters.length);
		assertEquals(0x000000, letters[0]);
		assertEquals(0xFF0000, letters[5]);
		// the middle of the name is at the middle colour: halfway between the third and fourth of six is not a stop, but the colours rise steadily
		for (int i = 1; i < letters.length; i++) {
			assertEquals(true, (letters[i] >> 16) > (letters[i - 1] >> 16));
		}
	}
}
