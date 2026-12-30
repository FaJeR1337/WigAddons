package com.wiggox.wigaddons.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The settings screen: a dark window with the tabs down the left, the rows of the chosen tab on the right (scrolling smoothly), a search box in
 * the header, and a tip that appears when the mouse rests on a row.
 */
public final class WigScreen extends Screen {
	/** /wig inputlog: print the input that reaches this screen into chat (read it after closing the screen). */
	public static boolean inputLog;

	private static void logInput(String what) {
		if (inputLog) {
			com.wiggox.wigaddons.Chat.info("screen input: " + what);
		}
	}

	/** The sections that are open, as "page/key", kept when the screen is rebuilt or opened again. */
	static final Set<String> OPEN = new HashSet<>();
	/** The sections that have been shown at least once, for the ones that start open. */
	static final Set<String> SEEN = new HashSet<>();
	/** The tab groups that are open. */
	static final Set<String> OPEN_GROUPS = new HashSet<>();

	/** One row of the tab list: a tab (page >= 0) or the header of a group, where it is (relative to the top of the list) and how tall. */
	private record SideItem(int page, String group, int y, int h, float fade) {
	}

	private final List<SideItem> sideItems = new ArrayList<>();
	private final java.util.Map<String, Float> groupAnim = new java.util.HashMap<>();
	private int lastSelected = -1;

	private final List<Page> pages;
	private final Runnable refill;
	private final Consumer<String> onSelect;
	private final String title;
	private int selected;
	private float scroll;
	private float scrollTarget;
	private float sideScroll;
	private float sideScrollTarget;
	private EditBox search;
	private boolean searchFocused;
	private Entry focused;
	private Entry hovered;
	private Entry lastHovered;
	private long hoverSince;
	private int wx;
	private int wy;
	private int ww;
	private int wh;
	private int contentTop;
	private int contentBottom;
	private int contentLeft;
	private int contentRight;
	private int contentHeight;
	private int sideTop;
	private int sideBottom;
	private long lastFrame;
	private float openAnim;
	private float pageAnim = 1;
	private float markerY = -1;
	private float tipAnim;

	public WigScreen(String title, List<Page> pages, int selected, Runnable refill, Consumer<String> onSelect) {
		super(Component.literal("WigAddons"));
		this.title = title;
		this.pages = pages;
		this.selected = Math.max(0, Math.min(pages.size() - 1, selected));
		this.refill = refill;
		this.onSelect = onSelect;
		openGroupOfSelected();
	}

	private void openGroupOfSelected() {
		String group = pages.get(selected).group;
		if (group != null) {
			OPEN_GROUPS.add(group);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	public String selectedId() {
		return pages.get(selected).id;
	}

	/** Makes every page's rows again (something was added or removed), keeping where the screen is. */
	public void rebuild() {
		blurFocus();
		refill.run();
	}

	/** Scrolls so the row with this key (on the page with this id) is at the top, and opens the section holding it. */
	public void scrollTo(String pageId, String key) {
		for (int i = 0; i < pages.size(); i++) {
			if (pages.get(i).id.equals(pageId)) {
				selected = i;
			}
		}
		openGroupOfSelected();
		int y = 0;
		for (Entry entry : pages.get(selected).entries) {
			if (entry.key.equals(key)) {
				scrollTarget = Math.max(0, y - 4);
				return;
			}
			y += entry.height() + Theme.ROW_GAP;
		}
	}

	/** Opens every section, for the development screenshots. */
	public static void openAll(List<Page> pages) {
		for (Page page : pages) {
			for (Entry entry : page.entries) {
				if (entry instanceof Entries.Section section) {
					section.setOpen(true);
				}
			}
		}
	}

	// ---- focus ----

	void focus(Entry entry) {
		if (focused != null && focused != entry) {
			focused.blur();
		}
		focused = entry;
		searchFocused = false;
		if (search != null) {
			search.setFocused(false);
		}
	}

	private void blurFocus() {
		if (focused != null) {
			focused.blur();
			focused = null;
		}
	}

	void hover(Entry entry) {
		hovered = entry;
	}

	boolean inContent(int mx, int my) {
		return mx >= contentLeft && mx < contentRight && my >= contentTop && my < contentBottom;
	}

	// ---- what is shown ----

	private String query() {
		return search == null ? "" : search.getValue().trim();
	}

	/** The rows now shown: the page's own, or every setting that matches the search. */
	private List<Object> items() {
		List<Object> items = new ArrayList<>();
		String q = query();
		if (q.isEmpty()) {
			items.addAll(pages.get(selected).entries);
			return items;
		}
		for (Page page : pages) {
			List<Entry> leaves = new ArrayList<>();
			for (Entry entry : page.entries) {
				entry.leaves(leaves);
			}
			boolean any = false;
			for (Entry leaf : leaves) {
				if (leaf.matches(q)) {
					if (!any) {
						items.add(page.title);
						any = true;
					}
					leaf.nested = false;
					items.add(leaf);
				}
			}
		}
		return items;
	}

	// ---- drawing ----

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		extractTransparentBackground(g);
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		ww = Math.min(width - 20, 620);
		wh = Math.min(height - 16, 380);
		wx = (width - ww) / 2;
		wy = (height - wh) / 2;
		if (search == null) {
			search = new EditBox(font, 0, 0, 120, 14, Component.literal("Search"));
			search.setBordered(false);
			search.setHint(Component.literal("Search settings").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			search.setMaxLength(40);
			search.setTextColor(Theme.TEXT);
			search.setResponder(v -> scrollTarget = 0);
		}
		hovered = null;
		// the screen eases in: it grows from a little smaller while it fades up
		float rate = 1f - (float) Math.exp(-14 * dt);
		openAnim += (1f - openAnim) * rate;
		if (openAnim > 0.995f) {
			openAnim = 1f;
		}
		float scale = 0.95f + 0.05f * openAnim;
		g.pose().pushMatrix();
		g.pose().translate(width / 2f, height / 2f);
		g.pose().scale(scale, scale);
		g.pose().translate(-width / 2f, -height / 2f);
		Ctx c = new Ctx(g, font, mouseX, mouseY, partialTick, dt, openAnim, this);

		// the window: one dark rounded plate
		c.rbox(wx - 1, wy - 1, ww + 2, wh + 2, Theme.RADIUS_BIG + 1, Theme.WINDOW, Theme.BORDER);
		g.text(font, "WigAddons", wx + 14, wy + 10, c.col(Theme.TEXT), false);
		int after = wx + 14 + font.width("WigAddons ");
		g.text(font, title, after, wy + 10, c.col(Theme.TEXT_DIM), false);
		int searchW = 134;
		int sx = wx + ww - searchW - 10;
		c.rbox(sx, wy + 6, searchW, 18, 5, searchFocused ? Theme.FIELD_FOCUS : Theme.FIELD, searchFocused ? Theme.ACCENT : Theme.BORDER);
		search.setX(sx + 7);
		search.setY(wy + 11);
		search.setWidth(searchW - 14);
		search.extractRenderState(g, mouseX, mouseY, partialTick);

		// the tabs, on a card of their own: some of them in groups that open and close
		sideTop = wy + Theme.HEADER_HEIGHT + 6;
		sideBottom = wy + wh - 8;
		int sideLeft = wx + 8;
		c.rrect(sideLeft, sideTop, Theme.SIDEBAR_WIDTH, sideBottom - sideTop, Theme.RADIUS_BIG, Theme.SIDEBAR);
		int rowH = 20;
		layoutSide(c, rowH);
		int sideContent = 8;
		for (SideItem item : sideItems) {
			sideContent += item.h;
		}
		float maxSide = Math.max(0, sideContent - (sideBottom - sideTop));
		boolean searching = !query().isEmpty();
		// the lit tab slides from one to the next, and the list scrolls to keep it in view
		int selectedY = 0;
		int selectedH = rowH;
		for (SideItem item : sideItems) {
			if (item.page == selected) {
				selectedY = item.y;
				selectedH = Math.max(item.h, 1);
			}
		}
		if (lastSelected != selected) {
			lastSelected = selected;
			float viewH = sideBottom - sideTop;
			if (selectedY + 4 < sideScrollTarget) {
				sideScrollTarget = selectedY;
			} else if (selectedY + rowH + 8 > sideScrollTarget + viewH) {
				sideScrollTarget = selectedY + rowH + 8 - viewH;
			}
		}
		sideScrollTarget = Math.max(0, Math.min(maxSide, sideScrollTarget));
		sideScroll = c.ease(sideScroll, sideScrollTarget, 14);
		float markerTarget = sideTop + 4 + selectedY - sideScroll;
		markerY = markerY < 0 ? markerTarget : c.ease(markerY, markerTarget, 18);
		g.enableScissor(sideLeft, sideTop, sideLeft + Theme.SIDEBAR_WIDTH, sideBottom);
		if (!searching && selectedH > 2) {
			c.rrect(sideLeft + 4, Math.round(markerY), Theme.SIDEBAR_WIDTH - 8, rowH - 2, 5, Theme.ACCENT_BG);
			c.rrect(sideLeft + 4, Math.round(markerY) + 3, 2, rowH - 8, 1, Theme.ACCENT);
		}
		for (SideItem item : sideItems) {
			if (item.h <= 0) {
				continue;
			}
			int ry = sideTop + 4 + item.y - Math.round(sideScroll);
			if (ry + rowH < sideTop || ry > sideBottom) {
				continue;
			}
			boolean hover = mouseX >= sideLeft && mouseX < sideLeft + Theme.SIDEBAR_WIDTH && mouseY >= ry && mouseY < ry + rowH - 1 && mouseY >= sideTop && mouseY < sideBottom;
			Ctx cc = item.fade >= 0.99f ? c : new Ctx(g, font, mouseX, mouseY, partialTick, dt, openAnim * item.fade, this);
			if (item.page < 0) {
				// the header of a group, with an arrow that turns
				if (hover) {
					c.rrect(sideLeft + 4, ry, Theme.SIDEBAR_WIDTH - 8, rowH - 2, 5, Theme.ROW);
				}
				float open = groupAnim.getOrDefault(item.group, 0f);
				g.pose().pushMatrix();
				g.pose().translate(sideLeft + 15.5f, ry + (rowH - 2) / 2f);
				g.pose().rotate(open * (float) (Math.PI / 2));
				int arrow = c.col(Theme.mix(Theme.TEXT_FAINT, Theme.ACCENT, open));
				for (int k = 0; k < 4; k++) {
					g.fill(-2 + k, -3 + k, -1 + k, 4 - k, arrow);
				}
				g.pose().popMatrix();
				g.text(font, c.fit(item.group, Theme.SIDEBAR_WIDTH - 40), sideLeft + 24, ry + (rowH - 2 - 8) / 2, c.col(hover ? Theme.TEXT : Theme.TEXT_DIM), false);
			} else {
				boolean on = item.page == selected && !searching;
				if (hover && !on) {
					cc.rrect(sideLeft + 4, ry, Theme.SIDEBAR_WIDTH - 8, rowH - 2, 5, Theme.ROW);
				}
				int indent = pages.get(item.page).group != null ? 10 : 0;
				g.text(font, c.fit(pages.get(item.page).title, Theme.SIDEBAR_WIDTH - 26 - indent), sideLeft + 14 + indent + (on ? 2 : 0), ry + (rowH - 2 - 8) / 2,
					cc.col(on || hover ? Theme.TEXT : Theme.TEXT_DIM), false);
			}
		}
		g.disableScissor();

		// the rows, on a card
		contentLeft = sideLeft + Theme.SIDEBAR_WIDTH + 6;
		contentRight = wx + ww - 8;
		contentTop = sideTop;
		contentBottom = sideBottom;
		c.rrect(contentLeft, contentTop, contentRight - contentLeft, contentBottom - contentTop, Theme.RADIUS_BIG, Theme.PANEL);
		List<Object> items = items();
		int inner = 10;
		int rowX = contentLeft + inner;
		int rowW = contentRight - contentLeft - inner * 2 - 6;
		int headerH = 34;
		int total = headerH;
		for (Object item : items) {
			total += (item instanceof Entry e ? e.height() + Theme.ROW_GAP : 18);
		}
		total += 10;
		contentHeight = total;
		float maxScroll = Math.max(0, total - (contentBottom - contentTop));
		scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
		scroll = c.ease(scroll, scrollTarget, 14);
		// a new tab fades and slides up into place
		pageAnim = c.ease(pageAnim, 1f, 12);
		float slideIn = (1f - pageAnim) * 12f;
		Ctx rows = pageAnim >= 0.99f ? c : new Ctx(g, font, mouseX, mouseY, partialTick, dt, openAnim * pageAnim, this);
		g.enableScissor(contentLeft + 2, contentTop + 2, contentRight - 2, contentBottom - 2);
		int y = contentTop + 8 - Math.round(scroll) + Math.round(slideIn);
		Page page = pages.get(selected);
		if (searching) {
			g.text(font, "Search results", rowX, y + 2, rows.col(Theme.ACCENT), false);
			g.text(font, "Everything that matches \"" + query() + "\"", rowX, y + 14, rows.col(Theme.TEXT_FAINT), false);
		} else {
			g.text(font, page.title, rowX, y + 2, rows.col(Theme.ACCENT), false);
			g.text(font, c.fit(page.description, rowW), rowX, y + 14, rows.col(Theme.TEXT_FAINT), false);
		}
		y += headerH;
		for (Object item : items) {
			if (item instanceof Entry entry) {
				int h = entry.height();
				// rows far out of sight are not drawn, only given their place
				if (y + h < contentTop - 4 || y > contentBottom + 4) {
					entry.rx = rowX;
					entry.ry = y;
					entry.rw = rowW;
					entry.rh = h;
				} else {
					entry.render(rows, rowX, y, rowW);
				}
				y += h + Theme.ROW_GAP;
			} else {
				g.text(font, String.valueOf(item), rowX, y + 6, rows.col(Theme.ACCENT), false);
				y += 18;
			}
		}
		if (items.isEmpty() && searching) {
			g.text(font, "Nothing matches.", rowX, y + 4, rows.col(Theme.TEXT_DIM), false);
		}
		g.disableScissor();
		// the scroll bar
		if (maxScroll > 0) {
			int trackH = contentBottom - contentTop - 16;
			int barH = Math.max(18, Math.round(trackH * (trackH / (float) total)));
			int barY = contentTop + 8 + Math.round((trackH - barH) * (scroll / maxScroll));
			c.rrect(contentRight - 7, barY, 3, barH, 1.5f, Theme.ACCENT_DIM);
		}

		g.pose().popMatrix();

		// the tip fades in once the mouse has rested on a row
		if (hovered != lastHovered) {
			lastHovered = hovered;
			hoverSince = System.currentTimeMillis();
			tipAnim = 0;
		}
		boolean showTip = hovered != null && System.currentTimeMillis() - hoverSince > 350 && !hovered.description.isEmpty();
		tipAnim = c.ease(tipAnim, showTip ? 1f : 0f, 16);
		if (showTip) {
			tip(new Ctx(g, font, mouseX, mouseY, partialTick, dt, tipAnim, this), hovered);
		}
	}

	/** Works out the rows of the tab list: the tabs, with a header before each group and the group's tabs shrinking away while it is closed. */
	private void layoutSide(Ctx c, int rowH) {
		sideItems.clear();
		java.util.Set<String> seen = new HashSet<>();
		int y = 0;
		for (int i = 0; i < pages.size(); i++) {
			String group = pages.get(i).group;
			if (group == null) {
				sideItems.add(new SideItem(i, null, y, rowH, 1f));
				y += rowH;
				continue;
			}
			float a = groupAnim.getOrDefault(group, OPEN_GROUPS.contains(group) ? 1f : 0f);
			a = c.ease(a, OPEN_GROUPS.contains(group) ? 1f : 0f, 12);
			groupAnim.put(group, a);
			if (seen.add(group)) {
				sideItems.add(new SideItem(-1, group, y, rowH, 1f));
				y += rowH;
			}
			int h = Math.round(rowH * a);
			sideItems.add(new SideItem(i, group, y, h, a));
			y += h;
		}
	}

	private void tip(Ctx c, Entry entry) {
		int maxW = Math.min(260, width / 2);
		List<FormattedCharSequence> lines = font.split(Component.literal(entry.description), maxW);
		int w = 0;
		for (FormattedCharSequence line : lines) {
			w = Math.max(w, font.width(line));
		}
		int h = lines.size() * 10 + 10;
		int x = Math.min(c.mouseX + 12, width - w - 16);
		int y = Math.min(c.mouseY + 14, height - h - 6);
		c.g.nextStratum();
		c.rbox(x - 5, y - 4, w + 14, h, 5, Theme.TOOLTIP_BG, Theme.ACCENT_DIM);
		int ty = y + 1;
		for (FormattedCharSequence line : lines) {
			c.g.text(font, line, x, ty, c.col(Theme.TEXT), false);
			ty += 10;
		}
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		logInput(String.format("click button=%d at %.0f,%.0f (screen %dx%d)", com.wiggox.wigaddons.Compat.button(event), event.x(), event.y(), width, height));
		Ctx c = Ctx.click(font, (int) event.x(), (int) event.y(), this);
		// a key picker waiting for a click takes any of them
		if (focused != null && focused.capturesMouse() && focused.mouseClicked(c, event)) {
			return true;
		}
		double mx = event.x();
		double my = event.y();
		logInput(String.format("zones: window %d,%d %dx%d, sidebar y %d..%d, content x %d..%d y %d..%d", wx, wy, ww, wh, sideTop, sideBottom, contentLeft, contentRight, contentTop, contentBottom));
		// the search box
		int searchW = 134;
		int sx = wx + ww - searchW - 10;
		if (mx >= sx && mx < sx + searchW && my >= wy + 6 && my < wy + 24) {
			blurFocus();
			searchFocused = true;
			search.setFocused(true);
			search.onClick(event, doubleClick);
			return true;
		}
		searchFocused = false;
		search.setFocused(false);
		// the tabs
		if (mx >= wx + 8 && mx < wx + 8 + Theme.SIDEBAR_WIDTH && my >= sideTop && my < sideBottom) {
			if (com.wiggox.wigaddons.Compat.button(event) == 0) {
				double local = my - sideTop - 4 + sideScroll;
				for (SideItem item : sideItems) {
					if (item.h > 0 && local >= item.y && local < item.y + 19) {
						if (item.page < 0) {
							if (!OPEN_GROUPS.remove(item.group)) {
								OPEN_GROUPS.add(item.group);
							}
						} else {
							logInput("tab " + pages.get(item.page).id);
							blurFocus();
							if (item.page != selected || !query().isEmpty()) {
								selected = item.page;
								scroll = 0;
								scrollTarget = 0;
								pageAnim = 0;
								search.setValue("");
								onSelect.accept(pages.get(item.page).id);
							}
						}
						break;
					}
				}
			}
			return true;
		}
		if (inContent((int) mx, (int) my)) {
			blurFocus();
			for (Object item : items()) {
				if (item instanceof Entry entry && entry.hit(mx, my)) {
					boolean took = entry.mouseClicked(c, event);
					logInput("row " + entry.key + " (" + entry.name + ") took it: " + took);
					if (took) {
						return true;
					}
					break;
				}
			}
			logInput("content area, no row there");
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		Ctx c = Ctx.click(font, (int) event.x(), (int) event.y(), this);
		for (Object item : items()) {
			if (item instanceof Entry entry && entry.mouseDragged(c, event)) {
				return true;
			}
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		logInput("release button=" + com.wiggox.wigaddons.Compat.button(event));
		Ctx c = Ctx.click(font, (int) event.x(), (int) event.y(), this);
		boolean any = false;
		for (Object item : items()) {
			if (item instanceof Entry entry) {
				any |= entry.mouseReleased(c, event);
			}
		}
		return any || super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		logInput(String.format("scroll %.1f", scrollY));
		if (x >= wx + 8 && x < wx + 8 + Theme.SIDEBAR_WIDTH) {
			sideScrollTarget -= (float) (scrollY * 20);
			return true;
		}
		scrollTarget -= (float) (scrollY * 34);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		logInput("key " + event.key());
		if (searchFocused && search != null) {
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
				if (!search.getValue().isEmpty()) {
					search.setValue("");
				}
				searchFocused = false;
				search.setFocused(false);
				return true;
			}
			if (search.keyPressed(event)) {
				return true;
			}
		}
		if (focused != null) {
			boolean typing = focused.keyPressed(event);
			if (typing) {
				return true;
			}
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
				blurFocus();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (searchFocused && search != null && search.charTyped(event)) {
			return true;
		}
		if (focused != null && focused.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		blurFocus();
		super.onClose();
	}
}
