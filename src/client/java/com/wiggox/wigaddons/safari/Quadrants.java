package com.wiggox.wigaddons.safari;

import net.minecraft.ChatFormatting;

/**
 * Critter Safari is split into 4 quadrants around the point where
 * x is between -52 and -48, and z is between -2 and 2 (a small gap/hub area
 * that belongs to none of them):
 *
 * <pre>
 *              z = -2
 *   Icy       |    Haunted
 * x = -52 --- + --- x = -48
 *   Cavern    |    Forest
 *              z = 2
 * </pre>
 *
 * Used to scope FloorDrops/Mounds/Walls scanning and rendering to only the
 * quadrant the player is currently in, rather than the whole safari.
 */
public final class Quadrants {

	public enum Quadrant {
		HAUNTED, ICY, CAVERN, FOREST
	}

	private Quadrants() {
	}

	/**
	 * Returns which quadrant a given x/z falls in, or null if it's in the
	 * small gap between all four (e.g. the central hub area).
	 */
	public static Quadrant of(double x, double z) {
		boolean east = x >= -48;
		boolean west = x <= -52;
		boolean north = z <= -2;
		boolean south = z >= 2;

		if (east && north) {
			return Quadrant.HAUNTED;
		}
		if (west && north) {
			return Quadrant.ICY;
		}
		if (west && south) {
			return Quadrant.CAVERN;
		}
		if (east && south) {
			return Quadrant.FOREST;
		}
		return null;
	}

	/**
	 * The color associated with a biome, used consistently across the run
	 * summary bar and the critter checklist's header.
	 */
	public static ChatFormatting color(Quadrant quadrant) {
		return switch (quadrant) {
			case FOREST -> ChatFormatting.GREEN;
			case CAVERN -> ChatFormatting.GOLD;
			case ICY -> ChatFormatting.BLUE;
			case HAUNTED -> ChatFormatting.DARK_PURPLE;
		};
	}
}
