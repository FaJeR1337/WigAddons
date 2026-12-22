package com.wiggox.wigaddons.ui;

/** The colours and sizes of the settings screen: a dark theme with one purple accent. */
final class Theme {
	static final int WINDOW = 0xF2090910;
	static final int SIDEBAR = 0xFF0D0D14;
	static final int HEADER = 0xFF0D0D14;
	static final int PANEL = 0xFF111119;
	static final int ROW = 0xFF171721;
	static final int ROW_HOVER = 0xFF1D1D29;
	static final int CHILD_ROW = 0xFF141420;
	static final int BORDER = 0xFF262634;
	static final int FIELD = 0xFF0B0B11;
	static final int FIELD_FOCUS = 0xFF0F0F18;
	static final int ACCENT = 0xFFA855F7;
	static final int ACCENT_DIM = 0xFF5B2D8C;
	static final int ACCENT_BG = 0xFF1C1430;
	static final int TEXT = 0xFFE8E8F2;
	static final int TEXT_DIM = 0xFF8C8CA2;
	static final int TEXT_FAINT = 0xFF5E5E72;
	static final int GOOD = 0xFF4ADE80;
	static final int BAD = 0xFFF87171;
	static final int OFF_TRACK = 0xFF2A2A39;
	static final int TOOLTIP_BG = 0xF0101018;

	static final int ROW_HEIGHT = 24;
	static final int ROW_GAP = 3;
	static final int SIDEBAR_WIDTH = 118;
	static final int HEADER_HEIGHT = 24;

	private Theme() {
	}

	static int mix(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, aa = (a >>> 24) & 0xFF;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF, ba = (b >>> 24) & 0xFF;
		int r = Math.round(ar + (br - ar) * t);
		int g = Math.round(ag + (bg - ag) * t);
		int bl = Math.round(ab + (bb - ab) * t);
		int al = Math.round(aa + (ba - aa) * t);
		return (al << 24) | (r << 16) | (g << 8) | bl;
	}
}
