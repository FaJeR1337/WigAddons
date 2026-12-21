package com.wiggox.wigaddons;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;

/**
 * Tiny Dancer, the rhythm minigame (jump, sneak and punch, and not jumping, not sneaking and not punching, in combinations). For now this is
 * only the capture: with it on, everything the game says while you play is printed with its time and written to a file, together with the
 * inputs you make, so what the cues look like and when they come can be read off.
 */
public final class TinyDancer {
	private static boolean capturing;
	private static long startedAt;
	private static BufferedWriter file;
	private static boolean jump;
	private static boolean sneak;
	private static boolean punch;
	private static final Set<String> namesSeen = new HashSet<>();
	private static int scanTicks;

	private TinyDancer() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(TinyDancer::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!capturing) {
				return;
			}
			String text = describe(message);
			// the mod's own lines come back through here too
			if (text.startsWith("[WigAddons]")) {
				return;
			}
			log(overlay ? "ACTIONBAR" : "CHAT", text);
		});
	}

	/** Called for the title, subtitle and action bar packets. */
	public static void onTitle(String kind, Component text) {
		if (capturing) {
			log(kind, describe(text));
		}
	}

	/** The text with the colour of each part, like "Jump{#55FF55}". */
	static String describe(Component component) {
		StringBuilder out = new StringBuilder();
		component.visit((style, text) -> {
			out.append(text);
			if (style.getColor() != null && !text.isBlank()) {
				out.append('{').append(style.getColor().serialize()).append(style.isBold() ? ",bold" : "").append('}');
			}
			return Optional.empty();
		}, Style.EMPTY);
		return out.toString().replace('\n', ' ');
	}

	public static boolean toggleCapture() {
		capturing = !capturing;
		if (capturing) {
			startedAt = System.currentTimeMillis();
			namesSeen.clear();
			jump = false;
			sneak = false;
			punch = false;
			try {
				Path path = FabricLoader.getInstance().getGameDir().resolve("wigaddons-tinydancer-capture.txt");
				file = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
				Chat.info("Tiny Dancer capture on. Play a round; the lines are written to " + path.getFileName() + " in the game folder as well.");
			} catch (IOException e) {
				file = null;
				Chat.info("Tiny Dancer capture on (the file could not be opened, so only chat shows it).");
			}
		} else {
			close();
			Chat.info("Tiny Dancer capture off.");
		}
		return capturing;
	}

	private static void close() {
		if (file != null) {
			try {
				file.close();
			} catch (IOException e) {
				// nothing more to do
			}
			file = null;
		}
	}

	private static void log(String kind, String text) {
		String line = String.format("%7.2fs %-9s %s", (System.currentTimeMillis() - startedAt) / 1000.0, kind, text);
		if (file != null) {
			try {
				file.write(line);
				file.newLine();
				file.flush();
			} catch (IOException e) {
				close();
			}
		}
		Minecraft.getInstance().execute(() -> Chat.info(line));
	}

	private static void tick(Minecraft mc) {
		if (!capturing || mc.player == null || mc.level == null) {
			return;
		}
		boolean j = mc.options.keyJump.isDown();
		boolean s = mc.options.keyShift.isDown();
		boolean p = mc.options.keyAttack.isDown();
		if (j != jump) {
			jump = j;
			log("INPUT", (j ? "+" : "-") + "jump");
		}
		if (s != sneak) {
			sneak = s;
			log("INPUT", (s ? "+" : "-") + "sneak");
		}
		if (p != punch) {
			punch = p;
			log("INPUT", (p ? "+" : "-") + "punch");
		}
		// names and texts floating near the player: cues are sometimes shown that way
		if (++scanTicks >= 4) {
			scanTicks = 0;
			Set<String> now = new HashSet<>();
			for (Entity entity : mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(12))) {
				if (entity == mc.player) {
					continue;
				}
				if (entity instanceof Display.TextDisplay display) {
					now.add("TEXT " + describe(display.getText()));
				} else if (entity.hasCustomName() && entity.getCustomName() != null) {
					now.add("NAME " + describe(entity.getCustomName()));
				}
			}
			for (String name : now) {
				if (namesSeen.add(name)) {
					log("ENTITY", name);
				}
			}
			namesSeen.retainAll(now);
		}
	}
}
