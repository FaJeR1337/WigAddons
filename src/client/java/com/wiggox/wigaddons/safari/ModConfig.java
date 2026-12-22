package com.wiggox.wigaddons.safari;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persistent settings, saved as JSON to config/sparklingsafari.json so
 * toggle states and timer position survive a game restart. Uses Gson, since
 * it's already bundled with Minecraft/Fabric - no new dependency needed.
 */
public final class ModConfig {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("wigaddons-safari.json");

	public static final ModConfig INSTANCE = load();

	// Toggleable feature states.
	public boolean floorDropsEnabled = true;
	public boolean moundsEnabled = true;
	public boolean wallsEnabled = true;
	public boolean troodonEnabled = true;
	public boolean summaryMsgEnabled = true;
	public boolean hideonboxEnabled = true;
	public boolean nestEnabled = true;
	public boolean hideyEnabled = true; // old: the line to Hideyho, removed
	/** The glow outline around Hideyho. */
	public boolean hideyGlowEnabled = true;
	/** The glow outline around mounds and around Hideonbox critters. */
	public boolean moundsGlowEnabled = true;
	public boolean hideonboxGlowEnabled = true;
	/** The golden glow outline around sparkling critters. */
	public boolean sparklingGlowEnabled = true;
	/** Announce a sparkling find to the party with /pc. */
	public boolean partyMessageEnabled = true;
	/** What a sparkling find does on this screen: the chat line, the title, the dings. */
	public boolean alertChatEnabled = true;
	public boolean alertTitleEnabled = true;
	public boolean alertSoundEnabled = true;
	public boolean checklistEnabled = true;
	public boolean summaryEnabled = true;
	public int checklistXPosition = 10;
	public int checklistYPosition = 130;

	// Timer settings.
	public boolean timerShowAnywhere = false;
	public int timerXOffset = 0;
	public int timerYPosition = 150;

	private static ModConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try (Reader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
				ModConfig loaded = GSON.fromJson(reader, ModConfig.class);
				if (loaded != null) {
					return loaded;
				}
			} catch (IOException e) {
				// Fall through to defaults below.
			}
		}
		return new ModConfig();
	}

	/** Call after changing any field, to persist it immediately. */
	public void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			// Best-effort; a failed save just means settings reset next launch.
		}
	}
}
