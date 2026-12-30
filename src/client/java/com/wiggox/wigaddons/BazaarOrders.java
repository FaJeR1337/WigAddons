package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * While a Bazaar menu is open: the dragon fragment buy orders in it, each with the price it was placed at and whether it is still the highest
 * buy order or has been outbid, by the Bazaar's own prices (fetched every so often while the menu is open).
 */
public final class BazaarOrders {
	private static final long REFRESH_MS = 30_000;
	private static final Pattern PRICE = Pattern.compile("Price per unit:\\s*([\\d,]+(?:\\.\\d+)?)");
	private static final Pattern FILLED = Pattern.compile("Filled:\\s*([\\d.,]+[kKmM]?)\\s*/\\s*([\\d.,]+[kKmM]?)");
	private static final Pattern ORDER_AMOUNT = Pattern.compile("Order amount:\\s*([\\d,]+)x");
	private static final int TITLE = 0xFFAA55FF;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GREEN = 0xFF55FF55;
	private static final int RED = 0xFFFF5555;
	private static final int GRAY = 0xFFAAAAAA;

	/** One buy order of ours: what the fragment is called, and the price per unit it was placed at. */
	record Order(String name, String productId, double price, int filled, int amount) {
	}

	private static Map<String, RitualAltar.Quote> prices;
	private static long lastFetch;
	private static int boxLeft;
	private static int boxTop;
	private static int boxWidth;
	private static int boxHeight;
	private static boolean dragging;
	private static double grabX;
	private static double grabY;

	private BazaarOrders() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?> && isBazaar(screen.getTitle().getString())) {
				dragging = false;
				prices = null;
				lastFetch = 0;
				ScreenEvents.afterExtract(screen).register(BazaarOrders::draw);
				ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
					if (WigState.config.bazaarOrders && Compat.button(event) == 0 && boxWidth > 0 && over(event.x(), event.y())) {
						dragging = true;
						grabX = event.x() - boxLeft;
						grabY = event.y() - boxTop;
						return false;
					}
					return true;
				});
				ScreenMouseEvents.allowMouseDrag(screen).register((s, event, dx, dy) -> {
					if (!dragging) {
						return true;
					}
					Minecraft m = Minecraft.getInstance();
					WigState.config.bazaarHudX = Math.max(0, Math.min(1, (event.x() - grabX) / Math.max(1, m.getWindow().getGuiScaledWidth())));
					WigState.config.bazaarHudY = Math.max(0, Math.min(1, (event.y() - grabY) / Math.max(1, m.getWindow().getGuiScaledHeight())));
					return false;
				});
				ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> {
					if (!dragging) {
						return true;
					}
					dragging = false;
					WigState.saveConfig();
					return false;
				});
			}
		});
	}

	/** The Bazaar menus: "Your Bazaar Orders", and a product's page, called "Dragon Fragments ➜ Holy Dragon Fragment". */
	static boolean isBazaar(String title) {
		return title.contains("Bazaar") || title.contains("\u279c") || title.contains("Dragon Fragments");
	}

	/** The highest buy order the game itself lists, read from a product page's "Create Buy Order" item. */
	record Verified(double top, long time) {
	}

	private static final Pattern TOP = Pattern.compile("([\\d,]+(?:\\.\\d+)?) coins each");
	private static final java.util.Map<String, Verified> verified = new java.util.HashMap<>();
	private static List<Order> known = new ArrayList<>();

	/** The first of the "Top Orders:" under the lore of a "Create Buy Order" item, or NaN. */
	static double topOrder(String itemName, List<String> lore) {
		if (itemName == null || !itemName.contains("Create Buy Order")) {
			return Double.NaN;
		}
		boolean inTop = false;
		for (String line : lore) {
			if (line.contains("Top Orders")) {
				inTop = true;
			} else if (inTop) {
				Matcher m = TOP.matcher(line);
				if (m.find()) {
					return Double.parseDouble(m.group(1).replace(",", ""));
				}
			}
		}
		return Double.NaN;
	}

	/** The product a page is about: the lore's second grey line, "Holy Dragon Fragment", as a Bazaar id. */
	static String productOf(List<String> lore) {
		for (String line : lore) {
			String t = line.trim();
			if (t.endsWith(" Dragon Fragment")) {
				return t.substring(0, t.length() - " Dragon Fragment".length()).trim().toUpperCase().replace(' ', '_') + "_FRAGMENT";
			}
		}
		return null;
	}

	private static void readPage(AbstractContainerScreen<?> screen) {
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			List<String> lore = lore(stack);
			double top = topOrder(stack.getHoverName().getString(), lore);
			String product = productOf(lore);
			if (!Double.isNaN(top) && product != null) {
				verified.put(product, new Verified(top, System.currentTimeMillis()));
			}
		}
	}

	private static boolean over(double x, double y) {
		return x >= boxLeft - 2 && x <= boxLeft + boxWidth + 2 && y >= boxTop - 2 && y <= boxTop + boxHeight + 2;
	}

	/** The fragment buy orders the menu's items describe. */
	static List<Order> orders(AbstractContainerScreen<?> screen) {
		List<Order> orders = new ArrayList<>();
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			Order order = parse(stack.getHoverName().getString(), lore(stack));
			if (order != null) {
				orders.add(order);
			}
		}
		return orders;
	}

	private static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		List<String> lines = new ArrayList<>();
		if (lore != null) {
			for (Component line : lore.lines()) {
				lines.add(line.getString());
			}
		}
		return lines;
	}

	/** An order from an item called "BUY Holy Dragon Fragment" with a "Price per unit: 9,001.8 coins" line, or null for anything else. */
	static Order parse(String itemName, List<String> lore) {
		if (itemName == null || !itemName.startsWith("BUY ")) {
			return null;
		}
		String name = itemName.substring(4).trim();
		if (!name.endsWith(" Dragon Fragment")) {
			return null;
		}
		double price = Double.NaN;
		int filled = -1;
		int amount = -1;
		int exact = -1;
		for (String line : lore) {
			Matcher m = PRICE.matcher(line);
			if (m.find()) {
				price = Double.parseDouble(m.group(1).replace(",", ""));
			}
			Matcher f = FILLED.matcher(line);
			if (f.find()) {
				filled = (int) Math.round(RitualAltar.parseAmount(f.group(1)));
				amount = (int) Math.round(RitualAltar.parseAmount(f.group(2)));
			}
			// the order amount line is exact, where the filled line may round it ("20/1k")
			Matcher a = ORDER_AMOUNT.matcher(line);
			if (a.find()) {
				exact = Integer.parseInt(a.group(1).replace(",", ""));
			}
		}
		if (exact > 0) {
			amount = exact;
		}
		if (!Double.isNaN(price)) {
			String type = name.substring(0, name.length() - " Dragon Fragment".length()).trim();
			return new Order(type, type.toUpperCase().replace(' ', '_') + "_FRAGMENT", price, filled, amount);
		}
		return null;
	}

	private static void draw(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!WigState.config.bazaarOrders || !(screen instanceof AbstractContainerScreen<?> container)) {
			boxWidth = 0;
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastFetch > REFRESH_MS) {
			lastFetch = now;
			RitualPrices.fetch().thenAccept(p -> prices = p);
		}
		readPage(container);
		List<Order> found = orders(container);
		if (!found.isEmpty()) {
			known = found;
		} else if (screen.getTitle().getString().contains("Orders")) {
			known = new ArrayList<>();
		}
		List<Order> orders = known;
		Font font = mc.font;
		Component title = Component.literal("Bazaar Orders").withStyle(ChatFormatting.BOLD);
		List<String[]> rows = new ArrayList<>();
		for (Order order : orders) {
			RitualAltar.Quote quote = prices == null ? null : prices.get(order.productId());
			Verified seen = verified.get(order.productId());
			boolean fresh = seen != null && now - seen.time() < 60_000;
			// what the game itself lists wins over the Bazaar data, which lags
			Double top = fresh ? Double.valueOf(seen.top()) : quote == null ? null : Double.valueOf(quote.instantSell());
			String status = top == null ? "..." : (order.price() >= top - 1e-9 ? "HIGHEST" : "OUTBID") + (fresh ? "" : "*");
			rows.add(new String[] {order.name(), String.format("%,.1f", order.price()), status, order.amount() < 0 ? "" : String.format("%,d", order.filled()) + "/" + String.format("%,d", order.amount())});
		}
		int nameWidth = 0;
		int priceWidth = 0;
		int statusWidth = 0;
		int filledWidth = 0;
		for (String[] row : rows) {
			nameWidth = Math.max(nameWidth, font.width(row[0]));
			priceWidth = Math.max(priceWidth, font.width(row[1]));
			statusWidth = Math.max(statusWidth, font.width(row[2]));
			filledWidth = Math.max(filledWidth, font.width(row[3]));
		}
		long age = RitualPrices.ageSeconds();
		String footer = rows.isEmpty() ? "No dragon fragment buy orders" : age >= 0 ? "Last updated: " + age + "s ago" : "Last updated: unknown";
		int gap = 6;
		int width = Math.max(font.width(title), Math.max(font.width(footer), nameWidth + gap + priceWidth + gap + statusWidth + (filledWidth > 0 ? gap + filledWidth : 0)));
		int lineHeight = font.lineHeight + 2;
		int height = lineHeight * (1 + Math.max(1, rows.size() + (rows.isEmpty() ? 0 : 1)));
		WigConfig config = WigState.config;
		double scale = config.hudScale;
		// the top left corner stays where it is put: the box only grows to the right and down (until it would leave the screen)
		int left = (int) Math.round(Math.max(0, Math.min(config.bazaarHudX * mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledWidth() - width * scale)));
		int top = (int) Math.round(Math.max(0, Math.min(config.bazaarHudY * mc.getWindow().getGuiScaledHeight(), mc.getWindow().getGuiScaledHeight() - height * scale)));
		boxLeft = left;
		boxTop = top;
		boxWidth = (int) Math.round(width * scale);
		boxHeight = (int) Math.round(height * scale);
		int frame = dragging ? 0xFFFFFFFF : 0x88FFFFFF;
		graphics.fill(left - 2, top - 2, left + boxWidth + 2, top - 1, frame);
		graphics.fill(left - 2, top + boxHeight + 1, left + boxWidth + 2, top + boxHeight + 2, frame);
		graphics.fill(left - 2, top - 1, left - 1, top + boxHeight + 1, frame);
		graphics.fill(left + boxWidth + 1, top - 1, left + boxWidth + 2, top + boxHeight + 1, frame);

		graphics.pose().pushMatrix();
		graphics.pose().translate(left, top);
		graphics.pose().scale((float) scale, (float) scale);
		graphics.text(font, title, 0, 0, TITLE, true);
		int y = lineHeight;
		for (String[] row : rows) {
			graphics.text(font, row[0], 0, y, GOLD, true);
			graphics.text(font, row[1], nameWidth + gap, y, GOLD, true);
			graphics.text(font, row[2], nameWidth + gap + priceWidth + gap, y, row[2].startsWith("HIGHEST") ? GREEN : row[2].startsWith("OUTBID") ? RED : GRAY, true);
			graphics.text(font, row[3], nameWidth + gap + priceWidth + gap + statusWidth + gap, y, GOLD, true);
			y += lineHeight;
		}
		if (!footer.isEmpty()) {
			graphics.text(font, footer, 0, y, GRAY, true);
		}
		graphics.pose().popMatrix();
	}
}
