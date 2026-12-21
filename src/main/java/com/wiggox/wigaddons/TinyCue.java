package com.wiggox.wigaddons;

import java.util.Locale;

/**
 * What Tiny Dancer asks for, from the text of its title: "Sneak! and Don't jump!", "Stand! and Jump!". Each of jump, sneak and punch is true (do it),
 * false (do not) or null (not mentioned). "Stand!" is not sneaking.
 */
public record TinyCue(Boolean jump, Boolean sneak, Boolean punch) {
	/** The cue in the text, or null when the text is not one (every part has to be a known action, and none may be given twice). */
	public static TinyCue parse(String text) {
		if (text == null) {
			return null;
		}
		String clean = text.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("\\u00a7.", "");
		Boolean jump = null;
		Boolean sneak = null;
		Boolean punch = null;
		boolean any = false;
		for (String part : clean.split("\\band\\b|,|&|\\+")) {
			String token = part.replaceAll("[^a-z' ]", " ").trim();
			if (token.isEmpty()) {
				continue;
			}
			boolean negative = token.contains("don't") || token.contains("dont") || token.contains("do not");
			String word = token.replaceAll("don't|dont|do not", " ").trim();
			Boolean value = negative ? Boolean.FALSE : Boolean.TRUE;
			if (word.equals("jump")) {
				if (jump != null) {
					return null;
				}
				jump = value;
			} else if (word.equals("sneak")) {
				if (sneak != null) {
					return null;
				}
				sneak = value;
			} else if (word.equals("punch")) {
				if (punch != null) {
					return null;
				}
				punch = value;
			} else if (word.equals("stand") && !negative) {
				if (sneak != null) {
					return null;
				}
				sneak = Boolean.FALSE;
			} else {
				return null;
			}
			any = true;
		}
		return any ? new TinyCue(jump, sneak, punch) : null;
	}
}
