package com.wiggox.wigaddons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class TinyCueTest {
	@Test
	void aCueWithADontAndAnAction() {
		TinyCue cue = TinyCue.parse("Sneak! and Don't jump!");
		assertEquals(Boolean.TRUE, cue.sneak());
		assertEquals(Boolean.FALSE, cue.jump());
		assertNull(cue.punch());
	}

	@Test
	void standIsNotSneaking() {
		TinyCue cue = TinyCue.parse("Stand! and Jump!");
		assertEquals(Boolean.FALSE, cue.sneak());
		assertEquals(Boolean.TRUE, cue.jump());
	}

	@Test
	void aSingleAndTheCurlyApostrophe() {
		assertEquals(Boolean.TRUE, TinyCue.parse("Punch!").punch());
		assertEquals(Boolean.FALSE, TinyCue.parse("Don\u2019t punch!").punch());
		assertEquals(Boolean.FALSE, TinyCue.parse("Don't sneak! and Don't jump! and Don't punch!").sneak());
	}

	@Test
	void textThatIsNotACueIsNotOne() {
		assertNull(TinyCue.parse("Welcome to the Mirrorverse"));
		assertNull(TinyCue.parse("Jump! and Jump!"));
		assertNull(TinyCue.parse("Jump! and dance"));
		assertNull(TinyCue.parse(""));
		assertNull(TinyCue.parse(null));
	}
}
