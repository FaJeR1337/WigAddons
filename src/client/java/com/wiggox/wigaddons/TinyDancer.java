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
			// the mod's own lines come back through here too: printing them again would never end (the plain text is looked at, as the colour marks of describe() sit inside the tag)
			if (message.getString().startsWith("[WigAddons]")) {
				return;
			}
			log(overlay ? "ACTIONBAR" : "CHAT", describe(message));
		});
	}

	/** Called for the title, subtitle and action bar packets. */
	public static void onTitle(String kind, Component text) {
		if (capturing) {
			log(kind, describe(text));
		}
		if (kind.equals("TITLE") || kind.equals("SUBTITLE")) {
			cueSeen(text.getString());
		}
	}

	// --- Doing what the cues ask ---

	private static String buffer = "";
	private static long bufferAt;
	private static TinyCue pending;
	private static long actAt;
	private static long lastCueAt;
	private static Boolean sneakHold;
	private static boolean jumpOff;
	private static int jumpTicks;
	private static boolean punchDown;
	private static boolean punchWaiting;
	private static long punchAt;
	private static int punchTicks;
	private static long holdUntil;

	/** A title or a subtitle arrived: if it (alone, or with the one before it, the title and subtitle of one cue) is a cue, it is to be done in a moment. */
	private static void cueSeen(String text) {
		if (!WigState.config.tinyDancerOn || !inMirrorverse || text == null || text.isBlank()) {
			return;
		}
		long now = System.currentTimeMillis();
		TinyCue cue = TinyCue.parse(text);
		if (cue == null) {
			// the other half of a cue split over the title and the subtitle
			String joined = now - bufferAt < 600 ? buffer + " and " + text : text;
			cue = TinyCue.parse(joined);
			buffer = text;
			bufferAt = now;
		} else {
			buffer = text;
			bufferAt = now;
		}
		if (capturing) {
			log("CUE", cue == null ? "no cue in \"" + text + "\"" : "jump=" + cue.jump() + " sneak=" + cue.sneak() + " punch=" + cue.punch());
		}
		if (cue == null) {
			return;
		}
		// a cue that is only "Punch!" is not acted on: punching again right after the combined cue's punch is "punching too much"
		if (Boolean.TRUE.equals(cue.punch()) && cue.jump() == null && cue.sneak() == null) {
			if (capturing) {
				log("CUE", "only a punch: ignored");
			}
			return;
		}
		pending = cue;
		// a punch still waiting for the last cue is not wanted any more
		punchWaiting = false;
		lastCueAt = now;
		var config = WigState.config;
		actAt = now + config.tinyReactMin + (long) (Math.random() * (config.tinyReactMax - config.tinyReactMin + 1));
	}

	/** The jump the cue asks for: true for a press, false for not jumping, null for whatever the player does. */
	public static Boolean jumpOverride() {
		if (!WigState.config.tinyDancerOn) {
			return null;
		}
		if (jumpTicks > 0) {
			return Boolean.TRUE;
		}
		return jumpOff ? Boolean.FALSE : null;
	}

	public static Boolean sneakOverride() {
		return WigState.config.tinyDancerOn ? sneakHold : null;
	}

	private static boolean inMirrorverse;
	private static int sidebarTicks;

	/** The lines of the scoreboard's side panel, in every form the game keeps a line in (the team's prefix and suffix, the name shown). */
	private static java.util.List<String> sidebarLines(Minecraft mc) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		if (mc.level == null) {
			return lines;
		}
		net.minecraft.world.scores.Scoreboard board = mc.level.getScoreboard();
		net.minecraft.world.scores.Objective objective = board.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
		if (objective == null) {
			return lines;
		}
		for (net.minecraft.world.scores.PlayerScoreEntry entry : board.listPlayerScores(objective)) {
			net.minecraft.world.scores.PlayerTeam team = board.getPlayersTeam(entry.owner());
			lines.add(net.minecraft.world.scores.PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner())).getString());
			lines.add(entry.ownerName().getString());
			if (entry.display() != null) {
				lines.add(entry.display().getString());
			}
		}
		return lines;
	}

	/** Whether the scoreboard's side panel names the Mirrorverse. Looked at once a second. */
	private static boolean sidebarHasMirrorverse(Minecraft mc) {
		for (String line : sidebarLines(mc)) {
			if (namesMirrorverse(line)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a line says "Mirrorverse", however it is written: the server may use letters that only look like the plain ones, or hidden characters
	 * between them, so the line is cut down to its letters (look-alikes turned into the plain letter) and compared with up to two letters wrong.
	 */
	static boolean namesMirrorverse(String line) {
		String letters = lettersOnly(line);
		String word = "mirrorverse";
		for (int start = 0; start + word.length() <= letters.length(); start++) {
			int wrong = 0;
			for (int i = 0; i < word.length() && wrong <= 2; i++) {
				if (letters.charAt(start + i) != word.charAt(i)) {
					wrong++;
				}
			}
			if (wrong <= 2) {
				return true;
			}
		}
		return false;
	}

	private static String lettersOnly(String text) {
		String folded = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD).toLowerCase(java.util.Locale.ROOT);
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < folded.length(); i++) {
			char c = folded.charAt(i);
			// look-alikes from the Cyrillic and Greek alphabets
			switch (c) {
				case '\u0430' -> c = 'a';
				case '\u0435' -> c = 'e';
				case '\u043e', '\u03bf' -> c = 'o';
				case '\u0440', '\u03c1' -> c = 'p';
				case '\u0441' -> c = 'c';
				case '\u0445' -> c = 'x';
				case '\u0443' -> c = 'y';
				case '\u0456', '\u0131' -> c = 'i';
				case '\u043c' -> c = 'm';
				case '\u0433' -> c = 'r';
				case '\u0432' -> c = 'v';
				case '\u0455' -> c = 's';
				default -> {
				}
			}
			if (c >= 'a' && c <= 'z') {
				out.append(c);
			}
		}
		return out.toString();
	}

	/** /wig debug tiny board: what the side panel says, and whether that counts as the Mirrorverse. */
	public static int printBoard() {
		Minecraft mc = Minecraft.getInstance();
		java.util.List<String> lines = sidebarLines(mc);
		if (lines.isEmpty()) {
			Chat.error("No scoreboard side panel is showing.");
			return 0;
		}
		for (String line : lines) {
			Chat.info("\"" + line + "\"" + (namesMirrorverse(line) ? "  <- Mirrorverse" : ""));
		}
		// the letters of the longest line as numbers, in case it is written with look-alike characters
		String longest = lines.stream().max(java.util.Comparator.comparingInt(String::length)).orElse("");
		StringBuilder codes = new StringBuilder();
		longest.codePoints().forEach(cp -> codes.append(cp < 128 ? String.valueOf((char) cp) : String.format("<%04X>", cp)));
		Chat.info("longest line, codes: " + codes);
		Chat.info(sidebarHasMirrorverse(mc) ? "Mirrorverse: yes." : "Mirrorverse: no (no line has it).");
		return 1;
	}

	private static void act(Minecraft mc) {
		if (sidebarTicks-- <= 0) {
			sidebarTicks = 20;
			inMirrorverse = !WigState.config.tinyScoreboardCheck || sidebarHasMirrorverse(mc);
		}
		if (!inMirrorverse) {
			// not in the Mirrorverse: nothing is held, nothing is waiting
			pending = null;
			punchWaiting = false;
			sneakHold = null;
			jumpOff = false;
		}
		if (punchDown && --punchTicks <= 0) {
			mc.options.keyAttack.setDown(false);
			punchDown = false;
		}
		if (jumpTicks > 0) {
			jumpTicks--;
		}
		long now = System.currentTimeMillis();
		if (!WigState.config.tinyDancerOn) {
			pending = null;
			punchWaiting = false;
			sneakHold = null;
			jumpOff = false;
			return;
		}
		// the sneak (and the not jumping) is let go of after its hold time
		if ((sneakHold != null || jumpOff) && now > holdUntil) {
			sneakHold = null;
			jumpOff = false;
		}
		if (punchWaiting && now >= punchAt) {
			punchWaiting = false;
			if (Compat.screen(mc) == null) {
				mc.options.keyAttack.setDown(true);
				net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(mc.options.keyAttack.saveString()));
				punchDown = true;
				punchTicks = Math.max(1, (int) Math.round(WigState.config.tinyPunchHold / 50.0));
			}
		}
		if (pending == null || now < actAt) {
			return;
		}
		TinyCue cue = pending;
		pending = null;
		var config = WigState.config;
		sneakHold = cue.sneak();
		jumpOff = Boolean.FALSE.equals(cue.jump());
		holdUntil = now + config.tinySneakHold;
		if (Boolean.TRUE.equals(cue.jump())) {
			jumpTicks = Math.max(1, (int) Math.round(config.tinyJumpHold / 50.0));
		}
		if (Boolean.TRUE.equals(cue.punch())) {
			// the punch has a delay of its own, counted from the cue: it should come about when the player lands
			punchWaiting = true;
			punchAt = lastCueAt + config.tinyPunchDelay;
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
		act(mc);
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
