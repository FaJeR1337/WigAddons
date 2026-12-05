package com.wiggox.wigaddons;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The mod's chat lines: a "[WigAddons]" tag with the name in red, then white text (red for errors). */
public final class Chat {
	private static final int GRAY = 0xAAAAAA;
	private static final int WHITE = 0xFFFFFF;
	private static final int RED = 0xFF5555;

	private Chat() {
	}

	private static MutableComponent prefix() {
		return Component.empty()
			.append(Component.literal("[").withColor(GRAY))
			.append(Component.literal("WigAddons").withColor(RED))
			.append(Component.literal("] ").withColor(GRAY));
	}

	public static void info(String text) {
		send(prefix().append(Component.literal(text).withColor(WHITE)));
	}

	/** A line in a colour of its own (the text after the tag). */
	public static void info(String text, int color) {
		send(prefix().append(Component.literal(text).withColor(color)));
	}

	public static void error(String text) {
		send(prefix().append(Component.literal(text).withColor(RED)));
	}

	private static void send(Component line) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(line);
		}
	}
}
