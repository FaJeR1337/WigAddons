package com.wiggox.wigaddons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The few game calls that differ between Minecraft versions: this is the 26.3 one. */
public final class Compat {
	private Compat() {
	}

	public static Screen screen(Minecraft mc) {
		return mc.gui.screen();
	}

	public static void setScreen(Minecraft mc, Screen screen) {
		mc.gui.setScreen(screen);
	}

	public static void setTimes(Minecraft mc, int in, int stay, int out) {
		mc.gui.hud.setTimes(in, stay, out);
	}

	public static void setTitle(Minecraft mc, Component text) {
		mc.gui.hud.setTitle(text);
	}

	public static void setSubtitle(Minecraft mc, Component text) {
		mc.gui.hud.setSubtitle(text);
	}

	public static void clearTitles(Minecraft mc) {
		mc.gui.hud.clearTitles();
	}

	public static void resetTitleTimes(Minecraft mc) {
		mc.gui.hud.resetTitleTimes();
	}

	public static void setOverlayMessage(Minecraft mc, Component text, boolean animate) {
		mc.gui.hud.setOverlayMessage(text, animate);
	}

	/** The vanilla boss bar overlay (its place changed between versions), or null. */
	public static Object bossOverlay(Minecraft mc) {
		return mc.gui.hud.getBossOverlay();
	}

	/** The keyboard kind of key (named KEYBOARD in 26.3). */
	public static com.mojang.blaze3d.platform.InputConstants.Type keyboardType() {
		return com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD;
	}

	/** The player's arm swing with the main hand. */
	public static void swing(net.minecraft.client.player.LocalPlayer player) {
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
	}

	/** Whether a mouse button (0 left, 1 right, 2 middle) is physically held; 26.3 has no way to ask for the side buttons. */
	public static boolean mouseDown(Minecraft mc, int button) {
		return switch (button) {
			case 0 -> mc.mouseHandler.isLeftPressed();
			case 1 -> mc.mouseHandler.isRightPressed();
			case 2 -> mc.mouseHandler.isMiddlePressed();
			default -> false;
		};
	}

	/** Whether a keyboard key (a key code) is physically held. */
	public static boolean keyDown(Minecraft mc, int key) {
		return com.mojang.blaze3d.platform.InputConstants.isKeyDown(key);
	}

	/** A mouse button of the game in the order left 0, right 1, middle 2, then the side buttons (the same in every version). */
	public static int mouseIndex(int raw) {
		return switch (raw) {
			case 1 -> 0; // left
			case 3 -> 1; // right
			case 2 -> 2; // middle
			default -> raw - 1; // the side buttons
		};
	}

	/** The button of a click, in that order. */
	public static int button(net.minecraft.client.input.MouseButtonEvent event) {
		return mouseIndex(event.button());
	}
}
