package com.wiggox.wigaddons.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Rounded boxes, drawn at twice the resolution of the GUI with the edge of each corner blended, so they are round at any GUI scale. */
public final class Round {
	private Round() {
	}

	private static int withAlpha(int color, float factor) {
		int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, factor)));
		return (a << 24) | (color & 0xFFFFFF);
	}

	/** A filled rounded box. */
	public static void rrect(GuiGraphicsExtractor g, int x, int y, int w, int h, float radius, int color) {
		g.pose().pushMatrix();
		g.pose().scale(0.5f, 0.5f);
		rr2(g, x * 2, y * 2, w * 2, h * 2, radius * 2, color);
		g.pose().popMatrix();
	}

	/** A rounded box with a hairline border (half a GUI pixel). */
	public static void rbox(GuiGraphicsExtractor g, int x, int y, int w, int h, float radius, int fill, int border) {
		g.pose().pushMatrix();
		g.pose().scale(0.5f, 0.5f);
		rr2(g, x * 2, y * 2, w * 2, h * 2, radius * 2, border);
		rr2(g, x * 2 + 1, y * 2 + 1, w * 2 - 2, h * 2 - 2, Math.max(0, radius * 2 - 1), fill);
		g.pose().popMatrix();
	}

	/** In half pixels. */
	static void rr2(GuiGraphicsExtractor g, int x, int y, int w, int h, float r, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		int radius = Math.max(0, Math.min(Math.round(r), Math.min(w, h) / 2));
		if (radius == 0) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		for (int i = 0; i < radius; i++) {
			double dy = radius - i - 0.5;
			double dx = Math.sqrt(Math.max(0, (double) radius * radius - dy * dy));
			double inset = radius - dx;
			int whole = (int) Math.ceil(inset);
			float edge = (float) (whole - inset);
			for (int side = 0; side < 2; side++) {
				int row = side == 0 ? y + i : y + h - 1 - i;
				if (x + whole < x + w - whole) {
					g.fill(x + whole, row, x + w - whole, row + 1, color);
				}
				if (edge > 0.02f && whole > 0) {
					int soft = withAlpha(color, edge);
					g.fill(x + whole - 1, row, x + whole, row + 1, soft);
					g.fill(x + w - whole, row, x + w - whole + 1, row + 1, soft);
				}
			}
		}
		if (h - 2 * radius > 0) {
			g.fill(x, y + radius, x + w, y + h - radius, color);
		}
	}
}
