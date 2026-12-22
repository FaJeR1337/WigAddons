package com.wiggox.wigaddons.ui;

/** A row with the setting's name on the left and a control on the right. */
abstract class Row extends Entry {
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
		c.rect(x, y, w, rh, hovered ? Theme.ROW_HOVER : nested ? Theme.CHILD_ROW : Theme.ROW);
		if (hovered && !description.isEmpty()) {
			c.screen.hover(this);
		}
		int cw = controlWidth();
		c.text(c.fit(name, w - cw - 28), x + 10, y + (rh - 8) / 2, Theme.TEXT);
		renderControl(c, x + w - 8 - cw, y, cw);
	}

	/** Moves a value toward a target, for the small animations. */
	static float approach(float value, float target, float rate) {
		float d = target - value;
		if (Math.abs(d) < 0.01f) {
			return target;
		}
		return value + d * rate;
	}
}
