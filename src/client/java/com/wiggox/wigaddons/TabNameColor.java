package com.wiggox.wigaddons;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Colours in the tab list. Some servers draw the tab list from rows of their own (placeholder entries whose text is the
 * players' names, levels and so on) and not from the players' entries, so every row with the text in it is changed:
 * <ul>
 * <li>Names in {@link #NAME_COLORS}: fixed here, for those names only, with no setting.</li>
 * <li>The level at the start of a row, as "[167]": the brackets and the number in the colours picked in the settings.
 * Whatever colour the server drew them in, and whatever the number.</li>
 * </ul>
 * Everything else in a row stays as the server sent it. Where the server sends no tab name and builds it from a team (a
 * prefix, the name, a suffix), one is put together from those.
 */
public final class TabNameColor {

	private static final Pattern GRADIENT_TAG = Pattern.compile("^((?:<(?:bold|italic)>)*)<gradient:((?:#[0-9A-Fa-f]{6})(?::#[0-9A-Fa-f]{6})+)>(.+)</gradient>(?:</(?:bold|italic)>)*$");

	/** The names with a colour of their own in the tab list, and the colour: hardcoded, nobody can set one. */
	private static final Map<String, NameStyle> NAME_COLORS = Map.ofEntries(
		// a gradient in the form <gradient:#from:#to>Name</gradient>: the colour of each letter is worked out between the two
		gradientEntry("<gradient:#8E2DE2:#4A00E0>Wiggox</gradient>"),
		// bold and italic, a gradient from magenta to violet
		gradientEntry("<bold><italic><gradient:#FF00FF:#8000FF>ocKebin</gradient></italic></bold>"),
		// light blue, bold and italic; spelled with a capital and without, as the name has been written both ways
		gradientEntry("<bold><italic><gradient:#86BDCA:#17B1D3>Officerhook</gradient></italic></bold>"),
		gradientEntry("<bold><italic><gradient:#86BDCA:#17B1D3>officerhook</gradient></italic></bold>"),
		// italic, three colours: black, dark red, red
		gradientEntry("<italic><gradient:#000000:#850000:#FF0000>hiodio</gradient></italic>"),
		// light purple: the colour of mythic items
		Map.entry("EliteSouper", new NameStyle(0xFF55FF, false, null, 0, null, 0)));

	/**
	 * A name and its look from "<gradient:#8E2DE2:#4A00E0>Wiggox</gradient>", optionally inside <bold> and <italic>: the letters go in even
	 * steps from the first colour to the second (and on to a third, and so on, where there are more).
	 */
	static Map.Entry<String, NameStyle> gradientEntry(String tag) {
		Matcher m = GRADIENT_TAG.matcher(tag);
		if (!m.matches()) {
			throw new IllegalArgumentException("not a gradient tag: " + tag);
		}
		boolean bold = m.group(1).contains("<bold>");
		boolean italic = m.group(1).contains("<italic>");
		String[] stopText = m.group(2).split(":");
		int[] stops = new int[stopText.length];
		for (int i = 0; i < stops.length; i++) {
			stops[i] = Integer.parseInt(stopText[i].substring(1), 16);
		}
		String name = m.group(3);
		int[] letters = new int[name.length()];
		for (int i = 0; i < letters.length; i++) {
			double t = letters.length == 1 ? 0 : i / (double) (letters.length - 1);
			double at = t * (stops.length - 1);
			int segment = Math.min((int) at, stops.length - 2);
			double within = at - segment;
			int from = stops[segment];
			int to = stops[segment + 1];
			int rgb = 0;
			for (int shift = 16; shift >= 0; shift -= 8) {
				int a = (from >> shift) & 0xFF;
				int b = (to >> shift) & 0xFF;
				rgb |= (int) Math.round(a + (b - a) * within) << shift;
			}
			letters[i] = rgb;
		}
		return Map.entry(name, new NameStyle(letters[0], bold, null, 0, null, 0, letters, italic));
	}

	/** How a name is drawn: its colour, whether it is bold, the text (in its own colour) shown in place of the level number in the brackets, or null to leave the number, and a symbol (in its own colour) after the name, or null for none. */
	record NameStyle(int color, boolean bold, String levelText, int levelTextColor, String suffix, int suffixColor, int[] letters, boolean italic) {
		NameStyle(int color, boolean bold, String levelText, int levelTextColor, String suffix, int suffixColor) {
			this(color, bold, levelText, levelTextColor, suffix, suffixColor, null, false);
		}

		NameStyle(int color, boolean bold, String levelText, int levelTextColor, String suffix, int suffixColor, int[] letters) {
			this(color, bold, levelText, levelTextColor, suffix, suffixColor, letters, false);
		}

		/** The colour of the letter at this place in the name: its own where the name has a colour for each letter, else the one colour. */
		int colorAt(int index) {
			return letters != null && index >= 0 && index < letters.length ? letters[index] : color;
		}
	}

	/** The sign legacy colour codes start with. */
	private static final char SECTION = (char) 0xA7;
	/** A level at the start of the text: "[167]" with any spaces before it. */
	private static final Pattern LEVEL = Pattern.compile("^\\s*\\[(\\d+)\\]");

	/** For each row changed: the text the server sent and the text put in its place, so a row can be put back, and a new text from the server noticed. */
	private static final Map<PlayerInfo, Component[]> CHANGED = new IdentityHashMap<>();

	private TabNameColor() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(TabNameColor::tick);
		// the chat as the server sends it (Hypixel's arrives as game messages): the lines are changed before they are shown
		ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> overlay ? message : chatLine(message));
	}

	/** #rrggbb or rrggbb as a colour, or -1 for anything else. */
	public static int parse(String text) {
		if (text == null) {
			return -1;
		}
		String hex = text.trim();
		if (hex.startsWith("#")) {
			hex = hex.substring(1);
		}
		if (hex.length() != 6) {
			return -1;
		}
		try {
			return Integer.parseInt(hex, 16);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static void restoreAll() {
		for (Map.Entry<PlayerInfo, Component[]> entry : CHANGED.entrySet()) {
			if (entry.getKey().getTabListDisplayName() == entry.getValue()[1]) {
				entry.getKey().setTabListDisplayName(entry.getValue()[0]); // the server's own text back, unless it has sent a new one since
			}
		}
		CHANGED.clear();
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null) {
			CHANGED.clear();
			return;
		}
		int bracket = -1;
		int level = -1;
		if (WigState.config.tabLevelCustom) {
			bracket = parse(WigState.config.tabLevelBracketColor);
			level = parse(WigState.config.tabLevelColor);
		}
		String ownName = mc.player.getGameProfile().name();
		for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
			Component shown = info.getTabListDisplayName();
			Component[] before = CHANGED.get(info);
			if (before != null && shown == before[1]) {
				continue; // still the text put there
			}
			Component replaced = null;
			if (shown != null) {
				replaced = recolor(shown, namesFor(ownName), bracket, level, ownName);
			} else if (info.getProfile().name().equals(ownName) && namesFor(ownName).containsKey(ownName)) {
				// no tab name sent: made from the team's prefix, the name and the suffix
				Component made = fromTeam(info, ownName, namesFor(ownName).get(ownName));
				Component levelled = recolor(made, Map.of(), bracket, level, ownName);
				replaced = levelled != null ? levelled : made;
			}
			if (replaced != null) {
				info.setTabListDisplayName(replaced);
				CHANGED.put(info, new Component[] {shown, replaced});
			} else if (before != null) {
				CHANGED.remove(info); // a new text from the server with nothing to change in it
			}
		}
	}

	private static Component fromTeam(PlayerInfo info, String name, NameStyle look) {
		PlayerTeam team = info.getTeam();
		MutableComponent out = Component.empty();
		if (team != null) {
			out.append(team.getPlayerPrefix());
		}
		for (int i = 0; i < name.length(); i++) {
			out.append(Component.literal(String.valueOf(name.charAt(i))).setStyle(Style.EMPTY.withColor(look.colorAt(i)).withBold(look.bold()).withItalic(look.italic())));
		}
		if (team != null) {
			out.append(team.getPlayerSuffix());
		}
		return out;
	}

	/** The text of a name above an entity with the same custom colours as the tab list, or null where there is nothing to change. */
	public static Component recolorNameTag(Component tag) {
		int bracket = -1;
		int level = -1;
		if (WigState.config.tabLevelCustom) {
			bracket = parse(WigState.config.tabLevelBracketColor);
			level = parse(WigState.config.tabLevelColor);
		}
		return recolor(tag, namesFor(ownName()), bracket, level, ownName());
	}

	/** A chat line with the custom colours on the sender's name and the level in front of it, or the line as it is. */
	static Component chatLine(Component line) {
		int bracket = -1;
		int level = -1;
		if (WigState.config.tabLevelCustom) {
			bracket = parse(WigState.config.tabLevelBracketColor);
			level = parse(WigState.config.tabLevelColor);
		}
		Component recolored = recolor(line, namesFor(ownName()), bracket, level, true, ownName());
		return recolored != null ? recolored : line;
	}

	/** Puts the rows back as the server sent them: for when a setting is turned off. */
	public static void reset() {
		restoreAll();
	}

	/** The text with its legacy colour codes turned into styles, a style for each character. */
	private static void expand(Component component, StringBuilder text, List<Style> styles) {
		component.visit((Style base, String piece) -> {
			Style style = base;
			for (int i = 0; i < piece.length(); i++) {
				char c = piece.charAt(i);
				if (c == SECTION && i + 1 < piece.length()) {
					ChatFormatting format = ChatFormatting.getByCode(piece.charAt(i + 1));
					if (format != null) {
						style = format == ChatFormatting.RESET ? Style.EMPTY : style.applyLegacyFormat(format);
					}
					i++;
				} else {
					text.append(c);
					styles.add(style);
				}
			}
			return Optional.empty();
		}, Style.EMPTY);
	}

	private static boolean sameColor(Style style, int color) {
		return style.getColor() != null && style.getColor().getValue() == color;
	}

	/** Where the name first stands as a whole word before the limit, or -1. */
	private static int firstWord(String text, String name, int limit) {
		for (int at = text.indexOf(name); at >= 0 && at + name.length() <= limit; at = text.indexOf(name, at + name.length())) {
			int end = at + name.length();
			if ((at == 0 || !nameChar(text.charAt(at - 1))) && (end >= text.length() || !nameChar(text.charAt(end)))) {
				return at;
			}
		}
		return -1;
	}

	/** Where the rank in front of the name starts ("[MVP+] Wiggox": at the bracket), or the name's own start where it has no rank. */
	private static int rankStart(String text, int nameAt, String levelWord) {
		int j = nameAt - 1;
		while (j >= 0 && text.charAt(j) == ' ') {
			j--;
		}
		if (j >= 0 && text.charAt(j) == ']') {
			int open = text.lastIndexOf('[', j);
			if (open >= 0) {
				String inside = text.substring(open + 1, j);
				boolean level = !inside.isEmpty() && inside.chars().allMatch(Character::isDigit); // a level, not a rank
				if (!level && !inside.equals(levelWord)) {
					return open;
				}
			}
		}
		return nameAt;
	}

	/** Whether the text has the name in it as a whole word (not inside a longer name). */
	private static boolean containsWord(String text, String name) {
		for (int at = text.indexOf(name); at >= 0; at = text.indexOf(name, at + name.length())) {
			int end = at + name.length();
			if ((at == 0 || !nameChar(text.charAt(at - 1))) && (end >= text.length() || !nameChar(text.charAt(end)))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The names with a colour of their own: the hardcoded ones, and the player's own name in the colour picked in the settings
	 * when that is on (over the hardcoded one for the same name, keeping its level text and symbol), for the player's eyes only.
	 */
	private static Map<String, NameStyle> namesFor(String ownName) {
		if (!WigState.config.ownNameCustom || ownName == null || ownName.isEmpty() || parse(WigState.config.ownNameColor) < 0) {
			return NAME_COLORS;
		}
		NameStyle hard = NAME_COLORS.get(ownName);
		NameStyle mine = hard == null
			? new NameStyle(parse(WigState.config.ownNameColor), false, null, 0, null, 0)
			: new NameStyle(parse(WigState.config.ownNameColor), false, hard.levelText(), hard.levelTextColor(), hard.suffix(), hard.suffixColor());
		Map<String, NameStyle> merged = new java.util.HashMap<>(NAME_COLORS);
		merged.put(ownName, mine);
		return merged;
	}

	private static String ownName() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? null : mc.player.getGameProfile().name();
	}

	private static boolean nameChar(char c) {
		return Character.isLetterOrDigit(c) || c == '_';
	}

	/**
	 * The component with the colours put on it: each name of {@code names} wherever it stands as a whole word, and, where the
	 * text begins with a level ("[167]") and has the player's own name in it, the brackets in {@code bracket} and the
	 * number in {@code level} (each skipped when -1; they take the place of a name's own level text). Null where there is nothing to change or it already has the colours.
	 */
	static Component recolor(Component component, Map<String, NameStyle> names, int bracket, int level, String ownName) {
		return recolor(component, names, bracket, level, false, ownName);
	}

	/**
	 * As above; with {@code senderOnly} (a chat line) a name only counts before the first ": ", the sender's, and not where
	 * it is mentioned in what is said.
	 */
	static Component recolor(Component component, Map<String, NameStyle> names, int bracket, int level, boolean senderOnly, String ownName) {
		StringBuilder text = new StringBuilder();
		List<Style> styles = new ArrayList<>();
		expand(component, text, styles);
		String plain = text.toString();
		int nameLimit = senderOnly && plain.contains(": ") ? plain.indexOf(": ") : plain.length();
		boolean changed = false;
		NameStyle levelOf = null; // the name in this row that has a text of its own for the level
		NameStyle emblemOf = null; // in chat: the name whose symbol goes just before the rank
		String emblemName = null;
		for (Map.Entry<String, NameStyle> entry : names.entrySet()) {
			String name = entry.getKey();
			NameStyle look = entry.getValue();
			int at = plain.indexOf(name);
			while (at >= 0) {
				int end = at + name.length();
				boolean whole = (at == 0 || !nameChar(plain.charAt(at - 1))) && (end >= plain.length() || !nameChar(plain.charAt(end)));
				if (!whole || end > nameLimit) {
					at = plain.indexOf(name, at + name.length());
					continue;
				}
				if (look.levelText() != null) {
					levelOf = look;
				}
				for (int i = at; i < end; i++) {
					int letterColor = look.colorAt(i - at);
					if (!sameColor(styles.get(i), letterColor) || styles.get(i).isBold() != look.bold() || styles.get(i).isItalic() != look.italic()) {
						styles.set(i, styles.get(i).withColor(letterColor).withBold(look.bold()).withItalic(look.italic()));
						changed = true;
					}
				}
				if (look.suffix() != null && senderOnly) {
					emblemOf = look; // a chat line has it just before the rank, after the level or the channel ("Party >"): put there below
					emblemName = name;
				} else if (look.suffix() != null) {
					// the symbol after the name, a space between: coloured where the row has it already, put in where it has not
					int symbolAt = plain.startsWith(" " + look.suffix(), end) ? end + 1 : plain.startsWith(look.suffix(), end) ? end : -1;
					Style symbolStyle = Style.EMPTY.withColor(look.suffixColor());
					if (symbolAt >= 0) {
						for (int i = symbolAt; i < symbolAt + look.suffix().length(); i++) {
							if (!sameColor(styles.get(i), look.suffixColor())) {
								styles.set(i, symbolStyle);
								changed = true;
							}
						}
					} else {
						// a space the row has after the name does for the one before the symbol; nothing is added after the symbol, so
						// the symbols the server puts after the name (a row like "name ✨⚒") stay right against it
						boolean spaceAfterName = end < plain.length() && plain.charAt(end) == ' ';
						int putAt = spaceAfterName ? end + 1 : end;
						String put = (spaceAfterName ? "" : " ") + look.suffix();
						plain = plain.substring(0, putAt) + put + plain.substring(putAt);
						for (int i = 0; i < put.length(); i++) {
							styles.add(putAt + i, symbolStyle);
						}
						nameLimit += put.length();
						end = putAt + put.length();
						changed = true;
					}
				}
				at = plain.indexOf(name, end);
			}
		}
		Matcher firstLevel = LEVEL.matcher(plain);
		int levelEnd = firstLevel.find() ? firstLevel.end() : -1; // where "[167]" ends, before the number is changed
		int levelDigits = levelEnd >= 0 ? firstLevel.end(1) - firstLevel.start(1) : 0;
		// the level colours are the player's own: only the row (line, name tag) with their own name in it
		boolean ownRow = ownName != null && !ownName.isEmpty() && containsWord(plain.substring(0, nameLimit), ownName);
		boolean levelColoured = bracket >= 0 && level >= 0 && ownRow;
		if (levelColoured) {
			Matcher m = LEVEL.matcher(plain);
			if (m.find()) {
				int open = m.start(1) - 1;
				int close = m.end(1);
				for (int i = open; i <= close; i++) {
					int color = (i == open || i == close) ? bracket : level;
					if (!sameColor(styles.get(i), color)) {
						styles.set(i, styles.get(i).withColor(color));
						changed = true;
					}
				}
			}
		}
		if (levelOf != null && !levelColoured) { // the player's own level colours, when on, show their real level instead
			Matcher m = LEVEL.matcher(plain);
			if (m.find()) {
				// the number in the brackets is the name's own text, in its own colour
				Style numberStyle = styles.get(m.start(1)).withColor(levelOf.levelTextColor());
				StringBuilder shown = new StringBuilder(plain);
				shown.replace(m.start(1), m.end(1), levelOf.levelText());
				List<Style> restyled = new ArrayList<>(styles.subList(0, m.start(1)));
				for (int i = 0; i < levelOf.levelText().length(); i++) {
					restyled.add(numberStyle);
				}
				restyled.addAll(styles.subList(m.end(1), styles.size()));
				plain = shown.toString();
				styles = restyled;
				levelEnd += levelOf.levelText().length() - levelDigits;
				nameLimit += levelOf.levelText().length() - levelDigits;
				changed = true;
			}
		}
		// the emblem is a regular chat thing: not in the channels (Party >, Guild >, Officer >...)
		int emblemNameAt = emblemOf == null ? -1 : firstWord(plain, emblemName, nameLimit);
		boolean channelLine = emblemNameAt >= 0 && plain.substring(0, emblemNameAt).contains(">");
		if (emblemOf != null && !channelLine) {
			// chat: "[260] ✿ [MVP+] name": the symbol between the level and the rank, where the server puts an emblem
			String symbol = emblemOf.suffix();
			Style symbolStyle = Style.EMPTY.withColor(emblemOf.suffixColor());
			int existing = plain.substring(0, Math.min(nameLimit, plain.length())).indexOf(symbol);
			if (existing >= 0) {
				for (int i = existing; i < existing + symbol.length(); i++) {
					if (!sameColor(styles.get(i), emblemOf.suffixColor())) {
						styles.set(i, symbolStyle);
						changed = true;
					}
				}
			} else {
				// just before the rank bracket in front of the name ("[MVP+] name"), or before the name where it has no rank
				int nameAt = firstWord(plain, emblemName, nameLimit);
				int put = nameAt >= 0 ? rankStart(plain, nameAt, levelOf != null ? levelOf.levelText() : null) : 0;
				String added = (put > 0 && plain.charAt(put - 1) != ' ' ? " " : "") + symbol + " ";
				plain = plain.substring(0, put) + added + plain.substring(put);
				for (int i = 0; i < added.length(); i++) {
					styles.add(put + i, symbolStyle);
				}
				nameLimit += added.length();
				changed = true;
			}
		}
		if (!changed) {
			return null;
		}
		MutableComponent out = Component.empty();
		int from = 0;
		for (int i = 1; i <= plain.length(); i++) {
			if (i == plain.length() || !styles.get(i).equals(styles.get(from))) {
				out.append(Component.literal(plain.substring(from, i)).setStyle(styles.get(from)));
				from = i;
			}
		}
		return out;
	}
}
