package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BeachBallReadTest {
	@Test
	void readsTheNumberFromTheRealLine() {
		assertEquals(4, BeachBall.readBounces("2,182/1,807\u2764     Bounces: 4     299/299\u2748     103/103\u2764 (3)"));
	}

	@Test
	void readsThroughOddCharacters() {
		assertEquals(12, BeachBall.readBounces("Bounces:\u00a012"));
		assertEquals(12, BeachBall.readBounces("B\u200bounces:\u2009 12"));
		assertEquals(30, BeachBall.readBounces("B\u043eunces: 30"));
		assertEquals(7, BeachBall.readBounces("BOUNCES:7"));
	}

	@Test
	void noBounceLineGivesMinusOne() {
		assertEquals(-1, BeachBall.readBounces("2,182/1,807 299/299"));
		assertEquals(-1, BeachBall.readBounces(""));
	}
}
