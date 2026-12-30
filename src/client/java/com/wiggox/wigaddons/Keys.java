package com.wiggox.wigaddons;

/**
 * How a picked key or mouse button is kept in the settings. A keyboard key is its code in the game's own numbering. A mouse button is
 * {@link #MOUSE_BASE} plus its place in the order left 0, right 1, middle 2, then the side buttons, the same in every game version
 * (26.3 numbers the buttons and keys another way than 26.2). 0 and -1 are none, and {@link #LEFT_MOUSE} the left button.
 */
public final class Keys {
	public static final int MOUSE_BASE = 1000;
	public static final int LEFT_MOUSE = -2;

	private Keys() {
	}

	public static boolean isMouse(int code) {
		return code >= MOUSE_BASE && code < MOUSE_BASE + 10;
	}

	public static int mouseCode(int index) {
		return MOUSE_BASE + index;
	}

	public static int mouseIndex(int code) {
		return code - MOUSE_BASE;
	}
}
