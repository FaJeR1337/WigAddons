package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * The dragon sack: how much of each fragment it may hold (every dragon sack in the inventory adds its capacity) and how much it holds, read from the
 * sack's menu whenever it is opened. Orders are only worth placing for what there is room for.
 */
public final class RitualSack {
	private static final Map<String, Double> stored = new LinkedHashMap<>();
	private static long readAt;

	private RitualSack() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?> container && screen.getTitle().getString().contains("Sack")) {
				ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> read(container));
			}
		});
	}

	private static String id(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("id", "");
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

	/** The fragments in an open sack menu, and how many of each the sack holds. */
	private static void read(AbstractContainerScreen<?> screen) {
		Map<String, Double> found = new LinkedHashMap<>();
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			String id = stack.isEmpty() ? "" : id(stack);
			if (!id.endsWith("_FRAGMENT")) {
				continue;
			}
			for (String line : lore(stack)) {
				double amount = RitualAltar.storedIn(line);
				if (amount >= 0) {
					found.put(id, amount);
				}
			}
		}
		if (!found.isEmpty()) {
			stored.putAll(found);
			readAt = System.currentTimeMillis();
		}
	}

	/** What each dragon sack in the inventory may hold of each item, added together; 0 with no dragon sack. */
	public static int capacity(Minecraft mc) {
		int total = 0;
		if (mc.player == null) {
			return 0;
		}
		for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
			ItemStack stack = mc.player.getInventory().getItem(i);
			if (!stack.isEmpty() && id(stack).endsWith("_DRAGON_SACK")) {
				for (String line : lore(stack)) {
					int capacity = RitualAltar.capacityIn(line);
					if (capacity > 0) {
						total += capacity * stack.getCount();
					}
				}
			}
		}
		return total;
	}

	/** How many more of a fragment the sack has room for, or -1 when the sack has not been read yet. */
	public static double room(String fragmentId, int capacity) {
		Double have = stored.get(fragmentId);
		return have == null ? -1 : Math.max(0, capacity - have);
	}

	/** /wig ritual sack */
	public static int print() {
		Minecraft mc = Minecraft.getInstance();
		int capacity = capacity(mc);
		if (capacity <= 0) {
			Chat.error("There is no dragon sack in your inventory.");
			return 0;
		}
		Chat.info("Dragon sacks: room for " + String.format("%,d", capacity) + " of each item.");
		if (stored.isEmpty()) {
			Chat.info("Open the sack once (right click it) and run this again to see what it holds.");
			return 1;
		}
		for (RitualAltar.Dragon dragon : RitualAltar.DRAGONS) {
			Double have = stored.get(dragon.fragmentId());
			if (have != null) {
				Chat.info(dragon.name() + ": " + String.format("%,.0f", have) + " stored, room for " + String.format("%,.0f", room(dragon.fragmentId(), capacity)));
			}
		}
		Chat.info("Read " + (System.currentTimeMillis() - readAt) / 1000 + "s ago.");
		return 1;
	}
}
