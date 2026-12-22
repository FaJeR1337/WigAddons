package com.wiggox.wigaddons.ui;

/** A row with the setting's name on the left and a control on the right. */
abstract class Row extends Entry {
	/** How lit the row is by the mouse (0 to 1), eased. */
	float hover;

	Row(String key, String name, String description) {
		super(key, name, description);
	}

	/** The width the control needs on the right side. */
	abstract int controlWidth();

	/** Draws the control, in the box at the right of the row. */
	abstract void renderControl(Ctx c, int cx, int y, int cw);

	@Override
	int height() {
		return Theme.ROW_HEIGHT;
	}

	@Override
	void render(Ctx c, int x, int y, int w) {
		rx = x;
		ry = y;
		rw = w;
		rh = height();
		boolean hovered = c.over(x, y, w, rh);
		hover = c.ease(hover, hovered ? 1 : 0, 18);
		int base = nested ? Theme.CHILD_ROW : Theme.ROW;
		c.rrect(x, y, w, rh, Theme.RADIUS, Theme.mix(base, Theme.ROW_HOVER, hover));
		if (hovered && !description.isEmpty()) {
			c.screen.hover(this);
		}
		int cw = controlWidth();
		c.text(c.fit(name, w - cw - 28), x + 10 + Math.round(hover * 1.5f), y + (rh - 8) / 2, Theme.mix(Theme.TEXT_DIM, Theme.TEXT, 0.6f + 0.4f * hover));
		renderControl(c, x + w - 8 - cw, y, cw);
	}
}
