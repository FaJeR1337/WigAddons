package com.wiggox.wigaddons.ui;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;

/** Fills a page with rows, one call each; sections open with section() and close with endSection(). */
public final class PageBuilder {
	private final Page page;
	private final Deque<Entries.Section> open = new ArrayDeque<>();

	public PageBuilder(Page page) {
		this.page = page;
	}

	private void add(Entry entry) {
		entry.page = page;
		if (open.isEmpty()) {
			page.add(entry);
		} else {
			entry.nested = true;
			open.peek().children.add(entry);
		}
	}

	public void section(String key, String name) {
		section(key, name, null);
	}

	/** A section with an item shown on its header. */
	public void section(String key, String name, Supplier<ItemStack> icon) {
		Entries.Section section = new Entries.Section(key, name, icon);
		add(section);
		open.push(section);
	}

	/** A section that is open the first time the screen shows it. */
	public void sectionOpen(String key, String name) {
		Entries.Section section = new Entries.Section(key, name, null);
		section.openFirst = true;
		add(section);
		open.push(section);
	}

	public void endSection() {
		if (!open.isEmpty()) {
			open.pop();
		}
	}

	public void info(String key, String name, String text) {
		add(new Entries.Info(key, name, text));
	}

	public void toggle(String key, String name, String description, BooleanSupplier getter, Consumer<Boolean> setter) {
		add(new Entries.Toggle(key, name, description, getter, setter));
	}

	/** A colour kept as #rrggbb, with a picker. */
	public void colour(String key, String name, String description, Supplier<String> getter, Consumer<String> setter) {
		add(new Entries.Colour(key, name, description, getter, setter));
	}

	/** A key picker: click it, then press the key. 0 is none; 1 to 9 are mouse buttons. */
	public void keybind(String key, String name, String description, IntSupplier getter, IntConsumer setter) {
		add(new Entries.Keybind(key, name, description, getter, setter, false));
	}

	/** A key picker that also takes the left mouse button (click the box, then click again) as -2. */
	public void keybindLeft(String key, String name, String description, IntSupplier getter, IntConsumer setter) {
		add(new Entries.Keybind(key, name, description, getter, setter, true));
	}

	public void slider(String key, String name, String description, double min, double max, double step, DoubleSupplier getter, DoubleConsumer setter) {
		add(new Entries.Slider(key, name, description, min, max, step, getter, setter));
	}

	/** Same as slider: every slider has room for three digits now. */
	public void wideSlider(String key, String name, String description, double min, double max, double step, DoubleSupplier getter, DoubleConsumer setter) {
		slider(key, name, description, min, max, step, getter, setter);
	}

	/** A text field. What is typed is handed to the setter on every change. */
	public void text(String key, String name, String description, Supplier<String> getter, Consumer<String> setter) {
		add(new Entries.Field(key, name, description, getter, setter, 104));
	}

	public void button(String key, String name, String description, String label, Runnable action) {
		add(new Entries.Button(key, name, description, label, 56, action));
	}

	public void button(String key, String name, String description, String label, int width, Runnable action) {
		add(new Entries.Button(key, name, description, label, Math.max(56, width * 56 / 48), action));
	}

	/** A row of tabs. */
	public void tabs(String key, String[] labels, int selected, IntConsumer onSelect) {
		add(new Entries.Tabs(key, labels, selected, onSelect));
	}

	/** A text field with an item shown beside it and a button. */
	public void iconPicker(String key, String name, String description, Supplier<String> getter, Consumer<String> setter, Supplier<ItemStack> preview, Runnable use) {
		add(new Entries.FieldWithButtons(key, name, description, getter, setter, 84, preview, new String[] {"Use"}, 32, new Runnable[] {use}));
	}

	/** A waypoint: x y z in a field, with buttons to move it up and down and to remove it. */
	public void waypoint(String key, String name, String description, Supplier<String> getter, Consumer<String> setter, Runnable up, Runnable down, Runnable remove) {
		add(new Entries.FieldWithButtons(key, name, description, getter, setter, 110, null, new String[] {"^", "v", "x"}, 16, new Runnable[] {up, down, remove}));
	}

	/** A route that can be run, once or on a loop. */
	public void routeRow(String key, String name, String description, Supplier<ItemStack> icon, Runnable run, Runnable loop) {
		add(new Entries.RouteRow(key, name, description, icon, run, loop));
	}
}
