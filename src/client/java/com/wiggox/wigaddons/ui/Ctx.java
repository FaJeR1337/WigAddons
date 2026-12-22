package com.wiggox.wigaddons.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What an entry needs while it is drawn and clicked: the graphics, the mouse, the time, and the screen it is on. */
final class Ctx {
	final GuiGraphicsExtractor g;
	final Font font;
	final int mouseX;
	final int mouseY;
	final float delta;
	/** Seconds since the last frame, for the animations. */
	final float dt;
	/** How see-through everything is drawn (the screen fading in), 0 to 1. */
	final float alpha;
	final WigScreen screen;

	Ctx(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float delta, float dt, float alpha, WigScreen screen) {
		this.g = g;
		this.font = font;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		this.delta = delta;
		this.dt = dt;
		this.alpha = alpha;
		this.screen = screen;
	}

	/** A context for clicks, which draw nothing. */
	static Ctx click(net.minecraft.client.gui.Font font, int mx, int my, WigScreen screen) {
		return new Ctx(null, font, mx, my, 0, 0, 1, screen);
	}

	boolean over(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h && screen.inContent(mouseX, mouseY);
	}

	/** Moves a value toward a target, smoothly, the same speed at any frame rate. The rate is about how many times a second it closes the gap. */
	float ease(float value, float target, float rate) {
		float d = target - value;
		if (Math.abs(d) < 0.002f) {
			return target;
		}
		return value + d * (1f - (float) Math.exp(-rate * dt));
	}

	/** A colour with the screen's fade applied. */
	int col(int color) {
		if (alpha >= 0.999f) {
			return color;
		}
		int a = Math.round(((color >>> 24) & 0xFF) * alpha);
		return (a << 24) | (color & 0xFFFFFF);
	}

	void rect(int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, col(color));
	}

	/** A rounded box (see Round). */
	void rrect(int x, int y, int w, int h, float radius, int color) {
		Round.rrect(g, x, y, w, h, radius, col(color));
	}

	/** A rounded box with a hairline border. */
	void rbox(int x, int y, int w, int h, float radius, int fill, int border) {
		Round.rbox(g, x, y, w, h, radius, col(fill), col(border));
	}

	void text(String s, int x, int y, int color) {
		g.text(font, s, x, y, col(color), false);
	}

	void textCentered(String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, col(color), false);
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
