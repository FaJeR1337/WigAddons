package com.wiggox.wigaddons.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What an entry needs while it is drawn and clicked: the graphics, the mouse, and the screen it is on. */
final class Ctx {
	final GuiGraphicsExtractor g;
	final Font font;
	final int mouseX;
	final int mouseY;
	final float delta;
	final WigScreen screen;

	Ctx(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float delta, WigScreen screen) {
		this.g = g;
		this.font = font;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		this.delta = delta;
		this.screen = screen;
	}

	boolean over(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h && screen.inContent(mouseX, mouseY);
	}

	void rect(int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, color);
	}

	/** A box with a one pixel border. */
	void box(int x, int y, int w, int h, int fill, int border) {
		g.fill(x, y, x + w, y + h, border);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
	}

	void text(String s, int x, int y, int color) {
		g.text(font, s, x, y, color, false);
	}

	void textCentered(String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	/** Cuts a text down to fit a width, with dots. */
	String fit(String s, int width) {
		if (font.width(s) <= width) {
			return s;
		}
		String cut = s;
		while (cut.length() > 1 && font.width(cut + "...") > width) {
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut + "...";
	}
}
