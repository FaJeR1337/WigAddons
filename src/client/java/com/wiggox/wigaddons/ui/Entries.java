package com.wiggox.wigaddons.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The kinds of row a settings page can hold. */
final class Entries {
	private Entries() {
	}

	// ---- a switch ----

	static final class Toggle extends Row {
		private final BooleanSupplier getter;
		private final Consumer<Boolean> setter;
		private float anim = -1;

		Toggle(String key, String name, String description, BooleanSupplier getter, Consumer<Boolean> setter) {
			super(key, name, description);
			this.getter = getter;
			this.setter = setter;
		}

		@Override
		int controlWidth() {
			return 28;
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			boolean on = getter.getAsBoolean();
			if (anim < 0) {
				anim = on ? 1 : 0;
			}
			anim = approach(anim, on ? 1 : 0, 0.35f);
			int track = Theme.mix(Theme.OFF_TRACK, Theme.ACCENT, anim);
			int ty = y + (Theme.ROW_HEIGHT - 12) / 2;
			c.rect(cx + 1, ty, cw - 2, 12, track);
			c.rect(cx, ty + 1, cw, 10, track);
			int knobX = cx + 2 + Math.round(anim * (cw - 12));
			c.rect(knobX, ty + 2, 8, 8, Theme.mix(Theme.TEXT_DIM, Theme.TEXT, anim));
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() == 0 && hit(event.x(), event.y())) {
				setter.accept(!getter.getAsBoolean());
				return true;
			}
			return false;
		}
	}

	// ---- a text or number box ----

	static final class Field extends Row {
		private final Supplier<String> getter;
		private final Consumer<String> setter;
		private final int width;
		private EditBox box;
		private boolean focused;
		private boolean syncing;
		private int bx;
		private int by;

		Field(String key, String name, String description, Supplier<String> getter, Consumer<String> setter, int width) {
			super(key, name, description);
			this.getter = getter;
			this.setter = setter;
			this.width = width;
		}

		@Override
		int controlWidth() {
			return width;
		}

		private void ensure(Ctx c) {
			if (box == null) {
				box = new EditBox(c.font, 0, 0, width - 8, 14, Component.empty());
				box.setBordered(false);
				box.setMaxLength(96);
				box.setTextColor(Theme.TEXT);
				box.setValue(getter.get());
				box.setResponder(v -> {
					if (!syncing) {
						setter.accept(v);
					}
				});
			}
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			ensure(c);
			bx = cx;
			by = y + 4;
			if (!focused) {
				String now = getter.get();
				if (!now.equals(box.getValue())) {
					syncing = true;
					box.setValue(now);
					syncing = false;
				}
			}
			c.box(cx, by, cw, 16, focused ? Theme.FIELD_FOCUS : Theme.FIELD, focused ? Theme.ACCENT : Theme.BORDER);
			box.setX(cx + 4);
			box.setY(by + 4);
			box.setWidth(cw - 8);
			box.extractRenderState(c.g, c.mouseX, c.mouseY, c.delta);
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (box != null && event.button() == 0 && event.x() >= bx && event.x() < bx + controlWidth() && event.y() >= by && event.y() < by + 16) {
				c.screen.focus(this);
				focused = true;
				box.setFocused(true);
				box.onClick(event, false);
				return true;
			}
			return false;
		}

		@Override
		boolean keyPressed(KeyEvent event) {
			return focused && box != null && box.keyPressed(event);
		}

		@Override
		boolean charTyped(CharacterEvent event) {
			return focused && box != null && box.charTyped(event);
		}

		@Override
		void blur() {
			focused = false;
			if (box != null) {
				box.setFocused(false);
			}
		}
	}

	// ---- a slider ----

	static final class Slider extends Row {
		private final double min;
		private final double max;
		private final double step;
		private final DoubleSupplier getter;
		private final DoubleConsumer setter;
		private boolean dragging;
		private int tx;
		private int tw;

		Slider(String key, String name, String description, double min, double max, double step, DoubleSupplier getter, DoubleConsumer setter) {
			super(key, name, description);
			this.min = min;
			this.max = max;
			this.step = step <= 0 ? 1 : step;
			this.getter = getter;
			this.setter = setter;
		}

		@Override
		int controlWidth() {
			return 150;
		}

		private static String show(double v) {
			return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v);
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			double v = Math.max(min, Math.min(max, getter.getAsDouble()));
			tx = cx;
			tw = cw - 46;
			float f = (float) ((v - min) / (max - min));
			int ty = y + Theme.ROW_HEIGHT / 2 - 2;
			c.rect(tx, ty, tw, 4, Theme.OFF_TRACK);
			c.rect(tx, ty, Math.round(tw * f), 4, Theme.ACCENT);
			int kx = tx + Math.round((tw - 6) * f);
			c.rect(kx, ty - 4, 6, 12, dragging ? Theme.TEXT : Theme.mix(Theme.TEXT_DIM, Theme.TEXT, 0.7f));
			c.text(show(v), cx + cw - 38, y + (Theme.ROW_HEIGHT - 8) / 2, Theme.TEXT_DIM);
		}

		private void set(double mx) {
			double f = Math.max(0, Math.min(1, (mx - tx - 3) / (double) (tw - 6)));
			double raw = min + f * (max - min);
			double v = Math.round(raw / step) * step;
			v = Math.max(min, Math.min(max, v));
			if (v != getter.getAsDouble()) {
				setter.accept(v);
			}
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() == 0 && event.x() >= tx - 4 && event.x() <= tx + tw + 4 && event.y() >= ry && event.y() < ry + rh) {
				dragging = true;
				set(event.x());
				return true;
			}
			return false;
		}

		@Override
		boolean mouseDragged(Ctx c, MouseButtonEvent event) {
			if (dragging) {
				set(event.x());
				return true;
			}
			return false;
		}

		@Override
		boolean mouseReleased(Ctx c, MouseButtonEvent event) {
			boolean was = dragging;
			dragging = false;
			return was;
		}
	}

	// ---- a button ----

	static final class Button extends Row {
		private final String label;
		private final int width;
		private final Runnable action;

		Button(String key, String name, String description, String label, int width, Runnable action) {
			super(key, name, description);
			this.label = label;
			this.width = width;
			this.action = action;
		}

		@Override
		int controlWidth() {
			return width;
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			buttonBox(c, cx, y + 4, cw, 16, label, false);
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() == 0 && event.x() >= rx + rw - 8 - width && event.x() < rx + rw - 8 && hit(event.x(), event.y())) {
				action.run();
				return true;
			}
			return false;
		}
	}

	/** A small button: a box with a label, lit when the mouse is over it. */
	static void buttonBox(Ctx c, int x, int y, int w, int h, String label, boolean accent) {
		boolean hover = c.over(x, y, w, h);
		int fill = accent ? (hover ? Theme.ACCENT : Theme.ACCENT_DIM) : hover ? Theme.ROW_HOVER : Theme.FIELD;
		c.box(x, y, w, h, fill, hover || accent ? Theme.ACCENT : Theme.BORDER);
		c.textCentered(label, x + w / 2, y + (h - 8) / 2, hover || accent ? Theme.TEXT : Theme.TEXT_DIM);
	}

	// ---- a key picker ----

	static final class Keybind extends Row {
		private final IntSupplier getter;
		private final IntConsumer setter;
		private boolean listening;

		Keybind(String key, String name, String description, IntSupplier getter, IntConsumer setter) {
			super(key, name, description);
			this.getter = getter;
			this.setter = setter;
		}

		@Override
		int controlWidth() {
			return 84;
		}

		static String label(int code) {
			if (code == 0 || code == -1) {
				return "None";
			}
			if (code >= 1 && code <= 9) {
				return switch (code) {
					case 1 -> "Right Mouse";
					case 2 -> "Middle Mouse";
					default -> "Mouse " + (code + 1);
				};
			}
			try {
				return InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
			} catch (RuntimeException e) {
				return "Key " + code;
			}
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			boolean hover = c.over(cx, y + 4, cw, 16);
			c.box(cx, y + 4, cw, 16, listening ? Theme.ACCENT_BG : hover ? Theme.ROW_HOVER : Theme.FIELD, listening ? Theme.ACCENT : Theme.BORDER);
			String text = listening ? "Press a key..." : label(getter.getAsInt());
			c.textCentered(c.fit(text, cw - 6), cx + cw / 2, y + (Theme.ROW_HEIGHT - 8) / 2, listening ? Theme.ACCENT : Theme.TEXT);
		}

		@Override
		boolean capturesMouse() {
			return listening;
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (listening) {
				// any mouse button but the left one is a key of its own; the left one is only for clicking the box
				if (event.button() != 0) {
					setter.accept(event.button());
					listening = false;
					return true;
				}
				listening = false;
				return true;
			}
			if (event.button() == 0 && event.x() >= rx + rw - 8 - controlWidth() && event.x() < rx + rw - 8 && hit(event.x(), event.y())) {
				c.screen.focus(this);
				listening = true;
				return true;
			}
			return false;
		}

		@Override
		boolean keyPressed(KeyEvent event) {
			if (!listening) {
				return false;
			}
			listening = false;
			int key = event.key();
			if (key == 256) {
				return true; // escape: no change
			}
			if (key == 259 || key == 261) {
				setter.accept(0); // backspace or delete: none
				return true;
			}
			setter.accept(key);
			return true;
		}

		@Override
		void blur() {
			listening = false;
		}
	}

	// ---- a colour ----

	static final class Colour extends Row {
		private final Supplier<String> getter;
		private final Consumer<String> setter;
		private boolean open;
		private float openAnim;
		private EditBox box;
		private boolean focused;
		private boolean syncing;
		private float hue = -1;
		private int pickerX;
		private int pickerY;
		private boolean draggingSv;
		private boolean draggingHue;
		private int bx;
		private int by;
		private static final int SV = 16;
		private static final int CELL = 6;

		Colour(String key, String name, String description, Supplier<String> getter, Consumer<String> setter) {
			super(key, name, description);
			this.getter = getter;
			this.setter = setter;
		}

		@Override
		int controlWidth() {
			return 104;
		}

		@Override
		int height() {
			return Theme.ROW_HEIGHT + Math.round(openAnim * (SV * CELL + 12));
		}

		private int rgb() {
			String text = getter.get();
			try {
				String digits = text == null ? "" : text.trim().replace("#", "");
				if (digits.length() == 6) {
					return Integer.parseInt(digits, 16);
				}
			} catch (NumberFormatException e) {
				// white
			}
			return 0xFFFFFF;
		}

		private void put(int rgb) {
			setter.accept(String.format("#%06X", rgb & 0xFFFFFF));
		}

		private static int hsv(float h, float s, float v) {
			return java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			if (box == null) {
				box = new EditBox(c.font, 0, 0, 60, 14, Component.empty());
				box.setBordered(false);
				box.setMaxLength(7);
				box.setTextColor(Theme.TEXT);
				box.setValue(getter.get());
				box.setResponder(v -> {
					if (!syncing) {
						String digits = v.trim().replace("#", "");
						if (digits.length() == 6) {
							try {
								Integer.parseInt(digits, 16);
								setter.accept("#" + digits.toUpperCase(Locale.ROOT));
							} catch (NumberFormatException e) {
								// wait for a whole code
							}
						}
					}
				});
			}
			openAnim = approach(openAnim, open ? 1 : 0, 0.35f);
			int rgb = rgb();
			if (hue < 0) {
				float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
				hue = hsb[0];
			}
			// the swatch, then the code
			c.box(cx, y + 4, 16, 16, 0xFF000000 | rgb, hit(c.mouseX, c.mouseY) && c.over(cx, y + 4, 16, 16) ? Theme.TEXT : Theme.BORDER);
			bx = cx + 20;
			by = y + 4;
			if (!focused) {
				String now = String.format("#%06X", rgb);
				if (!now.equalsIgnoreCase(box.getValue())) {
					syncing = true;
					box.setValue(now);
					syncing = false;
				}
			}
			c.box(bx, by, cw - 20, 16, focused ? Theme.FIELD_FOCUS : Theme.FIELD, focused ? Theme.ACCENT : Theme.BORDER);
			box.setX(bx + 4);
			box.setY(by + 4);
			box.setWidth(cw - 28);
			box.extractRenderState(c.g, c.mouseX, c.mouseY, c.delta);
			if (openAnim > 0.02f) {
				pickerX = rx + 10;
				pickerY = ry + Theme.ROW_HEIGHT + 4;
				c.g.enableScissor(rx, ry + Theme.ROW_HEIGHT, rx + rw, ry + height());
				float s;
				float v;
				float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
				s = hsb[1];
				v = hsb[2];
				for (int i = 0; i < SV; i++) {
					for (int j = 0; j < SV; j++) {
						int col = 0xFF000000 | hsv(hue, i / (float) (SV - 1), 1f - j / (float) (SV - 1));
						c.rect(pickerX + i * CELL, pickerY + j * CELL, CELL, CELL, col);
					}
				}
				// where the colour is in the square
				int mx = pickerX + Math.round(s * (SV - 1)) * CELL + CELL / 2;
				int my = pickerY + Math.round((1f - v) * (SV - 1)) * CELL + CELL / 2;
				c.box(mx - 3, my - 3, 7, 7, 0x00000000, Theme.TEXT);
				// the hue bar to the right
				int hx = pickerX + SV * CELL + 8;
				for (int j = 0; j < SV * CELL; j++) {
					c.rect(hx, pickerY + j, 10, 1, 0xFF000000 | hsv(j / (float) (SV * CELL - 1), 1f, 1f));
				}
				int hy = pickerY + Math.round(hue * (SV * CELL - 1));
				c.box(hx - 2, hy - 1, 14, 3, 0x00000000, Theme.TEXT);
				c.g.disableScissor();
			}
		}

		private void pickSv(double mx, double my) {
			float s = (float) Math.max(0, Math.min(1, (mx - pickerX) / (SV * CELL - 1)));
			float v = 1f - (float) Math.max(0, Math.min(1, (my - pickerY) / (SV * CELL - 1)));
			put(hsv(hue, s, v));
		}

		private void pickHue(double my) {
			hue = (float) Math.max(0, Math.min(0.999, (my - pickerY) / (SV * CELL - 1)));
			int rgb = rgb();
			float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
			put(hsv(hue, hsb[1], hsb[2]));
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			double mx = event.x();
			double my = event.y();
			if (event.button() != 0) {
				return false;
			}
			if (my >= ry && my < ry + Theme.ROW_HEIGHT && hit(mx, my)) {
				if (mx >= rx + rw - 8 - controlWidth() && mx < rx + rw - 8 - controlWidth() + 18) {
					open = !open;
					return true;
				}
				if (mx >= bx && mx < bx + controlWidth() - 20 && my >= by && my < by + 16) {
					c.screen.focus(this);
					focused = true;
					box.setFocused(true);
					box.onClick(event, false);
					return true;
				}
				return false;
			}
			if (openAnim > 0.9f && hit(mx, my)) {
				if (mx >= pickerX && mx < pickerX + SV * CELL && my >= pickerY && my < pickerY + SV * CELL) {
					draggingSv = true;
					pickSv(mx, my);
					return true;
				}
				int hx = pickerX + SV * CELL + 8;
				if (mx >= hx - 2 && mx < hx + 12 && my >= pickerY && my < pickerY + SV * CELL) {
					draggingHue = true;
					pickHue(my);
					return true;
				}
			}
			return false;
		}

		@Override
		boolean mouseDragged(Ctx c, MouseButtonEvent event) {
			if (draggingSv) {
				pickSv(event.x(), event.y());
				return true;
			}
			if (draggingHue) {
				pickHue(event.y());
				return true;
			}
			return false;
		}

		@Override
		boolean mouseReleased(Ctx c, MouseButtonEvent event) {
			boolean was = draggingSv || draggingHue;
			draggingSv = false;
			draggingHue = false;
			return was;
		}

		@Override
		boolean keyPressed(KeyEvent event) {
			return focused && box != null && box.keyPressed(event);
		}

		@Override
		boolean charTyped(CharacterEvent event) {
			return focused && box != null && box.charTyped(event);
		}

		@Override
		void blur() {
			focused = false;
			if (box != null) {
				box.setFocused(false);
			}
		}
	}

	// ---- a block of text ----

	static final class Info extends Entry {
		private int lines = 1;

		Info(String key, String name, String text) {
			super(key, name, text);
		}

		@Override
		int height() {
			return (name.isBlank() ? 6 : 20) + lines * 10 + 4;
		}

		@Override
		void render(Ctx c, int x, int y, int w) {
			rx = x;
			ry = y;
			rw = w;
			rh = height();
			c.rect(x, y, w, rh, nested ? Theme.CHILD_ROW : Theme.ROW);
			c.rect(x, y, 2, rh, Theme.ACCENT_DIM);
			int ty = y + 6;
			if (!name.isBlank()) {
				c.text(name, x + 10, ty, Theme.TEXT);
				ty += 14;
			}
			if (!description.isBlank()) {
				List<net.minecraft.util.FormattedCharSequence> wrapped = c.font.split(Component.literal(description), w - 24);
				lines = Math.max(1, wrapped.size());
				for (net.minecraft.util.FormattedCharSequence line : wrapped) {
					c.g.text(c.font, line, x + 10, ty, Theme.TEXT_DIM, false);
					ty += 10;
				}
			}
		}

		@Override
		boolean matches(String query) {
			return false;
		}
	}

	// ---- a section that opens and closes ----

	static final class Section extends Entry {
		final List<Entry> children = new ArrayList<>();
		private final Supplier<ItemStack> icon;
		private boolean open;
		private float anim = -1;
		private boolean init;

		Section(String key, String name, Supplier<ItemStack> icon) {
			super(key, name, "");
			this.icon = icon;
		}

		String path() {
			return (page == null ? "" : page.id) + "/" + key;
		}

		private void ensure() {
			if (!init) {
				init = true;
				open = WigScreen.OPEN.contains(path());
				anim = open ? 1 : 0;
			}
		}

		void setOpen(boolean value) {
			ensure();
			open = value;
			if (value) {
				WigScreen.OPEN.add(path());
			} else {
				WigScreen.OPEN.remove(path());
			}
		}

		boolean isOpen() {
			ensure();
			return open;
		}

		private int childrenHeight() {
			int h = 0;
			for (Entry child : children) {
				h += child.height() + Theme.ROW_GAP;
			}
			return h;
		}

		@Override
		int height() {
			ensure();
			return Theme.ROW_HEIGHT + Math.round(anim * (childrenHeight() + 2));
		}

		@Override
		void render(Ctx c, int x, int y, int w) {
			ensure();
			anim = Row.approach(anim, open ? 1 : 0, 0.3f);
			rx = x;
			ry = y;
			rw = w;
			rh = height();
			boolean hovered = c.over(x, y, w, Theme.ROW_HEIGHT);
			c.rect(x, y, w, Theme.ROW_HEIGHT, open ? Theme.ACCENT_BG : hovered ? Theme.ROW_HOVER : Theme.ROW);
			c.rect(x, y, 2, Theme.ROW_HEIGHT, open || hovered ? Theme.ACCENT : Theme.ACCENT_DIM);
			// an arrow that points right when closed and down when open
			int ax = x + 10;
			int ay = y + Theme.ROW_HEIGHT / 2;
			if (open) {
				c.rect(ax, ay - 2, 7, 1, Theme.ACCENT);
				c.rect(ax + 1, ay - 1, 5, 1, Theme.ACCENT);
				c.rect(ax + 2, ay, 3, 1, Theme.ACCENT);
				c.rect(ax + 3, ay + 1, 1, 1, Theme.ACCENT);
			} else {
				c.rect(ax + 2, ay - 3, 1, 7, Theme.TEXT_DIM);
				c.rect(ax + 3, ay - 2, 1, 5, Theme.TEXT_DIM);
				c.rect(ax + 4, ay - 1, 1, 3, Theme.TEXT_DIM);
				c.rect(ax + 5, ay, 1, 1, Theme.TEXT_DIM);
			}
			int tx = x + 24;
			if (icon != null) {
				ItemStack stack = icon.get();
				if (stack != null && !stack.isEmpty()) {
					c.g.item(stack, tx, y + 4);
					tx += 20;
				}
			}
			c.text(c.fit(name, w - (tx - x) - 12), tx, y + (Theme.ROW_HEIGHT - 8) / 2, Theme.TEXT);
			if (anim > 0.02f) {
				int visible = rh - Theme.ROW_HEIGHT;
				c.g.enableScissor(x, y + Theme.ROW_HEIGHT, x + w, y + Theme.ROW_HEIGHT + visible);
				int cy = y + Theme.ROW_HEIGHT + 2;
				for (Entry child : children) {
					child.nested = true;
					child.render(c, x + 8, cy, w - 8);
					cy += child.height() + Theme.ROW_GAP;
				}
				c.g.disableScissor();
			}
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (!hit(event.x(), event.y())) {
				return false;
			}
			if (event.y() < ry + Theme.ROW_HEIGHT) {
				if (event.button() == 0) {
					setOpen(!open);
					return true;
				}
				return false;
			}
			if (!open) {
				return false;
			}
			for (Entry child : children) {
				if (child.mouseClicked(c, event)) {
					return true;
				}
			}
			return false;
		}

		@Override
		boolean mouseDragged(Ctx c, MouseButtonEvent event) {
			for (Entry child : children) {
				if (child.mouseDragged(c, event)) {
					return true;
				}
			}
			return false;
		}

		@Override
		boolean mouseReleased(Ctx c, MouseButtonEvent event) {
			boolean any = false;
			for (Entry child : children) {
				any |= child.mouseReleased(c, event);
			}
			return any;
		}

		@Override
		void blur() {
			for (Entry child : children) {
				child.blur();
			}
		}

		@Override
		void leaves(List<Entry> out) {
			for (Entry child : children) {
				child.leaves(out);
			}
		}

		@Override
		boolean matches(String query) {
			return false;
		}
	}

	// ---- a row of tabs ----

	static final class Tabs extends Entry {
		private final String[] labels;
		private final int selected;
		private final IntConsumer onSelect;

		Tabs(String key, String[] labels, int selected, IntConsumer onSelect) {
			super(key, "", "");
			this.labels = labels;
			this.selected = selected;
			this.onSelect = onSelect;
		}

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
			c.rect(x, y, w, rh, Theme.CHILD_ROW);
			int each = (w - 8) / labels.length;
			for (int i = 0; i < labels.length; i++) {
				int tx = x + 4 + i * each;
				boolean hover = c.over(tx, y + 3, each - 2, rh - 6);
				boolean on = i == selected;
				c.rect(tx, y + 3, each - 2, rh - 6, on ? Theme.ACCENT_DIM : hover ? Theme.ROW_HOVER : Theme.FIELD);
				if (on) {
					c.rect(tx, y + rh - 5, each - 2, 2, Theme.ACCENT);
				}
				c.textCentered(labels[i], tx + (each - 2) / 2, y + (rh - 8) / 2, on ? Theme.TEXT : Theme.TEXT_DIM);
			}
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() != 0 || !hit(event.x(), event.y())) {
				return false;
			}
			int each = (rw - 8) / labels.length;
			int i = (int) ((event.x() - rx - 4) / each);
			if (i >= 0 && i < labels.length && i != selected) {
				onSelect.accept(i);
			}
			return true;
		}

		@Override
		boolean matches(String query) {
			return false;
		}
	}

	// ---- a field with two small buttons, for the route pieces ----

	/** A row with a text field and a few small buttons: the waypoints (x y z, up, down, remove) and the icon (name, use). */
	static final class FieldWithButtons extends Row {
		private final Field field;
		private final String[] labels;
		private final Runnable[] actions;
		private final Supplier<ItemStack> preview;
		private final int fieldWidth;
		private final int buttonWidth;

		FieldWithButtons(String key, String name, String description, Supplier<String> getter, Consumer<String> setter, int fieldWidth, Supplier<ItemStack> preview,
			String[] labels, int buttonWidth, Runnable[] actions) {
			super(key, name, description);
			this.field = new Field(key + ".field", name, description, getter, setter, fieldWidth);
			this.fieldWidth = fieldWidth;
			this.labels = labels;
			this.buttonWidth = buttonWidth;
			this.actions = actions;
			this.preview = preview;
		}

		@Override
		int controlWidth() {
			return fieldWidth + (preview != null ? 22 : 0) + labels.length * (buttonWidth + 3);
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			int x = cx;
			if (preview != null) {
				ItemStack stack = preview.get();
				if (stack != null && !stack.isEmpty()) {
					c.g.item(stack, x + 2, y + 4);
				}
				x += 22;
			}
			field.rx = rx;
			field.ry = ry;
			field.rw = rw;
			field.rh = rh;
			field.renderControl(c, x, y, fieldWidth);
			x += fieldWidth + 3;
			for (int i = 0; i < labels.length; i++) {
				Entries.buttonBox(c, x, y + 4, buttonWidth, 16, labels[i], false);
				x += buttonWidth + 3;
			}
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() != 0 || !hit(event.x(), event.y())) {
				return false;
			}
			if (field.mouseClicked(c, event)) {
				return true;
			}
			int x = rx + rw - 8 - controlWidth() + (preview != null ? 22 : 0) + fieldWidth + 3;
			for (int i = 0; i < labels.length; i++) {
				if (event.x() >= x && event.x() < x + buttonWidth && event.y() >= ry + 4 && event.y() < ry + 20) {
					actions[i].run();
					return true;
				}
				x += buttonWidth + 3;
			}
			return false;
		}

		@Override
		boolean keyPressed(KeyEvent event) {
			return field.keyPressed(event);
		}

		@Override
		boolean charTyped(CharacterEvent event) {
			return field.charTyped(event);
		}

		@Override
		void blur() {
			field.blur();
		}
	}

	// ---- a route you can run ----

	static final class RouteRow extends Row {
		private final Supplier<ItemStack> icon;
		private final Runnable run;
		private final Runnable loop;

		RouteRow(String key, String name, String description, Supplier<ItemStack> icon, Runnable run, Runnable loop) {
			super(key, name, description);
			this.icon = icon;
			this.run = run;
			this.loop = loop;
		}

		@Override
		int controlWidth() {
			return 2 * 44 + 4;
		}

		@Override
		void render(Ctx c, int x, int y, int w) {
			rx = x;
			ry = y;
			rw = w;
			rh = height();
			boolean hovered = c.over(x, y, w, rh);
			c.rect(x, y, w, rh, hovered ? Theme.ROW_HOVER : Theme.ROW);
			int tx = x + 10;
			ItemStack stack = icon == null ? null : icon.get();
			if (stack != null && !stack.isEmpty()) {
				c.g.item(stack, tx, y + 4);
				tx += 22;
			}
			c.text(c.fit(name, w - (tx - x) - controlWidth() - 120), tx, y + (rh - 8) / 2, Theme.TEXT);
			int nameWidth = c.font.width(c.fit(name, w - (tx - x) - controlWidth() - 120));
			c.text(c.fit(description, w - (tx - x) - controlWidth() - nameWidth - 20), tx + nameWidth + 10, y + (rh - 8) / 2, Theme.TEXT_FAINT);
			renderControl(c, x + w - 8 - controlWidth(), y, controlWidth());
		}

		@Override
		void renderControl(Ctx c, int cx, int y, int cw) {
			buttonBox(c, cx, y + 4, 44, 16, "Run", true);
			buttonBox(c, cx + 48, y + 4, 44, 16, "Loop", false);
		}

		@Override
		boolean mouseClicked(Ctx c, MouseButtonEvent event) {
			if (event.button() != 0 || !hit(event.x(), event.y())) {
				return false;
			}
			int cx = rx + rw - 8 - controlWidth();
			if (event.x() >= cx && event.x() < cx + 44) {
				run.run();
				return true;
			}
			if (event.x() >= cx + 48 && event.x() < cx + 92) {
				loop.run();
				return true;
			}
			return false;
		}
	}
}
