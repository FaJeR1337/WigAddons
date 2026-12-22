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
	/** The sections that are open, as "page/key", kept when the screen is rebuilt or opened again. */
	static final Set<String> OPEN = new HashSet<>();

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

	public WigScreen(String title, List<Page> pages, int selected, Runnable refill, Consumer<String> onSelect) {
		super(Component.literal("WigAddons"));
		this.title = title;
		this.pages = pages;
		this.selected = Math.max(0, Math.min(pages.size() - 1, selected));
		this.refill = refill;
		this.onSelect = onSelect;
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
		Ctx c = new Ctx(g, font, mouseX, mouseY, partialTick, this);

		// the window and its edge
		c.box(wx - 1, wy - 1, ww + 2, wh + 2, Theme.WINDOW, Theme.BORDER);
		// header
		c.rect(wx, wy, ww, Theme.HEADER_HEIGHT, Theme.HEADER);
		c.rect(wx, wy + Theme.HEADER_HEIGHT - 1, ww, 1, Theme.BORDER);
		g.text(font, "WigAddons", wx + 10, wy + 8, Theme.TEXT, false);
		int after = wx + 10 + font.width("WigAddons ");
		g.text(font, title, after, wy + 8, Theme.TEXT_DIM, false);
		int searchW = 130;
		int sx = wx + ww - searchW - 8;
		c.box(sx, wy + 4, searchW, 16, searchFocused ? Theme.FIELD_FOCUS : Theme.FIELD, searchFocused ? Theme.ACCENT : Theme.BORDER);
		search.setX(sx + 5);
		search.setY(wy + 8);
		search.setWidth(searchW - 10);
		search.extractRenderState(g, mouseX, mouseY, partialTick);

		// the tabs
		sideTop = wy + Theme.HEADER_HEIGHT;
		sideBottom = wy + wh;
		c.rect(wx, sideTop, Theme.SIDEBAR_WIDTH, sideBottom - sideTop, Theme.SIDEBAR);
		c.rect(wx + Theme.SIDEBAR_WIDTH, sideTop, 1, sideBottom - sideTop, Theme.BORDER);
		int rowH = 20;
		int sideContent = pages.size() * rowH + 8;
		float maxSide = Math.max(0, sideContent - (sideBottom - sideTop));
		sideScrollTarget = Math.max(0, Math.min(maxSide, sideScrollTarget));
		sideScroll = Row.approach(sideScroll, sideScrollTarget, 0.35f);
		g.enableScissor(wx, sideTop, wx + Theme.SIDEBAR_WIDTH, sideBottom);
		boolean searching = !query().isEmpty();
		for (int i = 0; i < pages.size(); i++) {
			int ry = sideTop + 4 + i * rowH - Math.round(sideScroll);
			boolean on = i == selected && !searching;
			boolean hover = mouseX >= wx && mouseX < wx + Theme.SIDEBAR_WIDTH && mouseY >= ry && mouseY < ry + rowH - 1 && mouseY >= sideTop && mouseY < sideBottom;
			if (on) {
				c.rect(wx + 4, ry, Theme.SIDEBAR_WIDTH - 8, rowH - 2, Theme.ACCENT_BG);
				c.rect(wx + 4, ry, 2, rowH - 2, Theme.ACCENT);
			} else if (hover) {
				c.rect(wx + 4, ry, Theme.SIDEBAR_WIDTH - 8, rowH - 2, Theme.ROW);
			}
			g.text(font, c.fit(pages.get(i).title, Theme.SIDEBAR_WIDTH - 24), wx + 14, ry + (rowH - 2 - 8) / 2, on ? Theme.TEXT : hover ? Theme.TEXT : Theme.TEXT_DIM, false);
		}
		g.disableScissor();

		// the rows
		contentLeft = wx + Theme.SIDEBAR_WIDTH + 1;
		contentRight = wx + ww;
		contentTop = sideTop;
		contentBottom = wy + wh;
		c.rect(contentLeft, contentTop, contentRight - contentLeft, contentBottom - contentTop, Theme.PANEL);
		List<Object> items = items();
		int inner = 10;
		int rowX = contentLeft + inner;
		int rowW = contentRight - contentLeft - inner * 2 - 6;
		int headerH = 34;
		int total = headerH;
		for (Object item : items) {
			total += (item instanceof Entry e ? e.height() + Theme.ROW_GAP : 18);
		}
		total += 8;
		contentHeight = total;
		float maxScroll = Math.max(0, total - (contentBottom - contentTop));
		scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
		scroll = Row.approach(scroll, scrollTarget, 0.3f);
		g.enableScissor(contentLeft, contentTop, contentRight, contentBottom);
		int y = contentTop + 8 - Math.round(scroll);
		Page page = pages.get(selected);
		if (searching) {
			g.text(font, "Search results", rowX, y + 2, Theme.ACCENT, false);
			g.text(font, "Everything that matches \"" + query() + "\"", rowX, y + 14, Theme.TEXT_FAINT, false);
		} else {
			g.text(font, page.title, rowX, y + 2, Theme.ACCENT, false);
			g.text(font, c.fit(page.description, rowW), rowX, y + 14, Theme.TEXT_FAINT, false);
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
					if (entry instanceof Entries.Section section) {
						section.height();
					}
				} else {
					entry.render(c, rowX, y, rowW);
				}
				y += h + Theme.ROW_GAP;
			} else {
				g.text(font, String.valueOf(item), rowX, y + 6, Theme.ACCENT, false);
				y += 18;
			}
		}
		if (items.isEmpty() && searching) {
			g.text(font, "Nothing matches.", rowX, y + 4, Theme.TEXT_DIM, false);
		}
		g.disableScissor();
		// the scroll bar
		if (maxScroll > 0) {
			int trackH = contentBottom - contentTop - 8;
			int barH = Math.max(18, Math.round(trackH * (trackH / (float) total)));
			int barY = contentTop + 4 + Math.round((trackH - barH) * (scroll / maxScroll));
			c.rect(contentRight - 5, contentTop + 4, 2, trackH, 0xFF1A1A24);
			c.rect(contentRight - 5, barY, 2, barH, Theme.ACCENT_DIM);
		}

		// the tip
		if (hovered != lastHovered) {
			lastHovered = hovered;
			hoverSince = System.currentTimeMillis();
		}
		if (hovered != null && System.currentTimeMillis() - hoverSince > 350 && !hovered.description.isEmpty()) {
			tip(c, hovered);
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
		c.box(x - 4, y - 4, w + 12, h, Theme.TOOLTIP_BG, Theme.ACCENT_DIM);
		int ty = y + 1;
		for (FormattedCharSequence line : lines) {
			c.g.text(font, line, x, ty, Theme.TEXT, false);
			ty += 10;
		}
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Ctx c = new Ctx(null, font, (int) event.x(), (int) event.y(), 0, this);
		// a key picker waiting for a click takes any of them
		if (focused != null && focused.capturesMouse() && focused.mouseClicked(c, event)) {
			return true;
		}
		double mx = event.x();
		double my = event.y();
		// the search box
		int searchW = 130;
		int sx = wx + ww - searchW - 8;
		if (mx >= sx && mx < sx + searchW && my >= wy + 4 && my < wy + 20) {
			blurFocus();
			searchFocused = true;
			search.setFocused(true);
			search.onClick(event, doubleClick);
			return true;
		}
		searchFocused = false;
		search.setFocused(false);
		// the tabs
		if (mx >= wx && mx < wx + Theme.SIDEBAR_WIDTH && my >= sideTop && my < sideBottom) {
			int row = (int) ((my - sideTop - 4 + sideScroll) / 20);
			if (row >= 0 && row < pages.size() && event.button() == 0) {
				blurFocus();
				if (row != selected || !query().isEmpty()) {
					selected = row;
					scroll = 0;
					scrollTarget = 0;
					search.setValue("");
					onSelect.accept(pages.get(row).id);
				}
			}
			return true;
		}
		if (inContent((int) mx, (int) my)) {
			blurFocus();
			for (Object item : items()) {
				if (item instanceof Entry entry && entry.hit(mx, my)) {
					if (entry.mouseClicked(c, event)) {
						return true;
					}
					break;
				}
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		Ctx c = new Ctx(null, font, (int) event.x(), (int) event.y(), 0, this);
		for (Object item : items()) {
			if (item instanceof Entry entry && entry.mouseDragged(c, event)) {
				return true;
			}
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		Ctx c = new Ctx(null, font, (int) event.x(), (int) event.y(), 0, this);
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
		if (x >= wx && x < wx + Theme.SIDEBAR_WIDTH) {
			sideScrollTarget -= (float) (scrollY * 20);
			return true;
		}
		scrollTarget -= (float) (scrollY * 34);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (searchFocused && search != null) {
			if (event.key() == 256) {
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
			if (event.key() == 256) {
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
