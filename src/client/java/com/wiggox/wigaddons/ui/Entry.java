package com.wiggox.wigaddons.ui;

import java.util.List;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** One row of a settings page. Where it was drawn last is kept, for clicks. */
abstract class Entry {
	final String key;
	final String name;
	final String description;
	/** Where the row was drawn last (screen coordinates). */
	int rx;
	int ry;
	int rw;
	int rh;
	/** The page it is on, set when the page is filled. */
	Page page;
	/** Inside a section: drawn a little darker. */
	boolean nested;

	Entry(String key, String name, String description) {
		this.key = key;
		this.name = name == null ? "" : name;
		this.description = description == null ? "" : description;
	}

	/** The height of the row now, with whatever it holds. */
	abstract int height();

	/** Draws the row at this place, which is also its place for clicks. */
	abstract void render(Ctx c, int x, int y, int w);

	boolean mouseClicked(Ctx c, MouseButtonEvent event) {
		return false;
	}

	boolean mouseDragged(Ctx c, MouseButtonEvent event) {
		return false;
	}

	boolean mouseReleased(Ctx c, MouseButtonEvent event) {
		return false;
	}

	/** Whether this row takes the next mouse click wherever it is (a key picker listening for a mouse button). */
	boolean capturesMouse() {
		return false;
	}

	boolean keyPressed(KeyEvent event) {
		return false;
	}

	boolean charTyped(CharacterEvent event) {
		return false;
	}

	/** Called when another row is clicked or the page changes: stop typing, stop listening for a key. */
	void blur() {
	}

	/** Adds the rows that hold a setting (not the sections around them), for the search. */
	void leaves(List<Entry> out) {
		out.add(this);
	}

	boolean matches(String query) {
		String q = query.toLowerCase(java.util.Locale.ROOT);
		return name.toLowerCase(java.util.Locale.ROOT).contains(q) || description.toLowerCase(java.util.Locale.ROOT).contains(q);
	}

	boolean hit(double mx, double my) {
		return mx >= rx && mx < rx + rw && my >= ry && my < ry + rh;
	}
}
