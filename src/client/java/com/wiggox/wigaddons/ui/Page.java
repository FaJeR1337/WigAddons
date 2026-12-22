package com.wiggox.wigaddons.ui;

import java.util.ArrayList;
import java.util.List;

/** A tab of the settings screen. Its rows are made again whenever the screen is rebuilt. */
public final class Page {
	final String id;
	final String title;
	final String description;
	final List<Entry> entries = new ArrayList<>();
	/** The group of tabs it sits in on the left (null for none). */
	String group;

	/** Puts the tab in a group that opens and closes in the tab list. */
	public Page inGroup(String name) {
		this.group = name;
		return this;
	}

	public Page(String id, String title, String description) {
		this.id = id;
		this.title = title;
		this.description = description;
	}

	public String id() {
		return id;
	}

	public void clear() {
		entries.clear();
	}

	void add(Entry entry) {
		entry.page = this;
		entries.add(entry);
	}
}
