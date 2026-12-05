package com.wiggox.wigaddons;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Claims the filled dragon fragment buy orders by itself while the "Your Bazaar Orders" menu is open: clicks each order that says "Click to claim!",
 * one at a time, with a pause between the clicks.
 */
public final class RitualClaim {
	private static long nextClick;
	private static int lastSlot = -1;
	private static long lastSlotAt;

	private RitualClaim() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RitualClaim::tick);
	}

	private static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		return lore == null ? List.of() : lore.lines().stream().map(Component::getString).toList();
	}

	/** Whether the menu is the one with the player's orders ("Your Bazaar Orders", "Co-op Bazaar Orders"). */
	static boolean isOrdersMenu(Screen screen) {
		return screen instanceof AbstractContainerScreen<?> && screen.getTitle().getString().contains("Bazaar Orders");
	}

	/** The slot of a dragon fragment buy order that can be claimed, or -1. */
	static int claimable(AbstractContainerScreen<?> menu) {
		for (Slot slot : menu.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			String name = stack.getHoverName().getString();
			if (name.startsWith("BUY ") && name.endsWith("Dragon Fragment") && lore(stack).stream().anyMatch(line -> line.contains("Click to claim"))) {
				return slot.index;
			}
		}
		return -1;
	}

	private static void tick(Minecraft mc) {
		if (!WigState.config.ritualClaim || mc.player == null || mc.gameMode == null) {
			return;
		}
		Screen screen = Compat.screen(mc);
		if (!isOrdersMenu(screen)) {
			lastSlot = -1;
			return;
		}
		long now = System.currentTimeMillis();
		if (now < nextClick) {
			return;
		}
		AbstractContainerScreen<?> menu = (AbstractContainerScreen<?>) screen;
		int slot = claimable(menu);
		if (slot < 0) {
			nextClick = now + 400;
			return;
		}
		// the same order is not clicked again before the menu has had time to show it claimed
		if (slot == lastSlot && now - lastSlotAt < 2000) {
			nextClick = now + 300;
			return;
		}
		mc.gameMode.handleContainerInput(menu.getMenu().containerId, slot, 0, ContainerInput.PICKUP, mc.player);
		lastSlot = slot;
		lastSlotAt = now;
		nextClick = now + ThreadLocalRandom.current().nextInt(450, 800);
	}
}
