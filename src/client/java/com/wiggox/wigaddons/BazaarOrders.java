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
	private static final long REFRESH_MS = 15_000;
	private static final Pattern PRICE = Pattern.compile("Price per unit:\\s*([\\d,]+(?:\\.\\d+)?)");
	private static final int TITLE = 0xFFAA55FF;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GREEN = 0xFF55FF55;
	private static final int RED = 0xFFFF5555;
	private static final int GRAY = 0xFFAAAAAA;

	/** One buy order of ours: what the fragment is called, and the price per unit it was placed at. */
	record Order(String name, String productId, double price) {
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
			if (screen instanceof AbstractContainerScreen<?> && screen.getTitle().getString().contains("Bazaar")) {
				dragging = false;
				prices = null;
				lastFetch = 0;
				ScreenEvents.afterExtract(screen).register(BazaarOrders::draw);
				ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
					if (WigState.config.bazaarOrders && event.button() == 0 && boxWidth > 0 && over(event.x(), event.y())) {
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
					WigState.config.bazaarHudX = Math.max(0, Math.min(1, (event.x() - grabX) / Math.max(1, m.getWindow().getGuiScaledWidth() - boxWidth)));
					WigState.config.bazaarHudY = Math.max(0, Math.min(1, (event.y() - grabY) / Math.max(1, m.getWindow().getGuiScaledHeight() - boxHeight)));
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
		for (String line : lore) {
			Matcher m = PRICE.matcher(line);
			if (m.find()) {
				String type = name.substring(0, name.length() - " Dragon Fragment".length()).trim();
				return new Order(type, type.toUpperCase().replace(' ', '_') + "_FRAGMENT", Double.parseDouble(m.group(1).replace(",", "")));
			}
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
		List<Order> orders = orders(container);
		Font font = mc.font;
		Component title = Component.literal("Bazaar Orders").withStyle(ChatFormatting.BOLD);
		List<String[]> rows = new ArrayList<>();
		for (Order order : orders) {
			RitualAltar.Quote quote = prices == null ? null : prices.get(order.productId());
			String status = quote == null ? "..." : order.price() >= quote.instantSell() - 1e-9 ? "HIGHEST" : "OUTBID";
			rows.add(new String[] {order.name(), String.format("%,.1f", order.price()), status});
		}
		int nameWidth = 0;
		int priceWidth = 0;
		int statusWidth = 0;
		for (String[] row : rows) {
			nameWidth = Math.max(nameWidth, font.width(row[0]));
			priceWidth = Math.max(priceWidth, font.width(row[1]));
			statusWidth = Math.max(statusWidth, font.width(row[2]));
		}
		long age = RitualPrices.ageSeconds();
		String footer = rows.isEmpty() ? "No dragon fragment buy orders" : age >= 0 ? "Prices " + age + "s old" : "";
		int gap = 6;
		int width = Math.max(font.width(title), Math.max(font.width(footer), nameWidth + gap + priceWidth + gap + statusWidth));
		int lineHeight = font.lineHeight + 2;
		int height = lineHeight * (1 + Math.max(1, rows.size() + (rows.isEmpty() ? 0 : 1)));
		WigConfig config = WigState.config;
		double scale = config.hudScale;
		int left = (int) Math.round(config.bazaarHudX * Math.max(0, mc.getWindow().getGuiScaledWidth() - width * scale));
		int top = (int) Math.round(config.bazaarHudY * Math.max(0, mc.getWindow().getGuiScaledHeight() - height * scale));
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
			graphics.text(font, row[2], nameWidth + gap + priceWidth + gap, y, row[2].equals("HIGHEST") ? GREEN : row[2].equals("OUTBID") ? RED : GRAY, true);
			y += lineHeight;
		}
		if (!footer.isEmpty()) {
			graphics.text(font, footer, 0, y, GRAY, true);
		}
		graphics.pose().popMatrix();
	}
}
